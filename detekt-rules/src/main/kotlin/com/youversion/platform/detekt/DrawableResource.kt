package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtFile

/**
 * Reports a reference to a drawable resource, such as `painterResource(R.drawable.icon)`. Icons are `ImageVector`s.
 *
 * The receiver is `R`, a qualified `com.example.R`, or any name the file imports an `R` class as, such as
 * `import com.example.R as UiR`. An import of `R.drawable` or its members is reported too, since its path is a
 * qualified `R.drawable`. Resources that Kotlin never references, such as the launcher icon's layers, are not
 * affected.
 */
class DrawableResource(
    config: Config,
) : Rule(config, "Icons are ImageVectors, not drawable resources.") {
    override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
        super.visitDotQualifiedExpression(expression)
        if (expression.selectorExpression?.text != "drawable") return
        val receiverName = expression.receiverExpression.text.substringAfterLast('.')
        if (receiverName != "R" && receiverName !in expression.containingKtFile.resourceClassAliases()) return
        report(
            Finding(
                Entity.from(expression),
                "Draw this icon as an ImageVector instead of a drawable resource.",
            ),
        )
    }

    private fun KtFile.resourceClassAliases(): Set<String> =
        importDirectives
            .filter { it.importedFqName?.shortName()?.asString() == "R" }
            .mapNotNull { it.aliasName }
            .toSet()
}
