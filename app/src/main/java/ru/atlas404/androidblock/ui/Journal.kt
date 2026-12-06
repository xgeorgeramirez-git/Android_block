package ru.atlas404.androidblock.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.Diagnostics
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.R
import ru.atlas404.androidblock.data.EventEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Журнал для проверки (фидбек-раунд 1): события + запись экрана недавних, отправка текстом. */
@Composable
fun JournalScreen(onBack: () -> Unit, onLeave: () -> Unit = {}) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf<List<EventEntry>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }
    val fmt = remember { SimpleDateFormat("dd.MM HH:mm:ss", Locale.ROOT) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(tick) {
        entries = Graph.events.recent(300)
        delay(2_000)
        tick++
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            Button(onClick = {
                // Весь журнал файлом (06.12.2026), а не текстом — текст длинный, копировать неудобно
                scope.launch {
                    val file = runCatching { ru.atlas404.androidblock.JournalFile.write(context) }.getOrNull() ?: return@launch
                    val send = ru.atlas404.androidblock.JournalFile.shareIntent(context, file)
                    onLeave()
                    val chooser = Intent.createChooser(send, context.getString(R.string.journal_share))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(outsideTask(chooser))
                }
            }) { Text(stringResource(R.string.journal_share)) }
        }
        val recording = Diagnostics.recording()
        OutlinedButton(onClick = { Diagnostics.startRecording(); tick++ }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (recording) R.string.journal_recording_on else R.string.journal_record))
        }
        Text(stringResource(R.string.journal_hint), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        HorizontalDivider()
        LazyColumn {
            items(entries, key = { it.id }) { e ->
                Text(
                    "${fmt.format(Date(e.ts))} ${e.type}\n${e.details}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                HorizontalDivider()
            }
        }
    }
}
