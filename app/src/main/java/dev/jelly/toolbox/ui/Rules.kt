package dev.jelly.toolbox.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jelly.toolbox.JellyViewModel
import dev.jelly.toolbox.R
import dev.jelly.toolbox.rules.RuleLayer
import dev.jelly.toolbox.rules.RuleSource

private enum class Prompt { Import, RestoreUser, RestoreRemote, Apply }

private enum class Source(val type: RuleSource, val label: Int, val icon: Glyph, val empty: Int) {
    User(RuleSource.USER, R.string.source_user, Glyph.Person, R.string.no_user_rules),
    Remote(RuleSource.GITHUB, R.string.source_github, Glyph.Cloud, R.string.no_remote_rules),
    Builtin(RuleSource.BUILTIN, R.string.source_builtin, Glyph.Layers, R.string.no_rules),
}

@Composable
internal fun Rules(model: JellyViewModel) {
    val state = model.rules
    var prompt by rememberSaveable { mutableStateOf<Prompt?>(null) }
    var source by rememberSaveable { mutableStateOf<Source?>(null) }
    val dismiss = { prompt = null }
    val importer = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        uri?.let(model::importRules)
    }
    val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        uri?.let { model.export(it, diagnostics = false) }
    }
    Panel {
        Source.entries.forEachIndexed { i, entry ->
            val layer = state.rules.layers.firstOrNull { it.source == entry.type }
            if (i != 0) DividerLine()
            Item(
                stringResource(entry.label), entry.icon,
                detail = when {
                    entry.type in state.rejected -> stringResource(R.string.rules_rejected)
                    layer == null -> stringResource(entry.empty)
                    else -> stringResource(R.string.revision, layer.revision)
                },
                onClick = if (layer == null) null else { { source = entry } },
            ) {
                Text(
                    stringResource(R.string.rule_count, layer?.rules?.size ?: 0),
                    color = if (layer == null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.width(5.dp))
                if (layer != null) Chevron() else Spacer(Modifier.width(19.dp))
            }
        }
    }
    Detail(stringResource(R.string.rules_description), Modifier.padding(start = 7.dp, end = 7.dp, top = 10.dp))
    Section(R.string.online_updates)
    Panel {
        Column(Modifier.padding(horizontal = 17.dp, vertical = 12.dp)) {
            UpdateField(model)
            state.pending?.let { update ->
                HorizontalDivider(Modifier.padding(vertical = 14.dp))
                Text(
                    stringResource(R.string.pending_update_format, update.revision, update.ruleCount),
                    style = MaterialTheme.typography.titleSmall,
                )
                Detail(update.summary.joinToString("\n"), Modifier.padding(vertical = 10.dp))
                FilledTonalButton(
                    onClick = { prompt = Prompt.Apply },
                    modifier = Modifier.fillMaxWidth(), enabled = !model.busy,
                ) { Text(stringResource(R.string.apply_update)) }
            }
        }
        if (state.remoteBackup) {
            DividerLine()
            Action(R.string.rollback_remote, Glyph.Restore, !model.busy) { prompt = Prompt.RestoreRemote }
        }
    }
    Section(R.string.rule_files)
    Panel {
        Action(R.string.import_rules, Glyph.Import, !model.busy) { prompt = Prompt.Import }
        DividerLine()
        Action(R.string.export_rules, Glyph.Export, !model.busy) { export.launch("jelly-rules.json") }
        if (state.userBackup) {
            DividerLine()
            Action(R.string.rollback_user, Glyph.Restore, !model.busy) { prompt = Prompt.RestoreUser }
        }
    }
    when (prompt) {
        Prompt.Import -> Confirm(
            R.string.import_rules, R.string.import_confirm, dismiss, R.string.choose_file,
        ) { importer.launch(arrayOf("application/json", "text/plain")) }
        Prompt.Apply -> Confirm(
            R.string.apply_update, R.string.replace_remote, dismiss, action = model::applyUpdate,
        )
        Prompt.RestoreUser -> Confirm(
            R.string.rollback_user, R.string.restore_confirm, dismiss, action = model::restoreUser,
        )
        Prompt.RestoreRemote -> Confirm(
            R.string.rollback_remote, R.string.restore_confirm, dismiss, action = model::restoreRemote,
        )
        null -> Unit
    }
    source?.let { entry ->
        state.rules.layers.firstOrNull { it.source == entry.type }?.let { layer ->
            RuleDetails(stringResource(entry.label), layer, state.rules.disabledRuleIds) { source = null }
        }
    }
}

@Composable
private fun UpdateField(model: JellyViewModel) {
    val focus = LocalFocusManager.current
    val check = {
        focus.clearFocus()
        model.checkUpdate()
    }
    OutlinedTextField(
        value = model.url, onValueChange = model::editUrl, modifier = Modifier.fillMaxWidth(),
        enabled = !model.busy, singleLine = true, label = { Text(stringResource(R.string.rule_source_hint)) },
        placeholder = { Text("https://") }, isError = model.invalidUrl,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        shape = RoundedCornerShape(15.dp),
    )
    if (model.invalidUrl) {
        Text(
            stringResource(R.string.invalid_url), Modifier.padding(top = 5.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
        )
    }
    Spacer(Modifier.height(10.dp))
    Button(onClick = check, enabled = !model.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Mark(Glyph.Refresh, Modifier.size(19.dp))
        Spacer(Modifier.width(9.dp))
        Text(stringResource(R.string.check_update))
    }
}

@Composable
private fun Action(label: Int, glyph: Glyph, enabled: Boolean, click: () -> Unit) {
    Item(stringResource(label), glyph, enabled = enabled, onClick = click) { Chevron() }
}

@Composable
private fun RuleDetails(title: String, layer: RuleLayer, disabled: Set<String>, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss, title = { Text(title) },
        text = {
            LazyColumn {
                item { Detail(stringResource(R.string.revision, layer.revision)) }
                if (layer.rules.isEmpty()) item { Text(stringResource(R.string.no_rules)) }
                items(layer.rules) { rule ->
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text(
                        if (!rule.enabled || rule.id in disabled) stringResource(R.string.disabled_rule, rule.id)
                        else rule.id,
                        style = MaterialTheme.typography.titleSmall, overflow = TextOverflow.Ellipsis,
                    )
                    Detail(rule.packageNames.joinToString())
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.done)) } },
    )
}
