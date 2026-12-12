package com.youversion.platform.detekt

import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

/** Provides the `youversion` rule set: the SDK's own architecture and style rules. */
class YouVersionRuleSetProvider : RuleSetProvider {
    override val ruleSetId: RuleSetId = RuleSetId("youversion")

    override fun instance(): RuleSet =
        RuleSet(
            ruleSetId,
            listOf(
                ::CommentInFunctionBody,
                ::ComposableDerivesState,
                ::DrawableResource,
                ::MviViewModelSurface,
                ::PropertiesBeforeFunctions,
                ::RememberUpdatedStateReference,
                ::SuspendApiKDocTags,
                ::SwallowedCancellation,
                ::TimeNameUnitSuffix,
            ),
        )
}
