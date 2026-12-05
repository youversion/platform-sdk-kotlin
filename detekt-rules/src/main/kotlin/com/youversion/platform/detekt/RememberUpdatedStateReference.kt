package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression

/**
 * Reports `rememberUpdatedState(::callback)`. Function references to the same function compare equal, so the state
 * keeps the first one and the callback reads stale values.
 */
class RememberUpdatedStateReference(
    config: Config,
) : Rule(config, "rememberUpdatedState takes a lambda, not a function reference, so the callback stays current.") {
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        if (expression.calleeExpression?.text != "rememberUpdatedState") return
        if (expression.valueArguments.firstOrNull()?.getArgumentExpression() !is KtCallableReferenceExpression) return
        report(
            Finding(
                Entity.from(expression),
                "rememberUpdatedState keeps the first function reference. Pass a lambda such as " +
                    "`{ value -> callback(value) }`.",
            ),
        )
    }
}
