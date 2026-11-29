package org.olcbox.app.ui.sdui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
    val shape = RoundedCornerShape(14.dp)
    val cs = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .background(cs.surface, shape)
            .border(1.5.dp, cs.outline, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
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
