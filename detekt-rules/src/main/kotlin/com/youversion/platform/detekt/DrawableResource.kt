package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression

/**
 * Reports a reference to a drawable resource, such as `painterResource(R.drawable.icon)`. Icons are `ImageVector`s.
 *
 * The receiver matches `R`, an import alias of it such as `UiR`, or a qualified `com.example.R`. Resources that
 * Kotlin never references, such as the launcher icon's layers, are not affected.
 */
class DrawableResource(
    config: Config,
) : Rule(config, "Icons are ImageVectors, not drawable resources.") {
    override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
        super.visitDotQualifiedExpression(expression)
        if (expression.selectorExpression?.text != "drawable") return
        val receiverName = expression.receiverExpression.text.substringAfterLast('.')
        if (!resourceClassName.matches(receiverName)) return
        report(
            Finding(
                Entity.from(expression),
                "Draw this icon as an ImageVector instead of a drawable resource.",
            ),
        )
    }

    private companion object {
        val resourceClassName = Regex("[A-Z]\\w*R|R")
    }
}
