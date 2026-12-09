package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtClassBody
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtProperty

/** Reports a property declared after a function, at the top level of a file or in a class or object body. */
class PropertiesBeforeFunctions(
    config: Config,
) : Rule(config, "Properties come before functions, in a file and in a class body.") {
    override fun visitKtFile(file: KtFile) {
        super.visitKtFile(file)
        checkOrder(file.declarations)
    }

    override fun visitClassBody(classBody: KtClassBody) {
        super.visitClassBody(classBody)
        checkOrder(classBody.declarations)
    }

    private fun checkOrder(declarations: List<KtDeclaration>) {
        val firstFunction = declarations.indexOfFirst { it is KtNamedFunction }
        if (firstFunction < 0) return
        declarations
            .drop(firstFunction + 1)
            .filterIsInstance<KtProperty>()
            .forEach {
                report(Finding(Entity.from(it), "Move `${it.name}` above the first function."))
            }
    }
}
