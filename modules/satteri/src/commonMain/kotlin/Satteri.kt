package io.github.dxkbroom.satteri

import io.github.dxkbroom.satteri.internal.ArenaOperation
import io.github.dxkbroom.satteri.internal.NativeArena
import io.github.dxkbroom.satteri.internal.arenaOp

/** Reusable Markdown processor backed by upstream Rust Satteri arenas. */
public class Satteri
internal constructor(
    configure: Configuration.() -> Unit,
    private val operation: ArenaOperation,
) {
    public constructor(
        configure: Configuration.() -> Unit = {},
    ) : this(configure, ArenaOperation(::arenaOp))

    private val configuration = Configuration().apply(configure)
    private val gfm = configuration.gfm
    private val mdastPlugins = configuration.mdastPlugins.toList()
    private val hastPlugins = configuration.hastPlugins.toList()

    public class Configuration {
        /** Enables tables, task lists, strikethrough and GFM autolinks. */
        public var gfm: Boolean = true
        internal val mdastPlugins = mutableListOf<MdastPlugin>()
        internal val hastPlugins = mutableListOf<HastPlugin>()

        public fun mdast(plugin: MdastPlugin) {
            mdastPlugins.add(plugin)
        }

        public fun hast(plugin: HastPlugin) {
            hastPlugins.add(plugin)
        }
    }

    private fun <T> withMdast(source: String, transform: Boolean, action: (NativeArena) -> T): T {
        require(source.length <= MAX_SOURCE_LENGTH) { "Markdown exceeds 1 MiB input limit" }
        val arena = NativeArena.parse(source, gfm, operation)
        return try {
            if (transform) arena.applyPlugins(mdastPlugins.map { it.visitors })
            action(arena)
        } finally {
            arena.close()
        }
    }

    private fun <T> withHast(source: String, action: (NativeArena) -> T): T =
        withMdast(source, true) { mdast ->
            val hast = mdast.convert()
            try {
                hast.applyPlugins(hastPlugins.map { it.visitors })
                action(hast)
            } finally {
                hast.close()
            }
        }

    public fun parse(source: String): MdRoot = withMdast(source, false) { it.mdast() }

    public fun markdownToMdast(source: String): MdRoot = withMdast(source, true) { it.mdast() }

    public fun markdownToHast(source: String): HastRoot = withHast(source) { it.hast() }

    public fun markdownToHtml(source: String): String {
        require(source.length <= MAX_SOURCE_LENGTH) { "Markdown exceeds 1 MiB input limit" }
        if (mdastPlugins.isEmpty() && hastPlugins.isEmpty()) {
            val input = byteArrayOf(if (gfm) 1 else 0) + source.encodeToByteArray()
            return operation.invoke(9, 0, input).decodeToString(throwOnInvalidSequence = true)
        }
        return withHast(source) { it.html() }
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
