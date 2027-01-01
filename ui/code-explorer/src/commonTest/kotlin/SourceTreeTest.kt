package io.github.dxkbroom.code.explorer

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext

internal fun <T> SourceResult<T>.unwrap(): T =
    when (this) {
        is SourceResult.Ok -> value
        is SourceResult.Unavailable -> kotlin.test.fail("Source operation failed: $problem")
    }

val SourceTreeTest by testSuite {
    test("collapsing the tree cancels a pending locate and never reopens the folder") {
        val target = SourcePath.of("src/readme")
        val memory = MemorySourceTree("demo", mapOf(target to byteArrayOf()), SourceRevision("one"))
        val gate = CompletableDeferred<Unit>()
        val source =
            object : SourceTree by memory {
                override suspend fun locate(
                    directory: SourceEntry.Directory,
                    child: SourcePath,
                ): SourceResult<LocatedPage> {
                    gate.await()
                    return memory.locate(directory, child)
                }
            }
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val state = CodeExplorerState(source, scope)
            state.start()
            state.open(target)
            var revealed = false
            state.locateOpenFile { revealed = true }
            assertTrue(state.locating)
            state.collapseAll()
            gate.complete(Unit)
            assertTrue(!revealed && !state.locating)
            assertNull(state.folder(SourcePath.of("src")))
            assertEquals(target, state.activePath)
        } finally {
            scope.cancel()
        }
    }

    test("locating a nested file pages the tree without reopening its byte window") {
        val files =
            (0..140).associate {
                SourcePath.of("src/file${it.toString().padStart(3,'0')}") to byteArrayOf()
            }
        val target = SourcePath.of("src/last.kt")
        val src = SourcePath.of("src")
        val tree =
            MemorySourceTree(
                "sample",
                files + (target to ByteArray(150000) { 65 }),
                SourceRevision("v1"),
            )
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val state = CodeExplorerState(tree, scope)
            state.start()
            state.open(target)
            state.jumpTo(42000)
            val original = assertIs<FileState.Ready>(state.fileState)
            assertEquals(42000L, original.requestedOffset)
            var located: SourcePath? = null
            state.locateOpenFile { located = it }
            assertEquals(target, located)
            val folder = assertIs<FolderState.Ready>(state.folder(src))
            assertEquals(128, folder.cursor?.offset)
            assertTrue(folder.page.entries.any { it.path == target })
            state.collapseAll()
            assertNull(state.folder(src))
            assertTrue(state.fileState === original)
            assertTrue(state.canGoBack)
        } finally {
            scope.cancel()
        }
    }

    test("root shortcuts prioritize the readme and avoid duplicating the resume action") {
        val source =
            MemorySourceTree(
                "sample",
                listOf("README.md", "Cargo.toml", "docs/index.md", "src/lib.rs", ".hidden")
                    .associate { SourcePath.of(it) to byteArrayOf() },
                SourceRevision("one"),
            )
        val entries = source.list(source.root).unwrap().entries
        val readme = SourcePath.of("README.md")
        assertEquals(
            listOf("README.md", "Cargo.toml", "docs", "src"),
            rootShortcuts(entries, null, false).map { it.path.name },
        )
        assertEquals(listOf(readme), rootShortcuts(entries, null, true).map { it.path })
        assertEquals(emptyList(), rootShortcuts(entries, readme, true))
    }

    test("paths distinguish root from a path and reject traversal, separators and empty segments") {
        assertEquals(SourcePath.Root, SourcePath.of("src").parent)
        assertEquals("src/a.kt", SourcePath.of("src").child("a.kt").value)
        assertNull(SourcePath.Root.parent)
        for (value in listOf("/a", "a/", "a//b", "..", "a/../b", "a\\b", "a\u0000b")) {
            assertFailsWith<IllegalArgumentException> { SourcePath.of(value) }
        }
        assertFailsWith<IllegalArgumentException> { SourcePath.Root.child("") }
        assertFailsWith<IllegalArgumentException> { ByteRange(0, ByteRange.MaxReadBytes + 1) }
    }

    test("memory source keeps identity separate from revision and owns requested bytes") {
        val path = SourcePath.of("nested/a.kt")
        val input = "abcdef".encodeToByteArray()
        val source = MemorySourceTree("sample", mapOf(path to input), SourceRevision("one"))
        input.fill(0)
        val root = source.list(source.root).unwrap()
        val directory = assertIs<SourceEntry.Directory>(root.entries.single())
        val file = assertIs<SourceEntry.File>(source.list(directory).unwrap().entries.single())
        val page = source.read(file, ByteRange(2, 3)).unwrap()
        assertContentEquals("cde".encodeToByteArray(), page.bytes)
        page.bytes.fill(0)
        assertEquals("cde", source.read(file, ByteRange(2, 3)).unwrap().bytes.decodeToString())
        assertEquals(
            SourceProblem.InvalidRange,
            (source.read(file, ByteRange(7, 1)) as SourceResult.Unavailable).problem,
        )
        val updated =
            MemorySourceTree("sample", mapOf(path to byteArrayOf(1)), SourceRevision("two"))
        val newFile = assertIs<SourceEntry.File>(updated.stat(path).unwrap())
        assertEquals(file.id, newFile.id)
        assertNotEquals(file.revision, newFile.revision)
        assertEquals(
            SourceProblem.Changed,
            (updated.read(file, ByteRange(0, 1)) as SourceResult.Unavailable).problem,
        )
    }

    test("directory pagination never returns descendants or duplicates") {
        val source =
            MemorySourceTree(
                "pages",
                (1..300).associate {
                    SourcePath.of("folder/${it.toString().padStart(4, '0')}.txt") to byteArrayOf()
                },
                SourceRevision("one"),
            )
        val directory =
            assertIs<SourceEntry.Directory>(source.list(source.root).unwrap().entries.single())
        val first = source.list(directory).unwrap()
        assertEquals(128, first.entries.size)
        val second = source.list(directory, first.next).unwrap()
        val third = source.list(directory, second.next).unwrap()
        assertEquals(
            300,
            (first.entries + second.entries + third.entries).map { it.id }.distinct().size,
        )
        assertNull(third.next)
        assertEquals(
            SourceProblem.Changed,
            (source.list(source.root, first.next) as SourceResult.Unavailable).problem,
        )
    }

    test("UTF-8 windows preserve code point boundaries and reject invalid source") {
        val data = "a🌱z".encodeToByteArray()
        val first =
            assertIs<WindowContent.Text>(
                    decodeWindow(BytePage(0, data.copyOfRange(0, 4), data.size.toLong())),
                )
                .window
        assertEquals("a", first.text)
        assertEquals(1L, first.endExclusive)
        val second =
            assertIs<WindowContent.Text>(
                    decodeWindow(BytePage(1, data.copyOfRange(1, data.size), data.size.toLong())),
                )
                .window
        assertEquals("🌱z", second.text)
        val random =
            assertIs<WindowContent.Text>(
                    decodeWindow(BytePage(3, data.copyOfRange(3, data.size), data.size.toLong())),
                )
                .window
        assertEquals("z", random.text)
        assertEquals(5L, random.start)
        assertEquals(WindowContent.NonUtf8, decodeWindow(BytePage(0, byteArrayOf(0, 1), 2)))
        assertEquals(
            WindowContent.NonUtf8,
            decodeWindow(BytePage(0, byteArrayOf(0xff.toByte()), 1)),
        )
        assertTrue(
            assertIs<WindowContent.Text>(decodeWindow(BytePage(0, byteArrayOf(), 0)))
                .window
                .isWholeFile,
        )
    }

    test("explorer does not eagerly list nested folders or request file contents") {
        withContext(Dispatchers.Default) {
            val content = "x".repeat(300_000).encodeToByteArray()
            val path = SourcePath.of("nested/large.txt")
            val memory =
                MemorySourceTree("lazy", mapOf(path to content), SourceRevision("snapshot"))
            val listed = mutableListOf<SourcePath>()
            val reads = mutableListOf<ByteRange>()
            val source =
                object : SourceTree by memory {
                    override suspend fun list(
                        directory: SourceEntry.Directory,
                        cursor: DirectoryCursor?,
                    ): SourceResult<DirectoryPage> {
                        listed.add(directory.path)
                        return memory.list(directory, cursor)
                    }

                    override suspend fun read(
                        file: SourceEntry.File,
                        range: ByteRange,
                    ): SourceResult<BytePage> {
                        reads.add(range)
                        return memory.read(file, range)
                    }
                }
            val scope = CoroutineScope(coroutineContext + Job())
            try {
                val state = CodeExplorerState(source, scope)
                state.start()
                scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }
                assertEquals(listOf(SourcePath.Root), listed)
                assertTrue(reads.isEmpty())
                state.open(path)
                scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }
                val first = assertIs<FileState.Ready>(state.fileState)
                assertEquals(131_072L, first.nextOffset)
                state.jumpTo(250_000)
                scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }
                assertEquals(250_000L, assertIs<FileState.Ready>(state.fileState).requestedOffset)
                state.previous()
                scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }
                assertEquals(0L, assertIs<FileState.Ready>(state.fileState).requestedOffset)
                assertEquals(2, reads.size)
                assertTrue(reads.all { it.length <= ByteRange.MaxReadBytes })
            } finally {
                scope.cancel()
            }
        }
    }
}
