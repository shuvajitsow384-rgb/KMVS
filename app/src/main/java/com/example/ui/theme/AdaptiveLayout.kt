package com.example.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LocalWindowWidthSizeClass = staticCompositionLocalOf { WindowWidthSizeClass.Compact }
val LocalWindowHeightSizeClass = staticCompositionLocalOf { WindowHeightSizeClass.Medium }

val TABLET_DIALOG_MAX_WIDTH: Dp = 560.dp
val TABLET_CENTERED_PAGE_MAX_WIDTH: Dp = 840.dp
val TABLET_MAX_CONTROL_WIDTH: Dp = 600.dp
val TABLET_MIN_TOUCH_TARGET: Dp = 48.dp

@Composable
fun isTabletWidth(): Boolean =
    LocalWindowWidthSizeClass.current != WindowWidthSizeClass.Compact

@Composable
fun isExpandedTabletWidth(): Boolean =
    LocalWindowWidthSizeClass.current == WindowWidthSizeClass.Expanded

/**
 * Returns [tabletSp] (at least 14.sp) on Medium/Expanded tablets and [compactSp] on Compact phones.
 */
@Composable
fun adaptiveBodySize(compactSp: TextUnit, tabletSp: TextUnit = 14.sp): TextUnit =
    if (isTabletWidth()) {
        if (tabletSp.value < 14f) 14.sp else tabletSp
    } else {
        compactSp
    }

/**
 * Applies phone-preserving modifier on Compact, and centers content with max width 840.dp on tablets.
 */
@Composable
fun Modifier.adaptiveCenteredPage(maxWidth: Dp = TABLET_CENTERED_PAGE_MAX_WIDTH): Modifier =
    if (isTabletWidth()) {
        this.widthIn(max = maxWidth)
    } else {
        this
    }

/**
 * Constrains standalone buttons or form fields so they never stretch wider than 600.dp on tablets.
 */
@Composable
fun Modifier.adaptiveMaxControlWidth(maxWidth: Dp = TABLET_MAX_CONTROL_WIDTH): Modifier =
    if (isTabletWidth()) {
        this.widthIn(max = maxWidth)
    } else {
        this
    }

/**
 * Applies phone modifier on Compact; on Medium/Expanded tablets constrains dialogs/popups
 * to at most 560.dp width, centered in the window, avoiding unwanted full-screen stretching.
 */
@Composable
fun Modifier.adaptiveDialogSurface(
    compactFillFraction: Float = 0.95f,
    wasFullScreenOnPhone: Boolean = false
): Modifier =
    if (isTabletWidth()) {
        if (wasFullScreenOnPhone) {
            this
                .fillMaxWidth(0.92f)
                .widthIn(max = TABLET_DIALOG_MAX_WIDTH)
                .heightIn(max = 760.dp)
                .padding(vertical = 16.dp)
        } else {
            this
                .fillMaxWidth(0.92f)
                .widthIn(max = TABLET_DIALOG_MAX_WIDTH)
        }
    } else {
        if (wasFullScreenOnPhone) {
            this.fillMaxSize()
        } else {
            this.fillMaxWidth(compactFillFraction)
        }
    }

/**
 * Wraps dialog surface in a centered Box when DialogProperties(usePlatformDefaultWidth = false) is used,
 * guaranteeing dialogs sit cleanly centered on tablets without changing phone layout.
 */
@Composable
fun AdaptiveDialogContainer(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    if (isTabletWidth()) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
            content = content
        )
    } else {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/**
 * Arranges two cards side-by-side in equal-weight columns on Expanded tablets,
 * or stacks them cleanly when space is narrower (Medium / Compact).
 */
@Composable
fun AdaptiveTwoCardRow(
    spacing: Dp = 12.dp,
    first: @Composable () -> Unit,
    second: @Composable () -> Unit
) {
    if (isExpandedTabletWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.Top
        ) {
            Box(modifier = Modifier.weight(1f)) { first() }
            Box(modifier = Modifier.weight(1f)) { second() }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(spacing)
        ) {
            first()
            second()
        }
    }
}
