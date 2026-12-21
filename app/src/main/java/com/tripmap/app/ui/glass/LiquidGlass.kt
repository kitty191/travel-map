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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Android 13+ AGSL Liquid Glass optical lens shader inspired by bilalgursen/liquid-glass.
 * Combines:
 * 1. SDF continuous bezel refraction (bends background map lines across curved glass edges)
 * 2. Chromatic aberration (RGB dispersion along curved bezel rim)
 * 3. Directional Fresnel specular rim + reactive touch highlight
 * 4. Vibrancy boost + Clear/Tinted material blending
 */
private const val LIQUID_GLASS_AGSL = """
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

    float eps = 1.25;
    float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
    float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
    float2 grad = float2(dx, dy);
    float gradLen = max(length(grad), 0.0001);
    float2 normal2D = grad / gradLen;

    float distFromEdge = max(-d, 0.0);
    float bz = max(bezelWidth, 1.0);
    float edgeMask = 1.0 - smoothstep(0.0, bz, distFromEdge);
    float bezelCurve = pow(edgeMask, 1.65);

    float refractMag = (bezelCurve * refractionStrength) * (1.0 + pressAmount * 0.35);
    float2 baseOffset = -normal2D * refractMag;

    float2 normP = p / max(halfSize, float2(1.0));
    float2 domeOffset = -normP * (refractionStrength * 0.09 * (1.0 - edgeMask));
    float2 sampleCoord = fragCoord + baseOffset + domeOffset;

    float ca = chromaticAberration * bezelCurve;
    float2 caDir = normal2D * ca;
    float2 coordR = clamp(sampleCoord + caDir, float2(0.0), safeSize);
    float2 coordG = clamp(sampleCoord, float2(0.0), safeSize);
    float2 coordB = clamp(sampleCoord - caDir, float2(0.0), safeSize);

    half rCh = content.eval(coordR).r;
    half gCh = content.eval(coordG).g;
    half bCh = content.eval(coordB).b;
    float3 refracted = float3(rCh, gCh, bCh);

    float luma = dot(refracted, float3(0.299, 0.587, 0.114));
    refracted = clamp(mix(float3(luma), refracted, 1.25), 0.0, 1.0);

    float3 body = mix(refracted, tintColor.rgb, tintColor.a);

    float2 lightDir = normalize(float2(-0.62, -0.78));
    float rimAlign = dot(normal2D, lightDir);
    float innerBevelDark = smoothstep(0.0, 1.0, -rimAlign) * pow(edgeMask, 2.2) * 0.10;
    body -= float3(innerBevelDark);

    float rimBand = 1.0 - smoothstep(0.0, max(bz * 0.28, 3.0), distFromEdge);
    float topLeftGlint = pow(max(rimAlign, 0.0), 1.8) * rimBand;
    float bottomRightBounce = pow(max(-rimAlign, 0.0), 2.4) * rimBand * 0.42;
    float fresnel = pow(edgeMask, 3.2) * 0.20;

    float touchDist = length(fragCoord - touchPos) / max(length(safeSize) * 0.45, 1.0);
    float touchGlow = exp(-touchDist * touchDist * 3.8) * pressAmount * 0.22;

    float spec = (topLeftGlint * 0.72 + bottomRightBounce + fresnel + touchGlow) * specularStrength;
    float3 finalRgb = clamp(body + float3(spec), 0.0, 1.0);

    return half4(half3(finalRgb), half(1.0));
}
"""

data class BackdropState(
    val layer: GraphicsLayer,
    val tick: Int
)

val LocalBackdropState = compositionLocalOf<BackdropState?> { null }

enum class GlassMaterial {
    CLEAR,
    TINTED
}

/**
 * Root container that records the live map background into a GPU GraphicsLayer
 * so every floating LiquidGlassSurface can refract real map content underneath.
 */
@Composable
fun LiquidGlassBackdropHost(
    backdropTick: Int,
    modifier: Modifier = Modifier,
    backdrop: @Composable () -> Unit,
    overlay: @Composable BoxScope.() -> Unit
) {
    val backdropLayer = rememberGraphicsLayer()
    val state = remember(backdropLayer, backdropTick) { BackdropState(backdropLayer, backdropTick) }

    CompositionLocalProvider(LocalBackdropState provides state) {
        Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        // Consume tick so live map camera updates re-record the backdrop cleanly
                        @Suppress("UNUSED_VARIABLE")
                        val currentTick = backdropTick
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

/**
 * Core Liquid Glass surface ("Hold" primitive).
 * Uses real GPU AGSL RuntimeShader + Blur RenderEffect on Android 13+ (API 33+)
 * and graceful frosted specular glass fallback on Android 12-.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    material: GlassMaterial = GlassMaterial.CLEAR,
    tintColor: Color = Color(0xFFF8FBFF),
    tintAlpha: Float = if (material == GlassMaterial.CLEAR) 0.36f else 0.52f,
    blurRadius: Dp = 18.dp,
    bezelWidth: Dp = 16.dp,
    refractionStrength: Dp = 14.dp,
    chromaticAberration: Dp = 1.6.dp,
    specularStrength: Float = 0.92f,
    pressAmount: Float = 0f,
    touchOffset: Offset = Offset.Zero,
    elevation: Dp = 10.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val backdropState = LocalBackdropState.current
    val density = LocalDensity.current
    val shape = RoundedCornerShape(cornerRadius)
    var boundsInRoot by remember { mutableStateOf(Rect.Zero) }

    val localGlassLayer = rememberGraphicsLayer()
    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_GLASS_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    val blurPx = with(density) { blurRadius.toPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }
    val bezelPx = with(density) { bezelWidth.toPx() }
    val refractPx = with(density) { refractionStrength.toPx() }
    val chromaPx = with(density) { chromaticAberration.toPx() }

    val rimBrush = remember(material, tintColor) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.88f),
                Color.White.copy(alpha = 0.28f),
                tintColor.copy(alpha = 0.16f),
                Color.White.copy(alpha = 0.52f)
            )
        )
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = Color(0x2A0F172A),
                spotColor = Color(0x360F172A)
            )
            .clip(shape)
            .onGloballyPositioned { coords ->
                boundsInRoot = coords.boundsInRoot()
            }
            .drawBehind {
                val canUseAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    runtimeShader != null &&
                    backdropState != null &&
                    size.width >= 4f &&
                    size.height >= 4f &&
                    boundsInRoot.width > 0f

                if (canUseAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    @Suppress("UNUSED_VARIABLE")
                    val tick = backdropState!!.tick
                    val shader = runtimeShader!!

                    val tx = if (touchOffset == Offset.Zero) size.width * 0.35f else touchOffset.x
                    val ty = if (touchOffset == Offset.Zero) size.height * 0.25f else touchOffset.y

                    shader.setFloatUniform("size", size.width, size.height)
                    shader.setFloatUniform("cornerRadius", cornerPx)
                    shader.setFloatUniform("bezelWidth", bezelPx)
                    shader.setFloatUniform("refractionStrength", refractPx)
                    shader.setFloatUniform("chromaticAberration", chromaPx)
                    shader.setFloatUniform("tintColor", tintColor.red, tintColor.green, tintColor.blue, tintAlpha)
                    shader.setFloatUniform("touchPos", tx, ty)
                    shader.setFloatUniform("pressAmount", pressAmount)
                    shader.setFloatUniform("specularStrength", specularStrength)

                    val blurEffect = AndroidRenderEffect.createBlurEffect(
                        blurPx.coerceAtLeast(1f),
                        blurPx.coerceAtLeast(1f),
                        Shader.TileMode.CLAMP
                    )
                    val shaderEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
                    localGlassLayer.renderEffect = AndroidRenderEffect
                        .createChainEffect(shaderEffect, blurEffect)
                        .asComposeRenderEffect()

                    localGlassLayer.record {
                        translate(left = -boundsInRoot.left, top = -boundsInRoot.top) {
                            drawLayer(backdropState.layer)
                        }
                    }
                    drawLayer(localGlassLayer)
                } else {
                    // Graceful frosted fallback (Android 12- or before backdrop ready)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                tintColor.copy(alpha = (tintAlpha + 0.38f).coerceAtMost(0.92f)),
                                tintColor.copy(alpha = (tintAlpha + 0.26f).coerceAtMost(0.84f))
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
 * "Press" primitive from bilalgursen/liquid-glass:
 * Swells subtly under finger press with spring physics and responsive specular highlight.
 */
@Composable
fun GlassPressButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    material: GlassMaterial = GlassMaterial.CLEAR,
    tintColor: Color = Color(0xFFF8FBFF),
    tintAlpha: Float = if (material == GlassMaterial.TINTED) 0.72f else 0.42f,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var lastTouch by remember { mutableStateOf(Offset.Zero) }

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 1.045f else 1.0f,
        animationSpec = spring(
            dampingRatio = 0.56f,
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
                detectTapGestures(
                    onPress = { offset ->
                        lastTouch = offset
                        tryAwaitRelease()
                    }
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        cornerRadius = cornerRadius,
        material = material,
        tintColor = tintColor,
        tintAlpha = tintAlpha,
        blurRadius = 14.dp,
        bezelWidth = 11.dp,
        refractionStrength = 10.dp,
        pressAmount = pressAmount,
        touchOffset = lastTouch,
        elevation = if (isPressed) 14.dp else 8.dp,
        content = content
    )
}

/**
 * "Travel" primitive from bilalgursen/liquid-glass:
 * Segmented control with a sliding refracting glass lens pill backed by spring inertia.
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
    optionContent: @Composable (item: T, selected: Boolean) -> Unit
) {
    if (options.isEmpty()) return

    LiquidGlassSurface(
        modifier = modifier.height(height),
        cornerRadius = cornerRadius,
        material = GlassMaterial.CLEAR,
        tintColor = Color(0xFFF1F5F9),
        tintAlpha = 0.44f,
        blurRadius = 14.dp,
        bezelWidth = 10.dp,
        refractionStrength = 8.dp,
        elevation = 4.dp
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
                    dampingRatio = 0.68f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "glassLensTravel"
            )

            // Sliding active lens capsule
            Box(
                modifier = Modifier
                    .offset(x = lensOffset)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .shadow(4.dp, RoundedCornerShape(cornerRadius - 3.dp), ambientColor = activeTint.copy(alpha = 0.3f))
                    .clip(RoundedCornerShape(cornerRadius - 3.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                activeTint.copy(alpha = 0.90f),
                                activeTint.copy(alpha = 0.78f)
                            )
                        )
                    )
                    .border(
                        width = 0.8.dp,
                        color = Color.White.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(cornerRadius - 3.dp)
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
                            .clip(RoundedCornerShape(cornerRadius - 3.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(idx) },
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
 * Drag the refracting liquid glass thumb to the right edge to launch AMap navigation.
 */
@Composable
fun GlassSlideToNavigate(
    label: String,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = Color(0xFF0EA5E9)
) {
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
                dampingRatio = if (isDragging) 1f else 0.58f,
                stiffness = if (isDragging) Spring.StiffnessHigh else Spring.StiffnessMediumLow
            ),
            label = "slideThumb"
        )
        val progress = (animatedOffsetPx / maxDragPx).coerceIn(0f, 1f)

        LiquidGlassSurface(
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 28.dp,
            material = GlassMaterial.TINTED,
            tintColor = accentColor,
            tintAlpha = 0.24f + progress * 0.28f,
            blurRadius = 16.dp,
            bezelWidth = 12.dp,
            refractionStrength = 11.dp,
            elevation = 8.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(trackPadding)
            ) {
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (progress > 0.75f) "松手唤起高德导航" else label,
                        color = Color(0xFF0F172A).copy(alpha = (0.85f - progress * 0.25f).coerceAtLeast(0.55f)),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = Color(0xFF0F172A).copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Draggable liquid lens thumb
                Box(
                    modifier = Modifier
                        .offset { IntOffset(animatedOffsetPx.roundToInt(), 0) }
                        .size(thumbSize)
                        .graphicsLayer {
                            val swell = if (isDragging) 1.07f else 1.0f
                            scaleX = swell
                            scaleY = swell
                        }
                        .shadow(8.dp, CircleShape, ambientColor = accentColor.copy(alpha = 0.45f))
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(accentColor, Color(0xFF2563EB))
                            )
                        )
                        .border(1.2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                        .pointerInput(maxDragPx) {
                            detectHorizontalDragGestures(
                                onDragStart = { isDragging = true },
                                onDragEnd = {
                                    isDragging = false
                                    if (rawDragPx >= maxDragPx * 0.78f) {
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
                        imageVector = Icons.Rounded.Navigation,
                        contentDescription = "滑动导航",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
