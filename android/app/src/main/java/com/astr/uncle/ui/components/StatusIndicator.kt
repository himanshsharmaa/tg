package com.astr.uncle.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.astr.uncle.ui.theme.ColorSuccess
import com.astr.uncle.ui.theme.BrandLightTextSecondary
import com.astr.uncle.ui.theme.ColorError
import com.astr.uncle.ui.theme.ColorAccentLight

@Composable
fun StatusIndicator(
    status: Status,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp
) {
    val color = when (status) {
        Status.ONLINE -> ColorSuccess
        Status.OFFLINE -> ColorError
        Status.CONNECTING -> ColorAccentLight
        Status.INACTIVE -> BrandLightTextSecondary
    }
    
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color)
    )
}

enum class Status {
    ONLINE, OFFLINE, CONNECTING, INACTIVE
}
