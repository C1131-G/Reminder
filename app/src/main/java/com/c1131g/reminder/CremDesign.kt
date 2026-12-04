package com.c1131g.reminder

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.material3.Surface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Design tokens and shared components. The rules behind them live in docs/ui-taste.md.

@Immutable
data class CremColors(
    val accent: Color,
    val groupedBackground: Color,
    val cell: Color,
    val fill: Color,
    val thumb: Color,
    val separator: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val green: Color,
    val red: Color,
    val orange: Color,
)

private val LightCrem = CremColors(
    accent = Color(0xFF5856D6), groupedBackground = Color(0xFFF2F2F7), cell = Color.White, fill = Color(0xFFE9E9EE), thumb = Color.White,
    separator = Color(0xFFC6C6C8), label = Color.Black, secondaryLabel = Color(0xFF6E6E73), tertiaryLabel = Color(0xFFAEAEB2),
    green = Color(0xFF248A3D), red = Color(0xFFD70015), orange = Color(0xFFC93400),
)

private val DarkCrem = CremColors(
    accent = Color(0xFF7D7AFF), groupedBackground = Color.Black, cell = Color(0xFF1C1C1E), fill = Color(0xFF2C2C2E), thumb = Color(0xFF636366),
    separator = Color(0xFF38383A), label = Color.White, secondaryLabel = Color(0xFF98989F), tertiaryLabel = Color(0xFF636366),
    green = Color(0xFF30D158), red = Color(0xFFFF453A), orange = Color(0xFFFF9F0A),
)

private val LocalCremColors = staticCompositionLocalOf { LightCrem }
private val LocalReducedMotion = staticCompositionLocalOf { false }

object Crem {
    val colors: CremColors @Composable get() = LocalCremColors.current
    val reducedMotion: Boolean @Composable get() = LocalReducedMotion.current
}

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.sp)

/** SF-style scale mapped onto Material roles so built-in components pick it up. */
object CremType {
    val largeTitle = style(34, 41, FontWeight.Bold, -0.6)
    val title2 = style(28, 34, FontWeight.Bold, -0.4)
    val title3 = style(22, 28, FontWeight.Bold, -0.3)
    val headline = style(17, 22, FontWeight.SemiBold, -0.2)
    val body = style(17, 22, FontWeight.Normal, -0.2)
    val subhead = style(15, 20, FontWeight.Normal, -0.1)
    val footnote = style(13, 18, FontWeight.Normal, 0.0)
    val caption = style(12, 16, FontWeight.Medium, 0.1)
}

private val CremTypography = Typography(
    headlineLarge = CremType.largeTitle, headlineMedium = CremType.title2, headlineSmall = CremType.title3,
    titleLarge = CremType.title3, titleMedium = CremType.headline, titleSmall = CremType.subhead.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = CremType.body, bodyMedium = CremType.subhead, bodySmall = CremType.footnote,
    labelLarge = CremType.headline, labelMedium = CremType.footnote, labelSmall = CremType.caption,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CremTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) DarkCrem else LightCrem
    val scheme = if (dark) {
        darkColorScheme(primary = colors.accent, background = colors.groupedBackground, surface = colors.cell,
            surfaceVariant = colors.fill, surfaceContainerLow = colors.cell, surfaceContainerHigh = colors.cell,
            onSurfaceVariant = colors.secondaryLabel, error = colors.red, outline = colors.separator)
    } else {
        lightColorScheme(primary = colors.accent, background = colors.groupedBackground, surface = colors.cell,
            surfaceVariant = colors.fill, surfaceContainerLow = colors.cell, surfaceContainerHigh = colors.cell,
            onSurfaceVariant = colors.secondaryLabel, error = colors.red, outline = colors.separator)
    }
    val context = LocalContext.current
    val reduced = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    MaterialTheme(colorScheme = scheme, typography = CremTypography) {
        // No ripple anywhere: rows and controls show the fill press state instead.
        CompositionLocalProvider(
            LocalCremColors provides colors,
            LocalReducedMotion provides reduced,
            LocalRippleConfiguration provides null,
            content = content,
        )
    }
}

/** Critically damped, medium-low stiffness; snaps when the system turns animations off. */
@Composable
fun <T> cremSpring(): FiniteAnimationSpec<T> =
    if (Crem.reducedMotion) snap() else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** The one allowed bounce: the check mark popping into a CompletionCircle. */
@Composable
fun <T> checkPopSpring(): FiniteAnimationSpec<T> =
    if (Crem.reducedMotion) snap() else spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)

/** Scales to 0.97 while pressed and springs back. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, cremSpring(), label = "press")
    return this.scale(scale)
}

// ---- Screen structure ----

/** An iOS-style header: actions sit top-right like a navigation bar, then the large title and an optional subtitle. */
@Composable
fun LargeTitle(title: String, modifier: Modifier = Modifier, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            actions()
        }
        Text(title, style = CremType.largeTitle, color = Crem.colors.label)
        if (subtitle != null) Text(subtitle, style = CremType.subhead, color = Crem.colors.secondaryLabel)
    }
}

@Composable
fun TopIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = description, tint = Crem.colors.accent, modifier = Modifier.size(26.dp))
    }
}

@Composable
fun SectionHeader(text: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text(text, style = CremType.headline, color = Crem.colors.label, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = CremType.footnote, color = Crem.colors.secondaryLabel)
    }
}

@Composable
fun SectionFooter(text: String, color: Color = Crem.colors.secondaryLabel) {
    Text(text, style = CremType.footnote, color = color, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
}

@Composable
fun InsetGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Crem.colors.cell), content = content)
}

/** For lazy lists: one item of an inset group, rounding only the group's outer corners. */
@Composable
fun Modifier.insetGroupItem(index: Int, count: Int): Modifier {
    val top = if (index == 0) 22.dp else 0.dp
    val bottom = if (index == count - 1) 22.dp else 0.dp
    return this.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(Crem.colors.cell)
}

@Composable
fun CellDivider(startInset: Dp = 16.dp) {
    Box(Modifier.padding(start = startInset).fillMaxWidth().height(0.5.dp).background(Crem.colors.separator))
}

/** A row in an inset group. The pressed fill appears at once, with no ripple. */
@Composable
fun CellRow(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .background(if (pressed) Crem.colors.fill else Color.Transparent)
            .then(if (onClick != null) Modifier.clickable(source, indication = null, role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = if (leading != null) 4.dp else 16.dp, end = if (trailing != null) 4.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f).padding(vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
        trailing?.invoke()
    }
}

@Composable
fun ActionCell(text: String, color: Color = Crem.colors.accent, enabled: Boolean = true, onClick: () -> Unit) {
    CellRow(onClick = if (enabled) onClick else null) {
        Text(text, style = CremType.body, color = if (enabled) color else Crem.colors.tertiaryLabel)
    }
}

@Composable
fun ValueCell(label: String, value: String, onClick: (() -> Unit)? = null, valueDescription: String? = null) {
    CellRow(onClick = onClick, trailing = {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, end = 12.dp)) {
            Text(value, style = CremType.body, color = Crem.colors.secondaryLabel,
                modifier = if (valueDescription != null) Modifier.semantics { contentDescription = valueDescription } else Modifier)
            if (onClick != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Crem.colors.tertiaryLabel)
        }
    }) { Text(label, style = CremType.body, color = Crem.colors.label) }
}

@Composable
fun TextFieldCell(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        textStyle = CremType.body.copy(color = Crem.colors.label),
        cursorBrush = SolidColor(Crem.colors.accent),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = placeholder },
        decorationBox = { inner ->
            Box(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                if (value.isEmpty()) Text(placeholder, style = CremType.body, color = Crem.colors.tertiaryLabel)
                inner()
            }
        },
    )
}

// ---- Buttons and controls ----

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxWidth().height(52.dp).pressScale(source).clip(CircleShape)
            .background(if (enabled) Crem.colors.accent else Crem.colors.fill)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = CremType.headline, color = if (enabled) Color.White else Crem.colors.tertiaryLabel) }
}

/** The quieter companion to PrimaryButton: accent text on a soft fill. */
@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.height(48.dp).pressScale(source).clip(CircleShape).background(Crem.colors.cell)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = CremType.headline, color = Crem.colors.accent, maxLines = 1) }
}

/** A 24 dp ring that fills with a springy check, on a 48 dp target. */
@Composable
fun CompletionCircle(checked: Boolean, enabled: Boolean, description: String, onToggle: () -> Unit) {
    val colors = Crem.colors
    val fill by animateFloatAsState(if (checked) 1f else 0f, cremSpring(), label = "fill")
    val check by animateFloatAsState(if (checked) 1f else 0f, checkPopSpring(), label = "check")
    Box(
        Modifier.size(48.dp)
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.Checkbox, onClick = onToggle)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(24.dp).clip(CircleShape)
                .border(BorderStroke(1.5.dp, if (checked) colors.green else if (enabled) colors.secondaryLabel else colors.tertiaryLabel), CircleShape)
                .background(colors.green.copy(alpha = fill)),
            contentAlignment = Alignment.Center,
        ) {
            if (check > 0.01f) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp).scale(check))
        }
    }
}

/** iOS-style segmented control with a sliding white thumb. Each segment is a 48 dp target. */
@Composable
fun SegmentedControl(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = Crem.colors
    // The track is the full 48 dp target; the thumb is inset 4 dp inside it.
    BoxWithConstraints(modifier.fillMaxWidth().height(48.dp).clip(CircleShape).background(colors.fill)) {
        val segment = maxWidth / options.size
        val offset by animateDpAsState(segment * selectedIndex, cremSpring(), label = "thumb")
        Box(
            Modifier.offset(x = offset).width(segment).fillMaxHeight().padding(4.dp)
                .shadow(3.dp, CircleShape).clip(CircleShape)
                .background(colors.thumb),
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { index, option ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(option, style = CremType.subhead.copy(fontWeight = if (index == selectedIndex) FontWeight.SemiBold else FontWeight.Medium),
                        color = colors.label, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** A fully round quick-pick pill on a 48 dp target. */
@Composable
fun ChoicePill(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Crem.colors
    val source = remember { MutableInteractionSource() }
    Box(Modifier.heightIn(min = 48.dp).pressScale(source), contentAlignment = Alignment.Center) {
        Box(
            Modifier.height(36.dp).clip(CircleShape)
                .background(if (selected) colors.accent else colors.fill)
                .clickable(source, indication = null, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Text(text, style = CremType.subhead.copy(fontWeight = FontWeight.Medium), color = if (selected) Color.White else colors.label) }
    }
}

@Composable
fun Reveal(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible,
        enter = expandVertically(cremSpring()) + fadeIn(cremSpring()),
        exit = shrinkVertically(cremSpring()) + fadeOut(cremSpring()),
    ) { content() }
}

// ---- Sheets and alerts ----

/** Bottom sheet for creating and editing: a title, the form, and one PrimaryButton at the bottom. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSheet(
    title: String,
    confirmText: String,
    confirmEnabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Crem.colors.groupedBackground,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        ) {
            Text(title, style = CremType.title3, color = Crem.colors.label)
            content()
            Spacer(Modifier.height(24.dp))
            PrimaryButton(confirmText, enabled = confirmEnabled, onClick = onConfirm)
        }
    }
}

/** Shows a short message with Undo; runs [onUndo] if the user taps it. */
suspend fun SnackbarHostState.offerUndo(message: String, onUndo: suspend () -> Unit) {
    currentSnackbarData?.dismiss()
    if (showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) onUndo()
}

/** The app's snackbar: dark pill, accent Undo. */
@Composable
fun CremSnackbarHost(state: SnackbarHostState) {
    val colors = Crem.colors
    SnackbarHost(state) { data ->
        Snackbar(data, shape = RoundedCornerShape(14.dp), containerColor = colors.label,
            contentColor = colors.groupedBackground, actionColor = colors.accent)
    }
}

/** A floating glass pill tab bar: a soft accent lens glides to the selected tab. */
@Composable
fun GlassTabBar(titles: List<String>, icons: List<ImageVector>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = Crem.colors
    val haptics = LocalHapticFeedback.current
    val dark = isSystemInDarkTheme()
    Surface(
        modifier = modifier
            .shadow(18.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.18f))
            .border(0.5.dp, if (dark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.7f), CircleShape),
        shape = CircleShape,
        color = colors.cell.copy(alpha = if (dark) 0.86f else 0.9f),
    ) {
        BoxWithConstraints(Modifier.padding(5.dp).height(58.dp)) {
            val itemWidth = maxWidth / titles.size
            val lens by animateDpAsState(itemWidth * selected, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow), label = "tabLens")
            Box(Modifier.offset(x = lens).width(itemWidth).fillMaxHeight().clip(CircleShape).background(colors.accent.copy(alpha = 0.12f)))
            Row(Modifier.fillMaxSize()) {
                titles.forEachIndexed { index, title ->
                    val isSelected = index == selected
                    val tint by animateColorAsState(if (isSelected) colors.accent else colors.secondaryLabel, cremSpring(), label = "tabTint")
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) {
                                if (!isSelected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onSelect(index)
                            }
                            .semantics { contentDescription = title },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(icons[index], contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                        Text(title, style = CremType.caption.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium),
                            color = tint, maxLines = 1)
                    }
                }
            }
        }
    }
}
