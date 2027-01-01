package io.github.dxkbroom.diff.review

import de.infix.testBalloon.framework.core.testSuite
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val id = DiffFileId("file")
private val change =
    FileChange.Modified(FileVersion("file.kt", "old"), FileVersion("file.kt", "new"))

val ComparisonTest by testSuite {
    test("exact alignment reconstructs revisions across randomized repeated line edits") {
        val random = Random(42)
        repeat(150) {
            val before =
                List(random.nextInt(0, 24)) { TextLine(('a' + random.nextInt(5)).toString()) }
            val after =
                List(random.nextInt(0, 24)) { TextLine(('a' + random.nextInt(5)).toString()) }
            val patch = buildPatch(id, change, before, after, 1, DiffLimits())
            assertEquals(DiffQuality.Exact, patch.quality)
            val rebuilt = mutableListOf<TextLine>()
            var oldCursor = 1
            for (hunk in patch.hunks) {
                rebuilt += before.subList(oldCursor - 1, hunk.before.start - 1)
                for (line in hunk.lines) {
                    when (line) {
                        is PatchLine.Context -> {
                            assertEquals(before[line.before - 1], line.text)
                            assertEquals(after[line.after - 1], line.text)
                            rebuilt += line.text
                        }
                        is PatchLine.Removed -> assertEquals(before[line.before - 1], line.text)
                        is PatchLine.Added -> {
                            assertEquals(after[line.after - 1], line.text)
                            rebuilt += line.text
                        }
                    }
                }
                oldCursor = hunk.before.endExclusive
            }
            rebuilt += before.subList(oldCursor - 1, before.size)
            assertEquals(after, rebuilt)
        }
    }

    test("exact work budget has explicitly marked coarse replacement preserving common edges") {
        val before = textLines("start\nalpha\nbeta\nend\n")
        val after = textLines("start\none\ntwo\nend\n")
        val patch = buildPatch(id, change, before, after, 0, DiffLimits(maxWork = 1))
        assertEquals(DiffQuality.CoarseReplacement, patch.quality)
        assertEquals(DiffStats(2, 2), patch.stats)
        assertEquals(1, patch.gapBefore(0)?.count)
        assertEquals(1, patch.trailingGap()?.count)
    }

    test("text splitting preserves CRLF and unterminated last lines without phantom rows") {
        assertEquals(emptyList(), textLines(""))
        assertEquals(
            listOf(
                TextLine("first", LineEnding.CRLF),
                TextLine("", LineEnding.LF),
                TextLine("last", LineEnding.None),
            ),
            textLines("first\r\n\nlast"),
        )
        assertEquals("first\r\n\nlast", textLines("first\r\n\nlast").sourceText())
        assertEquals(1, textLines("end\n").size)
    }

    test("metadata does not read unopened revisions and context requests exact pages") {
        var reads = 0
        fun source(lines: List<TextLine>): LineSource =
            object : LineSource {
                override val lineCount = lines.size

                override suspend fun read(span: LineSpan): List<TextLine> {
                    reads++
                    assertTrue(span.count <= ContextPageSize)
                    return lines.subList(span.start - 1, span.endExclusive - 1)
                }
            }
        val before = List(300) { TextLine("line ${it + 1}") }
        val after = before.toMutableList().apply { this[150] = TextLine("changed") }
        val provider =
            ComparisonDiffSource(
                listOf(
                    TextComparison.Modified(
                        id,
                        VersionedText(change.before, source(before)),
                        VersionedText(change.after, source(after)),
                    ),
                ),
            )
        assertEquals(listOf(DiffFileSummary(id, change)), provider.files())
        assertEquals(0, reads)
        val document = assertIs<DiffDocument.Contextual>(provider.open(id))
        assertTrue(reads > 0)
        val beforeReads = reads
        val gap = document.patch.gapBefore(0) ?: error("Missing unchanged region")
        val page = document.context.read(gap, 20, 5)
        assertEquals(5, page.size)
        assertEquals(21, page.first().before)
        assertEquals("line 21", page.first().text.text)
        assertEquals(beforeReads + 2, reads)
    }

    test("missing and existing empty revisions remain distinct") {
        val empty = VersionedText(FileVersion("file.kt"), InMemoryLineSource(""))
        val added = ComparisonDiffSource(listOf(TextComparison.Added(id, empty))).open(id)
        assertIs<FileChange.Added>(added.summary.change)
        assertNull(added.summary.change.beforeVersion)
        val modified =
            ComparisonDiffSource(listOf(TextComparison.Modified(id, empty, empty))).open(id)
        assertIs<FileChange.Modified>(modified.summary.change)
        assertEquals(empty.version, modified.summary.change.beforeVersion)
        assertEquals(DiffStats(0, 0), modified.summary.stats)
    }

    test("oversized sources fail explicitly without silent partial patches") {
        val before = VersionedText(change.before, InMemoryLineSource("a\nb\nc\n"))
        val after = VersionedText(change.after, InMemoryLineSource("x\n"))
        val source =
            ComparisonDiffSource(
                listOf(TextComparison.Modified(id, before, after)),
                limits = DiffLimits(maxLinesPerSide = 2),
            )
        assertFailsWith<DiffLimitExceeded> { source.open(id) }
    }

    test("expansion merges top and bottom without duplicate unchanged rows") {
        val gap = HiddenContext(LineSpan(5, 25), LineSpan(9, 25))
        val top = ExpandedContext().reveal(gap, ContextReveal.Top, 10)
        val both = top.reveal(gap, ContextReveal.Bottom, 8)
        assertEquals(7, both.hidden(gap))
        assertEquals(ExpandedContext(17, 8), both.reveal(gap, ContextReveal.Top, 20))
        assertEquals(ExpandedContext(25, 0), both.reveal(gap, ContextReveal.All))
    }
}
