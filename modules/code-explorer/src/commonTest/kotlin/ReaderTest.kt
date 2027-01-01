@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package io.github.dxkbroom.code.explorer

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.code.compose.HighlightStatus
import io.github.dxkbroom.lumis.*
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*

private val a = SourcePath.of("src/a.kt")
private val b = SourcePath.of("b.kt")

private fun snapshot(text: String = "a", revision: String = "1") =
    MemorySourceTree(
        "fixture",
        mapOf(a to text.encodeToByteArray(), b to "b".encodeToByteArray()),
        SourceRevision(revision),
    )

private class MutableTree(var tree: MemorySourceTree = snapshot()) : SourceTree by tree {
    var latency = 0L
    var offline = false
    var reads = 0
    var checks = 0

    override suspend fun stat(path: SourcePath): SourceResult<SourceEntry> {
        checks++
        delay(latency)
        return if (offline) SourceResult.Unavailable(SourceProblem.Forbidden) else tree.stat(path)
    }

    override suspend fun read(file: SourceEntry.File, range: ByteRange): SourceResult<BytePage> {
        reads++
        return tree.read(file, range)
    }
}

private class Parser : SyntaxHighlighter {
    override val languages = emptyList<SyntaxLanguage>()
    var calls = 0

    override suspend fun highlight(source: String, language: String): HighlightedSource {
        calls++
        delay(if (source == "a") 90 else 10)
        return plainText(source)
    }
}

val ReaderTest by testSuite {
    test("progress crosses both thresholds without losing the displayed file and retry is exact") {
        val scope = TestScope()
        val tree = MutableTree()
        val state = CodeExplorerState(tree, scope)
        state.open(a)
        scope.advanceUntilIdle()
        val shown = assertNotNull(state.displayedFile)
        tree.latency = 500
        tree.offline = true
        state.open(b)
        scope.advanceTimeBy(140)
        assertEquals(OpeningPhase.Quiet, state.pending?.phase)
        scope.runCurrent()
        assertEquals(OpeningPhase.Progress, state.pending?.phase)
        scope.advanceTimeBy(260)
        scope.runCurrent()
        assertEquals(OpeningPhase.Detail, state.pending?.phase)
        assertSame(shown, state.fileState)
        scope.advanceUntilIdle()
        assertSame(shown, state.fileState)
        assertEquals(b, state.failure?.path)
        assertFalse(state.stale)
        tree.offline = false
        state.retry()
        scope.advanceUntilIdle()
        assertEquals(b, state.activePath)
        assertNull(state.failure)
        assertNull(state.pending)
        scope.cancel()
    }

    test("a cached click supersedes even a non-cooperative read") {
        val scope = TestScope()
        val tree = snapshot()
        val source =
            object : ImmutableSourceTree by tree {
                override suspend fun read(
                    file: SourceEntry.File,
                    range: ByteRange,
                ): SourceResult<BytePage> {
                    if (file.path == b) withContext(NonCancellable) { delay(900) }
                    return tree.read(file, range)
                }
            }
        val state = CodeExplorerState(source, scope)
        state.open(a)
        scope.advanceUntilIdle()
        state.open(b)
        scope.advanceTimeBy(450)
        state.open(a)
        assertNull(state.pending)
        scope.advanceUntilIdle()
        assertEquals(a, state.activePath)
        assertNull(state.failure)
        scope.cancel()
    }

    test(
        "a preview finishes in place while the next file loads and revisits skip parsing and stat",
    ) {
        val scope = TestScope()
        val tree = MutableTree()
        val parser = Parser()
        val reader =
            Reader(
                object : ImmutableSourceTree, SourceTree by tree {},
                scope,
                parser,
                ReaderPolicy(),
                StandardTestDispatcher(scope.testScheduler),
            )
        reader.open(a)
        scope.advanceTimeBy(40)
        scope.runCurrent()
        assertEquals(HighlightStatus.Loading, reader.document?.status)
        assertNull(reader.pending)
        tree.latency = 180
        reader.open(b)
        scope.advanceTimeBy(60)
        val colored = assertNotNull(reader.document)
        assertEquals(HighlightStatus.Ready, colored.status)
        assertEquals(b, reader.pending?.path)
        scope.advanceUntilIdle()
        assertEquals("b", reader.document?.source)
        reader.open(a)
        assertSame(colored, reader.document)
        scope.advanceUntilIdle()
        assertEquals(2, parser.calls)
        assertEquals(2, tree.checks)
        assertEquals(2, tree.reads)
        scope.cancel()
    }

    test("validation keeps the cached version visible until a changed or missing source resolves") {
        val scope = TestScope()
        val tree = MutableTree(snapshot("123456789"))
        val state = CodeExplorerState(tree, scope)
        state.open(a)
        scope.advanceUntilIdle()
        state.jumpTo(6)
        scope.advanceUntilIdle()
        val old = assertNotNull(state.displayedFile)
        state.open(b)
        scope.advanceUntilIdle()
        tree.offline = true
        tree.latency = 500
        state.open(a)
        assertSame(old, state.displayedFile)
        assertNull(state.pending)
        scope.advanceUntilIdle()
        assertTrue(state.stale)
        assertSame(old, state.displayedFile)
        tree.offline = false
        tree.tree = snapshot("new", "2")
        state.retry()
        scope.advanceUntilIdle()
        assertFalse(state.stale)
        assertEquals(0L, state.displayedFile?.requestedOffset)
        assertEquals(SourceRevision("2"), state.displayedFile?.file?.revision)
        assertFalse(state.canGoBack)
        state.open(a)
        scope.advanceUntilIdle()
        assertEquals(4, tree.reads)
        scope.cancel()
    }

    test("window eviction retains byte history and failed jumps never change that history") {
        val scope = TestScope()
        val tree = MutableTree(snapshot("0123456789"))
        val state = CodeExplorerState(tree, scope, policy = ReaderPolicy(cachedWindows = 1))
        state.open(a)
        scope.advanceUntilIdle()
        state.jumpTo(3)
        scope.advanceUntilIdle()
        state.open(b)
        scope.advanceUntilIdle()
        state.open(a)
        scope.advanceUntilIdle()
        assertEquals(4, tree.reads)
        assertEquals(3L, state.displayedFile?.requestedOffset)
        tree.offline = true
        state.jumpTo(8)
        scope.advanceUntilIdle()
        tree.offline = false
        state.previous()
        scope.advanceUntilIdle()
        assertEquals(0L, state.displayedFile?.requestedOffset)
        assertFalse(state.canGoBack)
        scope.cancel()
    }

    test("workspace revisits preserve tree state and evict the least recently used session") {
        val scope = TestScope()
        val workspace = CodeExplorerWorkspace<String>(scope, Parser(), capacity = 2)
        val tree = snapshot()
        val original = workspace.open("first", tree)
        original.toggleFolder(SourcePath.of("src"))
        original.tree.select(a.value)
        scope.advanceUntilIdle()
        val second = workspace.open("second", MutableTree().apply { latency = 500 })
        second.open(a)
        scope.runCurrent()
        assertSame(original, workspace.open("first", tree))
        workspace.open("third", snapshot())
        scope.advanceUntilIdle()
        assertNull(workspace["second"])
        assertNull(second.displayedFile)
        assertIs<FolderState.Ready>(original.folder(SourcePath.of("src")))
        assertEquals(setOf(a.value), original.tree.selectedKeys)
        scope.cancel()
    }
}
