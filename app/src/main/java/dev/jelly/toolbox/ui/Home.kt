package dev.jelly.toolbox.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jelly.toolbox.JellyConfig
import dev.jelly.toolbox.JellyViewModel
import dev.jelly.toolbox.R
import dev.jelly.toolbox.rules.TopMode

private val apps = listOf(
    R.string.settings_app to R.string.settings_page,
    R.string.xiaohongshu_app to R.string.xiaohongshu_page,
    R.string.bilibili_app to R.string.bilibili_page,
    R.string.wechat_app to R.string.wechat_page,
)

@Composable
internal fun Home(model: JellyViewModel, help: () -> Unit) {
    Section(R.string.system_features, first = true)
    Panel {
        Preference(model, JellyConfig.KEY_SCROLL_TO_TOP, Glyph.Up, R.string.scroll_to_top, R.string.scroll_description)
        DividerLine()
        PlannedFeature(Glyph.SideKey, R.string.side_button, R.string.side_button_detail)
        DividerLine()
        PlannedFeature(Glyph.Desktop, R.string.desktop, R.string.desktop_detail)
    }
    ScrollPreferences(model)
    TextButton(onClick = help, Modifier.padding(top = 4.dp)) {
        Mark(Glyph.Help, Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text(stringResource(R.string.setup_hint), fontSize = 13.sp)
    }
}

@Composable
private fun PlannedFeature(icon: Glyph, title: Int, detail: Int) {
    Item(
        stringResource(title), icon, stringResource(detail),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(
                stringResource(R.string.planned), Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun ScrollPreferences(model: JellyViewModel) {
    var mode by rememberSaveable { mutableStateOf(false) }
    var supported by rememberSaveable { mutableStateOf(false) }
    val page = model.topMode == TopMode.PAGE_LOGICAL_TOP
    Section(R.string.behavior)
    Panel {
        Preference(model, JellyConfig.KEY_FORCE_TOP, Glyph.Align, R.string.force_top, R.string.force_top_description)
        DividerLine()
        Preference(model, JellyConfig.KEY_AVOID_REFRESH, Glyph.NoRefresh, R.string.avoid_refresh, R.string.avoid_refresh_description)
        DividerLine()
        Item(
            stringResource(R.string.top_mode), Glyph.Range,
            detail = stringResource(if (page) R.string.top_mode_page else R.string.top_mode_container),
            onClick = { mode = true },
        ) { Chevron() }
    }
    Section(R.string.compatibility)
    Panel {
        Item(
            stringResource(R.string.supported), Glyph.Apps,
            detail = stringResource(R.string.supported_count, apps.size),
            onClick = { supported = true },
        ) {
            AppIcons()
            Chevron()
        }
        DividerLine()
        Preference(model, JellyConfig.KEY_GENERIC_APPS, Glyph.Globe, R.string.generic_apps, R.string.generic_apps_description)
    }
    if (mode) {
        Choices(
            R.string.top_mode, listOf(R.string.top_mode_page, R.string.top_mode_container),
            if (page) 0 else 1, { mode = false },
            listOf(R.string.mode_page_help, R.string.mode_container_help),
        ) { model.changeMode(if (it == 0) TopMode.PAGE_LOGICAL_TOP else TopMode.CONTAINER_TOP) }
    }
    if (supported) {
        Sheet(stringResource(R.string.supported), { supported = false }) {
            Detail(stringResource(R.string.scope_hint))
            apps.forEachIndexed { i, (title, detail) ->
                Row(Modifier.padding(top = 21.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(i, Modifier.size(40.dp))
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                        Detail(stringResource(detail))
                    }
                }
            }
        }
    }
}

@Composable
private fun Preference(model: JellyViewModel, key: String, icon: Glyph, title: Int, detail: Int) {
    val checked = model.switches.getValue(key)
    Item(
        stringResource(title), icon, stringResource(detail), checked = checked,
        onClick = { model.setSwitch(key, !checked) },
    )
}

@Composable
private fun AppIcons() {
    val minTextWidth = with(LocalDensity.current) { 96.sp.toDp() }
    BoxWithConstraints {
        // Measure the remaining space before the weighted label is laid out.
        if (maxWidth >= minTextWidth + 138.dp) {
            Row(Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                apps.indices.forEach { AppIcon(it, Modifier.size(24.dp)) }
            }
        }
    }
}
