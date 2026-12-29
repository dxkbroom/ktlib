package io.github.dxkbroom.satteri

import io.github.dxkbroom.satteri.internal.parseMdastJson

/** Reusable Markdown processor backed by upstream Rust Satteri. */
public class Satteri(configure: Configuration.() -> Unit = {}) {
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

    /** Parse with Rust and normalize resolved reference definitions before Kotlin transforms. */
    public fun parse(source: String): MdRoot {
        require(source.length <= MAX_SOURCE_LENGTH) { "Markdown exceeds 1 MiB input limit" }
        return decodeMdast(parseMdastJson(source, gfm))
    }

    public fun markdownToMdast(source: String): MdRoot =
        applyMdastPlugins(parse(source), mdastPlugins)

    public fun markdownToHast(source: String): HastRoot =
        applyHastPlugins(toHast(markdownToMdast(source)), hastPlugins)

    public fun markdownToHtml(source: String): String = renderHtml(markdownToHast(source))

    public companion object {
        private const val MAX_SOURCE_LENGTH = 1024 * 1024
        public val Default: Satteri = Satteri()
    }
}

public fun markdownToMdast(source: String): MdRoot = Satteri.Default.markdownToMdast(source)

public fun markdownToHast(source: String): HastRoot = Satteri.Default.markdownToHast(source)

public fun markdownToHtml(source: String): String = Satteri.Default.markdownToHtml(source)

public fun hastToHtml(root: HastRoot): String = renderHtml(root)
