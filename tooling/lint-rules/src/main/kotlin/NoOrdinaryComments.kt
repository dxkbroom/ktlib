package io.github.dxkbroom.tooling.lint

import com.intellij.psi.PsiComment
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens

/** Ordinary implementation comments are prohibited; declaration documentation belongs in KDoc. */
class NoOrdinaryComments(config: Config) :
    Rule(config, "Remove ordinary comments or document a declaration with KDoc.") {

    override fun visitComment(comment: PsiComment) {
        super.visitComment(comment)
        val type = comment.node.elementType
        if (type == KtTokens.EOL_COMMENT || type == KtTokens.BLOCK_COMMENT) {
            report(Finding(Entity.from(comment), description))
        }
    }
}
