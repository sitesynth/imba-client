package org.olcbox.app.ui.sdui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.olcbox.app.ui.i18n.AppLanguage
import org.olcbox.app.ui.i18n.LocalizationState
import org.olcbox.app.ui.splash.SplashDisk

/**
 * Bypass-blocks mode of the connect button.
 *  OFF  - the usual connection;
 *  AUTO - the usual connection first; if it does not come up (or drops), the WDTT channel takes over;
 *  ON   - only the WDTT channel (works where the usual protocols are blocked).
 */
object BypassMode {
    const val OFF = 0
    const val AUTO = 1
    const val ON = 2

    private val _mode = MutableStateFlow(
        SplashDisk.read("keep_bypass")?.decodeToString()?.trim()?.toIntOrNull()?.takeIf { it in OFF..ON } ?: OFF
    )
    val mode: StateFlow<Int> = _mode

    fun set(value: Int) {
        if (value !in OFF..ON) return
        _mode.value = value
        SplashDisk.write("keep_bypass", value.toString().encodeToByteArray())
    }
}

private val BypassRed = Color(0xFFE53935)

/** Three-position red switch under the connect button. */
@Composable
internal fun BypassSwitch(mode: Int, onChange: (Int) -> Unit) {
    val ru = LocalizationState.effective == AppLanguage.Russian
    val ink = Color(0xFF111111)
    val shape = RoundedCornerShape(18.dp)
    val labels = if (ru) listOf("Выкл", "Авто", "Вкл") else listOf("Off", "Auto", "On")
    val hint = when (mode) {
        BypassMode.ON -> if (ru) "Только канал WDTT — для сетей, где обычные протоколы заблокированы" else "WDTT channel only, for networks that block the usual protocols"
        BypassMode.AUTO -> if (ru) "Сначала обычное подключение, при сбое включится канал WDTT" else "Usual connection first, WDTT takes over if it fails"
        else -> if (ru) "Обычное подключение" else "Usual connection"
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (ru) "Обход блокировок" else "Bypass blocks",
            fontSize = 13.sp, fontWeight = FontWeight.Bold,
            color = if (mode == BypassMode.OFF) MaterialTheme.colorScheme.onSurfaceVariant else BypassRed,
        )
        Row(
            Modifier
                .widthIn(max = 300.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(Color.White)
                .border(2.dp, ink, shape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            labels.forEachIndexed { i, label ->
                val selected = i == mode
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) (if (i == BypassMode.OFF) ink else BypassRed) else Color.Transparent)
                        .clickable { onChange(i) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (selected) Color.White else ink)
                }
            }
        }
        Text(
            hint, fontSize = 12.sp, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 300.dp).padding(horizontal = 8.dp),
        )
    }
}
