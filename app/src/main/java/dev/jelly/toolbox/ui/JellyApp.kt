package dev.jelly.toolbox.ui

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.jelly.toolbox.Appearance
import dev.jelly.toolbox.BuildConfig
import dev.jelly.toolbox.JellyConfig
import dev.jelly.toolbox.JellyViewModel
import dev.jelly.toolbox.R
import kotlinx.coroutines.launch

private enum class Page(val title: Int, val label: Int, val icon: Glyph) {
    Home(R.string.app_name, R.string.nav_home, Glyph.Controls),
    Rules(R.string.rules_title, R.string.nav_rules, Glyph.Layers),
    Logs(R.string.diagnostics, R.string.nav_logs, Glyph.Pulse),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JellyApp(model: JellyViewModel) {
    JellyTheme(model.appearance) {
        var page by rememberSaveable { mutableStateOf(Page.Home) }
        var showHelp by rememberSaveable { mutableStateOf(false) }
        var showTheme by rememberSaveable { mutableStateOf(false) }
        val holder = rememberSaveableStateHolder()
        val messages = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val focus = LocalFocusManager.current
        val home = rememberScrollState()
        val rules = rememberScrollState()
        val logs = rememberScrollState()
        val scrolls = mapOf(Page.Home to home, Page.Rules to rules, Page.Logs to logs)
        LaunchedEffect(model) {
            model.messages.collect { message ->
                messages.currentSnackbarData?.dismiss()
                launch { messages.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Short) }
            }
        }
        LifecycleResumeEffect(page) {
            if (page == Page.Logs) model.refreshLogs()
            onPauseOrDispose { }
        }
        StatusBarTapEffect {
            val scroll = scrolls.getValue(page)
            if (model.switches.getValue(JellyConfig.KEY_SCROLL_TO_TOP) && scroll.value > 0) {
                scope.launch {
                    if (model.switches.getValue(JellyConfig.KEY_AVOID_REFRESH) ||
                        !ValueAnimator.areAnimatorsEnabled()
                    ) {
                        scroll.scrollTo(0)
                    } else {
                        scroll.animateScrollTo(0)
                    }
                }
            }
        }
        BackHandler(page != Page.Home) { page = Page.Home }
        Scaffold(
            modifier = Modifier.imePadding(),
            snackbarHost = { SnackbarHost(messages) },
            bottomBar = {
                if (!WindowInsets.isImeVisible) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceDim) {
                        Page.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = tab == page,
                                onClick = {
                                    focus.clearFocus()
                                    if (tab == page) {
                                        scope.launch { scrolls.getValue(tab).animateScrollTo(0) }
                                    } else {
                                        page = tab
                                    }
                                },
                                icon = { Mark(tab.icon) },
                                label = { Text(stringResource(tab.label), fontSize = 13.sp) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 620.dp).fillMaxSize()) {
                    Header(page, { showTheme = true }, { showHelp = true })
                    Crossfade(page, label = "Pages") { current ->
                        holder.SaveableStateProvider(current.name) {
                            PageBody(scrolls.getValue(current)) {
                                when (current) {
                                    Page.Home -> Home(model) { showHelp = true }
                                    Page.Rules -> Rules(model)
                                    Page.Logs -> Diagnostics(model)
                                }
                            }
                        }
                    }
                }
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        if (showHelp) Help { showHelp = false }
        if (showTheme) Choices(
            R.string.appearance, Appearance.entries.map { it.label },
            model.appearance.ordinal, { showTheme = false },
        ) { model.changeAppearance(Appearance.entries[it]) }
    }
}

@Composable
private fun StatusBarTapEffect(onTap: () -> Unit) {
    val activity = LocalActivity.current ?: return
    val dispatchTap by rememberUpdatedState(onTap)
    LifecycleResumeEffect(activity) {
        val resumedAt = SystemClock.uptimeMillis()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != JellyConfig.ACTION_STATUS_BAR_TAP ||
                    intent.`package` != activity.packageName ||
                    !activity.hasWindowFocus() ||
                    intent.getIntExtra(JellyConfig.EXTRA_DISPLAY_ID, -1) != activity.display?.displayId
                ) return
                val tapTime = intent.getLongExtra(JellyConfig.EXTRA_TAP_UPTIME, -1)
                if (tapTime >= resumedAt &&
                    SystemClock.uptimeMillis() - tapTime in 0L..JellyConfig.TAP_VALID_MS
                ) {
                    dispatchTap()
                }
            }
        }
        activity.registerReceiver(
            receiver,
            IntentFilter(JellyConfig.ACTION_STATUS_BAR_TAP),
            JellyConfig.STATUS_BAR_SERVICE_PERMISSION,
            null,
            Context.RECEIVER_EXPORTED,
        )
        onPauseOrDispose { activity.unregisterReceiver(receiver) }
    }
}

@Composable
private fun PageBody(scroll: ScrollState, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll)
            .padding(start = 18.dp, end = 18.dp, bottom = 12.dp),
        content = content,
    )
}

@Composable
private fun Header(page: Page, appearance: () -> Unit, help: () -> Unit) {
    val home = page == Page.Home
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = if (home) 12.dp else 22.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (home) {
            Icon(
                painterResource(R.drawable.jelly_foreground), contentDescription = null,
                modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            stringResource(page.title), Modifier.semantics { heading() },
            fontSize = if (home) 31.sp else 28.sp, lineHeight = 40.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = if (home) (-1).sp else 0.sp,
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = appearance) { Mark(Glyph.Theme, label = stringResource(R.string.appearance)) }
        IconButton(onClick = help) { Mark(Glyph.Help, label = stringResource(R.string.help)) }
    }
}

@Composable
private fun Help(dismiss: () -> Unit) {
    Sheet(stringResource(R.string.help), dismiss) {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleMedium)
        listOf(R.string.setup_1, R.string.setup_2, R.string.setup_3, R.string.setup_4).forEachIndexed { i, id ->
            Row(Modifier.padding(top = 14.dp)) {
                Text("${i + 1}.", Modifier.width(25.dp), color = MaterialTheme.colorScheme.primary)
                Text(stringResource(id), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Detail("Jelly  ${BuildConfig.VERSION_NAME}", Modifier.padding(top = 24.dp))
    }
}
