package org.olcbox.app.ui.sdui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    maxLines: Int = 1,
) {
    val shape = RoundedCornerShape(24.dp)
    val cs = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .background(Color(0xFFF1EFE8), shape)
            .border(2.dp, Color(0xFF111111), shape)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else maxLines,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        cursorBrush = SolidColor(cs.primary),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(label, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                inner()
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
