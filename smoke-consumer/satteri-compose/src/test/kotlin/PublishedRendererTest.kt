package io.github.dxkbroom.smoke

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdCode
import io.github.dxkbroom.satteri.MdInlineCode
import io.github.dxkbroom.satteri.MdRoot
import io.github.dxkbroom.satteri.Satteri
import io.github.dxkbroom.satteri.compose.SatteriMarkdown
import io.github.dxkbroom.satteri.compose.SatteriMarkdownDefaults
import io.github.dxkbroom.satteri.compose.SatteriRenderers
import kotlin.test.assertNotNull

private val publishedRenderers = SatteriRenderers {
    block<MdCode> { node, scope ->
        Text(node.language ?: "Code")
        scope.Default()
    }
    inline<MdInlineCode> { node, scope -> scope.append(node.value.uppercase()) }
}

/** Compiles the public native composable API against Maven artifacts. */
@Composable
fun PublishedDocument(root: MdRoot) {
    SatteriMarkdown(
        root = root,
        renderers = publishedRenderers,
        style = SatteriMarkdownDefaults.style().copy(selectable = true),
    )
}

val PublishedRendererTest by testSuite {
    test("loads the native parser and renderer registry from Maven coordinates") {
        val root = Satteri.Default.markdownToMdast("# Markdown\n\n`sample`")
        assertNotNull(root.children.firstOrNull())
        assertNotNull(publishedRenderers)
    }
}
