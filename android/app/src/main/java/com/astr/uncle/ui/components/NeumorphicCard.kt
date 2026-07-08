package com.astr.uncle.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.astr.uncle.ui.theme.NeumorphicDarkBg
import com.astr.uncle.ui.theme.NeumorphicDarkShadowDark
import com.astr.uncle.ui.theme.NeumorphicDarkShadowLight
import com.astr.uncle.ui.theme.NeumorphicLightBg
import com.astr.uncle.ui.theme.NeumorphicLightShadowDark
import com.astr.uncle.ui.theme.NeumorphicLightShadowLight

import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape

@Composable
fun NeumorphicCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    blurRadius: Dp = 8.dp,
    offset: Dp = 4.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor != NeumorphicLightBg
    val lightShadow = if (isDark) NeumorphicDarkShadowLight else NeumorphicLightShadowLight
    val darkShadow = if (isDark) NeumorphicDarkShadowDark else NeumorphicLightShadowDark

    Box(
        modifier = modifier.neumorphic(
            lightShadowColor = lightShadow,
            darkShadowColor = darkShadow,
            bgColor = bgColor,
            shape = shape,
            blurRadius = blurRadius,
            offset = offset
        ),
        content = content
    )
}
