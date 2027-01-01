package io.github.dxkbroom.code.explorer

import de.infix.testBalloon.framework.core.testSuite
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import kotlin.test.assertEquals
import kotlin.test.assertIs

val LocalSourceTreeTest by testSuite {
    test("locate resolves a later page with a valid back cursor") {
        val root = Files.createTempDirectory("code-locate")
        try {
            repeat(129) { Files.createFile(root.resolve("file$it")) }
            Files.createFile(root.resolve("z"))
            val tree = LocalSourceTree.open(root).unwrap()
            assertEquals(
                root.toRealPath().resolve("z"),
                tree.localPath(SourcePath.of("z")).unwrap(),
            )
            val result = tree.locate(tree.root, SourcePath.of("z")).unwrap()
            assertEquals(128, result.cursor?.offset)
            assertEquals(result.page, tree.list(tree.root, result.cursor).unwrap())
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    test("filesystem reads from an arbitrary byte offset without loading the whole file") {
        val root = Files.createTempDirectory("code-explorer")
        try {
            val filePath = root.resolve("large.txt")
            Files.newByteChannel(filePath, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
                .use {
                    it.position(10_000_000)
                    it.write(java.nio.ByteBuffer.wrap("right here".encodeToByteArray()))
                }
            val source = LocalSourceTree.open(root).unwrap()
            val file = assertIs<SourceEntry.File>(source.stat(SourcePath.of("large.txt")).unwrap())
            assertEquals(10_000_010L, file.sizeBytes)
            assertEquals(
                "right here",
                source.read(file, ByteRange(10_000_000, 10)).unwrap().bytes.decodeToString(),
            )
            Files.writeString(filePath, "changed")
            assertEquals(
                SourceProblem.Changed,
                (source.read(file, ByteRange(0, 1)) as SourceResult.Unavailable).problem,
            )
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
