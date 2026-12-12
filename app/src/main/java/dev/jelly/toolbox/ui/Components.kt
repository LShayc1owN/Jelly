package dev.jelly.toolbox.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jelly.toolbox.R

@Composable
internal fun Section(title: Int, first: Boolean = false) {
    Text(
        stringResource(title),
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = if (first) 4.dp else 16.dp, bottom = 8.dp)
            .semantics { heading() },
        color = MaterialTheme.colorScheme.primary, fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold, lineHeight = 21.sp,
    )
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(vertical = 3.dp), content = content)
    }
}

@Composable
internal fun DividerLine() {
    HorizontalDivider(Modifier.padding(start = 62.dp, end = 18.dp), thickness = .6.dp)
}

@Composable
internal fun Detail(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier, fontSize = 13.sp, lineHeight = 19.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun Item(
    title: String,
    glyph: Glyph,
    detail: String? = null,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.primary,
    checked: Boolean? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val action = when {
        onClick == null -> Modifier
        checked != null -> Modifier.toggleable(checked, enabled, Role.Switch) { onClick() }
        else -> Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    }
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else .42f).then(action)
            .heightIn(min = if (detail == null) 59.dp else 65.dp)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mark(glyph, color = tint)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 23.sp)
            if (detail != null) {
                Spacer(Modifier.height(3.dp))
                Detail(detail)
            }
        }
        Spacer(Modifier.width(10.dp))
        if (checked != null) {
            Switch(checked, onCheckedChange = null)
        } else {
            trailing()
        }
    }
}

@Composable
internal fun Chevron() {
    Mark(Glyph.Next, Modifier.size(19.dp), MaterialTheme.colorScheme.outline)
}

@Composable
internal fun Hint(glyph: Glyph, message: Int) {
    Row(Modifier.padding(horizontal = 6.dp, vertical = 14.dp)) {
        Mark(glyph, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(9.dp))
        Detail(stringResource(message))
    }
}

@Composable
internal fun Choices(
    title: Int,
    labels: List<Int>,
    selected: Int,
    dismiss: () -> Unit,
    details: List<Int>? = null,
    choose: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                labels.forEachIndexed { index, label ->
                    val active = index == selected
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(active, role = Role.RadioButton) {
                                choose(index)
                                dismiss()
                            }
                            .heightIn(min = 52.dp).padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(active, onClick = null)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
                            if (details != null) Detail(stringResource(details[index]))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun Confirm(
    title: Int,
    message: Int,
    dismiss: () -> Unit,
    confirmLabel: Int = title,
    destructive: Boolean = false,
    action: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(message)) },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            TextButton(onClick = { dismiss(); action() }) {
                Text(
                    stringResource(confirmLabel),
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Sheet(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        ) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            content()
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = dismiss, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.done))
            }
        }
    }
}
