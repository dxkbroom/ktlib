package io.github.dxkbroom.tooling.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.components.resolveToCall
import org.jetbrains.kotlin.analysis.api.resolution.resolveSuccessfulSymbol
import org.jetbrains.kotlin.analysis.api.resolution.successfulFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtExperimentalApi
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.resolution.KtResolvable

/**
 * Library code must not implicitly choose the application's standard output. Resolve the actual
 * Kotlin callable, not its spelling, to support alias imports, overloads, local declarations and
 * arbitrary receiver methods.
 */
class NoImplicitStdout(config: Config) :
    Rule(config, "Use an injected output sink or logger instead of Kotlin's implicit stdout."),
    RequiresAnalysisApi {

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        check(expression)
    }

    override fun visitCallableReferenceExpression(expression: KtCallableReferenceExpression) {
        super.visitCallableReferenceExpression(expression)
        check(expression.callableReference)
    }

    @OptIn(KaExperimentalApi::class, KtExperimentalApi::class)
    private fun check(expression: KtExpression) {
        val prohibited =
            analyze(expression) {
                val symbol =
                    expression.resolveToCall()?.successfulFunctionCallOrNull()?.symbol
                        ?: (expression as? KtResolvable)?.resolveSuccessfulSymbol()
                            as? KaCallableSymbol
                symbol?.callableId?.asSingleFqName()?.asString() in implicitStdout
            }
        if (prohibited) {
            report(Finding(Entity.from(expression), description))
        }
    }

    private companion object {
        val implicitStdout = setOf("kotlin.io.print", "kotlin.io.println")
    }
}
