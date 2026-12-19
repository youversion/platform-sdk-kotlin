package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaIntersectionType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.psi.KtArrayAccessExpression
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtPostfixExpression
import org.jetbrains.kotlin.psi.KtPsiUtil
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtWhenConditionInRange
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.psi.psiUtil.parents

/**
 * Reports a function annotated with Compose's `@Composable` that counts or decides something from a ViewModel's
 * state, such as `state.selectedVerses.size` or `id in state.selected`, instead of reading a computed property on
 * `State`.
 *
 * The state is any value whose type is, or extends, a class named `State` nested in a subclass of
 * `androidx.lifecycle.ViewModel`, such as a `SomeViewModel.State` parameter, a local delegated from
 * `viewModel.state.collectAsStateWithLifecycle()`, or `viewModel.state.value`. The rule reports a fixed list of
 * properties and calls, matched by the name as written, when made on a dotted chain read from the state: `size`,
 * `length`, `count`, `isEmpty`, `isNotEmpty`, `isNullOrEmpty`, `isBlank`, `isNotBlank`, `isNullOrBlank`, `contains`,
 * `containsKey`, `indexOf`, `indexOfFirst`, `filter`, `filterNot`, `map`, `any`, `all` and `none`, and `in` or `!in`
 * on such a chain, also as a `when` branch. One made on the state itself, such as `state.isEmpty` declared by
 * `State`, is not reported, and a chain is reported once, at its first listed link. A composable's parameter defaults
 * are checked like its body, and a composable declared inside another is checked only on its own. A listed name is
 * reported wherever it appears, including inside a `Modifier`, `stringResource` or `LaunchedEffect` key. Nothing else
 * is checked, including a local `val` or lambda parameter that holds a value read from the state but is not itself a
 * `State`, such as `val verses = state.selectedVerses`. The rule asks the compiler for types, so detekt runs it only
 * with type resolution.
 */
class ComposableDerivesState(
    config: Config,
) : Rule(
        config,
        "A composable reads values from a ViewModel's State; a value computed from them is a computed property on State.",
    ),
    RequiresAnalysisApi {
    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        if (!function.isComposable()) return
        val scopes = function.valueParameters.mapNotNull { it.defaultValue } + listOfNotNull(function.bodyExpression)
        val derivations =
            scopes
                .flatMap { it.collectDescendantsOfType<KtElement>() }
                .mapNotNull { expression -> expression.derivedOperand()?.let { expression to it } }
                .filter { (expression, _) -> expression.enclosingComposable() == function }
        val derivationExpressions = derivations.map { it.first }.toSet()
        derivations
            .filterNot { (_, operand) -> operand.chain().any { it in derivationExpressions } }
            .forEach { (derivation, operand) ->
                val stateName = operand.chain().first { it.isScreenState() }.text
                report(
                    Finding(
                        Entity.from(derivation),
                        "`${derivation.text}` computes a value from `$stateName` in a composable. Add it to `State` " +
                            "as a computed property, such as `val selectedVerseCount: Int get() = " +
                            "selectedVerses.size`, and read that property here.",
                    ),
                )
            }
    }

    private fun KtElement.derivedOperand(): KtExpression? {
        val operand =
            when (this) {
                is KtQualifiedExpression -> receiverExpression.takeIf { selectorExpression.isListedName() }
                is KtBinaryExpression -> right.takeIf { operationToken in membershipTokens }
                is KtWhenConditionInRange -> rangeExpression
                else -> null
            }?.unwrapped() ?: return null
        return operand.takeIf { !it.isScreenState() && it.chain().any { link -> link.isScreenState() } }
    }

    private fun KtExpression?.isListedName(): Boolean {
        val name = (this as? KtCallExpression)?.calleeExpression ?: this
        return (name as? KtNameReferenceExpression)?.getReferencedName() in derivingNames
    }

    private fun KtExpression.chain(): Sequence<KtExpression> =
        generateSequence(this) {
            when (it) {
                is KtQualifiedExpression -> it.receiverExpression.unwrapped()
                is KtArrayAccessExpression -> it.arrayExpression?.unwrapped()
                else -> null
            }
        }

    private fun KtExpression.unwrapped(): KtExpression {
        val inner = KtPsiUtil.safeDeparenthesize(this)
        val base = (inner as? KtPostfixExpression)?.takeIf { it.operationToken == KtTokens.EXCLEXCL }?.baseExpression
        return base?.unwrapped() ?: inner
    }

    private fun KtExpression.isScreenState(): Boolean =
        analyze(this) { expressionType?.let { isScreenState(it) } == true }

    private fun KaSession.isScreenState(type: KaType): Boolean =
        if (type is KaIntersectionType) {
            type.conjuncts.any { isScreenState(it) }
        } else {
            (sequenceOf(type) + type.allSupertypes).any { candidate ->
                val stateClass = (candidate.lowerBoundIfFlexible() as? KaClassType)?.symbol
                val owner = stateClass?.containingDeclaration as? KaClassSymbol
                stateClass?.name?.asString() == "State" && owner?.defaultType?.isSubtypeOf(viewModelClassId) == true
            }
        }

    private fun KtElement.enclosingComposable(): KtNamedFunction? =
        parents.filterIsInstance<KtNamedFunction>().firstOrNull { it.isComposable() }

    private fun KtNamedFunction.isComposable(): Boolean =
        annotationEntries.isNotEmpty() && analyze(this) { composableClassId in symbol.annotations }

    private companion object {
        val composableClassId = ClassId.fromString("androidx/compose/runtime/Composable")
        val viewModelClassId = ClassId.fromString("androidx/lifecycle/ViewModel")
        val membershipTokens = setOf(KtTokens.IN_KEYWORD, KtTokens.NOT_IN)
        val derivingNames =
            setOf(
                "size",
                "length",
                "count",
                "isEmpty",
                "isNotEmpty",
                "isNullOrEmpty",
                "isBlank",
                "isNotBlank",
                "isNullOrBlank",
                "contains",
                "containsKey",
                "indexOf",
                "indexOfFirst",
                "filter",
                "filterNot",
                "map",
                "any",
                "all",
                "none",
            )
    }
}
