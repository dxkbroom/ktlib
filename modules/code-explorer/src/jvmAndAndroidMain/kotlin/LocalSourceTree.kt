package io.github.dxkbroom.code.explorer

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Disk-backed provider for desktop JVM and Android with a caller-approved directory root. */
class LocalSourceTree
private constructor(
    private val base: Path,
    override val root: SourceEntry.Directory,
) : SourceTree {
    /** Resolve a supported entry for a host action, rechecking the approved root at invocation. */
    suspend fun localPath(path: SourcePath): SourceResult<Path> = disk {
        val candidate = base.resolve(path.value).normalize()
        if (!candidate.startsWith(base))
            return@disk SourceResult.Unavailable(SourceProblem.Forbidden)
        if (entry(base, path) is SourceEntry.Unsupported)
            return@disk SourceResult.Unavailable(SourceProblem.Forbidden)
        SourceResult.Ok(candidate)
    }

    override suspend fun stat(path: SourcePath): SourceResult<SourceEntry> = disk {
        SourceResult.Ok(entry(base, path))
    }

    override suspend fun list(
        directory: SourceEntry.Directory,
        cursor: DirectoryCursor?,
    ): SourceResult<DirectoryPage> =
        when (val result = listing(directory, cursor, null)) {
            is SourceResult.Unavailable -> result
            is SourceResult.Ok -> SourceResult.Ok(result.value.page)
        }

    override suspend fun locate(
        directory: SourceEntry.Directory,
        child: SourcePath,
    ): SourceResult<LocatedPage> = listing(directory, null, child)

    private suspend fun listing(
        directory: SourceEntry.Directory,
        cursor: DirectoryCursor?,
        child: SourcePath?,
    ): SourceResult<LocatedPage> = disk {
        val actual = entry(base, directory.path)
        if (actual !is SourceEntry.Directory)
            return@disk SourceResult.Unavailable(SourceProblem.NotDirectory)
        if (actual != directory) return@disk SourceResult.Unavailable(SourceProblem.Changed)
        if (
            cursor != null &&
                (cursor.directoryId != directory.id || cursor.revision != directory.revision)
        ) {
            return@disk SourceResult.Unavailable(SourceProblem.Changed)
        }
        val entries = mutableListOf<SourceEntry>()
        Files.newDirectoryStream(resolve(base, directory.path)).use { stream ->
            for (child in stream) {
                currentCoroutineContext().ensureActive()
                val name = child.fileName.toString()
                val childPath = runCatching { directory.path.child(name) }.getOrNull() ?: continue
                if (entries.size >= MaximumDirectoryEntries)
                    return@disk SourceResult.Unavailable(SourceProblem.TooLarge)
                val metadata = entry(base, childPath)
                entries.add(metadata)
            }
        }
        if (entry(base, directory.path) != actual)
            return@disk SourceResult.Unavailable(SourceProblem.Changed)
        entries.sortWith(sourceEntryOrder)
        val start =
            if (child == null) cursor
            else {
                val index = entries.indexOfFirst { it.path == child }
                if (index < 0) return@disk SourceResult.Unavailable(SourceProblem.Missing)
                if (index < DirectoryPageSize) null
                else
                    DirectoryCursor(
                        actual.id,
                        actual.revision,
                        index / DirectoryPageSize * DirectoryPageSize,
                    )
            }
        when (val result = directoryPage(actual, entries, start)) {
            is SourceResult.Unavailable -> result
            is SourceResult.Ok -> SourceResult.Ok(LocatedPage(result.value, start))
        }
    }

    override suspend fun read(file: SourceEntry.File, range: ByteRange): SourceResult<BytePage> =
        disk {
            val actual = entry(base, file.path)
            if (actual !is SourceEntry.File)
                return@disk SourceResult.Unavailable(SourceProblem.NotFile)
            if (actual != file) return@disk SourceResult.Unavailable(SourceProblem.Changed)
            if (range.offset > file.sizeBytes)
                return@disk SourceResult.Unavailable(SourceProblem.InvalidRange)
            val count = minOf(range.length.toLong(), file.sizeBytes - range.offset).toInt()
            val buffer = ByteBuffer.allocate(count)
            Files.newByteChannel(
                    resolve(base, file.path),
                    StandardOpenOption.READ,
                    LinkOption.NOFOLLOW_LINKS,
                )
                .use { channel ->
                    channel.position(range.offset)
                    while (buffer.hasRemaining()) {
                        currentCoroutineContext().ensureActive()
                        if (channel.read(buffer) < 0) break
                    }
                }
            if (buffer.hasRemaining() || entry(base, file.path) != file) {
                return@disk SourceResult.Unavailable(SourceProblem.Changed)
            }
            SourceResult.Ok(BytePage(range.offset, buffer.array(), file.sizeBytes))
        }

    companion object {
        suspend fun open(root: Path): SourceResult<LocalSourceTree> = disk {
            val base = root.toRealPath()
            val metadata = entry(base, SourcePath.Root)
            if (metadata !is SourceEntry.Directory)
                return@disk SourceResult.Unavailable(SourceProblem.NotDirectory)
            SourceResult.Ok(LocalSourceTree(base, metadata))
        }
    }
}

private suspend fun <T> disk(block: suspend () -> SourceResult<T>): SourceResult<T> =
    withContext(Dispatchers.IO) {
        try {
            block()
        } catch (_: NoSuchFileException) {
            SourceResult.Unavailable(SourceProblem.Missing)
        } catch (_: AccessDeniedException) {
            SourceResult.Unavailable(SourceProblem.Forbidden)
        } catch (_: SecurityException) {
            SourceResult.Unavailable(SourceProblem.Forbidden)
        } catch (error: IOException) {
            SourceResult.Unavailable(
                SourceProblem.Transport(error.message ?: "Filesystem operation failed"),
            )
        }
    }

private fun resolve(base: Path, path: SourcePath): Path {
    var resolved = base
    if (path.value.isEmpty()) return resolved
    val segments = path.value.split('/')
    for ((index, segment) in segments.withIndex()) {
        resolved = resolved.resolve(segment)
        if (index < segments.lastIndex && Files.isSymbolicLink(resolved)) {
            throw AccessDeniedException(resolved.toString())
        }
    }
    return resolved
}

private fun entry(base: Path, path: SourcePath): SourceEntry {
    val resolved = resolve(base, path)
    val attributes =
        Files.readAttributes(resolved, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    val id = SourceId("disk:$base:${path.value}")
    val revision =
        SourceRevision(
            "${attributes.fileKey()}:${attributes.lastModifiedTime()}:${attributes.size()}",
        )
    return when {
        attributes.isDirectory -> SourceEntry.Directory(path, id, revision)
        attributes.isRegularFile -> SourceEntry.File(path, id, revision, attributes.size())
        else ->
            SourceEntry.Unsupported(
                path,
                id,
                revision,
                if (attributes.isSymbolicLink) UnsupportedKind.SymbolicLink
                else UnsupportedKind.SpecialFile,
            )
    }
}
