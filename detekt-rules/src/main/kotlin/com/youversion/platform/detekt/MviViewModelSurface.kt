package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtNamedDeclaration

/**
 * Reports a ViewModel member that callers can reach besides `state`, `events` and `onAction`.
 *
 * A ViewModel is a class whose supertype name ends in `ViewModel`. Its surface is every non-private, non-protected,
 * non-override property, function and `val`/`var` constructor parameter. Nested types such as `State`, `Action`,
 * `Event` and the companion object, which holds factories, are not part of it. Anything else needs
 * `@Suppress("MviViewModelSurface")` with a reason.
 */
class MviViewModelSurface(
    config: Config,
) : Rule(
        config,
        "A ViewModel exposes only `state`, `events` and `onAction(action: Action)`, so screens follow MVI.",
    ) {
    override fun visitClass(klass: KtClass) {
        super.visitClass(klass)
        if (!klass.isViewModel()) return
        val members = klass.primaryConstructorParameters.filter { it.hasValOrVar() } + klass.declarations
        members
            .filterIsInstance<KtNamedDeclaration>()
            .filter { it !is KtClassOrObject && it.isReachableByCallers() && it.name !in allowedNames }
            .forEach {
                report(
                    Finding(
                        Entity.from(it),
                        "`${it.name}` is part of ${klass.name}'s surface. Take this input as an `Action` through " +
                            "`onAction`, or expose it as a `State` property.",
                    ),
                )
            }
    }

    private fun KtClass.isViewModel(): Boolean =
        superTypeListEntries.any { entry ->
            entry.typeReference
                ?.text
                ?.substringBefore('<')
                ?.endsWith("ViewModel") == true
        }

    private fun KtDeclaration.isReachableByCallers(): Boolean = hiddenModifiers.none { hasModifier(it) }

    private companion object {
        val allowedNames = setOf("state", "events", "onAction")
        val hiddenModifiers =
            listOf(KtTokens.PRIVATE_KEYWORD, KtTokens.PROTECTED_KEYWORD, KtTokens.OVERRIDE_KEYWORD)
    }
}
