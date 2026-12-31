package io.github.dxkbroom.diff.review

/**
 * Parses Git/unified text patches without consulting the filesystem or inventing missing context.
 */
class PatchDiffSource private constructor(private val documents: List<DiffDocument>) : DiffSource {
    private val byId = documents.associateBy { it.summary.id }

    override suspend fun files(): List<DiffFileSummary> = documents.map { it.summary }

    override suspend fun open(id: DiffFileId): DiffDocument =
        byId[id] ?: error("Unknown diff file: ${id.value}")

    companion object {
        fun parse(patch: String): PatchDiffSource = PatchDiffSource(parseUnifiedPatch(patch))
    }
}

fun parseUnifiedPatch(patch: String): List<DiffDocument> {
    if (patch.isBlank()) return emptyList()
    val lines = patch.split('\n')
    val documents = mutableListOf<DiffDocument>()
    var current: ParsedFile? = null
    var index = 0

    fun flush() {
        val file = current ?: return
        documents += file.finish(DiffFileId("patch:${documents.size}"))
        current = null
    }

    while (index < lines.size) {
        val raw = lines[index]
        val line = raw.removeSuffix("\r")
        when {
            line.startsWith("diff --git ") -> {
                flush()
                val (before, after) = parseGitHeader(line.removePrefix("diff --git "))
                current = ParsedFile(before, after)
                index++
            }
            line.startsWith("--- ") -> {
                if (current?.hasMarker == true) flush()
                val file = current ?: ParsedFile(null, null).also { current = it }
                require(index + 1 < lines.size && lines[index + 1].startsWith("+++ ")) {
                    "Expected +++ file header at patch line ${index + 2}"
                }
                file.before = parseMarker(line.removePrefix("--- "), "a/")
                file.after =
                    parseMarker(lines[index + 1].removeSuffix("\r").removePrefix("+++ "), "b/")
                file.hasMarker = true
                index += 2
            }
            line.startsWith("@@ ") -> {
                val file = requireNotNull(current) { "Hunk has no file header" }
                val (hunk, end) = parseHunk(lines, index)
                file.hunks += hunk
                index = end
            }
            line.startsWith("new file mode ") -> {
                current?.before = null
                index++
            }
            line.startsWith("deleted file mode ") -> {
                current?.after = null
                index++
            }
            line.startsWith("rename from ") -> {
                current?.before = decodePath(line.removePrefix("rename from "))
                index++
            }
            line.startsWith("rename to ") -> {
                current?.after = decodePath(line.removePrefix("rename to "))
                index++
            }
            line.startsWith("Binary files ") || line == "GIT binary patch" -> {
                requireNotNull(current) { "Binary patch has no file header" }.binary = true
                index++
            }
            line.startsWith("diff --cc ") ||
                line.startsWith("diff --combined ") ||
                line.startsWith("@@@") ->
                error("Combined merge diffs require separate parent selection")
            line.startsWith("copy from ") || line.startsWith("copy to ") ->
                error("Copy metadata is not a supported file change")
            current?.let { it.hunks.isNotEmpty() && !it.binary } == true &&
                line.isNotEmpty() &&
                line.first() in " +-" &&
                line != "-- " ->
                error("Unexpected content following hunk at patch line ${index + 1}")
            else -> index++
        }
    }
    flush()
    require(documents.isNotEmpty()) { "No unified diff file records found" }
    return documents
}

private class ParsedFile(var before: String?, var after: String?) {
    val hunks = mutableListOf<PatchHunk>()
    var hasMarker = false
    var binary = false

    fun finish(id: DiffFileId): DiffDocument {
        val old = before?.let { FileVersion(it) }
        val new = after?.let { FileVersion(it) }
        val change =
            when {
                old == null -> FileChange.Added(checkNotNull(new))
                new == null -> FileChange.Deleted(old)
                old.path == new.path -> FileChange.Modified(old, new)
                else -> FileChange.Renamed(old, new)
            }
        if (binary) {
            require(hunks.isEmpty())
            return DiffDocument.Binary(DiffFileSummary(id, change))
        }
        return DiffDocument.PatchOnly(
            FilePatch(
                id,
                change,
                hunks.toList(),
                beforeLineCount = if (old == null) 0 else null,
                afterLineCount = if (new == null) 0 else null,
            ),
        )
    }
}

private val hunkHeader = Regex("""^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@(?: ?(.*))?$""")

private fun parseHunk(lines: List<String>, index: Int): Pair<PatchHunk, Int> {
    val match =
        hunkHeader.matchEntire(lines[index].removeSuffix("\r"))
            ?: error("Malformed hunk header at patch line ${index + 1}")
    fun span(startIndex: Int, countIndex: Int): LineSpan {
        val count = match.groupValues[countIndex].ifEmpty { "1" }.toInt()
        val start = match.groupValues[startIndex].toInt()
        return LineSpan(if (count == 0) start + 1 else start, count)
    }
    val before = span(1, 2)
    val after = span(3, 4)
    var old = before.start
    var new = after.start
    var cursor = index + 1
    val result = mutableListOf<PatchLine>()
    while (cursor < lines.size) {
        val line = lines[cursor]
        if (line.removeSuffix("\r") == "\\ No newline at end of file") {
            val previous = result.lastOrNull() ?: error("No-newline marker precedes a hunk line")
            require(previous.text.ending != LineEnding.None)
            result[result.lastIndex] = previous.withoutNewline()
            cursor++
            continue
        }
        if (old == before.endExclusive && new == after.endExclusive) break
        require(line.isNotEmpty()) { "Unprefixed hunk line at patch line ${cursor + 1}" }
        val content = line.substring(1)
        val text =
            if (content.endsWith('\r')) TextLine(content.dropLast(1), LineEnding.CRLF)
            else TextLine(content)
        result +=
            when (line[0]) {
                ' ' -> PatchLine.Context(old++, new++, text)
                '-' -> PatchLine.Removed(old++, text)
                '+' -> PatchLine.Added(new++, text)
                else -> error("Unexpected hunk line at patch line ${cursor + 1}")
            }
        require(old <= before.endExclusive && new <= after.endExclusive) {
            "Hunk exceeds header counts"
        }
        cursor++
    }
    require(old == before.endExclusive && new == after.endExclusive) { "Truncated patch hunk" }
    val heading = match.groupValues[5].ifBlank { null }
    return PatchHunk(before, after, result, heading) to cursor
}

private fun PatchLine.withoutNewline(): PatchLine =
    when (this) {
        is PatchLine.Context -> copy(text = text.copy(ending = LineEnding.None))
        is PatchLine.Removed -> copy(text = text.copy(ending = LineEnding.None))
        is PatchLine.Added -> copy(text = text.copy(ending = LineEnding.None))
    }

private fun parseMarker(value: String, prefix: String): String? {
    val path =
        if (value.startsWith('"')) decodePath(value.substring(0, quotedPathEnd(value) + 1))
        else value.substringBefore('\t')
    if (path == "/dev/null") return null
    return path.removePrefix(prefix)
}

private fun parseGitHeader(header: String): Pair<String, String> {
    if (header.startsWith('"')) {
        val end = quotedPathEnd(header)
        return decodePath(header.substring(0, end + 1)).removePrefix("a/") to
            decodePath(header.substring(end + 1).trimStart()).removePrefix("b/")
    }
    val quotedAfter = header.lastIndexOf(" \"b/")
    val separator =
        if (quotedAfter >= 0) quotedAfter
        else {
            val candidates = Regex(" b/").findAll(header).map { it.range.first }.toList()
            require(candidates.isNotEmpty()) { "Malformed Git diff header" }
            candidates.firstOrNull { split ->
                header.substring(0, split).removePrefix("a/") ==
                    header.substring(split + 1).removePrefix("b/")
            } ?: candidates.last()
        }
    return decodePath(header.substring(0, separator)).removePrefix("a/") to
        decodePath(header.substring(separator + 1)).removePrefix("b/")
}

private fun quotedPathEnd(value: String): Int {
    require(value.startsWith('"'))
    var cursor = 1
    while (cursor < value.length) {
        when (value[cursor]) {
            '"' -> return cursor
            '\\' -> cursor += 2
            else -> cursor++
        }
    }
    error("Unterminated quoted Git path")
}

private fun decodePath(value: String): String {
    if (!value.startsWith('"')) return value
    require(quotedPathEnd(value) == value.lastIndex)
    val bytes = mutableListOf<Byte>()
    var cursor = 1
    var literalStart = cursor
    fun appendLiteral(end: Int) {
        bytes.addAll(value.substring(literalStart, end).encodeToByteArray().toList())
    }
    while (cursor < value.lastIndex) {
        if (value[cursor] != '\\') {
            cursor++
            continue
        }
        appendLiteral(cursor)
        cursor++
        require(cursor < value.lastIndex)
        if (value[cursor] in '0'..'7') {
            val start = cursor
            while (
                cursor < value.lastIndex && cursor - start < 3 && value[cursor] in '0'..'7'
            ) cursor++
            val byte = value.substring(start, cursor).toInt(8)
            require(byte <= 255)
            bytes += byte.toByte()
        } else {
            val character =
                when (value[cursor++]) {
                    'n' -> '\n'
                    'r' -> '\r'
                    't' -> '\t'
                    'b' -> '\b'
                    'f' -> '\u000c'
                    'v' -> '\u000b'
                    'a' -> '\u0007'
                    '\\' -> '\\'
                    '"' -> '"'
                    else -> error("Invalid quoted Git path escape")
                }
            bytes.addAll(character.toString().encodeToByteArray().toList())
        }
        literalStart = cursor
    }
    appendLiteral(value.lastIndex)
    return bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
}
