package io.github.dxkbroom.diff.review

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNull

val PatchTest by testSuite {
    test("unified patch preserves numbers, omitted context, and newline markers") {
        val patch =
            assertIs<DiffDocument.PatchOnly>(
                    parseUnifiedPatch(
                            """
                            diff --git a/src/main.kt b/src/main.kt
                            --- a/src/main.kt
                            +++ b/src/main.kt
                            @@ -2,3 +2,3 @@ main
                             context
                            -old
                            +new
                             next
                            @@ -9,1 +9,1 @@ ending
                            -old eof
                            \ No newline at end of file
                            +new eof
                            """
                                .trimIndent(),
                        )
                        .single(),
                )
                .patch
        assertIs<FileChange.Modified>(patch.change)
        assertEquals("src/main.kt", patch.change.displayPath)
        assertEquals(DiffStats(2, 2), patch.stats)
        assertEquals(HiddenContext(LineSpan(1, 1), LineSpan(1, 1)), patch.gapBefore(0))
        assertEquals(HiddenContext(LineSpan(5, 4), LineSpan(5, 4)), patch.gapBefore(1))
        assertNull(patch.trailingGap())
        val first = patch.hunks.first().lines
        assertEquals(PatchLine.Context(2, 2, TextLine("context")), first.first())
        assertEquals(PatchLine.Removed(3, TextLine("old")), first[1])
        assertEquals(PatchLine.Added(3, TextLine("new")), first[2])
        assertEquals(LineEnding.None, patch.hunks.last().lines.first().text.ending)
        assertEquals(LineEnding.LF, patch.hunks.last().lines.last().text.ending)
    }

    test("empty-file addition, deletion, and rename retain distinct identities") {
        val documents =
            parseUnifiedPatch(
                """
                diff --git a/empty b/empty
                new file mode 100644
                diff --git a/removed b/removed
                deleted file mode 100644
                diff --git a/old.kt b/new.kt
                similarity index 100%
                rename from old.kt
                rename to new.kt
                """
                    .trimIndent(),
            )
        assertEquals(FileChange.Added(FileVersion("empty")), documents[0].summary.change)
        assertEquals(FileChange.Deleted(FileVersion("removed")), documents[1].summary.change)
        assertEquals(
            FileChange.Renamed(FileVersion("old.kt"), FileVersion("new.kt")),
            documents[2].summary.change,
        )
        documents.forEach { assertEquals(DiffStats(0, 0), it.summary.stats) }
    }

    test("zero-line insertion spans are one-based cursors, not phantom lines") {
        val patch =
            assertIs<DiffDocument.PatchOnly>(
                    parseUnifiedPatch(
                            "--- /dev/null\n+++ b/file.kt\n@@ -0,0 +1,2 @@\n+val a = 1\n+val b = 2",
                        )
                        .single(),
                )
                .patch
        assertIs<FileChange.Added>(patch.change)
        assertEquals(LineSpan(1, 0), patch.hunks.single().before)
        assertEquals(LineSpan(1, 2), patch.hunks.single().after)
        assertEquals(0, patch.beforeLineCount)
    }

    test("binary changes remain explicit") {
        val document =
            parseUnifiedPatch(
                    "diff --git a/image.png b/image.png\nBinary files a/image.png and b/image.png differ",
                )
                .single()
        assertIs<DiffDocument.Binary>(document)
        assertNull(document.summary.stats)
        assertNull(document.textPatch)
    }

    test("Git quoted UTF-8 paths decode without path lookups") {
        val document =
            parseUnifiedPatch(
                    "diff --git \"a/caf\\303\\251.kt\" \"b/caf\\303\\251.kt\"\nold mode 100644\nnew mode 100755",
                )
                .single()
        assertEquals("café.kt", document.summary.change.displayPath)
    }

    test("truncated, inconsistent or combined hunks reject instead of inventing lines") {
        assertFails { parseUnifiedPatch("--- a/file\n+++ b/file\n@@ -1,3 +1,2 @@\n-old\n+new") }
        assertFails { parseUnifiedPatch("diff --cc file\n@@@ -1,1 -2,2 +3,3 @@@") }
        assertFails { parseUnifiedPatch("--- a/file\n+++ b/file\n@@ -2,1 +8,1 @@\n-old\n+new") }
    }

    test("split layout pairs change groups and preserves side positions") {
        val lines =
            listOf(
                PatchLine.Context(1, 1, TextLine("same")),
                PatchLine.Removed(2, TextLine("old one")),
                PatchLine.Removed(3, TextLine("old two")),
                PatchLine.Added(2, TextLine("new one")),
                PatchLine.Context(4, 3, TextLine("keep")),
            )
        val rows = splitRows(lines)
        assertEquals(4, rows.size)
        assertEquals(lines[1], rows[1].before)
        assertEquals(lines[3], rows[1].after)
        assertEquals(lines[2], rows[2].before)
        assertNull(rows[2].after)
        assertEquals(rows[3].before, rows[3].after)
    }
}
