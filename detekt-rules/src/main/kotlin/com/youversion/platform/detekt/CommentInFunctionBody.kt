package com.youversion.platform.detekt

import com.intellij.psi.PsiComment
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.kdoc.psi.api.KDoc
import org.jetbrains.kotlin.psi.KtDeclarationWithBody
import org.jetbrains.kotlin.psi.KtFunctionLiteral
import org.jetbrains.kotlin.psi.psiUtil.isAncestor
import org.jetbrains.kotlin.psi.psiUtil.parents

/**
 * Reports a `//` or `/* */` comment inside the body of a function, accessor or constructor, including lambdas in it.
 * KDoc is not reported.
 */
class CommentInFunctionBody(
    config: Config,
) : Rule(
        config,
        "Function bodies carry no comments: name things so the code explains itself, and put the why in KDoc.",
    ) {
    override fun visitComment(comment: PsiComment) {
        super.visitComment(comment)
        if (comment is KDoc) return
        val body =
            comment.parents
                .filterIsInstance<KtDeclarationWithBody>()
                .firstOrNull { it !is KtFunctionLiteral }
                ?.bodyExpression ?: return
        if (body.isAncestor(comment)) {
            report(
                Finding(
                    Entity.from(comment),
                    "Remove this comment. Rename the code it explains so the names say it, and move any why into the " +
                        "function's KDoc.",
                ),
            )
        }
    }
}
