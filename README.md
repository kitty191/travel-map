# 同行地图 TripMap（Android 原生 · Liquid Glass 版）

一款面向多人同行的旅游行程规划地图 Android App：支持**多人从不同起点出发会合**、**多途经点分段交通规划与时间轴级联推算**、**零后端服务器微信行程码分享**，并一键唤起高德地图 App 实时导航。

视觉材质对标 [`bilalgursen/liquid-glass`](https://github.com/bilalgursen/liquid-glass)，在 Android 13+ 上通过 **AGSL `RuntimeShader` + 高德 `TextureMapView` + Jetpack Compose 物理弹簧动效** 实现浮于实时地图之上的真实光学折射液态玻璃界面。

---

## 核心特性

- **多人多起点 + 双模式会合推算**
  - **约定会合（倒推模式）**：设定共同会合时间与防迟到缓冲（如 `10:30` 会合），自动反推每个人最晚几点出门。
  - **各自出发（正向模式）**：设定每人出发时间，算出谁最早到、需要等最晚的人多少分钟。
- **多途经点分段规划**：任意增删、上下排序、调节每站游玩时长，相邻两站之间独立切换 🚇公交地铁 / 🚗驾车打车 / 🚶步行 / 🚲骑行。
- **Liquid Glass 光学液态玻璃界面**：实时 SDF 透镜折射、边缘色散、立体倒角 Bezel、动态镜面高光、Clear/Tinted 双材质与 Press / Travel / Drag / Hold 弹簧物理交互。
- **零后端服务器**：行程与路线缓存全部存储在本地；点击「分享」生成 `TRIP1://...` 短口令发进微信群，朋友粘贴即可完整导入。
- **一键唤起高德 App 实时导航**：点击或滑动确认条直接通过 `amapuri://route/plan/` 唤起高德地图并带入起终点与出行方式。

---

## 目录与工作区自包含设计

为了方便清理，本项目的所有编译工具链（JDK 17、Android SDK、Gradle 缓存）全部隔离放在本地 `.toolchain/` 目录中（已加入 `.gitignore`），**不会污染电脑其他目录**；日后删除整个 `map/` 文件夹即可彻底清理干净。

```text
map/
├── app/                     # Android 原生 Kotlin + Jetpack Compose 源码
├── docs/design_plan.md      # 详细产品、交互与技术设计方案
├── scripts/
│   ├── setup_sdk.sh         # 在 .toolchain/ 内安装 Android SDK 35 & adb
│   └── build_apk.sh         # 使用本地隔离工具链编译 app-debug.apk
├── local.properties.example # 高德 API Key 配置模板
└── .toolchain/              # (gitignored) 隔离存放 JDK17 / Android SDK / Gradle
```

---

## 3 分钟接入真实高德地图（个人免费）

不填 Key 也可以直接安装运行（内置「周末广州 3 人行」互动演示地图与路线估算）。想接入真实高德底图与实时地铁/打车路线，按下面步骤操作：

1. 打开 [高德开放平台控制台](https://console.amap.com/)，完成免费**个人实名认证**。
2. 进入「应用管理 → 我的应用 → 创建新应用」，名称填 `TripMap`。
3. 在该应用下点击「添加 Key」，申请 **2 个免费 Key**：
   - **Key 1（Web 服务）**：服务平台选 `Web服务` → 得到 `AMAP_WEB_SERVICE_KEY`（也可以直接打开 App 右上角「设置」粘贴进去，**立刻生效，无需重新编译**！）。
   - **Key 2（Android 平台）**：服务平台选 `Android平台`：
     - 包名（PackageName）：`com.tripmap.app`
     - SHA1 签名指纹：打开 App 右上角「设置」页面直接一键复制屏幕显示的 `SHA1`。
4. 将两个 Key 填入本地 `local.properties`（已被 `.gitignore` 忽略，不会上传 GitHub）：
   ```properties
   AMAP_ANDROID_KEY=你的Android平台Key
   AMAP_WEB_SERVICE_KEY=你的Web服务Key
   ```
5. 重新运行编译脚本生成最新 APK 即可：
   ```bash
   ./scripts/build_apk.sh
   ```

---

## 编译与安装到安卓手机

```bash
# 编译 Debug APK（输出到 app/build/outputs/apk/debug/app-debug.apk）
./scripts/build_apk.sh

# 若手机已开启 USB 调试并连到 Mac，可直接安装：
.toolchain/android-sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```

也可以直接把 `app/build/outputs/apk/debug/app-debug.apk` 通过微信/AirDrop/数据线发到安卓手机点击安装。
