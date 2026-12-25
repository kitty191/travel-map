package com.tripmap.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tripmap.app.model.TransportMode
import com.tripmap.app.ui.glass.GlassPalette
import com.tripmap.app.ui.glass.GlassSegmentedLens

private val ALL_TRANSPORT_MODES = listOf(
    TransportMode.TRANSIT,
    TransportMode.DRIVING,
    TransportMode.WALKING,
    TransportMode.RIDING
)

@Composable
fun TransportModeLens(
    selected: TransportMode,
    accentColor: Color,
    isDark: Boolean,
    onSelect: (TransportMode) -> Unit
) {
    GlassSegmentedLens(
        options = ALL_TRANSPORT_MODES,
        selectedIndex = ALL_TRANSPORT_MODES.indexOf(selected).coerceAtLeast(0),
        onSelect = { idx -> onSelect(ALL_TRANSPORT_MODES[idx]) },
        modifier = Modifier.width(164.dp),
        height = 32.dp,
        cornerRadius = 16.dp,
        activeTint = accentColor,
        isDark = isDark
    ) { mode, isSelected ->
        Icon(
            imageVector = transportIcon(mode),
            contentDescription = mode.label,
            tint = if (isSelected) Color.White else if (isDark) Color(0xFF94A3B8) else Color(0xFF475569),
            modifier = Modifier.size(16.dp)
        )
    }
}

fun transportIcon(mode: TransportMode): ImageVector = when (mode) {
    TransportMode.TRANSIT -> TripIcons.DirectionsTransit
    TransportMode.DRIVING -> TripIcons.DirectionsCar
    TransportMode.WALKING -> TripIcons.DirectionsWalk
    TransportMode.RIDING -> TripIcons.DirectionsBike
}

@Composable
fun NavPillButton(color: Color, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.16f))
            .border(0.8.dp, color.copy(alpha = 0.36f), RoundedCornerShape(14.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = TripIcons.Navigation,
            contentDescription = "高德导航",
            tint = color,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = "导航",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
fun SoftActionChip(label: String, palette: GlassPalette, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .background(
                if (palette.isDark) Color.White.copy(alpha = 0.12f)
                else Color.White.copy(alpha = 0.80f)
            )
            .border(0.7.dp, palette.innerTileBorder, RoundedCornerShape(11.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun ActionOutlinePill(
    icon: ImageVector,
    label: String,
    palette: GlassPalette,
    modifier: Modifier = Modifier,
    tint: Color = palette.textPrimary,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.09f))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * In-window edge-to-edge Slide-Up Modal Sheet.
 * Renders inside the Activity's root Window (instead of a separate Android Dialog Window) so
 * navigationBarsPadding() and imePadding() stay 100% accurate on Android 15-17 without slicing
 * bottom primary action buttons.
 */
@Composable
fun GlassBottomModalSheet(
    title: String,
    subtitle: String? = null,
    palette: GlassPalette,
    onDismiss: () -> Unit,
    canDismiss: Boolean = true,
    content: @Composable () -> Unit
) {
    BackHandler(enabled = canDismiss, onBack = onDismiss)

    val enterProgress = remember { Animatable(0f) }
    val slideDistancePx = with(LocalDensity.current) { 42.dp.toPx() }
    LaunchedEffect(Unit) {
        enterProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Color.Black.copy(alpha = 0.34f * enterProgress.value))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { if (canDismiss) onDismiss() }
            )
    ) {
        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = enterProgress.value
                    translationY = (1f - enterProgress.value) * slideDistancePx
                }
                .statusBarsPadding()
                .padding(top = 48.dp)
                .imePadding()
                .clip(shape)
                .background(
                    if (palette.isDark) Color(0xF60F172A)
                    else Color(0xFAF8FAFC)
                )
                .border(
                    width = 0.75.dp,
                    color = if (palette.isDark) Color.White.copy(alpha = 0.14f) else Color(0x160F172A),
                    shape = shape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(palette.textMuted.copy(alpha = 0.35f))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                        if (subtitle != null) {
                            Text(
                                text = subtitle,
                                fontSize = 12.sp,
                                color = palette.textSecondary
                            )
                        }
                    }
                    if (canDismiss) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(palette.textPrimary.copy(alpha = 0.08f))
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                content()
            }
        }
    }
}

@Composable
fun GlassPillInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    palette: GlassPalette,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    isLoading: Boolean = false,
    singleLine: Boolean = true,
    showClearButton: Boolean = true
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (palette.isDark) Color(0xFF1E293B).copy(alpha = 0.85f)
                else Color(0xFF0F172A).copy(alpha = 0.055f)
            )
            .border(0.8.dp, palette.innerTileBorder, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, fontSize = 13.5.sp, color = palette.textMuted)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                keyboardOptions = if (singleLine) {
                    KeyboardOptions(
                        imeAction = if (leadingIcon != null) ImeAction.Search else ImeAction.Done
                    )
                } else {
                    KeyboardOptions.Default
                },
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    },
                    onDone = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    }
                ),
                textStyle = TextStyle(
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(palette.accentBlue),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accentBlue)
        } else if (showClearButton && value.isNotEmpty() && singleLine) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(palette.textPrimary.copy(alpha = 0.08f))
                    .clickable { onValueChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "清空输入",
                    tint = palette.textMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
