package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCatchClause
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtPrefixExpression
import org.jetbrains.kotlin.psi.KtThrowExpression
import org.jetbrains.kotlin.psi.KtTryExpression
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.psiUtil.parents

/**
 * Reports a catch block that swallows coroutine cancellation:
 * - a `catch (e: CancellationException)` that neither rethrows `e` nor calls `ensureActive()`;
 * - a `catch (e: Exception)` or `catch (e: Throwable)` in a suspend function, or in a lambda passed to a coroutine
 *   builder such as `launch` or `LaunchedEffect`, with no `CancellationException` clause before it in the same
 *   `try`, that neither rethrows `e` nor calls `ensureActive()`.
 *
 * Only a `throw e` or `ensureActive()` that is a statement of the catch block itself counts, since one inside an
 * `if` or a lambda can let cancellation fall through. The one conditional form accepted is `if (!isActive) throw e`,
 * which rethrows whenever this coroutine is cancelled. Types are matched by name, without type resolution.
 */
class SwallowedCancellation(
    config: Config,
) : Rule(config, "A catch block rethrows CancellationException, so cancelling a coroutine stops it.") {
    override fun visitCatchSection(catchClause: KtCatchClause) {
        super.visitCatchSection(catchClause)
        val caughtType =
            catchClause.catchParameter
                ?.typeReference
                ?.text
                ?.substringAfterLast('.') ?: return
        val catchesCancellation =
            when (caughtType) {
                "CancellationException" -> true
                "Exception", "Throwable" -> catchClause.isInCoroutine() && !catchClause.followsCancellationClause()
                else -> false
            }
        val swallows = catchesCancellation && !catchClause.rethrowsCaughtException() && !catchClause.callsEnsureActive()
        if (swallows) {
            report(
                Finding(
                    Entity.from(catchClause),
                    "This catch swallows CancellationException. Rethrow it, or call `ensureActive()` first.",
                ),
            )
        }
    }

    private fun KtCatchClause.rethrowsCaughtException(): Boolean {
        val name = catchParameter?.name ?: return false
        return statements().any { it.throwsName(name) || it.throwsNameWhenInactive(name) }
    }

    private fun KtExpression.throwsName(name: String): Boolean =
        ((this as? KtThrowExpression)?.thrownExpression as? KtNameReferenceExpression)?.getReferencedName() == name

    private fun KtExpression.throwsNameWhenInactive(name: String): Boolean {
        val ifExpression = this as? KtIfExpression ?: return false
        val condition = ifExpression.condition as? KtPrefixExpression ?: return false
        val negated = condition.baseExpression
        val negatedName = ((negated as? KtDotQualifiedExpression)?.selectorExpression ?: negated)?.text
        val thenStatement = ifExpression.then.let { (it as? KtBlockExpression)?.statements?.singleOrNull() ?: it }
        return negatedName == "isActive" && thenStatement?.throwsName(name) == true
    }

    private fun KtCatchClause.callsEnsureActive(): Boolean =
        statements().any {
            val call = (it as? KtDotQualifiedExpression)?.selectorExpression ?: it
            (call as? KtCallExpression)?.calleeExpression?.text == "ensureActive"
        }

    private fun KtCatchClause.statements(): List<KtExpression> = (catchBody as? KtBlockExpression)?.statements.orEmpty()

    private fun KtCatchClause.followsCancellationClause(): Boolean {
        val clauses = (parent as? KtTryExpression)?.catchClauses.orEmpty()
        return clauses
            .takeWhile { it != this }
            .any {
                it.catchParameter
                    ?.typeReference
                    ?.text
                    ?.substringAfterLast('.') == "CancellationException"
            }
    }

    private fun KtCatchClause.isInCoroutine(): Boolean {
        parents.forEach { parent ->
            when (parent) {
                is KtNamedFunction -> return parent.hasModifier(KtTokens.SUSPEND_KEYWORD)
                is KtLambdaExpression -> if (parent.coroutineBuilderName() in coroutineBuilders) return true
            }
        }
        return false
    }

    private fun KtLambdaExpression.coroutineBuilderName(): String? {
        val argument = parent as? KtValueArgument ?: return null
        val call = argument.parents.filterIsInstance<KtCallExpression>().firstOrNull() ?: return null
        return call.calleeExpression?.text
    }

    private companion object {
        val coroutineBuilders =
            setOf(
                "launch",
                "async",
                "withContext",
                "coroutineScope",
                "supervisorScope",
                "runBlocking",
                "flow",
                "channelFlow",
                "callbackFlow",
                "LaunchedEffect",
                "produceState",
            )
    }
}
