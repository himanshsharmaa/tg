package com.astr.uncle.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astr.uncle.ui.theme.NeumorphicDarkBg
import com.astr.uncle.ui.theme.NeumorphicDarkShadowDark
import com.astr.uncle.ui.theme.NeumorphicDarkShadowLight
import com.astr.uncle.ui.theme.NeumorphicLightBg
import com.astr.uncle.ui.theme.NeumorphicLightShadowDark
import com.astr.uncle.ui.theme.NeumorphicLightShadowLight

@Composable
fun NeumorphicTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    cornerRadius: Dp = 12.dp
) {
    val screenBg = MaterialTheme.colorScheme.background
    val isDark = screenBg != NeumorphicLightBg
    val textBgColor = if (isDark) NeumorphicDarkBg else NeumorphicLightBg
    val lightShadow = if (isDark) NeumorphicDarkShadowLight else NeumorphicLightShadowLight
    val darkShadow = if (isDark) NeumorphicDarkShadowDark else NeumorphicLightShadowDark

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .background(textBgColor)
            .drawBehind {
                val borderWidth = 2.dp.toPx()
                val paintLight = Paint().apply {
                    color = Color.Transparent
                    style = PaintingStyle.Stroke
                    strokeWidth = borderWidth
                    asFrameworkPaint().apply {
                        setShadowLayer(
                            4.dp.toPx(),
                            2.dp.toPx(),
                            2.dp.toPx(),
                            darkShadow.copy(alpha = 0.8f).toArgb()
                        )
                    }
                }

                val paintDark = Paint().apply {
                    color = Color.Transparent
                    style = PaintingStyle.Stroke
                    strokeWidth = borderWidth
                    asFrameworkPaint().apply {
                        setShadowLayer(
                            4.dp.toPx(),
                            -2.dp.toPx(),
                            -2.dp.toPx(),
                            lightShadow.copy(alpha = 0.5f).toArgb()
                        )
                    }
                }

                drawIntoCanvas { canvas ->
                    canvas.drawRoundRect(
                        left = 0f,
                        top = 0f,
                        right = size.width,
                        bottom = size.height,
                        radiusX = cornerRadius.toPx(),
                        radiusY = cornerRadius.toPx(),
                        paint = paintLight
                    )
                    canvas.drawRoundRect(
                        left = 0f,
                        top = 0f,
                        right = size.width,
                        bottom = size.height,
                        radiusX = cornerRadius.toPx(),
                        radiusY = cornerRadius.toPx(),
                        paint = paintDark
                    )
                }
            }
            .padding(16.dp),
        textStyle = TextStyle(
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 16.sp
        ),
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 16.sp
                    )
                } else {
                    innerTextField()
                }
            }
        }
    )
}
