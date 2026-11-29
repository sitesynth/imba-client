package org.olcbox.app.ui.sdui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Text field on plain foundation BasicTextField. Material3's OutlinedTextField crashes the desktop build
 * (its defaults call a foundation style API that the pinned desktop Compose does not have).
 */
@Composable
internal fun ImbaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    eye: Boolean = false,
    plain: Boolean = false,
    fontSize: Float? = null,
    radius: Float? = null,
    padV: Float? = null,
    padH: Float? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    maxLines: Int = 1,
) {
    val shape = RoundedCornerShape((radius ?: 20f).dp)
    val cs = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.bodyMedium.let { if (fontSize != null) it.copy(fontSize = fontSize.sp) else it }
    var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .then(if (plain) Modifier else Modifier.background(Color(0xFFF1EFE8), shape).border(2.dp, Color(0xFF111111), shape))
            .padding(start = (padH ?: 16f).dp, end = if (eye) 8.dp else (padH ?: 16f).dp, top = (padV ?: 10f).dp, bottom = (padV ?: 10f).dp),
        textStyle = textStyle.copy(color = cs.onSurface),
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else maxLines,
        visualTransformation = if (password && !shown) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        cursorBrush = SolidColor(cs.primary),
        decorationBox = { inner ->
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(label, style = textStyle, color = cs.onSurfaceVariant)
                    inner()
                }
                if (eye) {
                    Box(
                        Modifier.size(28.dp).clickable(
                            interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) { shown = !shown },
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) {
                        androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
                            val ink = Color(0xFF111111)
                            val w = size.width; val h = size.height
                            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            val eye = androidx.compose.ui.graphics.Path().apply {
                                moveTo(w * 0.05f, h * 0.5f)
                                quadraticTo(w * 0.5f, h * -0.1f, w * 0.95f, h * 0.5f)
                                quadraticTo(w * 0.5f, h * 1.1f, w * 0.05f, h * 0.5f)
                            }
                            drawPath(eye, ink, style = stroke)
                            drawCircle(ink, radius = w * 0.14f, center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.5f), style = stroke)
                            if (!shown) drawLine(ink, androidx.compose.ui.geometry.Offset(w * 0.15f, h * 0.85f), androidx.compose.ui.geometry.Offset(w * 0.85f, h * 0.15f), strokeWidth = 1.8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        }
                    }
                }
            }
        },
    )
}

/**
 * Drop-in replacement for Material3 OutlinedTextField (same parameter names) built on BasicTextField,
 * so the many fields of the app also work in the desktop build. [colors] is accepted and ignored.
 */
@Composable
internal fun ImbaOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = androidx.compose.material3.LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: androidx.compose.foundation.interaction.MutableInteractionSource? = null,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(14.dp),
    colors: androidx.compose.material3.TextFieldColors? = null,
) {
    val cs = MaterialTheme.colorScheme
    val source = interactionSource ?: androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val borderColor = when {
        isError -> cs.error
        focused -> cs.primary
        else -> cs.outline
    }
    val contentAlpha = if (enabled) 1f else 0.5f
    androidx.compose.foundation.layout.Column(modifier, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
        if (label != null) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides if (isError) cs.error else cs.onSurfaceVariant,
                androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.labelMedium,
            ) { Box(Modifier.padding(start = 4.dp)) { label() } }
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle.copy(color = cs.onSurface.copy(alpha = contentAlpha)),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            maxLines = if (singleLine) 1 else maxLines,
            minLines = minLines,
            visualTransformation = visualTransformation,
            interactionSource = source,
            cursorBrush = SolidColor(cs.primary),
            decorationBox = { inner ->
                androidx.compose.foundation.layout.Row(
                    Modifier
                        .background(cs.surface, shape)
                        .border(1.5.dp, borderColor, shape)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                ) {
                    leadingIcon?.invoke()
                    prefix?.invoke()
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder != null) {
                            androidx.compose.runtime.CompositionLocalProvider(
                                androidx.compose.material3.LocalContentColor provides cs.onSurfaceVariant,
                                androidx.compose.material3.LocalTextStyle provides textStyle,
                            ) { placeholder() }
                        }
                        inner()
                    }
                    suffix?.invoke()
                    trailingIcon?.invoke()
                }
            },
        )
        if (supportingText != null) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides if (isError) cs.error else cs.onSurfaceVariant,
                androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.bodySmall,
            ) { Box(Modifier.padding(start = 4.dp)) { supportingText() } }
        }
    }
}
