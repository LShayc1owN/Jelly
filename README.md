# Jelly

Jelly 是一个基于 LSPosed 的 Android 系统交互工具箱。当前提供轻点状态栏回顶，并通过 JSON 规则扩展适配范围。

> [!NOTE]
> 当前版本为 `0.3.0`，仅在小米 15（`dada`，HyperOS 3）上做过真机验证。其他设备或系统版本可能可用，但未经验证。

## 界面预览

<p>
  <img src="docs/screenshots/home.png" width="24%" alt="系统功能与回顶设置">
  <img src="docs/screenshots/dark.png" width="24%" alt="深色模式">
  <img src="docs/screenshots/rules.png" width="24%" alt="回顶规则">
  <img src="docs/screenshots/diagnostics.png" width="24%" alt="诊断日志">
</p>

界面使用 Jetpack Compose 和 Material 3，默认跟随系统外观。点右上角的外观图标可切换浅色和深色，点问号可查看 LSPosed 设置步骤。

## 功能

| 功能 | 状态 |
| --- | --- |
| 轻点状态栏回顶 | 可用 |
| JSON 规则导入、导出和在线更新 | 可用 |
| 用户规则与在线规则回滚 | 可用 |
| 诊断日志导出与清空 | 可用 |
| 侧键反馈 | 计划中 |
| 桌面手势（滑动分页指示器） | 计划中 |

### 内置适配

| 应用 | 页面 | 说明 |
| --- | --- | --- |
| 系统设置 | 首页 | 回到列表顶部并展开受支持的折叠页头 |
| 小红书 | 发现页 | 回到信息流顶部 |
| 哔哩哔哩 | 首页推荐 | 回到推荐列表顶部 |
| 微信 | 「微信」标签会话列表 | 仅支持 8.0.72（构建 3085） |

系统设置只处理首页。微信进入聊天或切换到其他标签后不会触发回顶。

## 环境要求

| 项目 | 要求 |
| --- | --- |
| Android | 15 及以上（`minSdk 35`） |
| 框架 | LSPosed，API 82 及以上 |
| JDK | 17 |
| Android SDK | 36 |
| Build Tools | 36.0.0 |

构建前需正确配置 `JAVA_HOME` 和 `ANDROID_HOME`。

## 构建

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 安装

1. 安装 APK。
2. 在 LSPosed 中启用 Jelly。
3. 勾选「系统界面」以及需要回顶的应用。
4. 重启设备。
5. 打开 Jelly，在「功能」页的「系统功能」中开启「轻点回顶」。开关只表示已保存的设置，实际生效还需要完成 LSPosed 配置。

LSPosed 作用域中预置了以下包名：

| 应用 | 包名 |
| --- | --- |
| 系统界面 | `com.android.systemui` |
| 系统设置 | `com.android.settings` |
| 小红书 | `com.xingin.xhs` |
| 哔哩哔哩 | `tv.danmaku.bili` |
| 微信 | `com.tencent.mm` |

使用 ADB 安装和查看日志：

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -d -s LSPosedFramework LSPosed-Bridge | rg '\[Jelly\]'
```

## 使用

进入受支持页面并向下滚动，轻点状态栏即可回顶。规则和设置在下一次点按时生效。
在 Jelly 内轻点状态栏也会让当前页签回顶，沿用同一个「轻点回顶」开关。LSPosed 作用域中勾选「系统界面」即可使用此手势。

| 设置 | 默认值 | 作用 |
| --- | --- | --- |
| 轻点回顶 | 关闭 | 轻点状态栏回到页面顶部 |
| 强制回到最顶 | 关闭 | 对齐列表首项，并展开受支持的折叠页头 |
| 避免回顶刷新 | 关闭 | 停用回顶动画，直接定位到顶部 |
| 通用适配 | 关闭 | 专用适配不可用时，尝试唯一的标准滚动容器 |
| 顶部范围 | 整个页面 | 选择处理整个页面，或仅滚动当前容器 |

### 行为说明

- 系统关闭动画时，Jelly 直接回顶。
- 「强制回到最顶」无法同时保证动画和对齐时，会直接对齐。
- 「避免回顶刷新」不能阻止应用自身监听到顶、切换页面或后台触发的刷新。
- 规则无法确认刷新风险时仍会回顶，并记录 `REFRESH_AVOIDANCE_UNCERTAIN`。
- 「通用适配」只对已勾选 LSPosed 作用域、存在匹配规则且目标唯一的应用生效。

## 规则

每次点按状态栏时，Jelly 按以下顺序解析规则：

1. 跳过用户明确关闭的规则。
2. 用户导入的 JSON 规则。
3. GitHub 下载并应用的 JSON 规则。
4. APK 内置 JSON 规则。
5. Kotlin 适配器。
6. 通用滚动策略。
7. 没有唯一安全目标时跳过。

匹配成功的规则执行失败时，会回退到下一层并记录失败阶段。明确关闭的规则不会由后续层级接管。

### JSON 结构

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
        "classNames": ["example.app.FeedRecyclerView"],
        "resourceIds": ["feed"],
        "ancestorClasses": ["androidx.viewpager.widget.ViewPager"],
        "requireVisible": true
      },
      "targetSelector": {
        "classNames": ["example.app.FeedRecyclerView"],
        "resourceIds": ["feed"],
        "ancestorClasses": ["androidx.viewpager.widget.ViewPager"],
        "minVisibleWidthFraction": 0.75,
        "minVisibleHeightFraction": 0.33
      },
      "topMode": "container_top",
      "scrollAction": {
        "actionId": "smooth",
        "position": 0,
        "offset": 0,
        "durationMs": 300,
        "stopFling": true,
        "stopNestedNonTouch": true,
        "finalAlign": true
      },
      "animationEnabled": true,
      "animationDurationMs": 300,
      "refreshAvoidance": "best_effort",
      "fallbackPolicy": "next_rule"
    }
  ]
}
```

### 可用值

| 类型 | 可用值 |
| --- | --- |
| `topMode` | `page_logical_top`、`container_top` |
| `actionId` | `auto`、`smooth`、`direct`、`wechat.smooth_to_top`、`wechat.direct_to_top` |
| `adapterId` | `settings.home`、`xiaohongshu.discover`、`bilibili.recommend`、`wechat.conversations` |
| `refreshAvoidance` | `best_effort`、`safe_direct` |
| `fallbackPolicy` | `next_rule`、`skip` |

### 限制

- 规则文件不得超过 1 MB。
- JSON 只能选择 Jelly 已登记的动作和适配器，不能指定任意类名、方法名、签名、参数类型、类加载或 Hook。
- 缺少 `schemaVersion`、使用未知枚举或错误字段类型、规则 ID 重复、动作或适配器未知时，整层规则会被拒绝。

### 导入、更新与回滚

| 操作 | 说明 |
| --- | --- |
| 导入 JSON | 导入用户规则，或包含用户层和 GitHub 层的完整快照 |
| 导出 JSON | 导出各层规则、来源和修订号 |
| 检查更新 | 下载 HTTPS 规则源，保存为待应用状态 |
| 应用更新 | 确认后替换当前 GitHub 层 |
| 回滚 GitHub 规则 | 恢复上一次 GitHub 规则快照 |
| 恢复上次用户规则 | 恢复上一次用户规则快照 |

在「规则」页点已加载的来源可查看修订号、规则 ID 和包名。在线规则源默认留空，需自行填写。检查更新后可预览变更，重开应用仍能查看待应用的版本。有备份时才显示对应的恢复操作。下载内容只作为 JSON 数据处理。下载、导入或写入失败时保留旧规则。

## 诊断

诊断日志记录包名、Activity、规则 ID、来源、目标类型和数值状态，不记录聊天内容、信息流文本或截图。「诊断」页展示最近 20 条，点按一条可查看原文。可导出全部本地记录，清空前需要确认。

| 事件 | 含义 |
| --- | --- |
| `RULE_LOADED` / `RULE_REJECTED` | 规则层已加载，或解析失败 |
| `USER_RULE_FAILED` | 用户规则绑定目标或生成滚动计划失败 |
| `FALLBACK_TO_BUILTIN` | 前一层失败后已回退 |
| `TARGET_NONE` / `TARGET_AMBIGUOUS` | 没有目标，或存在多个候选 |
| `ACTION_UNSUPPORTED` | 目标不支持规则登记的动作 |
| `REFRESH_AVOIDANCE_UNCERTAIN` | 无法保证回顶不会触发刷新 |
| `SCROLL_STARTED` / `SCROLL_FINISHED` / `SCROLL_SKIPPED` | 滚动已发起、已完成或已跳过 |

### Hook 日志

| 日志 | 含义 |
| --- | --- |
| `INJECTED` | 进程已加载 Jelly |
| `HOOK_READY` / `LIFECYCLE_READY` / `PAGE_LISTENING` | Hook 已安装，页面生命周期已开始监听 |
| `STATUS_BAR_ENTRY_NOT_FOUND` / `STATUS_BAR_VIEW_NOT_FOUND` | 未找到当前固件的状态栏入口或视图 |
| `ISLAND_USES_SEPARATE_INPUT_WINDOW` | 超级岛使用独立输入窗口 |
| `ISLAND_STATE_BOUND` / `ISLAND_STATE_NOT_BOUND` | 是否找到超级岛状态来源 |
| `ISLAND_ACTIVE_REGION_UNVERIFIED` | 无法确认超级岛的活动输入边界 |
| `STATUS_BAR_TAP_DETECTED` / `TAP_RECEIVED` | 已识别点按，目标进程已收到请求 |
| `TARGET_FOUND` / `TARGET_NONE` | 页面探测是否找到唯一目标 |
| `HOOK_INSTALL_FAILED` / `ATTACH_FAILED` / `RECEIVER_FAILED` | Hook 安装或事件接收失败 |

缺少某个进程的 `INJECTED` 日志时，先核对其 LSPosed 作用域。

## ROM 适配

SystemUI 只观察原有触摸分发，再向目标应用发送定向事件。应用只处理前台且有焦点的窗口。

小米 15 的 `OS3.0.7.0.WOCCNXM` 将超级岛输入分发给独立的 `DynamicIslandWindow`，Jelly 只观察普通状态栏窗口。其他构建会读取超级岛状态，仅在其未活动时允许回顶。无法识别状态栏入口、超级岛状态或目标列表时直接跳过。

## 验证状态

- 规则引擎、四个 Kotlin 适配器、JSON 导入导出、在线更新、回滚和诊断已实现。
- 本地单元测试与 Lint 已通过。
- `0.3.0` 新架构尚未完成完整真机回归。
- 已在小米 15 的 `OS3.0.7.0.WOCCNXM` 和 LSPosed v2.2.1 上验证从桌面、系统设置入口打开的首页。
- SystemUI、小红书、哔哩哔哩、微信和自定义 JSON 规则仍需完整复测。
