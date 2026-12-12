<p align="center">
  <img src="https://cdn.jsdelivr.net/gh/LShayc1owN/Jelly@160409a535a79ea88d5af75a7b6258603eea0591/docs/assets/icon.png" width="112" height="112" alt="Jelly app icon">
</p>

<h1 align="center">Jelly</h1>

<p align="center">An LSPosed toolbox for Android system interactions</p>

<p align="center">
  <a href="README.md">简体中文</a> · English
</p>

> [!NOTE]
> Development is progressing slowly, and **only Debug builds are currently published**. Future versions will take more time. Thank you for your patience and understanding.

Jelly currently lets you tap the status bar to scroll to the top, with JSON rules for extending page support. The project targets Android devices. The Xiaomi 15 is currently the only device available for physical testing.

## Screenshots

<p align="center">
  <img src="https://cdn.jsdelivr.net/gh/LShayc1owN/Jelly@160409a535a79ea88d5af75a7b6258603eea0591/docs/screenshots/home.png" width="24%" alt="System features and scroll-to-top settings">
  <img src="https://cdn.jsdelivr.net/gh/LShayc1owN/Jelly@160409a535a79ea88d5af75a7b6258603eea0591/docs/screenshots/dark.png" width="24%" alt="Dark mode">
  <img src="https://cdn.jsdelivr.net/gh/LShayc1owN/Jelly@160409a535a79ea88d5af75a7b6258603eea0591/docs/screenshots/rules.png" width="24%" alt="Scroll-to-top rules">
  <img src="https://cdn.jsdelivr.net/gh/LShayc1owN/Jelly@160409a535a79ea88d5af75a7b6258603eea0591/docs/screenshots/diagnostics.png" width="24%" alt="Diagnostics">
</p>

The interface uses Jetpack Compose and Material 3. It follows the system appearance by default and supports manually switching between light and dark modes.

## Features

| Feature | Current status |
| --- | --- |
| Tap status bar to scroll to top | Implemented, with forced alignment, refresh avoidance, and top-scope options |
| JSON rule management | Import, export, online updates, change previews, and rollback |
| Diagnostics | View, export, and clear logs |
| Side-button feedback | Planned |
| Launcher gestures | Planned, swipe the page indicator to switch pages |

### Built-in page support

| App | Page | Scope |
| --- | --- | --- |
| System Settings | Home | The main list and supported collapsible headers |
| Xiaohongshu | Discover | Supported feed lists |
| Bilibili | Home recommendations | Supported recommendation lists |
| WeChat | Chats tab | Conversation list, version 8.0.72 (build 3085) only |
| Jelly | Current tab | Uses the same tap-to-top toggle |

Settings subpages, WeChat conversations, and other WeChat tabs are skipped. JSON rules can extend support to other apps, which must also be selected in the LSPosed scope.

## Compatibility and testing

| Item | Current status |
| --- | --- |
| Android requirement | Android 15 or later (`minSdk 35`) |
| Framework requirement | An LSPosed environment supporting Xposed API 82 |
| Physical test devices | Xiaomi 15, China model (`dada`) |
| Tested system and framework combination | HyperOS 3, `OS3.0.7.0.WOCCNXM`, LSPosed v2.2.1 |
| Current code version | `0.3.0` |

Previous device checks covered the Settings home page opened from the launcher and the system entry point. Full device regression testing of SystemUI, app adapters, and custom rules after the `0.3.0` rule-engine refactor is still pending. Compatibility with other devices and system versions remains unverified.

The status-bar hook checks system entry points and Dynamic Island state. The tested firmware uses a separate input window for Dynamic Island. Other builds must allow Jelly to confirm that it is inactive. Scrolling is skipped when the required state or a unique scroll target cannot be determined.

## Installation and use

All currently published APKs are Debug builds. Downloads are available on the project releases page. [Releases](https://github.com/LShayc1owN/Jelly/releases)

1. Install the APK and enable Jelly in LSPosed.
2. Select **System UI** and the apps you want to use, then restart the device.
3. Open Jelly and enable **轻点回顶** (Tap to top) under **功能 → 系统功能** (Features → System features).
4. Scroll down on a supported page, then tap the status bar.

For Jelly's own tabs, selecting System UI is sufficient. The toggle reflects the saved preference. LSPosed configuration is also required for the feature to work. Rule and setting changes take effect on the next tap.

### Scroll-to-top options

| Setting | Default | Behavior |
| --- | --- | --- |
| Tap to top | Off | Master toggle |
| Force to the very top | Off | Aligns the first item and handles supported collapsible headers according to the selected scope |
| Avoid refresh on return | Off | Disables the return animation, stops supported lists, and jumps directly to the top |
| Generic adaptation | Off | Tries a standard scroll container as a fallback when its requirements are met |
| Top scope | Entire page | Returns to the logical page top or scrolls only the current container |

Scrolling is immediate when system animations are disabled. Forced alignment also jumps directly when it cannot preserve animation. Refresh avoidance preserves manual pull-to-refresh. Apps may still refresh when reaching the top, changing pages, or running background tasks. Jelly logs `REFRESH_AVOIDANCE_UNCERTAIN` when refresh behavior cannot be confirmed.

## Rule management

Rules are resolved in this order — **user JSON → applied online JSON → built-in JSON → Kotlin adapters → generic fallback**. If target binding or scroll planning fails, Jelly tries the next candidate by default. `fallbackPolicy: "skip"` stops fallback.

A user rule with `enabled: false`, or a matching rule listed in `disabledRuleIds`, explicitly disables handling for that page and stops resolution. Generic adaptation requires a matching JSON rule, an app without a Kotlin adapter, and a uniquely identifiable standard scroll container.

| Operation | Behavior |
| --- | --- |
| Import / export JSON | Supports user rules and full snapshots containing rule layers |
| Check for updates | Downloads rules over HTTPS, previews changes, and saves a pending version |
| Apply update | Replaces the current online rule layer after confirmation |
| Roll back | Restores the previous user-rule or online-rule snapshot separately |

The online source is empty by default. Enter an HTTPS URL that returns JSON directly. Pending updates survive app restarts, and restore actions appear when a backup exists. Failed downloads, imports, or writes preserve the previous rules.

### JSON rules

Rules use `schemaVersion: 1`, with a **1 MB** file limit. View class names, resource IDs, and ancestor classes match pages and identify containers. Scroll actions and adapters must be registered in Jelly. JSON is processed as data.

<details>
<summary>View an example rule</summary>

Replace the example package name, Activity, and resource ID with the actual values for the target page.

```json
{
  "schemaVersion": 1,
  "revision": "example-1",
  "disabledRuleIds": [],
  "rules": [
    {
      "id": "example.feed",
      "enabled": true,
      "packageNames": ["example.app"],
      "activityNames": ["example.app.MainActivity"],
      "viewConditions": {
        "resourceIds": ["feed"],
        "requireVisible": true
      },
      "targetSelector": {
        "classNames": ["androidx.recyclerview.widget.RecyclerView"],
        "resourceIds": ["feed"]
      },
      "topMode": "container_top",
      "scrollAction": {
        "actionId": "smooth",
        "position": 0
      },
      "refreshAvoidance": "best_effort",
      "fallbackPolicy": "next_rule"
    }
  ]
}
```

</details>

| Field | Accepted values |
| --- | --- |
| `topMode` | `page_logical_top`, `container_top` |
| `scrollAction.actionId` | `auto`, `smooth`, `direct`, `wechat.smooth_to_top`, `wechat.direct_to_top` |
| `adapterId` | `settings.home`, `xiaohongshu.discover`, `bilibili.recommend`, `wechat.conversations` |
| `refreshAvoidance` | `best_effort`, `safe_direct` |
| `fallbackPolicy` | `next_rule`, `skip` |

Missing schema versions, incorrect field types, unknown enum values, duplicate rule IDs, and unregistered actions or adapters cause rule validation to fail. See the built-in rules and model definitions for the full configuration. [Built-in rules](app/src/main/assets/rules/builtin.json) · [Rule models](app/src/main/java/dev/jelly/toolbox/rules/RuleModels.kt)

## Diagnostics and feedback

The Diagnostics tab shows the latest 20 entries. Tap an entry to view its raw text. You can also export all local records or clear the log. Records contain package names, Activities, rule sources, and target states. Chat content, feed text, and screenshots are excluded.

| Event | Meaning |
| --- | --- |
| `INJECTED` | Jelly has loaded in the process |
| `STATUS_BAR_TAP_DETECTED` / `TAP_RECEIVED` | Status-bar tap detected / target process received the request |
| `RULE_REJECTED` / `USER_RULE_FAILED` | Rule parsing failed / user-rule target binding or scroll planning failed |
| `TARGET_NONE` / `TARGET_AMBIGUOUS` | No target found / multiple candidates found |
| `SCROLL_STARTED` / `SCROLL_FINISHED` / `SCROLL_SKIPPED` | Scroll started / completed / skipped |
| `ISLAND_STATE_NOT_BOUND` / `ISLAND_ACTIVE_REGION_UNVERIFIED` | Dynamic Island state or active input boundary could not be confirmed |

Hook logs are also available through ADB. If `INJECTED` is missing, check the LSPosed scope for that process.

```sh
adb logcat -d -s LSPosedFramework LSPosed-Bridge | rg '\[Jelly\]'
```

When reporting an issue, include the device model, system version, LSPosed version, target app version, reproduction steps, and diagnostic logs. [Issues](https://github.com/LShayc1owN/Jelly/issues)

## Building locally

Use **JDK 17, Android SDK 36, and Build Tools 36.0.0**, with `JAVA_HOME` and the Android SDK path configured.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug
```

The Debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## License

Jelly is licensed under the **GNU General Public License v3.0** (`GPL-3.0-only`). See the license file for the full terms. [LICENSE](LICENSE)
