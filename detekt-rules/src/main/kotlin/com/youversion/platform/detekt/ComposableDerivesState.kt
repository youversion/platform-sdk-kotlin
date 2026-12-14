package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtDestructuringDeclaration
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtForExpression
import org.jetbrains.kotlin.psi.KtFunctionLiteral
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType
import org.jetbrains.kotlin.psi.psiUtil.isAncestor
import org.jetbrains.kotlin.psi.psiUtil.parents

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
 * Layout, animation and formatting stay in the composable, so a chain is not reported inside a `Modifier` chain, which
 * starts at Compose's `Modifier` or at a name declared with type `Modifier` or initialized from a `Modifier` chain, or
 * in the arguments other than lambdas of `stringResource`, `pluralStringResource`, `format`, `LaunchedEffect`,
 * `DisposableEffect`, `items`, `itemsIndexed` or an `animate…` call. A lambda inside one of these, such as a
 * `clickable` callback, is checked.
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
        val derivations =
            body
                .collectDescendantsOfType<KtQualifiedExpression>()
                .filter { it.isChainEnd() }
                .mapNotNull { it.derivation(stateDeclarations, holderDeclarations) }
                .filterNot { it.isLayoutAnimationOrFormatting(function) }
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

    private fun KtExpression.isLayoutAnimationOrFormatting(function: KtNamedFunction): Boolean =
        parents.takeWhile { it != function && it !is KtLambdaExpression }.any { ancestor ->
            when (ancestor) {
                is KtDotQualifiedExpression -> {
                    ancestor.startsAtModifier()
                }

                is KtValueArgument -> {
                    ancestor.getArgumentExpression() !is KtLambdaExpression &&
                        ancestor
                            .getStrictParentOfType<KtCallExpression>()
                            ?.calleeExpression
                            ?.text
                            ?.let { it in layoutAnimationAndFormattingCalls || it.startsWith("animate") } == true
                }

                else -> {
                    false
                }
            }
        }

    private fun KtExpression?.startsAtModifier(): Boolean =
        when (this) {
            is KtNameReferenceExpression -> isModifier()
            is KtDotQualifiedExpression -> links().first().receiverExpression.startsAtModifier()
            else -> false
        }

    private fun KtNameReferenceExpression.isModifier(): Boolean =
        when (val declaration = nearestDeclaration()) {
            null -> {
                getReferencedName() == "Modifier"
            }

            is KtCallableDeclaration -> {
                declaration.typeReference?.let { it.text.removeSuffix("?").substringAfterLast('.') == "Modifier" }
                    ?: (declaration as? KtProperty)?.initializer.startsAtModifier()
            }

            else -> {
                false
            }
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
