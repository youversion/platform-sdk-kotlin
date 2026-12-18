package com.youversion.platform.detekt

import com.intellij.psi.PsiElement
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.components.KaDiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.api.diagnostics.KaSeverity
import org.jetbrains.kotlin.analysis.api.resolution.KaCall
import org.jetbrains.kotlin.analysis.api.resolution.KaCallableMemberCall
import org.jetbrains.kotlin.analysis.api.resolution.KaCompoundAccessCall
import org.jetbrains.kotlin.analysis.api.resolution.KaErrorCallInfo
import org.jetbrains.kotlin.analysis.api.resolution.KaExplicitReceiverValue
import org.jetbrains.kotlin.analysis.api.resolution.KaFunctionCall
import org.jetbrains.kotlin.analysis.api.resolution.KaImplicitInvokeCall
import org.jetbrains.kotlin.analysis.api.resolution.KaPartiallyAppliedSymbol
import org.jetbrains.kotlin.analysis.api.resolution.KaSmartCastedReceiverValue
import org.jetbrains.kotlin.analysis.api.resolution.successfulCallOrNull
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaFunctionType
import org.jetbrains.kotlin.analysis.api.types.KaIntersectionType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtArrayAccessExpression
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtDestructuringDeclaration
import org.jetbrains.kotlin.psi.KtDestructuringDeclarationEntry
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtOperationExpression
import org.jetbrains.kotlin.psi.KtParenthesizedExpression
import org.jetbrains.kotlin.psi.KtPostfixExpression
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtPsiUtil
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtUnaryExpression
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.KtWhenConditionInRange
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType
import org.jetbrains.kotlin.psi.psiUtil.isAncestor
import org.jetbrains.kotlin.psi.psiUtil.parents

/**
 * Reports a function annotated with Compose's `@Composable` that computes a value from a ViewModel's state, such as
 * `state.selectedVerses.size`, instead of reading a computed property on `State`.
 *
 * The state is any value whose type is, or extends, a class named `State` nested in a subclass of
 * `androidx.lifecycle.ViewModel`, such as a `SomeViewModel.State` parameter, a local delegated from
 * `viewModel.state.collectAsStateWithLifecycle()`, `viewModel.state.value`, or the implicit receiver inside
 * `with(state)` or a composable extension on `State`, where a call such as `countNotes()`, a member extension such as
 * `item.isTagged()`, an invoked function-typed property, or a bare `size` is checked too, and the receiver passed to an
 * explicit `invoke` of an extension function value. A local `val` whose initializer only reads properties from the
 * state, such as `val verses = state.selectedVerses` or `val title = (state.confirmation)!!`, is checked like that
 * read, and so is a call that invokes it. A `val` destructured from the state, such as `val (notes) = state`, or from
 * such a read is checked the same way. Compose's own `State<T>`, a `var`, a delegated local, and a lambda parameter
 * or local of another type are not the state. A composable's parameter defaults are checked like its body, and a
 * composable declared inside another is checked only on its own. A chain from the state is reported at its first call,
 * or at its first `size`, `lastIndex`, `indices` or `length` unless `State` declares that property itself, and only
 * once when it reads the state again inside. A chain continues through parentheses and `!!`. An infix call such as
 * `state hasNote id`, a membership check such as `1 in state.selected`, `1 !in state.selected` or a `when` branch
 * `in state.selected`, and an index such as `state[0]` on the state, or on such a chain, are reported whole unless
 * their own chain ends at a rendering call. Rendering calls end the chain unreported: a call that resolves to a
 * function named `forEach`, `forEachIndexed`, `let`, `toString` or `format`, even under an import alias, or that is
 * written with one of those names and invokes a value or constructs a class, that is not a local alias of the state,
 * Kotlin's `to`, a `@Composable` function or function value, called by name, dotted, infix or as an index, that
 * returns non-null `Unit` where it is called, and a call that takes a `stringResource` or `pluralStringResource`
 * argument, directly or through local `val`s holding the result of a top-level function of that name, plain,
 * backticked or package-qualified, unless it resolves to a check such as `contains` or `filter`, even under an import
 * alias, or is written as one and invokes a value or constructs a class. A rendering call that does not compile is
 * reported.
 *
 * Layout, animation and formatting stay in the composable, so a chain is not reported in the arguments of a call that
 * is made on a value whose type is Compose's `Modifier` and returns a non-null `Modifier`, whether the call is dotted,
 * infix, an operator, an augmented assignment such as `+=`, an index, or on the implicit receiver inside `with` or
 * `run`. A read inside the `Modifier` a call, property, range check or bound reference is made on, including a smart
 * cast one, one that is invoked, and one passed as the receiver of an extension function value, is checked, and so is a
 * read that is, is in, or is under a call that does not compile, even inside an exempt call or a lambda passed to the
 * call that does not compile. The rule asks the compiler for every type and call, so detekt runs it only with type
 * resolution. A chain is also not reported in the arguments other than lambdas of a call to a function named `format`,
 * `LaunchedEffect`, `DisposableEffect` or `animate…`, or of the top-level `stringResource` or `pluralStringResource`,
 * or in the `count` argument of `items` or `itemsIndexed`. The call is matched by the function it resolves to, whether
 * written plainly or backticked, so a parameter or local function value of that name does not count, and neither
 * does a call that is a local alias of the state. A lambda or anonymous function inside one of these, such as a
 * `clickable` callback, is checked.
 */
class ComposableDerivesState(
    config: Config,
) : Rule(
        config,
        "A composable reads values from a ViewModel's State; a value computed from them is a computed property on State.",
    ),
    RequiresAnalysisApi {
    private var fileErrors: Lazy<List<PsiElement>> = lazyOf(emptyList())

    override fun visitKtFile(file: KtFile) {
        fileErrors =
            lazy {
                analyze(file) {
                    file
                        .collectDiagnostics(KaDiagnosticCheckerFilter.EXTENDED_AND_COMMON_CHECKERS)
                        .filter { it.severity == KaSeverity.ERROR }
                        .map { it.psi }
                }
            }
        super.visitKtFile(file)
    }

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        if (!function.isComposable()) return
        val scopes = function.valueParameters.mapNotNull { it.defaultValue } + listOfNotNull(function.bodyExpression)
        val chainEnds =
            scopes.flatMap { scope ->
                scope.collectDescendantsOfType<KtQualifiedExpression>().filter { it.isChainEnd() } +
                    scope.collectDescendantsOfType<KtCallExpression>().filter { it.parent !is KtQualifiedExpression } +
                    scope.collectDescendantsOfType<KtNameReferenceExpression>().filter { it.isBareDerivedProperty() } +
                    scope.collectDescendantsOfType<KtBinaryExpression>().filter { it.operationToken in infixTokens } +
                    scope.collectDescendantsOfType<KtArrayAccessExpression>() +
                    scope.collectDescendantsOfType<KtWhenConditionInRange>().mapNotNull { it.rangeExpression }
            }
        val candidates =
            chainEnds
                .filter { it.enclosingComposable() == function }
                .mapNotNull { it.derivation() }
                .distinct()
        val derivations = candidates.filterNot { it.isLayoutAnimationOrFormatting() }
        derivations
            .filterNot { derivation -> derivations.any { it !== derivation && it.isAncestor(derivation, true) } }
            .forEach { derivation ->
                val whenCondition = derivation.parent as? KtWhenConditionInRange
                val membershipRange =
                    (derivation as? KtBinaryExpression)?.takeIf { it.operationToken in membershipTokens }?.right
                        ?: derivation.takeIf { whenCondition != null }
                val stateReads =
                    membershipRange?.receiverChainFromRoot()
                        ?: derivation
                            .collectDescendantsOfType<KtExpression>()
                            .asSequence()
                            .filter { it !== derivation && it !is KtParenthesizedExpression }
                val stateName =
                    stateReads
                        .firstOrNull {
                            it.aliasedStateSteps() != null ||
                                ((it.parent as? KtCallExpression)?.calleeExpression != it && it.isScreenState())
                        }?.text ?: "this"
                val derivationText = whenCondition?.text ?: derivation.text
                report(
                    Finding(
                        Entity.from(derivation),
                        "`$derivationText` computes a value from `$stateName` in a composable. Add it to `State` " +
                            "as a computed property, such as `val selectedVerseCount: Int get() = " +
                            "selectedVerses.size`, and read that property here.",
                    ),
                )
            }
    }

    private fun KtExpression.derivation(): KtExpression? {
        val whenCondition = (parent as? KtWhenConditionInRange)?.takeIf { it.rangeExpression == this }
        val operand =
            when {
                whenCondition != null -> indexedCollection()
                this is KtBinaryExpression -> membershipRange() ?: left
                this is KtArrayAccessExpression -> arrayExpression
                else -> return stateSteps()?.firstDerivation()
            }?.unwrapped() ?: return null
        val operation = whenCondition?.operationReference ?: this
        if ((operation.rendersComposable() && !operation.isUnresolved()) || operation.buildsPair()) return null
        val isReported =
            operation.hasScreenStateReceiver() || operand.stateSteps()?.none { it.endsChainUnreported() } == true
        return when {
            isReported -> this
            whenCondition != null -> stateSteps()?.firstDerivation()
            else -> null
        }
    }

    private fun KtExpression.stateSteps(): List<KtExpression>? {
        val links = (this as? KtQualifiedExpression)?.links().orEmpty()
        val root = (links.firstOrNull()?.receiverExpression ?: this).unwrapped()
        val steps =
            if (root.readsImplicitScreenState()) {
                listOf(root) + links
            } else if (root.aliasedStateSteps() != null) {
                links
            } else if ((root as? KtCallExpression)?.calleeExpression?.aliasedStateSteps() != null) {
                listOf(root) + links
            } else {
                val stateLinkIndex =
                    links.indexOfFirst { link ->
                        link.receiverExpression.isScreenState() ||
                            link.selectorExpression?.readsImplicitScreenState() == true ||
                            link.screenStateInvokeArgument() != null
                    }
                if (stateLinkIndex < 0) return null
                links.drop(stateLinkIndex)
            }
        return steps
    }

    private fun List<KtExpression>.firstDerivation(): KtExpression? {
        forEach { step ->
            if (step.endsChainUnreported()) return null
            val selector = (step as? KtQualifiedExpression)?.selectorExpression ?: step
            if (selector is KtCallExpression || (selector as? KtNameReferenceExpression)?.isDerivedProperty() == true) {
                return step
            }
        }
        return null
    }

    private fun KtNameReferenceExpression.isDerivedProperty(): Boolean =
        getReferencedName() in derivedProperties &&
            analyze(this) {
                val owner =
                    resolveToCall()
                        ?.successfulCallOrNull<KaCallableMemberCall<*, *>>()
                        ?.partiallyAppliedSymbol
                        ?.signature
                        ?.symbol
                        ?.fakeOverrideOriginal
                        ?.containingDeclaration as? KaClassSymbol
                owner == null || !isScreenState(owner.defaultType)
            }

    private fun KtExpression.aliasedStateSteps(): List<KtExpression>? {
        val (initializer, isDestructured) = localValueInitializer() ?: return null
        if (isDestructured && initializer.isScreenState()) return emptyList()
        return initializer.stateSteps()?.takeIf { steps ->
            steps.all { ((it as? KtQualifiedExpression)?.selectorExpression ?: it) is KtNameReferenceExpression } &&
                steps.firstDerivation() == null
        }
    }

    private fun KtExpression.localValueInitializer(): Pair<KtExpression, Boolean>? {
        if (this !is KtNameReferenceExpression) return null
        val declaration =
            analyze(this) {
                resolveToCall()
                    ?.successfulCallOrNull<KaCallableMemberCall<*, *>>()
                    ?.partiallyAppliedSymbol
                    ?.signature
                    ?.symbol
                    ?.psi
            }
        val property = (declaration as? KtProperty)?.takeIf { it.isLocal && !it.isVar }
        val destructuring =
            ((declaration as? KtDestructuringDeclarationEntry)?.parent as? KtDestructuringDeclaration)
                ?.takeIf { !it.isVar }
        return property?.initializer?.unwrapped()?.let { it to false }
            ?: destructuring?.initializer?.unwrapped()?.let { it to true }
    }

    private fun KtExpression.endsChainUnreported(): Boolean {
        val call = ((this as? KtQualifiedExpression)?.selectorExpression ?: this) as? KtCallExpression ?: return false
        val callName = call.calledName()
        val isRenderingCall = callName in renderingCalls && call.calleeExpression?.aliasedStateSteps() == null
        return (isRenderingCall && !call.isUnresolved()) ||
            (call.rendersComposable() && !call.isUnresolved()) ||
            call.buildsPair() ||
            (call.formatsWithResources() && callName !in decidingCalls && !call.isUnresolved())
    }

    private fun KtCallExpression.calledName(): String? {
        val isImplicitInvoke =
            analyze(this) { resolveToCall()?.successfulCallOrNull<KaCall>() is KaImplicitInvokeCall }
        return resolvedFunctionName().takeUnless { isImplicitInvoke } ?: calleeName()
    }

    private fun KtExpression.unwrapped(): KtExpression {
        val inner = KtPsiUtil.safeDeparenthesize(this)
        val base = (inner as? KtPostfixExpression)?.takeIf { it.operationToken == KtTokens.EXCLEXCL }?.baseExpression
        return base?.unwrapped() ?: inner
    }

    private fun KtExpression.isLayoutAnimationOrFormatting(): Boolean {
        val ancestors = parents.takeWhile { it !is KtLambdaExpression && it !is KtNamedFunction }.toList()
        val isExempt =
            ancestors.firstNotNullOfOrNull { ancestor ->
                when (ancestor) {
                    is KtQualifiedExpression -> ancestor.receiverModifierCallSide(this)
                    is KtCallExpression -> ancestor.modifierCallSide(this)
                    is KtBinaryExpression -> ancestor.modifierCallSide(this)
                    is KtUnaryExpression -> ancestor.modifierCallSide(this)
                    is KtArrayAccessExpression -> ancestor.modifierCallSide(this)
                    is KtWhenConditionInRange -> ancestor.modifierCallSide(this)
                    is KtCallableReferenceExpression -> false.takeIf { ancestor.receiverExpression.isModifier() }
                    is KtValueArgument -> true.takeIf { ancestor.isLayoutAnimationOrFormattingArgument() }
                    else -> null
                }
            } == true
        val chain = (this as? KtQualifiedExpression)?.links().orEmpty()
        val enclosingCalls = parents.takeWhile { it !is KtNamedFunction || !it.isComposable() }
        return isExempt && (listOf(this) + chain + enclosingCalls).none { it.isUnresolved() }
    }

    private fun PsiElement.isUnresolved(): Boolean {
        val call =
            when (this) {
                is KtQualifiedExpression -> {
                    selectorExpression
                }

                is KtCallExpression,
                is KtBinaryExpression,
                is KtUnaryExpression,
                is KtArrayAccessExpression,
                is KtWhenConditionInRange,
                -> {
                    this
                }

                else -> {
                    null
                }
            } ?: return false
        val callee =
            when (call) {
                is KtCallExpression -> call.calleeExpression
                is KtOperationExpression -> call.operationReference
                is KtWhenConditionInRange -> call.operationReference
                else -> null
            }
        return analyze(call) { call.resolveToCall() is KaErrorCallInfo } ||
            fileErrors.value.any { error -> error == this || error == call || callee?.isAncestor(error) == true }
    }

    private fun KtElement.buildsPair(): Boolean =
        analyze(this) {
            val call = resolveToCall()?.successfulCallOrNull<KaCallableMemberCall<*, *>>()
            call
                ?.partiallyAppliedSymbol
                ?.signature
                ?.symbol
                ?.callableId == pairCallableId
        }

    private fun KtElement.rendersComposable(): Boolean =
        analyze(this) {
            val signature =
                resolveToCall()
                    ?.successfulCallOrNull<KaCallableMemberCall<*, *>>()
                    ?.partiallyAppliedSymbol
                    ?.let { symbol ->
                        symbol.signature.takeIf {
                            composableClassId in it.symbol.annotations ||
                                symbol.dispatchReceiver
                                    ?.type
                                    ?.takeIf { type -> type is KaFunctionType }
                                    ?.annotations
                                    ?.contains(composableClassId) == true
                        }
                    }
            signature != null && signature.returnType.isUnitType && !signature.returnType.isNullable
        }

    private fun KtQualifiedExpression.screenStateInvokeArgument(): KtExpression? {
        val call = selectorExpression as? KtCallExpression ?: return null
        return analyze(call) {
            val memberCall = call.resolveToCall()?.successfulCallOrNull<KaCallableMemberCall<*, *>>()
            val isInvoke = memberCall != null && isExtensionFunctionValueInvoke(memberCall.partiallyAppliedSymbol)
            val receiverArgument =
                (memberCall as? KaFunctionCall<*>)
                    ?.takeIf { isInvoke }
                    ?.valueArgumentMapping
                    ?.keys
                    ?.firstOrNull()
            receiverArgument?.takeIf { argument -> argument.expressionType?.let { isScreenState(it) } == true }
        }
    }

    private fun isExtensionFunctionValueInvoke(symbol: KaPartiallyAppliedSymbol<*, *>): Boolean =
        symbol.extensionReceiver == null &&
            symbol.signature.symbol.callableId
                ?.callableName
                ?.asString() == "invoke" &&
            (symbol.dispatchReceiver?.type as? KaFunctionType)?.hasReceiver == true

    private fun KtValueArgument.isLayoutAnimationOrFormattingArgument(): Boolean {
        val argument = getArgumentExpression()?.takeIf { it !is KtLambdaExpression } ?: return false
        val call = getStrictParentOfType<KtCallExpression>() ?: return false
        if (call.calleeExpression?.aliasedStateSteps() != null) return false
        val callName = call.resolvedFunctionName() ?: return false
        return when (callName) {
            in lazyListCalls -> argument.isCountArgumentOf(call)
            in resourceCalls -> call.holdsResourceText()
            in layoutAnimationAndFormattingCalls -> true
            else -> callName.startsWith("animate")
        }
    }

    private fun KtCallExpression.resolvedFunctionName(): String? =
        analyze(this) {
            val symbol = resolveToCall()?.successfulCallOrNull<KaFunctionCall<*>>()?.signature?.symbol
            (symbol as? KaNamedFunctionSymbol)?.name?.asString()
        }

    private fun KtExpression.isCountArgumentOf(call: KtCallExpression): Boolean =
        analyze(call) {
            call
                .resolveToCall()
                ?.successfulCallOrNull<KaFunctionCall<*>>()
                ?.valueArgumentMapping
                ?.get(this@isCountArgumentOf)
                ?.symbol
                ?.name
                ?.asString() == "count"
        }

    private fun KtQualifiedExpression.receiverModifierCallSide(read: KtExpression): Boolean? =
        selectorExpression?.takeIf { receiverExpression.isAncestor(read) }?.modifierCallSide(read)

    private fun KtElement.modifierCallSide(read: KtExpression): Boolean? =
        analyze(this) {
            val callInfo = resolveToCall() ?: return@analyze null
            if (callInfo is KaErrorCallInfo) return@analyze false
            val compoundOperationCall =
                (callInfo.successfulCallOrNull<KaCall>() as? KaCompoundAccessCall)?.compoundOperation?.operationCall
            val call =
                compoundOperationCall
                    ?: callInfo.successfulCallOrNull<KaCallableMemberCall<*, *>>()
                    ?: return@analyze null
            val symbol = call.partiallyAppliedSymbol
            val arguments =
                if (compoundOperationCall != null) {
                    listOfNotNull((this@modifierCallSide as? KtBinaryExpression)?.right)
                } else {
                    (call as? KaFunctionCall<*>)?.valueArgumentMapping?.keys.orEmpty()
                }
            val isArgument = arguments.any { it.isAncestor(read) }
            val receiverArgument = arguments.firstOrNull()?.takeIf { isExtensionFunctionValueInvoke(symbol) }
            val explicitReceivers =
                listOfNotNull(symbol.extensionReceiver, symbol.dispatchReceiver).mapNotNull { receiver ->
                    val explicit = (receiver as? KaSmartCastedReceiverValue)?.original ?: receiver
                    (explicit as? KaExplicitReceiverValue)?.let { it.expression to receiver.type }
                }
            val receivers =
                explicitReceivers + listOfNotNull(receiverArgument?.expressionType?.let { receiverArgument to it })
            val invokedOwner =
                (parent as? KtQualifiedExpression)
                    ?.takeIf { it.selectorExpression == this@modifierCallSide }
                    ?.receiverExpression
            val invokedTypes =
                listOfNotNull(
                    symbol.dispatchReceiver?.type,
                    invokedOwner?.takeIf { it.isAncestor(read) }?.expressionType,
                ).takeIf { call is KaImplicitInvokeCall && !isArgument }
            val readReceiverTypes =
                receivers.filter { (expression, _) -> expression.isAncestor(read) }.map { it.second } +
                    invokedTypes.orEmpty()
            when {
                readReceiverTypes.isNotEmpty() -> {
                    false.takeIf { readReceiverTypes.any { it.isSubtypeOf(modifierClassId) } }
                }

                isArgument -> {
                    val receiverType =
                        receiverArgument?.expressionType ?: (symbol.extensionReceiver ?: symbol.dispatchReceiver)?.type
                    val returnType = symbol.signature.returnType
                    true.takeIf {
                        receiverType?.isSubtypeOf(modifierClassId) == true &&
                            returnType.isSubtypeOf(modifierClassId) &&
                            !returnType.isNullable
                    }
                }

                else -> {
                    null
                }
            }
        }

    private fun KtExpression?.isModifier(): Boolean =
        this != null && analyze(this) { expressionType?.isSubtypeOf(modifierClassId) } == true

    private fun KtExpression.isScreenState(): Boolean =
        analyze(this) { expressionType?.let { isScreenState(it) } == true }

    private fun KtExpression.readsImplicitScreenState(): Boolean =
        (this is KtNameReferenceExpression || this is KtCallExpression) &&
            (
                hasScreenStateReceiver() ||
                    (this as? KtCallExpression)?.calleeExpression?.readsImplicitScreenState() == true
            )

    private fun KtElement.hasScreenStateReceiver(): Boolean =
        analyze(this) {
            val call = resolveToCall()?.successfulCallOrNull<KaCallableMemberCall<*, *>>()
            val symbol = call?.partiallyAppliedSymbol
            listOfNotNull(symbol?.dispatchReceiver, symbol?.extensionReceiver).any { isScreenState(it.type) }
        }

    private fun KtNameReferenceExpression.isBareDerivedProperty(): Boolean =
        getReferencedName() in derivedProperties &&
            parent !is KtQualifiedExpression &&
            parent !is KtCallExpression &&
            (parent as? KtCallableReferenceExpression)?.callableReference != this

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

    private fun KtExpression.enclosingComposable(): KtNamedFunction? =
        parents.filterIsInstance<KtNamedFunction>().firstOrNull { it.isComposable() }

    private fun KtNamedFunction.isComposable(): Boolean =
        annotationEntries.isNotEmpty() && analyze(this) { composableClassId in symbol.annotations }

    private fun KtCallExpression.formatsWithResources(): Boolean =
        valueArguments.any { argument -> argument.getArgumentExpression()?.unwrapped()?.holdsResourceText() == true }

    private fun KtCallExpression.calleeName(): String? =
        (calleeExpression as? KtNameReferenceExpression)?.getReferencedName() ?: calleeExpression?.text

    private fun KtExpression.holdsResourceText(): Boolean {
        val call = (this as? KtDotQualifiedExpression)?.selectorExpression ?: this
        if (call !is KtCallExpression) {
            val (initializer, isDestructured) = localValueInitializer() ?: return false
            return !isDestructured && initializer.holdsResourceText()
        }
        if (call.calleeName() !in resourceCalls) return false
        return analyze(call) {
            val signature = call.resolveToCall()?.successfulCallOrNull<KaFunctionCall<*>>()?.signature
            val callableId = signature?.symbol?.callableId
            callableId != null &&
                callableId.classId == null &&
                signature.receiverType == null &&
                callableId.callableName.asString() in resourceCalls
        }
    }

    private fun KtQualifiedExpression.links(): List<KtQualifiedExpression> =
        generateSequence(this) { it.receiverExpression.unwrapped() as? KtQualifiedExpression }
            .toList()
            .reversed()

    private fun KtBinaryExpression.membershipRange(): KtExpression? =
        right?.takeIf { operationToken in membershipTokens }?.indexedCollection()

    private fun KtExpression.indexedCollection(): KtExpression =
        unwrapped().let { range ->
            (range as? KtArrayAccessExpression)
                ?.takeUnless { it.rendersComposable() && !it.isUnresolved() }
                ?.arrayExpression ?: range
        }

    private fun KtExpression.receiverChainFromRoot(): Sequence<KtExpression> =
        generateSequence(unwrapped()) {
            when (it) {
                is KtQualifiedExpression -> it.receiverExpression.unwrapped()
                is KtArrayAccessExpression -> it.arrayExpression?.unwrapped()
                is KtCallExpression -> it.calleeExpression
                else -> null
            }
        }.toList().asReversed().asSequence()

    private fun KtQualifiedExpression.isChainEnd(): Boolean =
        (parent as? KtQualifiedExpression)?.receiverExpression != this

    private companion object {
        val composableClassId = ClassId.fromString("androidx/compose/runtime/Composable")
        val modifierClassId = ClassId.fromString("androidx/compose/ui/Modifier")
        val viewModelClassId = ClassId.fromString("androidx/lifecycle/ViewModel")
        val pairCallableId = CallableId(FqName("kotlin"), Name.identifier("to"))
        val derivedProperties = setOf("size", "lastIndex", "indices", "length")
        val membershipTokens = setOf(KtTokens.IN_KEYWORD, KtTokens.NOT_IN)
        val infixTokens = membershipTokens + KtTokens.IDENTIFIER
        val renderingCalls = setOf("forEach", "forEachIndexed", "let", "toString", "format")
        val resourceCalls = setOf("stringResource", "pluralStringResource")
        val decidingCalls =
            setOf(
                "all",
                "any",
                "binarySearch",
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
                "get",
                "getOrDefault",
                "getOrElse",
                "getValue",
                "indexOf",
                "lastIndexOf",
                "none",
                "startsWith",
            )
        val layoutAnimationAndFormattingCalls =
            setOf(
                "format",
                "LaunchedEffect",
                "DisposableEffect",
            )
        val lazyListCalls = setOf("items", "itemsIndexed")
    }
}
