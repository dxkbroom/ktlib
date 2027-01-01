package io.github.dxkbroom.code.explorer

/** An immutable snapshot for fixtures, embedded examples and content not backed by disk. */
class MemorySourceTree(
    sourceKey: String,
    files: Map<SourcePath, ByteArray>,
    revision: SourceRevision,
) : ImmutableSourceTree {
    init {
        require(sourceKey.isNotBlank())
        require(SourcePath.Root !in files)
    }

    private val contents = files.mapValues { (_, bytes) -> bytes.copyOf() }
    private val entries =
        buildMap<SourcePath, SourceEntry> {
            fun identity(path: SourcePath) = SourceId("memory:$sourceKey:${path.value}")
            put(
                SourcePath.Root,
                SourceEntry.Directory(SourcePath.Root, identity(SourcePath.Root), revision),
            )
            for ((path, bytes) in contents) {
                put(path, SourceEntry.File(path, identity(path), revision, bytes.size.toLong()))
                var parent = path.parent
                while (parent != null && parent !in this) {
                    put(parent, SourceEntry.Directory(parent, identity(parent), revision))
                    parent = parent.parent
                }
            }
            require(
                contents.keys.all {
                    it.parent?.let { parent -> get(parent) } is SourceEntry.Directory
                },
            ) {
                "A file cannot also serve as a directory"
            }
        }
    private val children =
        entries.values
            .filter { it.path.parent != null }
            .groupBy { it.path.parent }
            .mapValues { (_, nodes) -> nodes.sortedWith(sourceEntryOrder) }

    override val root = entries.getValue(SourcePath.Root) as SourceEntry.Directory

    override suspend fun stat(path: SourcePath): SourceResult<SourceEntry> =
        entries[path]?.let { SourceResult.Ok(it) }
            ?: SourceResult.Unavailable(SourceProblem.Missing)

    override suspend fun list(
        directory: SourceEntry.Directory,
        cursor: DirectoryCursor?,
    ): SourceResult<DirectoryPage> {
        val actual =
            entries[directory.path] ?: return SourceResult.Unavailable(SourceProblem.Missing)
        if (actual !is SourceEntry.Directory)
            return SourceResult.Unavailable(SourceProblem.NotDirectory)
        if (directory != actual) return SourceResult.Unavailable(SourceProblem.Changed)
        return directoryPage(directory, children[directory.path].orEmpty(), cursor)
    }

    override suspend fun read(file: SourceEntry.File, range: ByteRange): SourceResult<BytePage> {
        val actual = entries[file.path] ?: return SourceResult.Unavailable(SourceProblem.Missing)
        if (actual !is SourceEntry.File) return SourceResult.Unavailable(SourceProblem.NotFile)
        if (file != actual) return SourceResult.Unavailable(SourceProblem.Changed)
        if (range.offset > actual.sizeBytes)
            return SourceResult.Unavailable(SourceProblem.InvalidRange)
        val bytes = contents.getValue(file.path)
        val start = range.offset.toInt()
        val end = minOf(range.offset + range.length, actual.sizeBytes).toInt()
        return SourceResult.Ok(
            BytePage(range.offset, bytes.copyOfRange(start, end), actual.sizeBytes),
        )
    }
}
