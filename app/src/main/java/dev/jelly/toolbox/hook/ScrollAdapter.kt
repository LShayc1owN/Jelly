package dev.jelly.toolbox.hook

import android.view.View
import dev.jelly.toolbox.rules.JellyRule
import dev.jelly.toolbox.rules.DiagnosticCode
import dev.jelly.toolbox.rules.RuleCandidate
import dev.jelly.toolbox.rules.RulePage
import dev.jelly.toolbox.rules.TargetBinding
import dev.jelly.toolbox.rules.TargetBindingFailure
import dev.jelly.toolbox.rules.TargetCapabilities
import dev.jelly.toolbox.rules.TargetResult
import dev.jelly.toolbox.rules.TargetSelection
import dev.jelly.toolbox.rules.TargetSelector

internal data class BoundTarget(
    val index: Int,
    val target: ScrollTarget,
)

internal interface ScrollAdapter {
    val id: String
    val rules: List<JellyRule>

    fun bind(context: PageContext, candidate: RuleCandidate): Result<BoundTarget>
}

internal class AdapterRegistry(private val adapters: List<ScrollAdapter>) {
    val rules: List<JellyRule>
        get() = adapters.flatMap { it.rules }

    fun adapter(id: String): ScrollAdapter? = adapters.firstOrNull { it.id == id }

    fun bind(context: PageContext, candidate: RuleCandidate): Result<BoundTarget> {
        val adapterId = candidate.rule.adapterId ?: return Result.failure(
            IllegalArgumentException("adapter_not_declared"),
        )
        val adapter = adapter(adapterId) ?: return Result.failure(
            IllegalArgumentException("adapter_not_registered"),
        )
        return adapter.bind(context, candidate)
    }
}

internal class RuleTargetBinder(
    private val context: PageContext,
    private val registry: AdapterRegistry,
) {
    fun bind(page: RulePage, candidate: RuleCandidate): Result<TargetBinding> =
        if (candidate.rule.adapterId == null) {
            bindStandard(page, candidate)
        } else {
            registry.bind(context, candidate)
                .mapCatching { bound -> validateSelector(page, candidate, bound).asBinding() }
        }

    private fun bindStandard(page: RulePage, candidate: RuleCandidate): Result<TargetBinding> =
        runCatching {
            val selection = TargetSelector.select(page, candidate.rule.targetSelector)
            if (selection.result != TargetResult.UNIQUE) {
                throw selection.failure()
            }
            val index = checkNotNull(selection.targetIndex)
            standardTarget(page, index).asBinding()
        }

    private fun validateSelector(
        page: RulePage,
        candidate: RuleCandidate,
        bound: BoundTarget,
    ): BoundTarget {
        if (candidate.rule.targetSelector.isEmpty()) return bound
        val selection = TargetSelector.select(page, candidate.rule.targetSelector)
        if (selection.result != TargetResult.UNIQUE || selection.targetIndex != bound.index) {
            throw selection.failure()
        }
        return bound
    }

    private fun TargetSelection.failure(): TargetBindingFailure = when (result) {
        TargetResult.NONE -> TargetBindingFailure(
            DiagnosticCode.TARGET_NONE,
            "target_not_found",
        )
        TargetResult.AMBIGUOUS -> TargetBindingFailure(
            DiagnosticCode.TARGET_AMBIGUOUS,
            "target_not_unique",
            candidateCount,
        )
        TargetResult.UNIQUE -> TargetBindingFailure(
            DiagnosticCode.TARGET_NONE,
            "adapter_target_mismatch",
        )
    }

    fun standardTarget(page: RulePage, index: Int): BoundTarget {
        val view = context.target(index)
        val kind = page.views[index].containerKind
        val target = requireNotNull(StandardScrollTarget.from(view, kind)) {
            "target_unsupported"
        }
        return BoundTarget(index, target)
    }

    private fun BoundTarget.asBinding() = object : TargetBinding {
        override val targetIndex = index
        override val capabilities = target.capabilities
        override val payload = target
    }
}
