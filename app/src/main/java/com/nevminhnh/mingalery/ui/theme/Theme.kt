package com.nevminhnh.mingalery.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** One UI–style surfaces: soft grey in light, true black in dark; accent from Material You. */
@Composable
fun MinGaleryTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val base = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    val scheme = if (dark) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainer = Color(0xFF17171A),
            surfaceContainerHigh = Color(0xFF202024),
        )
    } else {
        base.copy(
            background = Color(0xFFF6F6F6),
            surface = Color(0xFFF6F6F6),
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color.White,
        )
    }
    val type = Typography().run {
        copy(
            displaySmall = displaySmall.copy(fontSize = 38.sp, fontWeight = FontWeight.Normal),
            titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        )
    }
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
