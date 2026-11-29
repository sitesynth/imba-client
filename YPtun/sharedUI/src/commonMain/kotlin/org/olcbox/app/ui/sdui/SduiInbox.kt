package org.olcbox.app.ui.sdui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.OutlinedTextField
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
internal fun InboxPanel(token: String?, notices: List<Pair<String, String>>, onLogin: () -> Unit) {
    if (token == null) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(if (ru()) "Войдите в аккаунт, чтобы писать в поддержку и видеть сообщения." else "Sign in to chat with support and see messages.")
            Button(onClick = onLogin) { Text(if (ru()) "Войти" else "Sign in") }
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

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(notices) { (from, text) ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(from, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(text)
                    }
                }
            }
            if (msgs.isEmpty()) {
                item {
                    Text(
                        text = when {
                            failed -> if (ru()) "Не удалось загрузить переписку. Проверьте сеть." else "Could not load the chat. Check your connection."
                            ru() -> "Напишите нам — ответ придёт сюда."
                            else -> "Write to us — the reply will appear here."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                    )
                }
            }
            items(msgs) { m ->
                val mine = m.role == "user"
                val system = m.role == "system" || m.event != null
                Box(Modifier.fillMaxWidth(), contentAlignment = when {
                    system -> Alignment.Center
                    mine -> Alignment.CenterEnd
                    else -> Alignment.CenterStart
                }) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = when {
                            system -> MaterialTheme.colorScheme.surfaceContainerLow
                            mine -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.widthIn(max = 520.dp),
                    ) {
                        Text(m.text, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (ru()) "Сообщение в поддержку" else "Message to support") },
                maxLines = 4,
            )
            Button(
                enabled = draft.isNotBlank() && !sending,
                onClick = {
                    val text = draft.trim()
                    draft = ""
                    sending = true
                    scope.launch {
                        val t = ImbaAuth.supportSend(thread?.ticketId, text)
                        if (t != null) thread = t else draft = text
                        sending = false
                    }
                },
            ) { Text(if (ru()) "Отправить" else "Send") }
        }
    }
}
