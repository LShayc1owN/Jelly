package dev.jelly.toolbox.rules

internal const val RULE_SCHEMA_VERSION = 1

internal enum class RuleSource(val priority: Int) {
    USER(0),
    GITHUB(1),
    BUILTIN(2),
    KOTLIN(3),
    GENERIC(4),
}

internal enum class TopMode {
    PAGE_LOGICAL_TOP,
    CONTAINER_TOP,
}

internal enum class RefreshAvoidance {
    BEST_EFFORT,
    SAFE_DIRECT,
}

internal enum class FallbackPolicy {
    NEXT_RULE,
    SKIP,
}

internal object RuleActionIds {
    const val AUTO = "auto"
    const val SMOOTH = "smooth"
    const val DIRECT = "direct"
    const val WECHAT_SMOOTH_TO_TOP = "wechat.smooth_to_top"
    const val WECHAT_DIRECT_TO_TOP = "wechat.direct_to_top"

    val all: Set<String> = setOf(
        AUTO,
        SMOOTH,
        DIRECT,
        WECHAT_SMOOTH_TO_TOP,
        WECHAT_DIRECT_TO_TOP,
    )
}

internal object RuleAdapterIds {
    const val SETTINGS = "settings.home"
    const val XIAOHONGSHU = "xiaohongshu.discover"
    const val BILIBILI = "bilibili.recommend"
    const val WECHAT = "wechat.conversations"

    val all: Set<String> = setOf(SETTINGS, XIAOHONGSHU, BILIBILI, WECHAT)
}

/**
 * A method action is registered by Jelly itself. JSON can select the action id,
 * but cannot provide an owner class, method name, signature, or argument type.
 */
internal data class RegisteredAction(
    val id: String,
    val ownerClassName: String? = null,
    val methodName: String? = null,
    val parameterTypes: List<String> = emptyList(),
    val argumentNames: List<String> = emptyList(),
)

internal object RuleActionRegistry {
    val actions: Map<String, RegisteredAction> = listOf(
        RegisteredAction(RuleActionIds.AUTO),
        RegisteredAction(RuleActionIds.SMOOTH),
        RegisteredAction(RuleActionIds.DIRECT),
        RegisteredAction(
            id = RuleActionIds.WECHAT_SMOOTH_TO_TOP,
            ownerClassName = "com.tencent.mm.ui.conversation.ConversationListView",
            methodName = "p",
            parameterTypes = listOf("int", "int", "int"),
            argumentNames = listOf("position", "offset", "durationMs"),
        ),
        RegisteredAction(
            id = RuleActionIds.WECHAT_DIRECT_TO_TOP,
            ownerClassName = "com.tencent.mm.ui.conversation.ConversationListView",
            methodName = "setSelection",
            parameterTypes = listOf("int"),
            argumentNames = listOf("position"),
        ),
    ).associateBy { it.id }

    fun isKnown(id: String): Boolean = actions.containsKey(id)
}

internal data class ViewCondition(
    val classNames: List<String> = emptyList(),
    val resourceIds: List<String> = emptyList(),
    val ancestorClasses: List<String> = emptyList(),
    val requireVisible: Boolean = true,
) {
    fun isEmpty(): Boolean =
        classNames.isEmpty() && resourceIds.isEmpty() && ancestorClasses.isEmpty()

    fun matches(view: ViewDescriptor): Boolean {
        if (requireVisible && !view.visible) return false
        if (classNames.isNotEmpty() && classNames.none { it in view.classNames }) return false
        if (resourceIds.isNotEmpty() && view.resourceIdName !in resourceIds) return false
        if (ancestorClasses.isNotEmpty() &&
            ancestorClasses.none { it in view.ancestorClassNames }
        ) return false
        return true
    }
}

internal data class TargetSelectorSpec(
    val classNames: List<String> = emptyList(),
    val resourceIds: List<String> = emptyList(),
    val ancestorClasses: List<String> = emptyList(),
    val minVisibleWidthFraction: Float = 0f,
    val minVisibleHeightFraction: Float = 0f,
) {
    fun isEmpty(): Boolean =
        classNames.isEmpty() &&
            resourceIds.isEmpty() &&
            ancestorClasses.isEmpty() &&
            minVisibleWidthFraction <= 0f &&
            minVisibleHeightFraction <= 0f

    fun matches(view: ViewDescriptor): Boolean {
        if (!view.visible || view.containerKind == ContainerKind.UNSUPPORTED) return false
        if (!view.verticallyScrollable) return false
        if (classNames.isNotEmpty() && classNames.none { it in view.classNames }) return false
        if (resourceIds.isNotEmpty() && view.resourceIdName !in resourceIds) return false
        if (ancestorClasses.isNotEmpty() &&
            ancestorClasses.none { it in view.ancestorClassNames }
        ) return false
        if (view.visibleWidthFraction < minVisibleWidthFraction) return false
        if (view.visibleHeightFraction < minVisibleHeightFraction) return false
        return true
    }
}

internal data class ScrollActionSpec(
    val actionId: String = RuleActionIds.AUTO,
    val position: Int = 0,
    val offset: Int = 0,
    val durationMs: Int = 300,
    val stopFling: Boolean = true,
    val stopNestedNonTouch: Boolean = true,
    val finalAlign: Boolean = true,
)

internal data class JellyRule(
    val id: String,
    val enabled: Boolean = true,
    val packageNames: List<String>,
    val minVersionCode: Long? = null,
    val maxVersionCode: Long? = null,
    val activityNames: List<String> = emptyList(),
    val viewConditions: ViewCondition = ViewCondition(),
    val targetSelector: TargetSelectorSpec = TargetSelectorSpec(),
    val adapterId: String? = null,
    val topMode: TopMode? = null,
    val scrollAction: ScrollActionSpec = ScrollActionSpec(),
    val animationEnabled: Boolean = true,
    val animationDurationMs: Int = 300,
    val refreshAvoidance: RefreshAvoidance = RefreshAvoidance.BEST_EFFORT,
    val fallbackPolicy: FallbackPolicy = FallbackPolicy.NEXT_RULE,
) {
    fun matches(page: RulePage): Boolean {
        if (page.identity.packageName !in packageNames) return false
        if (minVersionCode != null && page.identity.versionCode < minVersionCode) return false
        if (maxVersionCode != null && page.identity.versionCode > maxVersionCode) return false
        if (activityNames.isNotEmpty() &&
            page.identity.activityName !in activityNames
        ) return false
        if (viewConditions.isEmpty()) return true
        return page.views.any(viewConditions::matches)
    }
}

internal data class PageIdentity(
    val packageName: String,
    val activityName: String,
    val versionCode: Long,
)

internal data class ViewDescriptor(
    val className: String,
    val classNames: List<String>,
    val resourceIdName: String?,
    val ancestorClassNames: List<String>,
    val visible: Boolean,
    val containerKind: ContainerKind,
    val verticallyScrollable: Boolean,
    val canScrollUp: Boolean,
    val visibleWidthFraction: Float,
    val visibleHeightFraction: Float,
)

internal enum class ContainerKind {
    RECYCLER_VIEW,
    LIST_VIEW,
    SCROLL_VIEW,
    NESTED_SCROLL_VIEW,
    MIUI_NESTED_SCROLL_VIEW,
    UNSUPPORTED,
}

internal object ContainerKinds {
    const val RECYCLER_VIEW = "androidx.recyclerview.widget.RecyclerView"
    const val LIST_VIEW = "android.widget.AbsListView"
    const val SCROLL_VIEW = "android.widget.ScrollView"
    const val NESTED_SCROLL_VIEW = "androidx.core.widget.NestedScrollView"
    const val MIUI_NESTED_SCROLL_VIEW = "miuix.core.widget.NestedScrollView"

    fun fromClassNames(classNames: List<String>): ContainerKind = when {
        MIUI_NESTED_SCROLL_VIEW in classNames -> ContainerKind.MIUI_NESTED_SCROLL_VIEW
        NESTED_SCROLL_VIEW in classNames -> ContainerKind.NESTED_SCROLL_VIEW
        RECYCLER_VIEW in classNames -> ContainerKind.RECYCLER_VIEW
        LIST_VIEW in classNames -> ContainerKind.LIST_VIEW
        SCROLL_VIEW in classNames -> ContainerKind.SCROLL_VIEW
        else -> ContainerKind.UNSUPPORTED
    }
}

internal data class RulePage(
    val identity: PageIdentity,
    val views: List<ViewDescriptor>,
)

internal data class RuleDocument(
    val schemaVersion: Int,
    val revision: String = "0",
    val rules: List<JellyRule>,
    val disabledRuleIds: Set<String> = emptySet(),
) {
    fun toJson(): String = Json.write(toValue())

    fun toValue(): JsonValue.Obj = jsonObject {
        put("schemaVersion", JsonValue.Num(schemaVersion.toDouble()))
        put("revision", JsonValue.Str(revision))
        put("disabledRuleIds", jsonStrings(disabledRuleIds))
        put("rules", JsonValue.Arr(rules.map { it.toValue() }))
    }
}

internal data class RuleLayer(
    val source: RuleSource,
    val revision: String = "0",
    val rules: List<JellyRule>,
)

internal data class LayeredRuleSet(
    val schemaVersion: Int = RULE_SCHEMA_VERSION,
    val disabledRuleIds: Set<String> = emptySet(),
    val layers: List<RuleLayer> = emptyList(),
) {
    fun toJson(): String = Json.write(toValue())

    fun toValue(): JsonValue.Obj = jsonObject {
        put("schemaVersion", JsonValue.Num(schemaVersion.toDouble()))
        put("disabledRuleIds", jsonStrings(disabledRuleIds))
        put("layers", JsonValue.Arr(layers.map { layer ->
            jsonObject {
                put("source", JsonValue.Str(layer.source.name.lowercase()))
                put("revision", JsonValue.Str(layer.revision))
                put("rules", JsonValue.Arr(layer.rules.map { it.toValue() }))
            }
        }))
    }

    companion object {
        fun parse(json: String): LayeredRuleSet {
            val root = Json.parseObject(json)
            val schemaVersion = root.requiredSchemaVersion()
            require(schemaVersion == RULE_SCHEMA_VERSION) { "Unsupported rule schema $schemaVersion" }
            val layers = mutableListOf<RuleLayer>()
            val layerArray = root.arr("layers")
            if (layerArray != null) {
                layerArray.values.forEach { value ->
                    val layer = value as? JsonValue.Obj
                        ?: throw IllegalArgumentException("layer must be an object")
                    val source = parseSource(layer.optionalString("source").orEmpty())
                    layers += RuleLayer(
                        source,
                        layer.optionalString("revision")?.takeIf { it.isNotBlank() } ?: "0",
                        parseRules(layer.requiredArray("rules")),
                    )
                }
            } else {
                layers += RuleLayer(
                    RuleSource.USER,
                    root.optionalString("revision")?.takeIf { it.isNotBlank() } ?: "0",
                    parseRules(root.requiredArray("rules")),
                )
            }
            val result = LayeredRuleSet(
                schemaVersion,
                root.optionalStrings("disabledRuleIds").toSet(),
                layers,
            )
            validateLayered(result)
            return result
        }
    }
}

internal fun parseRuleDocument(json: String): RuleDocument {
    val root = Json.parseObject(json)
    val schemaVersion = root.requiredSchemaVersion()
    require(schemaVersion == RULE_SCHEMA_VERSION) { "Unsupported rule schema $schemaVersion" }
    val rulesArray = root.arr("rules")
        ?: throw IllegalArgumentException("rules must be an array")
    val document = RuleDocument(
        schemaVersion = schemaVersion,
        revision = root.optionalString("revision")?.takeIf { it.isNotBlank() } ?: "0",
        rules = parseRules(rulesArray),
        disabledRuleIds = root.optionalStrings("disabledRuleIds").toSet(),
    )
    validateRules(document)
    return document
}

internal fun validateRules(document: RuleDocument) {
    require(document.schemaVersion == RULE_SCHEMA_VERSION)
    require(document.revision.length <= 120) { "revision is too long" }
    require(document.rules.map { it.id }.distinct().size == document.rules.size) {
        "duplicate rule id"
    }
    document.rules.forEach(::validateRule)
}

internal fun validateLayered(ruleSet: LayeredRuleSet) {
    require(ruleSet.schemaVersion == RULE_SCHEMA_VERSION)
    require(ruleSet.layers.map { it.source }.distinct().size == ruleSet.layers.size) {
        "duplicate rule layer"
    }
    ruleSet.layers.forEach { layer ->
        require(layer.revision.length <= 120) { "revision is too long" }
        require(layer.rules.map { it.id }.distinct().size == layer.rules.size) {
            "duplicate rule id in ${layer.source}"
        }
        layer.rules.forEach(::validateRule)
    }
}

private fun validateRule(rule: JellyRule) {
    require(rule.id.matches(RULE_ID_PATTERN)) { "invalid rule id" }
    require(rule.packageNames.isNotEmpty()) { "rule ${rule.id} has no package" }
    require(rule.packageNames.distinct().size == rule.packageNames.size) {
        "duplicate package in ${rule.id}"
    }
    require(rule.packageNames.all { it.matches(PACKAGE_PATTERN) }) {
        "invalid package in ${rule.id}"
    }
    require(rule.minVersionCode == null || rule.maxVersionCode == null ||
        rule.minVersionCode <= rule.maxVersionCode
    ) { "invalid version range in ${rule.id}" }
    require(rule.activityNames.all { it.isNotBlank() && it.length <= 300 }) {
        "invalid activity in ${rule.id}"
    }
    require(rule.scrollAction.actionId in RuleActionIds.all) {
        "unknown action in ${rule.id}"
    }
    require(rule.scrollAction.durationMs in 0..5_000) { "invalid action duration in ${rule.id}" }
    require(rule.animationDurationMs in 0..5_000) { "invalid animation duration in ${rule.id}" }
    require(rule.scrollAction.position in -1_000_000..1_000_000) {
        "invalid position in ${rule.id}"
    }
    require(rule.scrollAction.offset in -1_000_000..1_000_000) {
        "invalid offset in ${rule.id}"
    }
    require(rule.targetSelector.minVisibleWidthFraction in 0f..1f) {
        "invalid width fraction in ${rule.id}"
    }
    require(rule.targetSelector.minVisibleHeightFraction in 0f..1f) {
        "invalid height fraction in ${rule.id}"
    }
    require(rule.adapterId == null || rule.adapterId in RuleAdapterIds.all) {
        "unknown adapter in ${rule.id}"
    }
    require(rule.viewConditions.classNames.all { it.isNotBlank() && it.length <= 300 }) {
        "invalid view class in ${rule.id}"
    }
    require(rule.viewConditions.resourceIds.all { it.isNotBlank() && it.length <= 200 }) {
        "invalid resource id in ${rule.id}"
    }
    require(rule.viewConditions.ancestorClasses.all { it.isNotBlank() && it.length <= 300 }) {
        "invalid ancestor class in ${rule.id}"
    }
    require(rule.targetSelector.classNames.all { it.isNotBlank() && it.length <= 300 }) {
        "invalid target class in ${rule.id}"
    }
    require(rule.targetSelector.resourceIds.all { it.isNotBlank() && it.length <= 200 }) {
        "invalid target resource id in ${rule.id}"
    }
    require(rule.targetSelector.ancestorClasses.all { it.isNotBlank() && it.length <= 300 }) {
        "invalid target ancestor in ${rule.id}"
    }
}

private val RULE_ID_PATTERN = Regex("[A-Za-z0-9_.-]{1,80}")
private val PACKAGE_PATTERN = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")

private fun parseRules(array: JsonValue.Arr): List<JellyRule> = buildList {
    array.values.forEach { value ->
        add(parseRule(value as? JsonValue.Obj ?: throw IllegalArgumentException("rule must be an object")))
    }
}

private fun parseRule(json: JsonValue.Obj): JellyRule {
    val view = json.optionalObject("viewConditions")
    val selector = json.optionalObject("targetSelector")
    val action = json.optionalObject("scrollAction")
    return JellyRule(
        id = json.optionalString("id").orEmpty(),
        enabled = json.optionalBoolean("enabled", true),
        packageNames = json.optionalStrings("packageNames"),
        minVersionCode = json.optionalLong("minVersionCode"),
        maxVersionCode = json.optionalLong("maxVersionCode"),
        activityNames = json.optionalStrings("activityNames"),
        viewConditions = ViewCondition(
            classNames = view.optionalStrings("classNames"),
            resourceIds = view.optionalStrings("resourceIds"),
            ancestorClasses = view.optionalStrings("ancestorClasses"),
            requireVisible = view.optionalBoolean("requireVisible", true),
        ),
        targetSelector = TargetSelectorSpec(
            classNames = selector.optionalStrings("classNames"),
            resourceIds = selector.optionalStrings("resourceIds"),
            ancestorClasses = selector.optionalStrings("ancestorClasses"),
            minVisibleWidthFraction = selector
                .optionalDouble("minVisibleWidthFraction", 0.0)
                .toFloat(),
            minVisibleHeightFraction = selector
                .optionalDouble("minVisibleHeightFraction", 0.0)
                .toFloat(),
        ),
        adapterId = json.optionalString("adapterId")?.takeIf { it.isNotBlank() },
        topMode = json.optionalString("topMode")?.takeIf { it.isNotBlank() }
            ?.let { parseEnum<TopMode>(it) },
        scrollAction = ScrollActionSpec(
            actionId = action.optionalString("actionId")?.takeIf { it.isNotBlank() }
                ?: RuleActionIds.AUTO,
            position = action.optionalInt("position", 0),
            offset = action.optionalInt("offset", 0),
            durationMs = action.optionalInt("durationMs", 300),
            stopFling = action.optionalBoolean("stopFling", true),
            stopNestedNonTouch = action.optionalBoolean("stopNestedNonTouch", true),
            finalAlign = action.optionalBoolean("finalAlign", true),
        ),
        animationEnabled = json.optionalBoolean("animationEnabled", true),
        animationDurationMs = json.optionalInt("animationDurationMs", 300),
        refreshAvoidance = json.optionalString("refreshAvoidance")
            ?.takeIf { it.isNotBlank() }
            ?.let { parseEnum<RefreshAvoidance>(it) }
            ?: RefreshAvoidance.BEST_EFFORT,
        fallbackPolicy = json.optionalString("fallbackPolicy")
            ?.takeIf { it.isNotBlank() }
            ?.let { parseEnum<FallbackPolicy>(it) }
            ?: FallbackPolicy.NEXT_RULE,
    )
}

private fun parseSource(value: String): RuleSource =
    runCatching { RuleSource.valueOf(value.uppercase()) }
        .getOrElse { throw IllegalArgumentException("unknown rule source $value") }

private inline fun <reified T : Enum<T>> parseEnum(value: String): T =
    runCatching { enumValueOf<T>(value.uppercase()) }
        .getOrElse { throw IllegalArgumentException("unknown value $value") }

internal fun JellyRule.toValue(): JsonValue.Obj = jsonObject {
    put("id", JsonValue.Str(id))
    put("enabled", JsonValue.Bool(enabled))
    put("packageNames", jsonStrings(packageNames))
    minVersionCode?.let { put("minVersionCode", JsonValue.Num(it.toDouble())) }
    maxVersionCode?.let { put("maxVersionCode", JsonValue.Num(it.toDouble())) }
    put("activityNames", jsonStrings(activityNames))
    put("viewConditions", jsonObject {
        put("classNames", jsonStrings(viewConditions.classNames))
        put("resourceIds", jsonStrings(viewConditions.resourceIds))
        put("ancestorClasses", jsonStrings(viewConditions.ancestorClasses))
        put("requireVisible", JsonValue.Bool(viewConditions.requireVisible))
    })
    put("targetSelector", jsonObject {
        put("classNames", jsonStrings(targetSelector.classNames))
        put("resourceIds", jsonStrings(targetSelector.resourceIds))
        put("ancestorClasses", jsonStrings(targetSelector.ancestorClasses))
        put(
            "minVisibleWidthFraction",
            JsonValue.Num(targetSelector.minVisibleWidthFraction.toDouble()),
        )
        put(
            "minVisibleHeightFraction",
            JsonValue.Num(targetSelector.minVisibleHeightFraction.toDouble()),
        )
    })
    adapterId?.let { put("adapterId", JsonValue.Str(it)) }
    topMode?.let { put("topMode", JsonValue.Str(it.name.lowercase())) }
    put("scrollAction", jsonObject {
        put("actionId", JsonValue.Str(scrollAction.actionId))
        put("position", JsonValue.Num(scrollAction.position.toDouble()))
        put("offset", JsonValue.Num(scrollAction.offset.toDouble()))
        put("durationMs", JsonValue.Num(scrollAction.durationMs.toDouble()))
        put("stopFling", JsonValue.Bool(scrollAction.stopFling))
        put("stopNestedNonTouch", JsonValue.Bool(scrollAction.stopNestedNonTouch))
        put("finalAlign", JsonValue.Bool(scrollAction.finalAlign))
    })
    put("animationEnabled", JsonValue.Bool(animationEnabled))
    put("animationDurationMs", JsonValue.Num(animationDurationMs.toDouble()))
    put("refreshAvoidance", JsonValue.Str(refreshAvoidance.name.lowercase()))
    put("fallbackPolicy", JsonValue.Str(fallbackPolicy.name.lowercase()))
}
