package io.github.dxkbroom.code.explorer

import kotlin.jvm.JvmInline

/** A path is relative to a provider's root, not a filesystem path or a URL. */
@JvmInline
value class SourcePath private constructor(val value: String) {
    val name: String
        get() = value.substringAfterLast('/')

    val parent: SourcePath?
        get() = if (value.isEmpty()) null else of(value.substringBeforeLast('/', ""))

    fun child(name: String): SourcePath {
        require(name.isNotEmpty() && '/' !in name)
        return of(if (value.isEmpty()) name else "$value/$name")
    }

    override fun toString(): String = value

    companion object {
        val Root = SourcePath("")

        fun of(value: String): SourcePath {
            require(
                value.isEmpty() ||
                    value.split('/').all {
                        it.isNotEmpty() && it != "." && it != ".." && '\\' !in it && '\u0000' !in it
                    },
            ) {
                "Expected a normalized root-relative path"
            }
            return SourcePath(value)
        }
    }
}

/** A provider-scoped identity that does not change merely because the contents are edited. */
@JvmInline
value class SourceId(val value: String) {
    init {
        require(value.isNotBlank())
    }
}

/** An opaque snapshot/version key; equality is meaningful only with the originating source. */
@JvmInline
value class SourceRevision(val value: String) {
    init {
        require(value.isNotBlank())
    }
}

sealed interface SourceEntry {
    val path: SourcePath
    val id: SourceId
    val revision: SourceRevision

    data class Directory(
        override val path: SourcePath,
        override val id: SourceId,
        override val revision: SourceRevision,
    ) : SourceEntry

    data class File(
        override val path: SourcePath,
        override val id: SourceId,
        override val revision: SourceRevision,
        val sizeBytes: Long,
    ) : SourceEntry {
        init {
            require(sizeBytes >= 0)
        }
    }

    data class Unsupported(
        override val path: SourcePath,
        override val id: SourceId,
        override val revision: SourceRevision,
        val kind: UnsupportedKind,
    ) : SourceEntry
}

enum class UnsupportedKind {
    SymbolicLink,
    Submodule,
    SpecialFile,
}

/** Each request is bounded independently of file size; offsets are bytes, never UTF-16 offsets. */
data class ByteRange(val offset: Long, val length: Int) {
    init {
        require(offset >= 0 && length in 1..MaxReadBytes && offset <= Long.MAX_VALUE - length)
    }

    companion object {
        const val MaxReadBytes = 256 * 1024
    }
}

data class BytePage(val offset: Long, val bytes: ByteArray, val totalBytes: Long) {
    init {
        require(offset >= 0 && totalBytes >= offset && bytes.size <= totalBytes - offset)
    }

    val endExclusive: Long
        get() = offset + bytes.size

    val hasMore: Boolean
        get() = endExclusive < totalBytes
}

data class DirectoryCursor(
    val directoryId: SourceId,
    val revision: SourceRevision,
    val offset: Int,
) {
    init {
        require(offset >= 0)
    }
}

data class DirectoryPage(
    val entries: List<SourceEntry>,
    val next: DirectoryCursor?,
)

data class LocatedPage(val page: DirectoryPage, val cursor: DirectoryCursor?)

sealed interface SourceProblem {
    data object Missing : SourceProblem

    data object Changed : SourceProblem

    data object NotDirectory : SourceProblem

    data object NotFile : SourceProblem

    data object InvalidRange : SourceProblem

    data object RangeUnsupported : SourceProblem

    data object Forbidden : SourceProblem

    data object TooLarge : SourceProblem

    data object RateLimited : SourceProblem

    data class Transport(val message: String) : SourceProblem
}

sealed interface SourceResult<out T> {
    data class Ok<T>(val value: T) : SourceResult<T>

    data class Unavailable(val problem: SourceProblem) : SourceResult<Nothing>
}

/**
 * Read-only lazy source provider. Implementations must not load a whole tree or file as a side
 * effect of listing or stat. Reads are against an explicit file revision; report Changed rather
 * than returning bytes from another revision.
 */
interface SourceTree {
    val root: SourceEntry.Directory

    suspend fun stat(path: SourcePath): SourceResult<SourceEntry>

    suspend fun list(
        directory: SourceEntry.Directory,
        cursor: DirectoryCursor? = null,
    ): SourceResult<DirectoryPage>

    /**
     * Find the page containing a direct child. Providers with an index can avoid sequential scans.
     */
    suspend fun locate(
        directory: SourceEntry.Directory,
        child: SourcePath,
    ): SourceResult<LocatedPage> {
        require(child.parent == directory.path)
        var cursor: DirectoryCursor? = null
        repeat(MaximumDirectoryEntries / DirectoryPageSize + 1) {
            when (val page = list(directory, cursor)) {
                is SourceResult.Unavailable -> return page
                is SourceResult.Ok -> {
                    if (page.value.entries.any { it.path == child })
                        return SourceResult.Ok(LocatedPage(page.value, cursor))
                    val next =
                        page.value.next ?: return SourceResult.Unavailable(SourceProblem.Missing)
                    if (next.offset <= (cursor?.offset ?: 0))
                        return SourceResult.Unavailable(SourceProblem.Changed)
                    cursor = next
                }
            }
        }
        return SourceResult.Unavailable(SourceProblem.TooLarge)
    }

    suspend fun read(file: SourceEntry.File, range: ByteRange): SourceResult<BytePage>
}

internal const val DirectoryPageSize = 128
internal const val MaximumDirectoryEntries = 25_000

internal fun directoryPage(
    directory: SourceEntry.Directory,
    entries: List<SourceEntry>,
    cursor: DirectoryCursor?,
): SourceResult<DirectoryPage> {
    if (
        cursor != null &&
            (cursor.directoryId != directory.id || cursor.revision != directory.revision)
    ) {
        return SourceResult.Unavailable(SourceProblem.Changed)
    }
    val offset = cursor?.offset ?: 0
    if (offset > entries.size) return SourceResult.Unavailable(SourceProblem.InvalidRange)
    val end = minOf(offset + DirectoryPageSize, entries.size)
    return SourceResult.Ok(
        DirectoryPage(
            entries.subList(offset, end),
            if (end < entries.size) DirectoryCursor(directory.id, directory.revision, end)
            else null,
        ),
    )
}

internal val sourceEntryOrder =
    compareBy<SourceEntry>(
        { it !is SourceEntry.Directory },
        { it.path.name.lowercase() },
        { it.path.name },
    )

/**
 * Every path and revision stays fixed for this provider's lifetime. Cache hits skip metadata I/O.
 */
interface ImmutableSourceTree : SourceTree
