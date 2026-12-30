package io.github.dxkbroom.tooling.lint

import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

class KtlibRuleSetProvider : RuleSetProvider {
    override val ruleSetId = RuleSetId("ktlib")

    override fun instance(): RuleSet =
        RuleSet(
            ruleSetId,
            listOf(::NoImplicitStdout, ::NoJupiterTest, ::NoOrdinaryComments, ::NoRedundantPublic),
        )
}
