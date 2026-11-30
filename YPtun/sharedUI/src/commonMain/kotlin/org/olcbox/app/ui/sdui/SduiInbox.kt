package org.olcbox.app.ui.sdui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.olcbox.app.ui.auth.ImbaAuth
import org.olcbox.app.ui.i18n.AppLanguage
import org.olcbox.app.ui.i18n.LocalizationState

private fun ru() = LocalizationState.effective == AppLanguage.Russian

/**
 * One chat for everything: notices from the service (subscription announcements) at the top, then the
 * conversation with support. Same API as the site's support widget, so nobody has to open the site.
 */
@Composable
internal fun InboxPanel(token: String?, notices: List<Pair<String, String>>, onLogin: () -> Unit, userName: String? = null) {
    if (token == null) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(org.olcbox.app.remote.AppConfig.tr(ru(), "Войдите в аккаунт, чтобы писать в поддержку и видеть сообщения.", "Sign in to chat with support and see messages."))
            Button(onClick = onLogin) { Text(org.olcbox.app.remote.AppConfig.tr(ru(), "Войти", "Sign in")) }
        }
        return
    }
    var thread by remember { mutableStateOf<ImbaAuth.SupportThread?>(null) }
    var failed by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(token) {
        while (true) {
            val t = ImbaAuth.supportLoad()
            if (t != null) { thread = t; failed = false } else if (thread == null) failed = true
            delay(15_000)
        }
    }
    val msgs = thread?.messages.orEmpty()
    LaunchedEffect(msgs.size, notices.size) {
        val last = notices.size + msgs.size - 1
        if (last > 0) listState.animateScrollToItem(last)
    }

    val ink = androidx.compose.ui.graphics.Color(0xFF111111)
    val yellow = androidx.compose.ui.graphics.Color(0xFFFFD731)
    val paper = androidx.compose.ui.graphics.Color(0xFFFFFFFF)
    val cream = androidx.compose.ui.graphics.Color(0xFFF3F0E9)
    fun send() {
        val text = draft.trim()
        if (text.isEmpty() || sending) return
        draft = ""
        sending = true
        scope.launch {
            val t = ImbaAuth.supportSend(thread?.ticketId, text)
            if (t != null) thread = t else draft = text
            sending = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(notices) { (from, text) ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = androidx.compose.ui.graphics.Color(0xFFE9CCFF),
                    modifier = Modifier.fillMaxWidth().border(2.dp, ink, RoundedCornerShape(18.dp)),
                ) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Notifications, contentDescription = null, tint = ink)
                        Column {
                            Text(from, style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = 0.6f))
                            Text(text, color = ink)
                        }
                    }
                }
            }
            if (msgs.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (failed) {
                            Text(org.olcbox.app.remote.AppConfig.tr(ru(), "Не удалось загрузить переписку. Проверьте сеть.", "Could not load the chat. Check your connection."),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        } else {
                            androidx.compose.material3.Icon(svgIconOrBlank("support"), contentDescription = null, tint = ink, modifier = Modifier.size(40.dp))
                            Text(org.olcbox.app.remote.AppConfig.tr(ru(), "Что-то сломалось?", "Something broken?"), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = ink.copy(alpha = 0.75f))
                            Text(org.olcbox.app.remote.AppConfig.tr(ru(), "Опиши проблему — и мы разберёмся.", "Describe the issue and we’ll sort it out."),
                                style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = 0.45f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
            }
            items(msgs) { m ->
                val mine = m.role == "user"
                val system = m.role == "system" || m.event != null
                val time = m.at.takeIf { it.length >= 16 }?.substring(11, 16).orEmpty()
                if (system) {
                    val ev = m.event ?: "opened"
                    val (icon, label, bg) = when (ev) {
                        "closed" -> Triple("done", org.olcbox.app.remote.AppConfig.tr(ru(), "Тикет закрыт", "Ticket closed"), androidx.compose.ui.graphics.Color(0xFFDCFCE7))
                        "reopened" -> Triple("undo", org.olcbox.app.remote.AppConfig.tr(ru(), "Тикет открыт снова", "Ticket reopened"), androidx.compose.ui.graphics.Color(0xFFFEFCE8))
                        else -> Triple("ticket", org.olcbox.app.remote.AppConfig.tr(ru(), "Тикет создан", "Ticket opened"), androidx.compose.ui.graphics.Color(0xFFE9CCFF))
                    }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(
                            Modifier
                                .widthIn(max = 320.dp)
                                .background(bg, RoundedCornerShape(16.dp))
                                .border(2.dp, ink.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                androidx.compose.material3.Icon(svgIcon(icon)!!, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
                                Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, color = ink)
                            }
                            if (ev == "closed") Text(
                                org.olcbox.app.remote.AppConfig.tr(ru(), "Напиши сюда, если понадобится ещё что-то — тикет откроется снова.", "Write here if you need anything else — the ticket reopens."),
                                style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.5f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, if (mine) Alignment.End else Alignment.Start),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        if (!mine) ChatAvatar(support = true, ink = ink, yellow = yellow)
                        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.weight(1f, fill = false)) {
                            val shape = if (mine) RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp) else RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
                            Text(
                                if (mine) (userName?.takeIf { it.isNotBlank() } ?: org.olcbox.app.remote.AppConfig.tr(ru(), "Вы", "You")) else org.olcbox.app.remote.AppConfig.tr(ru(), "Поддержка IMBA", "IMBA Support"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                color = ink.copy(alpha = 0.55f),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                            Text(
                                m.text,
                                color = if (mine) paper else ink,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                modifier = Modifier
                                    .widthIn(max = 300.dp)
                                    .background(if (mine) ink else cream, shape)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                            if (time.isNotEmpty()) {
                                Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                        if (mine) ChatAvatar(support = false, ink = ink, yellow = yellow)
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ImbaTextField(
                value = draft,
                onValueChange = { draft = it },
                label = org.olcbox.app.remote.AppConfig.tr(ru(), "Опиши проблему…", "Describe the issue…"),
                modifier = Modifier.weight(1f).onPreviewKeyEvent { e ->
                    // Enter sends, Shift+Enter is a new line
                    if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter) && !e.isShiftPressed) {
                        send(); true
                    } else false
                },
                singleLine = false,
                maxLines = 4,
            )
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (draft.isNotBlank() && !sending) ink else ink.copy(alpha = 0.3f))
                    .clickable(enabled = draft.isNotBlank() && !sending) { send() },
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.Send, contentDescription = org.olcbox.app.remote.AppConfig.tr(ru(), "Отправить", "Send"), tint = paper, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Round avatar: support = IMBA yellow with the headset, the user = ink with a person. */
@Composable
private fun ChatAvatar(support: Boolean, ink: androidx.compose.ui.graphics.Color, yellow: androidx.compose.ui.graphics.Color) {
    Box(
        Modifier
            .size(32.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (support) yellow else ink)
            .border(2.dp, ink, androidx.compose.foundation.shape.CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            if (support) svgIconOrBlank("support") else androidx.compose.material.icons.Icons.Rounded.Person,
            contentDescription = null,
            tint = if (support) ink else yellow,
            modifier = Modifier.size(18.dp),
        )
    }
}
