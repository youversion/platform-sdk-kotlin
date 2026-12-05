package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty

/**
 * Reports a property or parameter named for a runtime, duration or timeout whose name does not end in its unit,
 * such as `runtimeSeconds` or `TIMEOUT_MILLIS`.
 *
 * A [kotlin.time.Duration] carries its own unit, so a declaration typed `Duration`, or initialized from an
 * extension such as `5.minutes`, is not reported.
 */
class TimeNameUnitSuffix(
    config: Config,
) : Rule(config, "A runtime, duration or timeout name ends in its unit, unless it is a `Duration`.") {
    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)
        if (property.initializer.isDurationExtension()) return
        check(property)
    }

    override fun visitParameter(parameter: KtParameter) {
        super.visitParameter(parameter)
        check(parameter)
    }

    private fun check(declaration: KtCallableDeclaration) {
        val name = declaration.name ?: return
        if (!timeWord.containsMatchIn(name) || unitSuffix.containsMatchIn(name)) return
        if (declaration.typeReference
                ?.text
                ?.substringAfterLast('.')
                ?.removeSuffix("?") == "Duration"
        ) {
            return
        }
        report(
            Finding(
                Entity.from(declaration),
                "Name `$name` after its unit, such as `${name}Seconds`, or type it as a `Duration`.",
            ),
        )
    }

    private fun KtExpression?.isDurationExtension(): Boolean =
        (this as? KtDotQualifiedExpression)?.selectorExpression?.text in durationExtensions

    private companion object {
        val timeWord = Regex("runtime|duration|timeout", RegexOption.IGNORE_CASE)
        val unitSuffix =
            Regex(
                "(nanos|nanoseconds|micros|microseconds|millis|milliseconds|ms|seconds|minutes|hours|days)$",
                RegexOption.IGNORE_CASE,
            )
        val durationExtensions =
            setOf("nanoseconds", "microseconds", "milliseconds", "seconds", "minutes", "hours", "days")
    }
}
