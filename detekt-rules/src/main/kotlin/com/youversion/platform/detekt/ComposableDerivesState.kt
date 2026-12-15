package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtBreakExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtConstantExpression
import org.jetbrains.kotlin.psi.KtContinueExpression
import org.jetbrains.kotlin.psi.KtDestructuringDeclaration
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtForExpression
import org.jetbrains.kotlin.psi.KtFunctionLiteral
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtParenthesizedExpression
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtReturnExpression
import org.jetbrains.kotlin.psi.KtThisExpression
import org.jetbrains.kotlin.psi.KtThrowExpression
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType
import org.jetbrains.kotlin.psi.psiUtil.isAncestor
import org.jetbrains.kotlin.psi.psiUtil.parents
import org.jetbrains.kotlin.psi.psiUtil.parentsWithSelf

/**
 * Reports a `@Composable` function that computes a value from a ViewModel's state, such as
 * `state.selectedVerses.size`, instead of reading a computed property on `State`.
 *
 * The state is a local delegated from `viewModel.state.collectAsState()` or `collectAsStateWithLifecycle()`, the
 * `value` of a local holding one, `viewModel.state.value`, or a parameter typed `State` or `SomeViewModel.State`
 * without type arguments, so Compose's own `State<T>` is not reported. A chain from the state is reported at its first
 * call, or at its first `size`, `lastIndex`, `indices` or `length`, and only once when it reads the state again
 * inside. Rendering calls end the chain unreported: `forEach`, `forEachIndexed`, `let`, `toString`, `format`, and a
 * call that takes a `stringResource` or `pluralStringResource` argument, unless it is a check such as `contains` or
 * `filter`. Each name means its nearest declaration, so a lambda parameter, loop variable, `when` subject or local
 * that reuses a state's name, including one inside a destructuring declaration, is not the state.
 *
 * Layout, animation and formatting stay in the composable, so a chain is not reported in the arguments of a `Modifier`
 * chain's calls. That chain starts at Compose's `Modifier`, at a name declared with type `Modifier` or initialized from
 * a `Modifier` chain, or at an `if`, `when` or `?:` whose every value is one. A branch that ends in `return`, `throw`,
 * `break`, `continue` or `error(…)`, and a `null` before `?:`, give no value. `let` and `run` keep a `Modifier` chain
 * when their lambda's every value is a `Modifier`, `it` or `this`, and an infix `then` on a `Modifier` keeps it too. A
 * listed call that returns another type, such as `hashCode` or `toString`, ends the chain, and a read inside a chain's
 * receiver rather than its arguments is checked. A chain is also not reported in the arguments other than lambdas of
 * `stringResource`, `pluralStringResource`, `format`, `LaunchedEffect`, `DisposableEffect`, `items`, `itemsIndexed` or
 * an `animate…` call. A lambda inside one of these, such as a `clickable` callback, is checked.
 */
class ComposableDerivesState(
    config: Config,
) : Rule(
        config,
        "A composable reads values from a ViewModel's State; a value computed from them is a computed property on State.",
    ) {
    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        if (function.annotationEntries.none { it.shortName?.asString() == "Composable" }) return
        val body = function.bodyExpression ?: return
        val properties = body.collectDescendantsOfType<KtProperty>()
        val stateDeclarations: Set<KtNamedDeclaration> =
            function.valueParameters.filter { it.typeReference.isScreenState() }.toSet() +
                properties.filter { it.delegateExpression.isCollectedState() }
        val holderDeclarations: Set<KtNamedDeclaration> =
            properties.filter { it.initializer.isCollectedState() }.toSet()
        val candidates =
            body
                .collectDescendantsOfType<KtQualifiedExpression>()
                .filter { it.isChainEnd() }
                .mapNotNull { it.derivation(stateDeclarations, holderDeclarations) }
        val modifierResultMap = mutableMapOf<KtNamedDeclaration, Boolean>()
        if (candidates.isNotEmpty()) {
            properties.forEach { property ->
                modifierResultMap.getOrPut(property) { property.isModifierDeclaration(modifierResultMap) }
            }
        }
        val derivations = candidates.filterNot { it.isLayoutAnimationOrFormatting(function, modifierResultMap) }
        derivations
            .filterNot { derivation -> derivations.any { it !== derivation && it.isAncestor(derivation, true) } }
            .forEach { derivation ->
                val stateName =
                    derivation
                        .links()
                        .first()
                        .receiverExpression.text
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

    private fun KtQualifiedExpression.derivation(
        stateDeclarations: Set<KtNamedDeclaration>,
        holderDeclarations: Set<KtNamedDeclaration>,
    ): KtQualifiedExpression? {
        val links = links()
        val rootDeclaration = (links.first().receiverExpression as? KtNameReferenceExpression)?.nearestDeclaration()
        val stateLinkCount =
            when {
                rootDeclaration in stateDeclarations -> 0
                rootDeclaration in holderDeclarations && links.first().propertyName() == "value" -> 1
                links.size > 1 && links[0].propertyName() == "state" && links[1].propertyName() == "value" -> 2
                else -> return null
            }
        links.drop(stateLinkCount).forEach { link ->
            val call = link.selectorExpression as? KtCallExpression
            val callName = call?.calleeExpression?.text
            when {
                callName in renderingCalls -> return null
                call?.formatsWithResources() == true && callName !in decidingCalls -> return null
                call != null || link.propertyName() in derivedProperties -> return link
            }
        }
        return null
    }

    private fun KtExpression.isLayoutAnimationOrFormatting(
        function: KtNamedFunction,
        modifierResultMap: MutableMap<KtNamedDeclaration, Boolean>,
    ): Boolean =
        parentsWithSelf
            .takeWhile { it != function && it !is KtLambdaExpression }
            .zipWithNext()
            .firstNotNullOfOrNull { (child, ancestor) ->
                when (ancestor) {
                    is KtQualifiedExpression -> {
                        (ancestor.selectorExpression == child).takeIf {
                            ancestor.receiverExpression.isModifierValue(modifierResultMap)
                        }
                    }

                    is KtValueArgument -> {
                        true.takeIf { ancestor.isLayoutAnimationOrFormattingArgument() }
                    }

                    else -> {
                        null
                    }
                }
            } == true

    private fun KtValueArgument.isLayoutAnimationOrFormattingArgument(): Boolean =
        getArgumentExpression() !is KtLambdaExpression &&
            getStrictParentOfType<KtCallExpression>()
                ?.calleeExpression
                ?.text
                ?.let { it in layoutAnimationAndFormattingCalls || it.startsWith("animate") } == true

    private fun KtExpression?.isModifierValue(modifierResultMap: MutableMap<KtNamedDeclaration, Boolean>): Boolean {
        val values = valueExpressions().filterNot { it.exits() }
        return values.isNotEmpty() && values.all { it.isModifierChain(modifierResultMap) }
    }

    private fun KtExpression?.valueExpressions(): List<KtExpression?> =
        when {
            this is KtParenthesizedExpression -> {
                expression.valueExpressions()
            }

            this is KtBlockExpression -> {
                statements.lastOrNull().valueExpressions()
            }

            this is KtIfExpression -> {
                then.valueExpressions() + `else`.valueExpressions()
            }

            this is KtWhenExpression -> {
                entries.flatMap { it.expression.valueExpressions() }
            }

            this is KtBinaryExpression && operationToken == KtTokens.ELVIS -> {
                left.valueExpressions().filterNot { it.isNullLiteral() } + right.valueExpressions()
            }

            else -> {
                listOf(this)
            }
        }

    private fun KtExpression?.exits(): Boolean =
        this is KtReturnExpression || this is KtThrowExpression || this is KtBreakExpression ||
            this is KtContinueExpression || (this is KtCallExpression && calleeExpression?.text == "error")

    private fun KtExpression?.isNullLiteral(): Boolean = this is KtConstantExpression && text == "null"

    private fun KtExpression?.isModifierChain(modifierResultMap: MutableMap<KtNamedDeclaration, Boolean>): Boolean =
        when (this) {
            is KtNameReferenceExpression -> {
                isModifier(modifierResultMap)
            }

            is KtThisExpression -> {
                getLabelName() == null && scopeReceiverIsModifier(modifierResultMap)
            }

            is KtCallExpression -> {
                calleeExpression?.text !in nonModifierSelectors && scopeReceiverIsModifier(modifierResultMap)
            }

            is KtQualifiedExpression -> {
                val selectorCall = selectorExpression as? KtCallExpression
                when (selectorName()) {
                    in nonModifierSelectors -> false
                    in scopeFunctions -> selectorCall.lambdaResult().isModifierValue(modifierResultMap)
                    else -> receiverExpression.isModifierValue(modifierResultMap)
                }
            }

            is KtBinaryExpression -> {
                operationReference.getReferencedName() == "then" && left.isModifierValue(modifierResultMap)
            }

            else -> {
                false
            }
        }

    private fun KtCallExpression?.lambdaResult(): KtExpression? =
        this
            ?.lambdaArguments
            ?.singleOrNull()
            ?.getLambdaExpression()
            ?.bodyExpression
            ?.statements
            ?.lastOrNull()

    private fun KtElement.scopeReceiverIsModifier(modifierResultMap: MutableMap<KtNamedDeclaration, Boolean>): Boolean {
        val literal = getStrictParentOfType<KtFunctionLiteral>() ?: return false
        return modifierResultMap.getOrPut(literal) { literal.scopeReceiver().isModifierValue(modifierResultMap) }
    }

    private fun KtFunctionLiteral.scopeReceiver(): KtExpression? {
        val call = (parent?.parent as? KtValueArgument)?.getStrictParentOfType<KtCallExpression>()
        val qualified = call?.parent as? KtQualifiedExpression
        return qualified
            ?.takeIf { it.selectorExpression == call && call.calleeExpression?.text in scopeFunctions }
            ?.receiverExpression
    }

    private fun KtNameReferenceExpression.isModifier(
        modifierResultMap: MutableMap<KtNamedDeclaration, Boolean>,
    ): Boolean =
        when (val declaration = nearestDeclaration()) {
            null -> {
                when (getReferencedName()) {
                    "Modifier" -> true
                    "it" -> scopeReceiverIsModifier(modifierResultMap)
                    else -> false
                }
            }

            is KtCallableDeclaration -> {
                modifierResultMap.getOrPut(declaration) { declaration.isModifierDeclaration(modifierResultMap) }
            }

            else -> {
                false
            }
        }

    private fun KtCallableDeclaration.isModifierDeclaration(
        modifierResultMap: MutableMap<KtNamedDeclaration, Boolean>,
    ): Boolean =
        typeReference?.let { it.text.removeSuffix("?").substringAfterLast('.') == "Modifier" }
            ?: when (this) {
                is KtProperty -> initializer.isModifierValue(modifierResultMap)
                is KtParameter -> parent?.parent is KtFunctionLiteral && scopeReceiverIsModifier(modifierResultMap)
                else -> false
            }

    private fun KtNameReferenceExpression.nearestDeclaration(): KtNamedDeclaration? {
        val name = getReferencedName()
        parents.forEach { ancestor ->
            val declaration =
                when (ancestor) {
                    is KtFunctionLiteral -> {
                        ancestor.valueParameters.flatMap { it.declaredNames() }.firstOrNull { it.name == name }
                    }

                    is KtBlockExpression -> {
                        ancestor.statements
                            .filter { it.textOffset < textOffset && !it.isAncestor(this) }
                            .flatMap { it.declaredNames() }
                            .lastOrNull { it.name == name }
                    }

                    is KtWhenExpression -> {
                        ancestor.subjectVariable?.takeIf { it.name == name && !it.isAncestor(this) }
                    }

                    is KtForExpression -> {
                        ancestor.loopParameter
                            ?.declaredNames()
                            ?.firstOrNull { it.name == name }
                            ?.takeIf { ancestor.body.isAncestor(this) }
                    }

                    is KtNamedFunction -> {
                        ancestor.valueParameters.firstOrNull { it.name == name }
                    }

                    else -> {
                        null
                    }
                }
            if (declaration != null) return declaration
        }
        return null
    }

    private fun KtParameter.declaredNames(): List<KtNamedDeclaration> =
        listOf(this) + destructuringDeclaration?.entries.orEmpty()

    private fun KtExpression.declaredNames(): List<KtNamedDeclaration> =
        when (this) {
            is KtProperty -> listOf(this)
            is KtDestructuringDeclaration -> entries
            else -> emptyList()
        }

    private fun KtCallExpression.formatsWithResources(): Boolean =
        valueArguments.any { argument ->
            (argument.getArgumentExpression() as? KtCallExpression)?.calleeExpression?.text in resourceCalls
        }

    private fun KtQualifiedExpression.links(): List<KtQualifiedExpression> =
        generateSequence(this) { it.receiverExpression as? KtQualifiedExpression }.toList().reversed()

    private fun KtQualifiedExpression.selectorName(): String? =
        (selectorExpression as? KtCallExpression)?.calleeExpression?.text ?: propertyName()

    private fun KtQualifiedExpression.propertyName(): String? =
        (selectorExpression as? KtNameReferenceExpression)?.getReferencedName()

    private fun KtQualifiedExpression.isChainEnd(): Boolean =
        (parent as? KtQualifiedExpression)?.receiverExpression != this

    private fun KtExpression?.isCollectedState(): Boolean {
        val call = this as? KtDotQualifiedExpression ?: return false
        val callName = (call.selectorExpression as? KtCallExpression)?.calleeExpression?.text
        return callName in collectCalls &&
            (call.receiverExpression as? KtQualifiedExpression)?.propertyName() == "state"
    }

    private fun KtTypeReference?.isScreenState(): Boolean =
        this?.text?.removeSuffix("?")?.substringAfterLast('.') == "State"

    private companion object {
        val collectCalls = setOf("collectAsState", "collectAsStateWithLifecycle")
        val derivedProperties = setOf("size", "lastIndex", "indices", "length")
        val renderingCalls = setOf("forEach", "forEachIndexed", "let", "toString", "format")
        val resourceCalls = setOf("stringResource", "pluralStringResource")
        val decidingCalls =
            setOf(
                "all",
                "any",
                "contains",
                "containsAll",
                "containsKey",
                "containsValue",
                "count",
                "endsWith",
                "equals",
                "filter",
                "find",
                "first",
                "indexOf",
                "none",
                "startsWith",
            )
        val nonModifierSelectors = setOf("all", "any", "equals", "foldIn", "foldOut", "hashCode", "toString")
        val scopeFunctions = setOf("let", "run")
        val layoutAnimationAndFormattingCalls =
            setOf(
                "stringResource",
                "pluralStringResource",
                "format",
                "LaunchedEffect",
                "DisposableEffect",
                "items",
                "itemsIndexed",
            )
    }
}
