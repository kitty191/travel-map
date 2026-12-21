# 多人多起点旅游规划地图 App（Android 原生 · Liquid Glass 版）— 详细设计方案

> **定位**：全员 Android 原生 App（Kotlin + Jetpack Compose），以 **高德地图 Android SDK（`TextureMapView`）+ Web 服务 API v5** 为底层数据引擎，视觉材质对标 **`bilalgursen/liquid-glass`** 的真实光学液态玻璃风格，核心解决**「多人从不同起点出发会合」**与**「多途经点分段交通 + 时间轴串联」**两大旅游痛点，并在出发时一键唤起高德地图进行实时导航。

---

## 1. 典型使用剧本（以“3 人周末游广州”为例）

所有交互、材质层级和算法都围绕这个真实场景设计：

- **同行人 & 各自起点**：
  - 🔴 **张三**：从 `广州南站` 出发，偏好 **🚇 地铁/公交**
  - 🔵 **李四**：从 `白云机场 T2` 出发，偏好 **🚗 打车/驾车**
  - 🟢 **王五**：从 `珠江新城酒店` 出发，偏好 **🚲 骑行**
- **共同打卡清单（途经点）**：
  1. `陈家祠`（会合点，预计游玩 **1.5 小时**）
  2. `永庆坊`（第 1→2 站改 **🚗 打车**，游玩 **2 小时**）
  3. `沙面岛`（第 2→3 站 **🚶 步行**，游玩 **1.5 小时**）
  4. `广州塔`（第 3→4 站 **🚇 地铁**，看夜景 **2 小时**）
- **App 一次性给出的答案**：
  - **会合怎么约**：约好 `10:30` 在陈家祠碰头 → App 倒推各自最晚出门时间（张三 `09:38`、李四 `09:45`、王五 `09:56`）；或者各自填出发时间 → App 算出谁先到、要等多久。
  - **后面怎么走**：每两站坐什么车、换乘几号线、耗时几分钟、大概多少钱、几点到下一站，全自动级联计算。
  - **出门怎么导**：点任意路段的「导航」，直接唤起手机里的高德 App 开始语音导航。

---

## 2. Liquid Glass 视觉材质与动效系统（对标 `bilalgursen/liquid-glass`）

> [!NOTE]
> `bilalgursen/liquid-glass` 原项目是 **React 19 + WebGL2** 网页组件库，不能直接作为源码塞进 Android 原生工程；但我们可以将其核心的**五大光学与物理法则**，通过 **Android 原生 AGSL Fragment Shader + Jetpack Compose 物理弹簧动画** 完整移植到 Android 上，并直接浮在实时可拖动的高德地图之上。

### 2.1 五大光学与物理特征

| 特征维度 | 视觉与物理表现 | Android 原生实现映射 |
| :--- | :--- | :--- |
| **1. 真实光学折射（Refraction）** | 不只是静态高斯模糊，而是像一块光学透镜：当底下的高德地图道路、河流、彩色路线从玻璃面板下方滑过时，边缘会产生真实的**光学弯曲/微放大**与轻微**边缘色散（Chromatic Aberration）**。 | Android 13+（API 33+）使用 **AGSL `RuntimeShader`** 实时采样下方 `TextureMapView` 画面，基于连续曲率圆角（Squircle）的 SDF 梯度计算 UV 偏移与 RGB 微分离。 |
| **2. 立体厚倒角（Bezel）** | 控件外圈具有类似实体玻璃的厚度感与圆润倒角（连续曲率圆角），边缘因折射角变陡形成柔和的明暗过渡。 | 在 AGSL Shader 中根据距边界距离（SDF distance）计算法线倾角，渲染出 2–4dp 的内缩折射倒角带。 |
| **3. 动态镜面高光（Specular Rim）** | 玻璃顶边与斜角泛出锐利的 Fresnel 镜面高光边，手指按压或拖动时高光随之流动。 | 叠加定向高光项 + 触摸点（`touchPos` uniform）响应的局部高光泛白。 |
| **4. 清透 / 微着色双材质（Clear vs Tinted）** | **Clear（清透玻璃）**：用于大面积悬浮抽屉、地图上的轻信息胶囊，让地图色块清晰透出；<br>**Tinted（微着色玻璃）**：用于成员专属色徽章、选中态按钮与主 CTA（如“高德导航”），在透光的同时保证文字高对比度可读。 | Shader 混入自适应透明色罩（浅色底图压淡淡暖白、夜间深色地图压深空蓝灰）+ 轻微饱和度提鲜（Vibrancy）。 |
| **5. 弹簧物理微动效（Spring Physics）** | 摒弃生硬的线性过渡，所有核心交互遵循 `bilalgursen/liquid-glass` 的四类物理动词：<br>• **Press（按压微胀）**：按钮按下略微放大膨起、抬手回弹<br>• **Travel（液态滑块）**：切换 Tab/交通方式时，一块玻璃透镜在选项间带惯性滑行变形<br>• **Drag（拖拽阻尼）**：抽屉与“滑动开始导航”具备真实阻尼与越界回弹<br>• **Hold（悬浮承载）**：底层地图滚动时，上方玻璃卡片实时折射动态背景 | Jetpack Compose `spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow)` + `Modifier.graphicsLayer` 实时驱动缩放、位移与 Shader 变形参数。 |

### 2.2 旅游地图核心控件的 Liquid Glass 映射

1. **顶部悬浮控制条（Floating Glass Pills）**：
   - 返回/行程标题胶囊、正向/倒推切换胶囊（采用 **Travel 液态滑块**，切换时玻璃透镜丝滑滑动包裹选中态）。
2. **成员筛选气泡栏（Tinted Glass Chips）**：
   - 每个同行成员是一颗带成员主题色微染（Tinted）的液态玻璃圆润胶囊，按下产生 **Press 微胀**，选中后发光聚焦该成员路线。
3. **三段式液态玻璃底部抽屉（Hold Glass Sheet）**：
   - 顶边采用大圆角 Squircle（`28dp`），抽屉主体是半透 Clear Liquid Glass，拖动地图时可以看见高德地图的绿地、珠江蓝色水系和路线折线在抽屉顶部边缘真实折射穿过；内部内容卡片采用轻度分层玻璃确保时间数字清晰易读。
4. **交通方式切换胶囊（Segmented Travel Lens）**：
   - 嵌在成员卡和每两站连接条里的 `[🚇 | 🚗 | 🚶 | 🚲]` 切换条，带一块透明折射指示透镜在四个图标间弹性滑行。
5. **一键唤起导航主按钮（Tinted Glass Button / Slide-to-Navigate）**：
   - 路段卡片右侧为小巧高光 Tinted 玻璃按钮；在路段详情页底部可提供 **Drag 液态滑动确认条（向右滑出导航）** 或大号按压微胀玻璃主按钮。

### 2.3 Android 版本兼容与性能兜底

- **Android 13+（API 33+，当前主流安卓机型）**：开启完整 **AGSL 实时折射 + 模糊 + 镜面高光 + 弹簧动效**；Backdrop 采样采用 `0.5x` 降采样离屏纹理以保证拖动地图稳跑 `60/120 FPS` 且控制发热。
- **Android 12 及以下（API ≤ 32）**：自动无感降级为「高质感半透明毛玻璃（Android 12 用 `RenderEffect.createBlurEffect`，更低版本用高透磨砂底色）+ 渐变镜面高光描边 + 完整 Compose 弹簧物理动效」，保证老手机同样流畅不黑屏。
- **可读性铁律**：所有玻璃表面上的时间数字（如 `09:38`、`47 分钟`）和关键站点名必须满足 WCAG 对比度要求，必要时在文字层下自动叠一层极柔和的径向暗/亮底衬，绝不为了炫酷牺牲烈日户外看手机的可读性。

---

## 3. 页面结构与核心交互设计

### 3.1 核心使用流程

```mermaid
flowchart LR
    A["行程列表页"] --> B["新建或打开行程"]
    B --> C["主地图规划页 (全屏高德底图 + Liquid Glass 浮层)"]
    C --> D["添加/编辑同行成员与各自起点"]
    C --> E["搜索或地图准星点选添加途经景点"]
    D --> F["触发增量多人路线规划"]
    E --> F
    F --> G["地图多色折线渲染 + 时间轴级联更新"]
    G --> H["切交通方式 / 改停留时长 / 长按拖拽排序"]
    H --> F
    G --> I["展开路段换乘详情 (Liquid Glass 弹窗)"]
    I --> J["一键唤起高德地图 App 实时导航"]
```

### 3.2 主界面布局：全屏地图 + 三段式底部抽屉

| 抽屉状态 | 占屏比例 | 使用场景 |
| :--- | :--- | :--- |
| **折叠态（Overview）** | ~18% | 全屏欣赏整张地图与所有人的汇聚路线；底部浮出一块紧凑玻璃胶囊显示“全天总耗时 / 会合状态”。 |
| **半展开态（默认工作态）** | ~55% | **上半屏地图**自动避让抽屉高度居中聚焦选中路段；**下半屏玻璃抽屉**流畅滚动查看“成员出发区 + 景点时间轴”。 |
| **全展开态（行程单态）** | ~90% | 沉浸式拖拽调整景点顺序、批量修改停留时长、核对全天时间线。 |

#### 底部抽屉内部两大分区

1. **分区一：多人出发与会合卡（Meeting Hub）**
   - 显示当前会合站（默认第 1 站，如 `第 1 站会合：陈家祠`）。
   - **倒推模式**顶部露出可点击时间胶囊：`约定 10:30 会合 · 含 5 分钟缓冲`。
   - 每位成员一行：
     - 左侧：成员主题色光点 + 姓名 + 起点（点击可重选起点）。
     - 中间：交通方式切换胶囊（`🚇 / 🚗 / 🚶 / 🚲`）。
     - 右侧：耗时 + 关键时间（正向显示 `10:22 到`，倒推高亮 **`09:38 前出门`**）+ 导航快捷图标。
   - **底部同步摘要条**：
     - 正向：`⏱️ 王五最早到达，需等待李四 16 分钟 · 10:38 全员出发`
     - 倒推：`✅ 按各自最晚时间出门，10:30 准时碰头`

2. **分区二：多途经点串联时间轴（Waypoint Timeline）**
   - **地点节点卡**：序号徽章（`1` 标“会合点”）、地点名、自动算出的 `到达 ~ 离开` 时间段、停留时长步进器（`[-15m] 1.5h [+15m]`）、右侧拖拽手柄支持长按排序。
   - **路段连接条（嵌在两站之间）**：每段独立的交通方式液态滑块 + `14 分钟 · 3.2 km` + 公交核心摘要（如 `1号线 2站`）或预估打车费 + `[详情]` 与 **`[导航]`** 按钮。
   - 底部常驻：`+ 添加下一个途经点`。

### 3.3 地图视觉编码规范

- **会合前（各人独立路段）**：对应成员高对比色（珊瑚红 / 钴蓝 / 翡翠绿 / 琥珀橙 / 紫罗兰 / 青黛）的**虚线**，起点放置带成员姓名的玻璃风格气泡 Marker。
- **会合后（团队共同路段）**：统一的高饱和深海蓝**粗实线（带白色外描边 + 方向箭头纹理）**，每个景点挂序号徽章与微型预计到达时间标签（如 `10:30`）。
- **聚焦降噪**：点击任意成员或路段连接条，未选中路线自动降为 `25%` 透明度，选中路段加粗高亮并自动平滑缩放镜头框入上半屏可视区。

### 3.4 关键辅助弹窗 / 页面

1. **POI 搜索与地图十字准星选点页**：支持输入防抖（`400ms`）关键字搜索、历史收藏快捷添加、一键填入“我的当前位置”，以及拖动地图十字准星精确定点（逆地理编码回填路名/建筑名）。
2. **路段详情弹窗（Liquid Glass Sheet）**：展示高德完整分步换乘指引（步行米数、地铁出入口、乘车站数），公交模式支持横向切换高德多套方案（`推荐最快` / `少换乘` / `少步行`），底部固定大号 **`用高德地图开始导航`** 按钮。

---

## 4. 核心规划引擎与数据模型

数据结构按“多人会合 + 多途经点”精炼建模，同时预留多天行程与中途分合的扩展字段：

```mermaid
erDiagram
    TRIP ||--o{ TRAVELER : "has"
    TRIP ||--o{ STOP : "contains"
    TRIP ||--o{ LEG : "computes"

    TRIP {
        string id
        string title
        string city
        string timeMode "forward | backward"
        int targetMeetMinute "目标会合时间(分钟)"
        int bufferMinutes "防迟到缓冲(默认5分钟)"
    }

    TRAVELER {
        string id
        string name
        string colorHex
        string originName
        float originLat
        float originLng
        string defaultMode "transit | driving | walking | riding"
        int departMinute "正向模式出发时间"
    }

    STOP {
        string id
        int orderIndex
        string name
        string address
        float lat
        float lng
        int stayMinutes "停留时长"
    }

    LEG {
        string id
        string legType "approach | shared"
        string travelerId "approach段关联成员"
        string fromNodeId
        string toStopId
        string mode "transit | driving | walking | riding"
        int durationSec
        int distanceMeters
        float estimatedCost
        json polyline "GCJ-02坐标点集"
        json steps "文字指引与换乘明细"
    }
```

### 双模式时间级联计算

设共有 $n$ 位成员（$i = 1 \dots n$），$m$ 个途经点（$k = 1 \dots m$），第 1 站为会合点；$D_{\text{app}, i}$ 为成员 $i$ 到第 1 站耗时，$D_{k-1 \to k}$ 为相邻景点耗时，$S_k$ 为第 $k$ 站停留时长：

- **模式 A · 正向推算（各自定出发时间 $T_{\text{dep}, i}$）**：
  - 成员到达第 1 站：$T_{\text{arr}, i} = T_{\text{dep}, i} + D_{\text{app}, i}$
  - 团队汇合完成：$T_{\text{meet}} = \max_i(T_{\text{arr}, i})$，成员等待时长 $\text{Wait}_i = T_{\text{meet}} - T_{\text{arr}, i}$
  - 第 1 站出发：$T_{\text{leave}, 1} = T_{\text{meet}} + S_1$
  - 后续各站（$k \ge 2$）：$T_{\text{arr}, k} = T_{\text{leave}, k-1} + D_{k-1 \to k}$，$T_{\text{leave}, k} = T_{\text{arr}, k} + S_k$
- **模式 B · 反向倒推（约定会合时间 $T_{\text{target}}$ 与缓冲 $B$）**：
  - 成员最晚出门时间：$T_{\text{must\_dep}, i} = T_{\text{target}} - D_{\text{app}, i} - B$
  - 第 1 站之后同样从 $T_{\text{meet}} = T_{\text{target}}$ 开始向后级联推算全天时间表。

---

## 5. Android 原生技术架构（专为 Liquid Glass + 高德地图定制）

因为明确了**全员 Android**，不再做跨平台折中，直接采用 **纯原生 Kotlin + Jetpack Compose** 是最佳解法——既能零障碍调用高德原生 `TextureMapView`，又能充分发挥 Android 13+ 的 AGSL 着色器做出真·液态玻璃折射！

### 5.1 核心技术栈

- **语言与 UI**：`Kotlin` + `Jetpack Compose`（Material 3 底层能力 + 自研 Liquid Glass 组件库）
- **实时液态玻璃渲染**：
  - **关键选型：高德 `TextureMapView`（绝不用默认 `MapView`/`GLSurfaceView`）**
    > [!IMPORTANT]
    > 高德默认 `MapView` 基于 `GLSurfaceView`（独立 Surface 挖洞渲染），在其上方叠加毛玻璃或实时折射 Shader 会失效或变黑；只有使用高德 **`TextureMapView`**（基于标准 View 渲染树的 `TextureView`），Jetpack Compose 层的 AGSL 液态玻璃才能实时采样到底下流动的地图画面！
  - **AGSL Shader 层**：基于 Android 13+ `RuntimeShader` + Backdrop 画面捕获（参考成熟 Android Liquid Glass 架构，如 Kyant `AndroidLiquidGlass` / `Backdrop` 思路），低版本自动降级。
- **高德数据接入（双通道）**：
  - **高德 Android 3D 地图 SDK + 定位 SDK**：负责地图显示（`TextureMapView`）、多色虚实折线绘制、自定义 Marker、一键获取当前位置（原生直接返回 GCJ-02 坐标，无偏移）。
  - **高德 Web 服务 API v5（通过 Retrofit / OkHttp + Coroutines 调用）**：负责驾车、公交/地铁（含跨城）、步行、骑行路径规划以及 POI 关键字搜索与逆地理编码。
- **零服务器本地存储与分享**：
  - 使用 `Room (SQLite)` 持久化所有行程、成员、途经点与路线缓存，**全程无需租用任何后端服务器，0 运维成本**，地铁无网也能随时查看已规划好的行程单。
  - **无服务器同行分享**：规划完成后点击「分享给同行人」，将行程压缩生成一段短口令（如 `TRIP://...`）或轻量 `.trip` 文件直接发进微信群；朋友复制口令或在微信中打开文件，App 自动导入全员路线与时间轴，各自点击自己那一段即可一键唤起高德导航。
- **增量重算与省配额保护**：拖拽或切换某段交通方式时仅重算受影响的边；对 `(起终点坐标, 交通方式)` 做 24 小时本地缓存；搜索框 `400ms` 防抖，把个人免费额度（15 万次/月算路、5,000 次/月搜索）用到极致。

### 5.2 一键唤起高德地图 Android App 导航

通过 Android 原生 `Intent` 精确唤起高德 App，自动填入起点、终点与对应交通方式：

```text
amapuri://route/plan/?sourceApplication=TripMap&slat={起点纬度}&slon={起点经度}&sname={起点名}&dlat={终点纬度}&dlon={终点经度}&dname={终点名}&dev=0&t={0驾车|1公交|2步行|3骑行}
```

- 显式指定 `intent.setPackage("com.autonavi.minimap")` 避免其他地图拦截。
- 若手机未安装高德 App，自动降级用浏览器打开高德 Web URI（`https://uri.amap.com/navigation?...`）或弹窗提示安装。

### 5.3 打包与分发给同行朋友

- 全员 Android 的最大爽点：**编译生成 `.apk` 安装包直接发微信群即可安装使用，永久免费、无 7 天过期限制、无需上架应用商店。**
- 个人开发者需在高德开放平台（`lbs.amap.com`）免费申请 **2 个 Key**：
  1. **Android 平台 Key**（绑定应用包名 + 签名证书 SHA1，用于 `TextureMapView` 与定位）
  2. **Web 服务 Key**（用于路径规划与 POI 搜索请求）

---

## 6. MVP 开发里程碑

1. **M1 · 开发环境搭建 + Android 工程 + Liquid Glass 基础材质库 + 高德 `TextureMapView` 联调**：在 Mac 上配好 Android 编译/ADB 工具链，跑通高德底图浮盖 AGSL 实时折射液态玻璃效果与内置“广州 3 人行”演示模式。
2. **M2 · 多人多起点 & 途经点核心引擎**：接入高德 v5 四种出行方式路径规划、POI 搜索、Room 本地存储与缓存、正/反向时间级联算法。
3. **M3 · 完整交互与视觉打磨**：完成三段式液态玻璃抽屉、多色虚实线聚焦高亮、成员筛选、长按拖拽排序、停留时长步进器与物理弹簧微动效。
4. **M4 · 换乘详情、微信行程分享码、一键高德导航 & APK 打包**：完善公交多方案切换、零服务器行程码导出/导入、高德 Android Scheme 唤起与兜底、真机调优并打包可分享 `.apk`。

---

## 7. 方案已定稿，准备进入搭建

当前所有关键设计已全部拍板：
- **目标平台**：全员 Android 13+ 原生（Kotlin + Jetpack Compose），全员享完整 AGSL 实时光学液态玻璃折射。
- **架构成本**：**零后端服务器**（高德个人免费额度 + 本地 Room 存储 + 微信一键导出/导入行程码）。
- **视觉材质**：对标 `bilalgursen/liquid-glass`（Refraction / Bezel / Specular / Clear & Tinted / Spring Physics），底层采用高德 `TextureMapView` + Android 13+ `AGSL RuntimeShader`。
