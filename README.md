<p align="center">
  <img src="https://cdn.jsdelivr.net/gh/LShayc1owN/Jelly@160409a535a79ea88d5af75a7b6258603eea0591/docs/assets/icon.png" width="112" height="112" alt="Jelly 应用图标">
</p>

<h1 align="center">Jelly</h1>

<p align="center">基于 LSPosed 的 Android 系统交互工具箱</p>

<p align="center">
  简体中文 · <a href="README.en.md">English</a>
</p>

> [!NOTE]
> 项目开发进度较慢，目前仅发布 **Debug 版本**。后续版本还需要一些时间，辛苦大家耐心等待，感谢理解与谅解。

Jelly 当前提供轻点状态栏回顶，并通过 JSON 规则扩展页面适配。项目面向 Android 设备，目前唯一的真机测试设备是小米 15。

## 界面预览

<p align="center">
  <img src="https://cdn.jsdelivr.net/gh/LShayc1owN/Jelly@160409a535a79ea88d5af75a7b6258603eea0591/docs/screenshots/home.png" width="24%" alt="系统功能与回顶设置">
  <img src="https://cdn.jsdelivr.net/gh/LShayc1owN/Jelly@160409a535a79ea88d5af75a7b6258603eea0591/docs/screenshots/dark.png" width="24%" alt="深色模式">
  <img src="https://cdn.jsdelivr.net/gh/LShayc1owN/Jelly@160409a535a79ea88d5af75a7b6258603eea0591/docs/screenshots/rules.png" width="24%" alt="回顶规则">
  <img src="https://cdn.jsdelivr.net/gh/LShayc1owN/Jelly@160409a535a79ea88d5af75a7b6258603eea0591/docs/screenshots/diagnostics.png" width="24%" alt="诊断日志">
</p>

界面基于 Jetpack Compose 和 Material 3，默认跟随系统外观，也支持手动切换浅色与深色模式。

## 功能

| 功能 | 当前状态 |
| --- | --- |
| 轻点状态栏回顶 | 已实现，支持强制对齐、避免回顶刷新和顶部范围设置 |
| JSON 规则管理 | 支持导入、导出、在线更新、变更预览与回滚 |
| 诊断日志 | 支持查看、导出与清空 |
| 侧键反馈 | 计划中 |
| 桌面手势 | 计划中，滑动分页指示器切换页面 |

### 内置页面适配

| 应用 | 页面 | 适配范围 |
| --- | --- | --- |
| 系统设置 | 首页 | 列表回顶与受支持的折叠页头 |
| 小红书 | 发现页 | 受支持的信息流列表 |
| 哔哩哔哩 | 首页推荐 | 受支持的推荐列表 |
| 微信 | 「微信」标签 | 会话列表，仅限 8.0.72（构建 3085） |
| Jelly | 当前页签 | 使用同一个「轻点回顶」开关 |

系统设置子页面、微信聊天页及其他标签页会跳过处理。其他应用可通过 JSON 规则扩展，仍需在 LSPosed 作用域中勾选。

## 兼容性与测试状态

| 项目 | 当前情况 |
| --- | --- |
| Android 要求 | Android 15 及以上（`minSdk 35`） |
| 框架要求 | 支持 Xposed API 82 的 LSPosed 环境 |
| 真机测试设备 | 国行小米 15（`dada`） |
| 已验证的系统与框架组合 | HyperOS 3，`OS3.0.7.0.WOCCNXM`，LSPosed v2.2.1 |
| 当前代码版本 | `0.3.0` |

已有真机验证覆盖从桌面和系统入口打开设置首页的场景。`0.3.0` 规则引擎重构后，SystemUI、各应用适配及自定义规则尚未完成完整真机回归。其他设备与系统版本的兼容性仍待验证。

状态栏 Hook 会检查系统入口与超级岛状态。已验证固件的超级岛使用独立输入窗口，其他构建需能确认超级岛未活动。无法确认状态或唯一滚动目标时会跳过回顶。

## 安装与使用

目前发布的 APK 均为 Debug 版本。下载入口见项目发布页。[Releases](https://github.com/LShayc1owN/Jelly/releases)

1. 安装 APK，在 LSPosed 中启用 Jelly。
2. 勾选「系统界面」和需要回顶的应用，然后重启设备。
3. 打开 Jelly，在「功能 → 系统功能」中开启「轻点回顶」。
4. 在受支持页面向下滚动后，轻点状态栏回顶。

Jelly 自身页签的回顶手势只需勾选「系统界面」。应用内开关表示已保存设置，实际生效还需完成 LSPosed 配置。规则与设置变更在下一次点按时生效。

### 回顶选项

| 设置 | 默认值 | 作用 |
| --- | --- | --- |
| 轻点回顶 | 关闭 | 回顶总开关 |
| 强制回到最顶 | 关闭 | 对齐列表首项，按顶部范围处理受支持的折叠页头 |
| 避免回顶刷新 | 关闭 | 停用回顶动画，停止受支持列表的滚动后直接定位 |
| 通用适配 | 关闭 | 在满足条件时，尝试标准滚动容器作为后备目标 |
| 顶部范围 | 整个页面 | 处理页面逻辑顶部，或仅滚动当前容器 |

系统关闭动画时会直接回顶。强制对齐无法兼顾动画时也会直接定位。「避免回顶刷新」保留手动下拉刷新，应用自身监听到顶、切换页面或后台触发的刷新仍可能发生。无法确认刷新风险时会记录 `REFRESH_AVOIDANCE_UNCERTAIN`。

## 规则管理

规则按 **用户 JSON → 已应用的在线 JSON → 内置 JSON → Kotlin 适配器 → 通用策略** 的顺序解析。目标绑定或滚动计划生成失败时，默认尝试下一条候选规则。`fallbackPolicy: "skip"` 会停止回退。

用户规则的 `enabled: false` 和 `disabledRuleIds` 表示明确禁用，匹配的页面会停止解析后续规则。通用适配仅用于已有 JSON 规则匹配、没有 Kotlin 适配器且可唯一识别标准滚动容器的应用。

| 操作 | 说明 |
| --- | --- |
| 导入 / 导出 JSON | 支持用户规则和包含规则层的完整快照 |
| 检查更新 | 从 HTTPS 地址下载规则，预览变更并保存待应用版本 |
| 应用更新 | 确认后替换当前在线规则层 |
| 回滚 | 分别恢复上一次用户规则或在线规则快照 |

在线规则源默认留空，需填写直接返回 JSON 的 HTTPS 地址。待应用版本在重开应用后保留，有备份时才显示恢复操作。下载、导入或写入失败时保留旧规则。

### JSON 规则

规则使用 `schemaVersion: 1`，文件上限为 **1 MB**。视图类名、资源 ID 和祖先类用于匹配页面与定位容器，滚动动作和适配器限于 Jelly 已登记的项目。JSON 仅作为数据处理。

<details>
<summary>查看规则示例</summary>

示例中的包名、Activity 和资源 ID 需替换为目标页面的实际值。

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

| 字段 | 可用值 |
| --- | --- |
| `topMode` | `page_logical_top`、`container_top` |
| `scrollAction.actionId` | `auto`、`smooth`、`direct`、`wechat.smooth_to_top`、`wechat.direct_to_top` |
| `adapterId` | `settings.home`、`xiaohongshu.discover`、`bilibili.recommend`、`wechat.conversations` |
| `refreshAvoidance` | `best_effort`、`safe_direct` |
| `fallbackPolicy` | `next_rule`、`skip` |

缺少版本字段、字段类型错误、未知枚举、重复规则 ID，或使用未知动作与适配器时，规则会被拒绝。完整配置可参考内置规则与模型定义。[内置规则](app/src/main/assets/rules/builtin.json) · [规则模型](app/src/main/java/dev/jelly/toolbox/rules/RuleModels.kt)

## 诊断与反馈

「诊断」页展示最近 20 条记录，点按可查看原文，也可导出全部本地记录或清空日志。记录包含包名、Activity、规则来源和目标状态，不包含聊天内容、信息流文本或截图。

| 事件 | 含义 |
| --- | --- |
| `INJECTED` | 对应进程已加载 Jelly |
| `STATUS_BAR_TAP_DETECTED` / `TAP_RECEIVED` | 已识别状态栏点按 / 目标进程已收到请求 |
| `RULE_REJECTED` / `USER_RULE_FAILED` | 规则解析 / 用户规则目标绑定或计划生成失败 |
| `TARGET_NONE` / `TARGET_AMBIGUOUS` | 未找到目标 / 存在多个候选目标 |
| `SCROLL_STARTED` / `SCROLL_FINISHED` / `SCROLL_SKIPPED` | 回顶已开始 / 已完成 / 已跳过 |
| `ISLAND_STATE_NOT_BOUND` / `ISLAND_ACTIVE_REGION_UNVERIFIED` | 无法确认超级岛状态或活动输入边界 |

可通过 ADB 读取 Hook 日志，缺少 `INJECTED` 时先检查对应进程的 LSPosed 作用域。

```sh
adb logcat -d -s LSPosedFramework LSPosed-Bridge | rg '\[Jelly\]'
```

反馈问题时请附上设备型号、系统版本、LSPosed 版本、目标应用版本、复现步骤与诊断日志。[Issues](https://github.com/LShayc1owN/Jelly/issues)

## 本地构建

需要 **JDK 17、Android SDK 36、Build Tools 36.0.0**，并配置 `JAVA_HOME` 与 Android SDK 路径。

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug
```

Debug APK 输出至 `app/build/outputs/apk/debug/app-debug.apk`。

## 开源许可

Jelly 采用 **GNU General Public License v3.0**（`GPL-3.0-only`）。完整条款见许可证文件。[LICENSE](LICENSE)
