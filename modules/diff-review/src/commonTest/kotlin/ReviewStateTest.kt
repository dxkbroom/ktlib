@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package io.github.dxkbroom.diff.review

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.lumis.HighlightedSource
import io.github.dxkbroom.lumis.SyntaxHighlighter
import io.github.dxkbroom.lumis.SyntaxLanguage
import io.github.dxkbroom.lumis.plainText
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent

private val plain =
    object : SyntaxHighlighter {
        override val languages = emptyList<SyntaxLanguage>()

        override suspend fun highlight(source: String, language: String): HighlightedSource =
            plainText(source)
    }

private fun testState(source: DiffSource, scope: TestScope): DiffReviewState =
    DiffReviewState(source, plain, { "plaintext" }, scope, maxOpenFiles = 2, maxContextPages = 2)

val ReviewStateTest by testSuite {
    test("selection survives context expansion and split layout changes") {
        val scope = TestScope()
        val id = DiffFileId("file")
        val original = List(40) { "line ${it + 1}" }.joinToString("\n", postfix = "\n")
        val updated = original.replace("line 20\n", "changed\n")
        val source =
            ComparisonDiffSource(
                listOf(
                    TextComparison.Modified(
                        id,
                        VersionedText(FileVersion("file"), InMemoryLineSource(original)),
                        VersionedText(FileVersion("file"), InMemoryLineSource(updated)),
                    ),
                ),
            )
        val document = assertIs<DiffDocument.Contextual>(source.open(id))
        val fixed =
            object : DiffSource {
                override suspend fun files() = listOf(document.summary)

                override suspend fun open(id: DiffFileId) = document
            }
        val state = testState(fixed, scope)
        state.reloadFiles()
        scope.runCurrent()
        assertIs<ReviewLoad.Ready<List<DiffFileSummary>>>(state.files)
        state.open(id)
        scope.runCurrent()
        state.selectLine(id, DiffSide.After, 20)
        val selection = state.selection
        val gap = checkNotNull(document.patch.gapBefore(0))
        state.expand(id, gap, ContextReveal.All)
        state.layout = DiffLayout.Split
        assertEquals(selection, state.selection)
        assertEquals(0, state.expansion(id, gap).hidden(gap))
        assertEquals("changed\n", state.selectedText())
        assertNull(state.page(id, gap, 0))
        state.loadPage(id, gap, 0)
        scope.runCurrent()
        assertIs<ReviewLoad.Ready<ContextPage>>(state.page(id, gap, 0))
    }

    test("copying across an unavailable patch-only gap refuses partial output") {
        val scope = TestScope()
        val source =
            PatchDiffSource.parse(
                "--- a/file\n+++ b/file\n@@ -1,1 +1,1 @@\n-old1\n+new1\n@@ -5,1 +5,1 @@\n-old5\n+new5",
            )
        val id = source.files().single().id
        val state = testState(source, scope)
        state.selectLine(id, DiffSide.After, 1)
        state.selectLine(id, DiffSide.After, 5)
        assertNull(state.selectedText())
        assertTrue(state.isSelected(id, DiffSide.After, 3))
        state.clearSelection()
        assertNull(state.selection)
    }

    test("file tree groups paths and finds a renamed original path") {
        val files =
            listOf(
                DiffFileSummary(DiffFileId("one"), FileChange.Added(FileVersion("src/main/a.kt"))),
                DiffFileSummary(
                    DiffFileId("two"),
                    FileChange.Renamed(FileVersion("old/b.kt"), FileVersion("src/b.kt")),
                ),
            )
        val collapsed = reviewTree(files, "", setOf("src"))
        assertEquals(1, collapsed.size)
        assertTrue(assertIs<TreeRow.Directory>(collapsed.single()).collapsed)
        val found = reviewTree(files, "old/b", setOf("src"))
        assertEquals(2, found.size)
        assertEquals(1, reviewTree(files, "old/b", emptySet(), setOf("src")).size)
        assertEquals(DiffFileId("two"), assertIs<TreeRow.File>(found.last()).file.id)
    }
}
