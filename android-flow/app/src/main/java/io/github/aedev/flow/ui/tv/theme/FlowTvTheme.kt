package io.github.aedev.flow.ui.tv.theme

import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.LocalRippleThemeConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.RippleDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import io.github.aedev.flow.ui.components.shared.LocalDpadNavigation

/**
 * The TV layer over [io.github.aedev.flow.ui.theme.FlowTheme]. Secondary text uses larger roles
 * while retaining the font family, letter spacing, and direction of the selected app typography.
 *
 * What it adds is focus. M3's inset focus ring turns on for every component that draws a ripple, so
 * the mobile cards, rows, chips and buttons show TV focus without knowing about TV, and
 * [LocalDpadNavigation] lets shared items lift on focus and keep one focus stop each.
 */
@Composable
fun FlowTvTheme(content: @Composable () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val tvTypography = remember(typography) {
        typography.copy(
            bodySmall = typography.bodySmall.copy(
                fontSize = typography.bodyMedium.fontSize,
                lineHeight = typography.bodyMedium.lineHeight,
            ),
            titleSmall = typography.titleSmall.copy(
                fontSize = typography.titleMedium.fontSize,
                lineHeight = typography.titleMedium.lineHeight,
            ),
        )
    }
    val dimens = remember { TvDimens() }
    val focusRing =
        remember(colorScheme.onSurface, colorScheme.surface) {
            RippleConfiguration(
                focus = RippleConfiguration.Focus.InsetRing(colorScheme.onSurface, colorScheme.surface),
            )
        }
    MaterialTheme(typography = tvTypography) {
        CompositionLocalProvider(
            LocalRippleThemeConfiguration provides RippleDefaults.InsetFocusRingThemeConfiguration,
            LocalRippleConfiguration provides focusRing,
            LocalDpadNavigation provides true,
            LocalTvDimens provides dimens,
            content = content,
        )
    }
}
