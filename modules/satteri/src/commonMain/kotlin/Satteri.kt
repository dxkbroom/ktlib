package io.github.dxkbroom.satteri

import io.github.dxkbroom.satteri.internal.ArenaBinding
import io.github.dxkbroom.satteri.internal.NativeHastArena
import io.github.dxkbroom.satteri.internal.NativeMdastArena
import io.github.dxkbroom.satteri.internal.nativeBinding

/** Reusable Markdown processor backed by upstream Rust Satteri arenas. */
public class Satteri
internal constructor(
    configure: Configuration.() -> Unit,
    private val binding: ArenaBinding,
) {
    public constructor(configure: Configuration.() -> Unit = {}) : this(configure, nativeBinding)

    private val configuration = Configuration().apply(configure)
    private val flags = configuration.parserOptions.flags
    private val conversion = configuration.conversionOptions.encode()
    private val mdastPlugins = configuration.mdastPlugins.toList()
    private val hastPlugins = configuration.hastPlugins.toList()

    public class Configuration {
        internal val parserOptions = ParserOptions()
        internal val conversionOptions = ConversionOptions()
        internal val mdastPlugins = mutableListOf<MdastPlugin>()
        internal val hastPlugins = mutableListOf<HastPlugin>()

        public fun parser(configure: ParserOptions.() -> Unit) {
            parserOptions.apply(configure)
        }

        public fun conversion(configure: ConversionOptions.() -> Unit) {
            conversionOptions.apply(configure)
        }

        public fun mdast(plugin: MdastPlugin) {
            mdastPlugins.add(plugin)
        }

        public fun hast(plugin: HastPlugin) {
            hastPlugins.add(plugin)
        }
    }

    private fun input(source: String): ByteArray {
        require(source.length <= MAX_SOURCE_LENGTH) { "Markdown exceeds 1 MiB input limit" }
        return source.encodeToByteArray().also {
            require(it.size <= MAX_SOURCE_LENGTH) { "Markdown exceeds 1 MiB UTF-8 input limit" }
        }
    }

    private inline fun <T> withMdast(source: String, action: (NativeMdastArena) -> T): T {
        val arena = NativeMdastArena.parse(input(source), flags, binding)
        return try {
            action(arena)
        } finally {
            arena.close()
        }
    }

    private inline fun <T> withHast(source: String, document: DocumentContext, action: (NativeHastArena) -> T): T =
        withMdast(source) { mdast ->
            val edits = mdast.applyPlugins(mdastPlugins, document, deferLast = true)
            val hast = mdast.convert(conversion, edits)
            try {
                action(hast)
            } finally {
                hast.close()
            }
        }

    public fun parse(source: String): MdRoot = withMdast(source) { it.mdast() }

    public fun markdownToMdast(source: String): MdRoot =
        withMdast(source) {
            it.applyPlugins(mdastPlugins, DocumentContext(source.removePrefix("\uFEFF")))
            it.mdast()
        }

    public fun markdownToHast(source: String): HastRoot {
        val document = DocumentContext(source.removePrefix("\uFEFF"))
        return withHast(source, document) {
            it.applyPlugins(hastPlugins, document)
            it.hast()
        }
    }

    public fun markdownToHtml(source: String): String =
        render(source, DocumentContext(source.removePrefix("\uFEFF")))

    /** Compile once, returning HTML, shared document data and visitor reports. */
    public fun compile(source: String, fileURL: String? = null, data: Map<String, Any?> = emptyMap()): MarkdownResult {
        val document = DocumentContext(source.removePrefix("\uFEFF"), fileURL, data.toMutableMap())
        val html = render(source, document)
        return MarkdownResult(html, document.data.toMap(), document.diagnostics.toList())
    }

    private fun render(source: String, document: DocumentContext): String {
        if (mdastPlugins.isEmpty() && hastPlugins.isEmpty()) {
            return binding
                .parseRender(input(source), flags, conversion)
                .decodeToString(throwOnInvalidSequence = true)
        }
        if (hastPlugins.isEmpty()) {
            return withMdast(source) {
                val edits = it.applyPlugins(mdastPlugins, document, deferLast = true)
                it.compile(conversion, edits)
            }
        }
        return withHast(source, document) {
            val edits = it.applyPlugins(hastPlugins, document, deferLast = true)
            it.html(edits)
        }
    }

    public companion object {
        private const val MAX_SOURCE_LENGTH = 1024 * 1024
        public val Default: Satteri = Satteri()
    }
}

public fun markdownToMdast(source: String): MdRoot = Satteri.Default.markdownToMdast(source)

public fun markdownToHast(source: String): HastRoot = Satteri.Default.markdownToHast(source)

public fun markdownToHtml(source: String): String = Satteri.Default.markdownToHtml(source)

public fun hastToHtml(root: HastRoot): String = renderHtml(root)
