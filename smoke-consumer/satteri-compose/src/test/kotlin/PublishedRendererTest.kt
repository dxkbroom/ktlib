package io.github.dxkbroom.smoke

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdCode
import io.github.dxkbroom.satteri.MdInlineCode
import io.github.dxkbroom.satteri.MdRoot
import io.github.dxkbroom.satteri.Satteri
import io.github.dxkbroom.satteri.compose.HeadingOutline
import io.github.dxkbroom.satteri.compose.OnThisPage
import io.github.dxkbroom.satteri.compose.SatteriAstInspector
import io.github.dxkbroom.satteri.compose.SatteriMarkdown
import io.github.dxkbroom.satteri.compose.SatteriMarkdownDefaults
import io.github.dxkbroom.satteri.compose.SatteriRenderers
import io.github.dxkbroom.satteri.compose.inspectAst
import io.github.dxkbroom.satteri.compose.rememberHeadingNavigationState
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
    val outline = remember(root) { HeadingOutline.from(root) }
    val navigation = rememberHeadingNavigationState(outline)
    val scroll = rememberScrollState()
    Column {
        OnThisPage(navigation, scroll)
        Column(Modifier.weight(1f).then(navigation.viewport(scroll)).verticalScroll(scroll)) {
            SatteriMarkdown(
                root = root,
                renderers = publishedRenderers,
                style = SatteriMarkdownDefaults.style().copy(selectable = true),
                navigation = navigation,
            )
        }
    }
}

/** Independent Maven consumer compiles the reusable inspector without app dependencies. */
@Composable
fun PublishedInspector(root: MdRoot) {
    val tree = remember(root) { inspectAst(root) }
    SatteriAstInspector(tree, onSelection = { _ -> })
}

val PublishedRendererTest by testSuite {
    test("loads the native parser and renderer registry from Maven coordinates") {
        val root = Satteri.Default.markdownToMdast("# Markdown\n\n`sample`")
        assertNotNull(root.children.firstOrNull())
        assertNotNull(publishedRenderers)
    }
}
