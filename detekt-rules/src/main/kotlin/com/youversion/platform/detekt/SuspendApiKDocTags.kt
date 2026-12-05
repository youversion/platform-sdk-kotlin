package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.psiUtil.containingClassOrObject

/**
 * Reports a public suspend function of a type named `*Api` whose KDoc lacks `@throws`, or lacks `@return` when it
 * returns a value. Callers of the network API need both to handle the result and the failure.
 */
class SuspendApiKDocTags(
    config: Config,
) : Rule(
        config,
        "A public suspend API function documents what it returns with @return and how it fails with @throws.",
    ) {
    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        if (!function.hasModifier(KtTokens.SUSPEND_KEYWORD) || !function.isPublicApi()) return
        val tags =
            function.docComment
                ?.getAllSections()
                .orEmpty()
                .flatMap { section -> section.findTagsByName("return") + section.findTagsByName("throws") }
                .mapNotNull { it.name }
                .toSet()
        val returnsValue = function.typeReference?.text?.let { it != "Unit" } == true
        val missingTags =
            listOfNotNull(
                "@return".takeIf { returnsValue && "return" !in tags },
                "@throws".takeIf { "throws" !in tags },
            )
        if (missingTags.isEmpty()) return
        report(
            Finding(
                Entity.from(function),
                "Document ${function.name} with ${missingTags.joinToString(" and ")}.",
            ),
        )
    }

    private fun KtNamedFunction.isPublicApi(): Boolean {
        val owner: KtClassOrObject = containingClassOrObject ?: return false
        return owner.name?.endsWith("Api") == true &&
            hiddenModifiers.none { hasModifier(it) || owner.hasModifier(it) }
    }

    private companion object {
        val hiddenModifiers =
            listOf(
                KtTokens.PRIVATE_KEYWORD,
                KtTokens.INTERNAL_KEYWORD,
                KtTokens.PROTECTED_KEYWORD,
                KtTokens.OVERRIDE_KEYWORD,
            )
    }
}
