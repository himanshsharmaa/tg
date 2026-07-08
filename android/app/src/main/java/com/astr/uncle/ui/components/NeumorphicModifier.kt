package com.astr.uncle.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.astr.uncle.ui.theme.NeumorphicDarkBg
import com.astr.uncle.ui.theme.NeumorphicDarkShadowDark
import com.astr.uncle.ui.theme.NeumorphicDarkShadowLight

fun Modifier.neumorphic(
    lightShadowColor: Color = NeumorphicDarkShadowLight,
    darkShadowColor: Color = NeumorphicDarkShadowDark,
    bgColor: Color = NeumorphicDarkBg,
    shape: Shape = RoundedCornerShape(16.dp),
    blurRadius: Dp = 8.dp,
    offset: Dp = 4.dp
) = this.then(
    Modifier.drawBehind {
        val paintLight = Paint().apply {
            color = Color.Transparent
            asFrameworkPaint().apply {
                setShadowLayer(
                    blurRadius.toPx(),
                    -offset.toPx(),
                    -offset.toPx(),
                    lightShadowColor.copy(alpha = 0.5f).toArgb()
                )
            }
        }

        val paintDark = Paint().apply {
            color = Color.Transparent
            asFrameworkPaint().apply {
                setShadowLayer(
                    blurRadius.toPx(),
                    offset.toPx(),
                    offset.toPx(),
                    darkShadowColor.copy(alpha = 0.8f).toArgb()
                )
            }
        }

        val outline = shape.createOutline(size, layoutDirection, this)

        drawIntoCanvas { canvas ->
            when (outline) {
                is Outline.Rectangle -> {
                    canvas.drawRect(outline.rect, paintLight)
                    canvas.drawRect(outline.rect, paintDark)
                }
                is Outline.Rounded -> {
                    val rr = outline.roundRect
                    canvas.drawRoundRect(
                        left = rr.left,
                        top = rr.top,
                        right = rr.right,
                        bottom = rr.bottom,
                        radiusX = rr.topLeftCornerRadius.x,
                        radiusY = rr.topLeftCornerRadius.y,
                        paint = paintLight
                    )
                    canvas.drawRoundRect(
                        left = rr.left,
                        top = rr.top,
                        right = rr.right,
                        bottom = rr.bottom,
                        radiusX = rr.topLeftCornerRadius.x,
                        radiusY = rr.topLeftCornerRadius.y,
                        paint = paintDark
                    )
                }
                is Outline.Generic -> {
                    canvas.drawPath(outline.path, paintLight)
                    canvas.drawPath(outline.path, paintDark)
                }
            }
        }
    }.background(color = bgColor, shape = shape)
)
