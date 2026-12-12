package dev.jelly.toolbox.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.jelly.toolbox.JellyViewModel
import dev.jelly.toolbox.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val PREVIEW_LIMIT = 20
private val eventLabels = mapOf(
    "SCROLL_STARTED" to R.string.log_started,
    "SCROLL_FINISHED" to R.string.log_finished,
    "SCROLL_SKIPPED" to R.string.log_skipped,
    "TARGET_NONE" to R.string.log_none,
    "TARGET_FOUND" to R.string.log_found,
    "TARGET_AMBIGUOUS" to R.string.log_many,
    "ACTION_UNSUPPORTED" to R.string.log_unsupported,
    "REFRESH_AVOIDANCE_UNCERTAIN" to R.string.log_refresh,
    "USER_RULE_FAILED" to R.string.log_failed,
    "FALLBACK_TO_BUILTIN" to R.string.log_fallback,
    "RULE_LOADED" to R.string.log_loaded,
    "RULE_REJECTED" to R.string.log_rejected,
)

@Composable
internal fun Diagnostics(model: JellyViewModel) {
    val logs = model.logs.orEmpty()
    val hasLogs = logs.isNotEmpty() && !model.busy
    var clear by rememberSaveable { mutableStateOf(false) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
        uri?.let { model.export(it, diagnostics = true) }
    }
    Panel {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, top = 5.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.recent_logs), Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            Detail(stringResource(R.string.log_count, logs.size))
            IconButton(onClick = model::refreshLogs, enabled = !model.busy) {
                Mark(Glyph.Refresh, Modifier.size(21.dp), MaterialTheme.colorScheme.primary, stringResource(R.string.refresh))
            }
        }
        if (logs.isEmpty()) EmptyLogs()
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { export.launch("jelly-diagnostics.log") },
                enabled = hasLogs, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp),
            ) {
                Mark(Glyph.Export, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.export_diagnostics))
            }
            FilledTonalButton(
                onClick = { clear = true }, enabled = hasLogs, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Mark(Glyph.Delete, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.clear_diagnostics))
            }
        }
    }
    Hint(Glyph.Shield, R.string.privacy)
    if (logs.isNotEmpty()) {
        Panel {
            logs.take(PREVIEW_LIMIT).forEachIndexed { index, line ->
                if (index > 0) DividerLine()
                val time = line.substringBefore(' ')
                val pkg = line.substringAfter(' ').substringBefore(' ')
                val event = line.substringAfter("[Jelly] $pkg ", line.substringAfter("$pkg ")).substringBefore(' ')
                val local = remember(time) {
                    runCatching {
                        DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
                            .withZone(ZoneId.systemDefault()).format(Instant.parse(time))
                    }.getOrDefault(time)
                }
                val (icon, tint) = when (event) {
                    "SCROLL_FINISHED" -> Glyph.Check to MaterialTheme.colorScheme.tertiary
                    "TARGET_NONE", "TARGET_AMBIGUOUS", "USER_RULE_FAILED", "ACTION_UNSUPPORTED",
                    "RULE_REJECTED" -> Glyph.Info to MaterialTheme.colorScheme.error
                    else -> Glyph.Pulse to MaterialTheme.colorScheme.primary
                }
                Item(
                    eventLabels[event]?.let { stringResource(it) } ?: event,
                    icon, "$pkg\n$local", tint = tint, onClick = { detail = line },
                ) { Chevron() }
            }
        }
        if (logs.size > PREVIEW_LIMIT) {
            Detail(stringResource(R.string.log_limit, PREVIEW_LIMIT), Modifier.padding(12.dp))
        }
    }
    detail?.let { entry ->
        Sheet(stringResource(R.string.log_details), { detail = null }) {
            SelectionContainer {
                Text(entry, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
    if (clear) Confirm(
        R.string.clear_diagnostics, R.string.confirm_clear, { clear = false },
        destructive = true, action = model::clearLogs,
    )
}

@Composable
private fun EmptyLogs() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 35.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(82.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Mark(Glyph.Pulse, Modifier.size(42.dp), MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.diagnostics_empty), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.empty_hint), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
