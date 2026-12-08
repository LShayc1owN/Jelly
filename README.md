# Jelly 果冻

Jelly 是一个面向国行小米 15、HyperOS 3 的 LSPosed 工具箱。轻点状态栏可让系统设置、小红书发现页、哔哩哔哩首页的受支持列表以及微信会话列表回顶。侧边按键微交互和桌面 PageControl 滑动手势仍在计划中。

0.3.0 把回顶实现拆成通用滚动引擎、Kotlin 适配器和 JSON 规则三层。普通页面优先用 JSON 扩展，只有需要理解应用私有页面状态时才增加 Kotlin 适配器。

## 构建

使用 JDK 17、Android SDK 36 和 Build Tools 36.0.0。可以在 Android Studio 打开项目，也可以用命令行构建。令 `JAVA_HOME` 指向 JDK 17，`ANDROID_HOME` 指向 Android SDK 根目录。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Debug APK 生成在 `app/build/outputs/apk/debug/app-debug.apk`。

## 安装与验证

1. 安装 Debug APK，并打开 Jelly。回顶开关默认关闭。
2. 在 LSPosed 的模块页面启用 Jelly，勾选「系统界面」和需要回顶的应用，然后重启手机。
3. 打开 Jelly 开启回顶，再进入支持的页面向下滚动。轻点状态栏后，默认用组件自带的动画回顶。系统关闭动画时直接回顶。
4. 强制回顶和防刷新默认关闭。开启「强制回到最顶」会对齐列表第一项并展开受支持的折叠页头。系统设置和小红书发现页的受支持列表先平滑回顶，再精确对齐。微信用原生列表动画回到起点。其他页面可能直接定位。部分应用无法同时保证强制对齐和滚动动画，此时 Jelly 会直接对齐。
5. 开启「避免回顶刷新」会停用回顶动画，取消受支持列表的进行中滚动，再用列表的定位接口直接回顶。手动从顶部向下拉仍可刷新。应用自身监听到顶、切换页面或后台触发的刷新仍可能发生。规则无法确认刷新风险时仍照常回顶，并记录 `REFRESH_AVOIDANCE_UNCERTAIN`。
6. 切到其他设置页面，并分别在开关关闭和应用切到后台时重测，确认没有误触发。需要撤回时，在 LSPosed 中停用 Jelly 并重启。

微信适配当前限定 8.0.72（构建 3085）的「微信」标签内的会话列表。进入聊天、切换到通讯录等其他标签时跳过。

APK 可以先手动装到手机上。连接 ADB 后也可以执行以下命令。

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -d -s LSPosedFramework LSPosed-Bridge | rg '\[Jelly\]'
```

## 回顶规则

Jelly 每次点按都会解析当前前台页面，并在下列层级中按顺序寻找可用规则。

1. 用户明确关闭的规则直接跳过。
2. 用户导入的 JSON 规则。
3. GitHub 下载并应用的 JSON 规则。
4. APK 内置 JSON 规则。
5. Kotlin 适配器。
6. 通用安全策略。
7. 没有唯一安全目标时跳过。

用户规则匹配页面但执行失败时，会自动回退到下一层。回退会记录规则 ID、来源、失败阶段和候选数量。用户规则中的 `enabled: false` 与 `disabledRuleIds` 都表示明确关闭，关闭后不会由内置或 Kotlin 规则重新接管。

「通用 App 适配」默认关闭。开启后，只有在 JSON 规则已经匹配当前页面、该应用没有 Kotlin 适配器、目标容器唯一且支持标准滚动接口时，才会尝试通用滚动。应用仍需在 LSPosed 中勾选 Jelly。

### JSON 示例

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

规则只接受 Jelly 已登记的动作和适配器。首版动作包括 `auto`、`smooth`、`direct`、`wechat.smooth_to_top` 和 `wechat.direct_to_top`。适配器包括 `settings.home`、`xiaohongshu.discover`、`bilibili.recommend` 和 `wechat.conversations`。

JSON 不能指定任意类名、方法名、签名、参数类型、类加载或 Hook。缺失 `schemaVersion`、未知枚举、错误字段类型、重复规则 ID、未知动作和未知适配器都会被拒绝。文件大小上限为 1 MB。

### 导入、更新与回滚

- 「导入 JSON」可以导入用户规则，也可以导入包含用户层和 GitHub 层的完整快照。
- 「导出 JSON」会导出当前各层规则、来源和修订号，便于备份或分享。
- GitHub 源必须是 HTTPS。下载内容只作为 JSON 数据处理，无法注入 Kotlin 代码。
- 检查更新后，新规则先进入待应用状态。确认「应用更新」后才替换当前 GitHub 层。
- 上一次 GitHub 规则和用户规则都会保留快照，可分别回滚。
- 下载、导入和写入失败时保留旧规则。写入使用临时文件替换，避免留下半份规则。
- 默认 GitHub 地址目前为空，需要用户自行填写规则源。

### 诊断

诊断只记录包名、Activity、规则 ID、来源、目标类型和数值状态，不记录聊天内容、信息流文本或截图。可在 Jelly 中导出或清空。

| 事件 | 含义 |
| --- | --- |
| `RULE_LOADED` / `RULE_REJECTED` | 规则层已加载，或某一层解析失败。 |
| `USER_RULE_FAILED` | 用户规则匹配后绑定目标或生成滚动计划失败。 |
| `FALLBACK_TO_BUILTIN` | 前面的规则失败后，已选择下一层规则。 |
| `TARGET_NONE` / `TARGET_AMBIGUOUS` | 没有目标，或存在多个候选。 |
| `ACTION_UNSUPPORTED` | 目标不支持规则登记的动作。 |
| `REFRESH_AVOIDANCE_UNCERTAIN` | 无法保证当前规则不会触发刷新。 |
| `SCROLL_STARTED` / `SCROLL_FINISHED` / `SCROLL_SKIPPED` | 滚动已发起、已完成或已跳过。 |

## ROM 适配

SystemUI 回调只观察原有触摸分发。SystemUI 向受支持的应用发送定向事件。设置进程在后台读取 Jelly 的开关，从而兼容覆盖安装后仍在运行的旧版 Hook。其他受支持应用从 SystemUI 收到回顶选项。应用只处理前台首页窗口收到的事件。

国行小米 15（dada）的 `OS3.0.7.0.WOCCNXM` 由系统将超级岛输入分发给独立的 `DynamicIslandWindow`。Jelly 只观察普通状态栏窗口收到的触摸。已在这版固件和 LSPosed v2.2.1 上验证从桌面和系统设置入口打开的首页。其他构建继续读取原生状态，确认超级岛未活动时才允许回顶。识别不到状态栏入口、岛状态或设置首页列表时，跳过回顶。

| 日志 | 含义 |
| --- | --- |
| `INJECTED` | 对应进程已加载 Jelly。重启后打开设置仍缺少某个进程的日志时，可先核对其 LSPosed 作用域。 |
| `STATUS_BAR_ENTRY_NOT_FOUND` / `STATUS_BAR_VIEW_NOT_FOUND` | 需要核对当前固件的状态栏分发方法或视图类。 |
| `ISLAND_USES_SEPARATE_INPUT_WINDOW` | 当前 ROM 的超级岛与状态栏输入分开。 |
| `ISLAND_STATE_BOUND` | 已找到超级岛状态来源。 |
| `ISLAND_STATE_NOT_BOUND` / `ISLAND_ACTIVE_REGION_UNVERIFIED` | 原型缺少可确认的超级岛状态或活动输入边界。 |
| `HOME_RESOLVED` / `LIST_FOUND` | 已解析当前应用的首页组件或列表。 |
| `LIST_NOT_FOUND` | 当前首页布局没有可唯一识别的纵向列表。 |
| `STATUS_BAR_TAP_DETECTED` / `TAP_RECEIVED` / `SCROLL_TO_TOP_STARTED` | 分别记录识别到点按、收到回顶请求和发起滚动。 |

日志按阶段在每个进程里首次出现时写入。

## 当前验证状态

规则引擎、四个 Kotlin 适配器、JSON 导入导出、GitHub 待应用更新、回滚和诊断的代码已经完成，并已通过本地单元测试与 Lint。0.3.0 的新架构尚未在小米 15 上完成完整真机回归。SystemUI、小红书、哔哩哔哩、微信和自定义 JSON 规则都需要在设备可连接后复测。
