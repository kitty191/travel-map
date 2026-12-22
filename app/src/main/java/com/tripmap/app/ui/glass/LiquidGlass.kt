package com.tripmap.app.ui.glass

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tripmap.app.ui.components.TripIcons
import kotlin.math.roundToInt

/**
 * v2 Android 13+ AGSL Liquid Glass optical lens shader (faithful port of bilalgursen/liquid-glass).
 * Improvements:
 * - Curved bezel refraction so map roads & colored routes visibly bend across edges
 * - Subtle optical prism dispersion (chromatic aberration) strictly along curved glass rim
 * - Adaptive Light/Dark specular highlight & internal bounce rim
 * - Vibrancy lift + clean optical tint without milky muddiness
 */
private const val LIQUID_GLASS_AGSL_V2 = """
uniform shader content;
uniform float2 size;
uniform float cornerRadius;
uniform float bezelWidth;
uniform float refractionStrength;
uniform float chromaticAberration;
uniform float4 tintColor;
uniform float2 touchPos;
uniform float pressAmount;
uniform float specularStrength;
uniform float isDarkMode;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 fragCoord) {
    float2 safeSize = max(size, float2(2.0));
    float2 halfSize = safeSize * 0.5;
    float r = min(cornerRadius, min(halfSize.x, halfSize.y));
    float2 p = fragCoord - halfSize;

    float d = sdRoundedBox(p, halfSize, r);
    if (d > 1.5) {
        return content.eval(fragCoord);
    }

    // Smooth SDF gradient for optical surface normal
    float eps = 1.5;
    float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
    float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
    float2 grad = float2(dx, dy);
    float gradLen = max(length(grad), 0.0001);
    float2 normal2D = grad / gradLen;

    float distFromEdge = max(-d, 0.0);
    float bz = max(bezelWidth, 1.0);
    float edgeMask = 1.0 - smoothstep(0.0, bz, distFromEdge);

    // Physical convex bezel slope: gentle curve inside, steep optical bend near rim
    float bezelCurve = pow(edgeMask, 1.45);
    float refractMag = bezelCurve * refractionStrength * (1.0 + pressAmount * 0.42);
    float2 bezelOffset = -normal2D * refractMag;

    // Subtle magnifying dome across glass center
    float2 normP = p / max(halfSize, float2(1.0));
    float2 domeOffset = -normP * (refractionStrength * 0.14 * (1.0 - edgeMask));
    float2 sampleCoord = fragCoord + bezelOffset + domeOffset;

    // Chromatic prism dispersion along curved glass bezel
    float ca = chromaticAberration * pow(edgeMask, 1.25);
    float2 caDir = normal2D * ca;
    float2 coordR = clamp(sampleCoord + caDir, float2(0.0), safeSize - float2(1.0));
    float2 coordG = clamp(sampleCoord, float2(0.0), safeSize - float2(1.0));
    float2 coordB = clamp(sampleCoord - caDir, float2(0.0), safeSize - float2(1.0));

    float3 refracted = float3(
        float(content.eval(coordR).r),
        float(content.eval(coordG).g),
        float(content.eval(coordB).b)
    );

    // Optical vibrancy enhancement (keeps Pearl River blue & colorful routes jewel-like)
    float luma = dot(refracted, float3(0.299, 0.587, 0.114));
    float satBoost = mix(1.30, 1.40, isDarkMode);
    refracted = clamp(mix(float3(luma), refracted, satBoost), 0.0, 1.0);

    // Apply subtle Clear or Tinted glass material body
    float3 body = mix(refracted, tintColor.rgb, tintColor.a);

    // Directional physical lighting across the curved bezel
    float2 lightDir = normalize(float2(-0.55, -0.83));
    float rimAlign = dot(normal2D, lightDir);

    // Thickness shadow along opposite edge for 3D molded glass depth
    float innerShadow = smoothstep(0.0, 1.0, -rimAlign) * pow(edgeMask, 2.0) * mix(0.10, 0.22, isDarkMode);
    body = max(body - float3(innerShadow), float3(0.0));

    // Crisp Fresnel specular glint along glass perimeter
    float sharpRim = 1.0 - smoothstep(0.0, max(bz * 0.22, 2.6), distFromEdge);
    float topGlint = pow(max(rimAlign, 0.0), 1.55) * sharpRim;
    float bottomCaustic = pow(max(-rimAlign, 0.0), 2.1) * sharpRim * 0.48;
    float fresnel = pow(edgeMask, 2.8) * mix(0.24, 0.18, isDarkMode);

    // Reactive touch specular hotspot
    float touchDist = length(fragCoord - touchPos) / max(length(safeSize) * 0.42, 1.0);
    float touchGlow = exp(-touchDist * touchDist * 3.2) * pressAmount * 0.28;

    float spec = (topGlint * 0.88 + bottomCaustic + fresnel + touchGlow) * specularStrength;
    float3 finalRgb = clamp(body + float3(spec), 0.0, 1.0);

    return half4(half3(finalRgb), half(1.0));
}
"""

/**
 * Draw-only invalidation controller so camera panning triggers ONLY the Draw phase
 * of backdrop/glass layers without recomposing MainScreen or any glass children.
 */
class BackdropController {
    internal var tick by mutableIntStateOf(0)

    fun invalidate() {
        tick++
    }
}

@Composable
fun rememberBackdropController(): BackdropController = remember { BackdropController() }

class BackdropState(
    val layer: GraphicsLayer,
    val controller: BackdropController,
    initialDark: Boolean
) {
    var isDark by mutableStateOf(initialDark)
    var hostOriginInRoot by mutableStateOf(Offset.Zero)
}

val LocalBackdropState = compositionLocalOf<BackdropState?> { null }

enum class GlassMaterial {
    CLEAR,
    TINTED
}

enum class GlassTier(
    val blurDp: Dp,
    val bezelDp: Dp,
    val refractionDp: Dp,
    val chromaDp: Dp,
    val lightClearAlpha: Float,
    val darkClearAlpha: Float
) {
    CRYSTAL_PILL(
        blurDp = 5.dp,
        bezelDp = 14.dp,
        refractionDp = 20.dp,
        chromaDp = 2.4.dp,
        lightClearAlpha = 0.22f,
        darkClearAlpha = 0.28f
    ),
    FROSTED_SHEET(
        blurDp = 14.dp,
        bezelDp = 22.dp,
        refractionDp = 22.dp,
        chromaDp = 2.0.dp,
        lightClearAlpha = 0.42f,
        darkClearAlpha = 0.52f
    )
}

data class GlassPalette(
    val isDark: Boolean,
    val glassTint: Color,
    val innerTileBg: Color,
    val innerTileBorder: Color,
    val innerTileTopGlint: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accentBlue: Color,
    val accentRose: Color,
    val accentEmerald: Color,
    val divider: Color
)

fun glassPaletteFor(isDark: Boolean): GlassPalette = if (isDark) {
    GlassPalette(
        isDark = true,
        glassTint = Color(0xFF0F172A),
        innerTileBg = Color(0xFF1E293B).copy(alpha = 0.52f),
        innerTileBorder = Color.White.copy(alpha = 0.14f),
        innerTileTopGlint = Color.White.copy(alpha = 0.26f),
        textPrimary = Color(0xFFF8FAFC),
        textSecondary = Color(0xFFCBD5E1),
        textMuted = Color(0xFF94A3B8),
        accentBlue = Color(0xFF38BDF8),
        accentRose = Color(0xFFFB7185),
        accentEmerald = Color(0xFF34D399),
        divider = Color.White.copy(alpha = 0.14f)
    )
} else {
    GlassPalette(
        isDark = false,
        glassTint = Color(0xFFF8FBFF),
        innerTileBg = Color.White.copy(alpha = 0.54f),
        innerTileBorder = Color(0xFF0F172A).copy(alpha = 0.07f),
        innerTileTopGlint = Color.White.copy(alpha = 0.90f),
        textPrimary = Color(0xFF0F172A),
        textSecondary = Color(0xFF334155),
        textMuted = Color(0xFF64748B),
        accentBlue = Color(0xFF2563EB),
        accentRose = Color(0xFFE11D48),
        accentEmerald = Color(0xFF059669),
        divider = Color(0xFF0F172A).copy(alpha = 0.08f)
    )
}

@Composable
fun LiquidGlassBackdropHost(
    controller: BackdropController,
    isDarkMap: Boolean,
    modifier: Modifier = Modifier,
    backdrop: @Composable () -> Unit,
    overlay: @Composable BoxScope.() -> Unit
) {
    val backdropLayer = rememberGraphicsLayer()
    val state = remember(backdropLayer, controller) {
        BackdropState(backdropLayer, controller, isDarkMap)
    }
    SideEffect {
        state.isDark = isDarkMap
    }

    CompositionLocalProvider(LocalBackdropState provides state) {
        Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        state.hostOriginInRoot = coords.positionInRoot()
                    }
                    .drawWithContent {
                        // Read controller.tick strictly in Draw phase (zero recompositions during map pan)
                        @Suppress("UNUSED_VARIABLE")
                        val tick = controller.tick
                        backdropLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(backdropLayer)
                    }
            ) {
                backdrop()
            }
            overlay()
        }
    }
}

@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    tier: GlassTier = GlassTier.CRYSTAL_PILL,
    material: GlassMaterial = GlassMaterial.CLEAR,
    tintColor: Color? = null,
    tintAlpha: Float? = null,
    specularStrength: Float = 1.0f,
    pressAmount: Float = 0f,
    touchOffset: Offset = Offset.Zero,
    elevation: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val backdropState = LocalBackdropState.current
    val isDark = backdropState?.isDark ?: false
    val resolvedTint = tintColor ?: if (isDark) Color(0xFF0F172A) else Color(0xFFF8FBFF)
    val resolvedAlpha = tintAlpha ?: when (material) {
        GlassMaterial.CLEAR -> if (isDark) tier.darkClearAlpha else tier.lightClearAlpha
        GlassMaterial.TINTED -> if (isDark) 0.56f else 0.64f
    }

    val density = LocalDensity.current
    val shape = RoundedCornerShape(cornerRadius)
    var boundsInRoot by remember { mutableStateOf(Rect.Zero) }

    val localGlassLayer = rememberGraphicsLayer()
    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_GLASS_AGSL_V2) }.getOrNull()
        } else {
            null
        }
    }

    val blurPx = with(density) { tier.blurDp.toPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }
    val bezelPx = with(density) { tier.bezelDp.toPx() }
    val refractPx = with(density) { tier.refractionDp.toPx() }
    val chromaPx = with(density) { tier.chromaDp.toPx() }

    // Cache blur RenderEffect across frames instead of reallocating per draw
    val cachedBlurEffect = remember(blurPx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AndroidRenderEffect.createBlurEffect(
                blurPx.coerceAtLeast(1f),
                blurPx.coerceAtLeast(1f),
                Shader.TileMode.CLAMP
            )
        } else {
            null
        }
    }

    val rimBrush = remember(isDark, material, resolvedTint) {
        if (isDark) {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.52f),
                    Color.White.copy(alpha = 0.14f),
                    resolvedTint.copy(alpha = 0.12f),
                    Color.White.copy(alpha = 0.30f)
                )
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.94f),
                    Color.White.copy(alpha = 0.34f),
                    Color(0xFF0F172A).copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.62f)
                )
            )
        }
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = if (isDark) Color(0x70000000) else Color(0x280F172A),
                spotColor = if (isDark) Color(0x88000000) else Color(0x360F172A)
            )
            .clip(shape)
            .onGloballyPositioned { coords ->
                boundsInRoot = coords.boundsInRoot()
            }
            .drawBehind {
                val canUseAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    runtimeShader != null &&
                    cachedBlurEffect != null &&
                    backdropState != null &&
                    size.width >= 4f &&
                    size.height >= 4f &&
                    boundsInRoot.width > 0f

                if (canUseAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    @Suppress("UNUSED_VARIABLE")
                    val tick = backdropState!!.controller.tick
                    val shader = runtimeShader!!

                    val tx = if (touchOffset == Offset.Zero) size.width * 0.30f else touchOffset.x
                    val ty = if (touchOffset == Offset.Zero) size.height * 0.22f else touchOffset.y

                    shader.setFloatUniform("size", size.width, size.height)
                    shader.setFloatUniform("cornerRadius", cornerPx)
                    shader.setFloatUniform("bezelWidth", bezelPx)
                    shader.setFloatUniform("refractionStrength", refractPx)
                    shader.setFloatUniform("chromaticAberration", chromaPx)
                    shader.setFloatUniform(
                        "tintColor",
                        resolvedTint.red,
                        resolvedTint.green,
                        resolvedTint.blue,
                        resolvedAlpha
                    )
                    shader.setFloatUniform("touchPos", tx, ty)
                    shader.setFloatUniform("pressAmount", pressAmount)
                    shader.setFloatUniform("specularStrength", specularStrength)
                    shader.setFloatUniform("isDarkMode", if (isDark) 1.0f else 0.0f)

                    val shaderEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
                    localGlassLayer.renderEffect = AndroidRenderEffect
                        .createChainEffect(shaderEffect, cachedBlurEffect!!)
                        .asComposeRenderEffect()

                    val relLeft = boundsInRoot.left - backdropState.hostOriginInRoot.x
                    val relTop = boundsInRoot.top - backdropState.hostOriginInRoot.y
                    localGlassLayer.record {
                        translate(left = -relLeft, top = -relTop) {
                            drawLayer(backdropState.layer)
                        }
                    }
                    drawLayer(localGlassLayer)
                } else {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                resolvedTint.copy(alpha = (resolvedAlpha + 0.42f).coerceAtMost(0.94f)),
                                resolvedTint.copy(alpha = (resolvedAlpha + 0.30f).coerceAtMost(0.86f))
                            )
                        )
                    )
                }
            }
            .border(width = 1.dp, brush = rimBrush, shape = shape),
        content = content
    )
}

/**
 * Translucent layered inner card inside a LiquidGlassSurface bottom sheet.
 */
@Composable
fun GlassInnerTile(
    palette: GlassPalette,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    accentHighlight: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = remember(palette, accentHighlight) {
        if (accentHighlight != null) {
            Brush.verticalGradient(
                colors = listOf(
                    accentHighlight.copy(alpha = if (palette.isDark) 0.22f else 0.14f),
                    palette.innerTileBg
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    palette.innerTileBg.copy(alpha = (palette.innerTileBg.alpha + 0.10f).coerceAtMost(0.75f)),
                    palette.innerTileBg
                )
            )
        }
    }
    val borderBrush = remember(palette, accentHighlight) {
        Brush.verticalGradient(
            colors = listOf(
                accentHighlight?.copy(alpha = 0.45f) ?: palette.innerTileTopGlint,
                palette.innerTileBorder
            )
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgBrush)
            .border(width = 0.85.dp, brush = borderBrush, shape = shape),
        content = content
    )
}

/**
 * "Press" primitive from bilalgursen/liquid-glass:
 * Crystal glass button with spring swell, passive touch-hotspot tracking (non-conflicting with clickable),
 * and crisp tactile haptic.
 */
@Composable
fun GlassPressButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    tier: GlassTier = GlassTier.CRYSTAL_PILL,
    material: GlassMaterial = GlassMaterial.CLEAR,
    tintColor: Color? = null,
    tintAlpha: Float? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var lastTouch by remember { mutableStateOf(Offset.Zero) }

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 1.05f else 1.0f,
        animationSpec = spring(
            dampingRatio = 0.54f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "glassPressScale"
    )
    val pressAmount by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glassPressGlow"
    )

    LiquidGlassSurface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(Unit) {
                // Observe finger touch coordinates passively (requireUnconsumed = false) so clickable works uninterrupted
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    lastTouch = down.position
                    waitForUpOrCancellation()
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            ),
        cornerRadius = cornerRadius,
        tier = tier,
        material = material,
        tintColor = tintColor,
        tintAlpha = tintAlpha,
        pressAmount = pressAmount,
        touchOffset = lastTouch,
        elevation = if (isPressed) 16.dp else 9.dp,
        content = content
    )
}

/**
 * "Travel" primitive from bilalgursen/liquid-glass:
 * Segmented control where a luminous liquid glass lens glides between segments with spring physics.
 */
@Composable
fun <T> GlassSegmentedLens(
    options: List<T>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    cornerRadius: Dp = 18.dp,
    activeTint: Color = Color(0xFF2563EB),
    isDark: Boolean = false,
    optionContent: @Composable (item: T, selected: Boolean) -> Unit
) {
    if (options.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(
                if (isDark) Color(0xFF0F172A).copy(alpha = 0.56f)
                else Color(0xFF0F172A).copy(alpha = 0.06f)
            )
            .border(
                width = 0.8.dp,
                color = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.78f),
                shape = shape
            )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
        ) {
            val segmentWidth = maxWidth / options.size
            val clampedIdx = selectedIndex.coerceIn(0, options.lastIndex)
            val lensOffset by animateDpAsState(
                targetValue = segmentWidth * clampedIdx,
                animationSpec = spring(
                    dampingRatio = 0.66f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "glassLensTravel"
            )

            val lensShape = RoundedCornerShape(cornerRadius - 3.dp)
            Box(
                modifier = Modifier
                    .offset(x = lensOffset)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .shadow(
                        elevation = 6.dp,
                        shape = lensShape,
                        ambientColor = activeTint.copy(alpha = 0.35f),
                        spotColor = activeTint.copy(alpha = 0.45f)
                    )
                    .clip(lensShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                activeTint.copy(alpha = 0.96f),
                                activeTint.copy(alpha = 0.80f)
                            )
                        )
                    )
                    .border(
                        width = 0.9.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.85f),
                                Color.White.copy(alpha = 0.22f)
                            )
                        ),
                        shape = lensShape
                    )
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEachIndexed { idx, item ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(lensShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (idx != clampedIdx) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(idx)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        optionContent(item, idx == clampedIdx)
                    }
                }
            }
        }
    }
}

/**
 * "Drag" primitive from bilalgursen/liquid-glass:
 * Drag the refracting liquid orb across the frosted rail to launch AMap real-time navigation.
 */
@Composable
fun GlassSlideToNavigate(
    label: String,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    isDark: Boolean = false,
    accentColor: Color = Color(0xFF0EA5E9)
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val thumbSize = 48.dp
    val trackPadding = 4.dp

    var rawDragPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
    ) {
        val maxDragPx = with(density) { (maxWidth - thumbSize - trackPadding * 2).toPx().coerceAtLeast(1f) }
        val animatedOffsetPx by animateFloatAsState(
            targetValue = rawDragPx,
            animationSpec = spring(
                dampingRatio = if (isDragging) 1f else 0.56f,
                stiffness = if (isDragging) Spring.StiffnessHigh else Spring.StiffnessMediumLow
            ),
            label = "slideThumb"
        )
        val progress = (animatedOffsetPx / maxDragPx).coerceIn(0f, 1f)
        val trackShape = RoundedCornerShape(28.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(trackShape)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.22f + progress * 0.38f),
                            Color(0xFF2563EB).copy(alpha = 0.14f + progress * 0.34f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDark) 0.38f else 0.85f),
                            accentColor.copy(alpha = 0.30f)
                        )
                    ),
                    shape = trackShape
                )
                .padding(trackPadding)
        ) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (progress > 0.74f) "松手立即唤起高德导航" else label,
                    color = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF0F172A).copy(alpha = 0.86f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = TripIcons.ChevronRight,
                    contentDescription = null,
                    tint = if (isDark) Color.White.copy(alpha = 0.65f) else Color(0xFF0F172A).copy(alpha = 0.52f),
                    modifier = Modifier.size(18.dp)
                )
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(animatedOffsetPx.roundToInt(), 0) }
                    .size(thumbSize)
                    .graphicsLayer {
                        val swell = if (isDragging) 1.09f else 1.0f
                        scaleX = swell
                        scaleY = swell
                    }
                    .shadow(10.dp, CircleShape, ambientColor = accentColor.copy(alpha = 0.55f))
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(accentColor, Color(0xFF2563EB))
                        )
                    )
                    .border(1.3.dp, Color.White.copy(alpha = 0.90f), CircleShape)
                    .pointerInput(maxDragPx) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                isDragging = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onDragEnd = {
                                isDragging = false
                                if (rawDragPx >= maxDragPx * 0.74f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onConfirmed()
                                }
                                rawDragPx = 0f
                            },
                            onDragCancel = {
                                isDragging = false
                                rawDragPx = 0f
                            },
                            onHorizontalDrag = { _, dragAmount ->
                                rawDragPx = (rawDragPx + dragAmount).coerceIn(0f, maxDragPx)
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TripIcons.Navigation,
                    contentDescription = "滑动导航",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
