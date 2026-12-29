package io.github.dxkbroom.tooling.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.fullyExpandedType
import org.jetbrains.kotlin.analysis.api.types.type
import org.jetbrains.kotlin.psi.KtAnnotationEntry

/**
 * Require TestBalloon for test declarations. Resolve the annotation's class instead of matching its
 * source name: import aliases and Kotlin type aliases cannot hide a Jupiter test, and unrelated
 * annotations with the same short name are not findings.
 */
class NoJupiterTest(config: Config) :
    Rule(config, "Use TestBalloon testSuite/test instead of the JUnit Jupiter @Test annotation."),
    RequiresAnalysisApi {

    @OptIn(KaExperimentalApi::class)
    override fun visitAnnotationEntry(annotationEntry: KtAnnotationEntry) {
        super.visitAnnotationEntry(annotationEntry)
        val reference = annotationEntry.typeReference ?: return
        val prohibited =
            analyze(reference) {
                val annotationType = reference.type.fullyExpandedType as? KaClassType
                annotationType?.classId?.asSingleFqName()?.asString() ==
                    "org.junit.jupiter.api.Test"
            }
        if (prohibited) {
            report(Finding(Entity.from(annotationEntry), description))
        }
    }
}
