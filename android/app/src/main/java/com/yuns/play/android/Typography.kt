package com.yuns.play.android

import android.content.Context
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.os.ConfigurationCompat

@Composable
fun yunsTypography(context: Context): Typography {
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0]
    return remember(context, locale?.language) {
        val standard = Typography()
        if (locale?.language != "ar") return@remember standard

        val assets = context.assets
        val fonts = runCatching { assets.list("fonts").orEmpty().toSet() }.getOrDefault(emptySet())
        val light = "Alexandria-Light.ttf"
        val extraLight = "Alexandria-ExtraLight.ttf"
        if (light !in fonts || extraLight !in fonts) return@remember standard

        val family = FontFamily(
            Font(path = "fonts/$light", assetManager = assets, weight = FontWeight.Light),
            Font(path = "fonts/$extraLight", assetManager = assets, weight = FontWeight.ExtraLight),
        )
        standard.copy(
            titleLarge = standard.titleLarge.copy(fontFamily = family, fontWeight = FontWeight.Light),
            titleMedium = standard.titleMedium.copy(fontFamily = family, fontWeight = FontWeight.Light),
            bodyLarge = standard.bodyLarge.copy(fontFamily = family, fontWeight = FontWeight.Light),
            bodyMedium = standard.bodyMedium.copy(fontFamily = family, fontWeight = FontWeight.Light),
            bodySmall = standard.bodySmall.copy(fontFamily = family, fontWeight = FontWeight.ExtraLight),
            labelLarge = standard.labelLarge.copy(fontFamily = family, fontWeight = FontWeight.Light),
            labelMedium = standard.labelMedium.copy(fontFamily = family, fontWeight = FontWeight.Light),
        )
    }
}
