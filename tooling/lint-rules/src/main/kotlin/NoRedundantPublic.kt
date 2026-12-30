package io.github.dxkbroom.tooling.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolVisibility
import org.jetbrains.kotlin.analysis.api.symbols.directlyOverriddenSymbols
import org.jetbrains.kotlin.analysis.api.symbols.symbol
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.ExplicitApiMode
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtPropertyAccessor

/** Omit public when it is Kotlin's default; keep explicit API and visibility-widening overrides. */
class NoRedundantPublic(config: Config) :
    Rule(config, "Omit redundant public visibility modifiers."), RequiresAnalysisApi {

    @OptIn(KaExperimentalApi::class)
    override fun visitDeclaration(declaration: KtDeclaration) {
        super.visitDeclaration(declaration)
        if (
            languageVersionSettings.getFlag(AnalysisFlags.explicitApiMode) !=
                ExplicitApiMode.DISABLED
        )
            return
        val keyword = declaration.modifierList?.getModifier(KtTokens.PUBLIC_KEYWORD) ?: return
        val overridden =
            if (declaration is KtPropertyAccessor) declaration.property else declaration
        val redundant =
            !overridden.hasModifier(KtTokens.OVERRIDE_KEYWORD) ||
                analyze(overridden) {
                    val callable = overridden.symbol as? KaCallableSymbol
                    callable?.directlyOverriddenSymbols?.any {
                        it.visibility == KaSymbolVisibility.PUBLIC
                    } == true
                }
        if (redundant) report(Finding(Entity.from(keyword), description))
    }
}
