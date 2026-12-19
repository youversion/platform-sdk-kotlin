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
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtNullableType
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtSecondaryConstructor
import org.jetbrains.kotlin.psi.KtTypeReference

/**
 * Reports a ViewModel whose surface is not MVI's `state`, `events` and `onAction`, or whose surface has the wrong shape.
 *
 * A ViewModel is a class whose supertype name ends in `ViewModel`. Its surface is every non-private, non-protected,
 * non-override property, function and `val`/`var` constructor parameter. Secondary constructors and nested types such
 * as `State`, `Action` and `Event` are not part of it. The shape is:
 * - `state` is a `val` declared as a non-null `StateFlow<…>`, and every ViewModel has one that callers can reach.
 * - `events`, when present, is a `val` declared as a non-null `Flow<…>`.
 * - `onAction`, when present, is a function taking exactly one parameter typed with the ViewModel's own `Action`,
 *   written `Action` or qualified by the ViewModel's name, and the ViewModel nests a sealed `Action`.
 * - The companion object holds only factories: functions declared to return `ViewModelProvider.Factory`, written
 *   in full or as an imported `Factory`.
 *
 * Anything else needs `@Suppress("MviViewModelSurface")` with a reason.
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
        val members =
            (klass.primaryConstructorParameters.filter { it.hasValOrVar() } + klass.declarations)
                .filterIsInstance<KtNamedDeclaration>()
                .filter { it !is KtClassOrObject && it !is KtSecondaryConstructor }
        members
            .filter { it.isReachableByCallers() && it.name !in allowedNames }
            .forEach {
                it.report(
                    "`${it.name}` is part of ${klass.name}'s surface. Make it private, then take its input as " +
                        "an `Action` through `onAction`, or expose its value as a property on `State`.",
                )
            }
        checkState(
            klass,
            members.filter { state ->
                state.name == "state" && privateModifiers.none { state.hasModifier(it) }
            },
        )
        members.filter { it.name == "events" }.forEach { it.checkEvents() }
        members.filter { it.name == "onAction" }.forEach { it.checkOnAction(klass) }
        klass.companionObjects.flatMap { it.declarations }.forEach { it.checkFactory(klass) }
    }

    private fun checkState(
        klass: KtClass,
        states: List<KtNamedDeclaration>,
    ) {
        if (states.isEmpty()) {
            report(
                Finding(
                    Entity.atName(klass),
                    "${klass.name} has no `state`. Expose the screen's state as `val state: StateFlow<State>`.",
                ),
            )
        }
        states
            .filterNot { it.isValOfType("StateFlow") }
            .forEach { it.report("Declare `state` as `val state: StateFlow<State>`, with its type written out.") }
    }

    private fun KtNamedDeclaration.checkEvents() {
        if (!isValOfType("Flow")) {
            report("Declare `events` as `val events: Flow<Event>`, with its type written out.")
        }
    }

    private fun KtNamedDeclaration.checkOnAction(klass: KtClass) {
        val parameters = (this as? KtNamedFunction)?.valueParameters
        val parameter = parameters?.singleOrNull()?.takeUnless { it.isVarArg }
        if (parameter?.typeReference?.text?.isActionOf(klass) != true) {
            report("Make `onAction` a function taking exactly one parameter, `action: Action`.")
        } else if (klass.declarations.none { it is KtClass && it.name == "Action" && it.isSealed() }) {
            report("Nest a `sealed interface Action` in ${klass.name}, because `onAction` takes its own `Action`.")
        }
    }

    private fun KtDeclaration.checkFactory(klass: KtClass) {
        val returnTypeName = (this as? KtNamedFunction)?.typeReference?.text
        val isFactory = returnTypeName == "Factory" || returnTypeName?.endsWith("ViewModelProvider.Factory") == true
        if (!isFactory) {
            report(
                Finding(
                    Entity.from(this),
                    "${klass.name}'s companion object holds only factories, functions declared to return " +
                        "`ViewModelProvider.Factory`. Move this out of the ViewModel.",
                ),
            )
        }
    }

    private fun KtNamedDeclaration.report(message: String) = report(Finding(Entity.from(this), message))

    private fun KtNamedDeclaration.isValOfType(typeName: String): Boolean {
        val valTypeReference =
            when (this) {
                is KtProperty -> typeReference.takeUnless { isVar }
                is KtParameter -> typeReference.takeUnless { isMutable }
                else -> null
            }
        return valTypeReference?.takeUnless { it.typeElement is KtNullableType }?.simpleName() == typeName
    }

    private fun String.isActionOf(klass: KtClass): Boolean =
        this == "Action" || this == "${klass.name}.Action" || endsWith(".${klass.name}.Action")

    private fun KtTypeReference.simpleName(): String = text.substringBefore('<').substringAfterLast('.').trim()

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
        val privateModifiers = listOf(KtTokens.PRIVATE_KEYWORD, KtTokens.PROTECTED_KEYWORD)
        val hiddenModifiers = privateModifiers + KtTokens.OVERRIDE_KEYWORD
    }
}
