package io.github.dxkbroom.satteri

import io.github.dxkbroom.satteri.internal.ParseFlags

/** Syntax options passed directly to the pinned upstream Satteri parser. */
class ParserOptions {
    private val gfm = GfmOptions()
    private val frontmatter = FrontmatterOptions()
    private val math = MathOptions()
    private val directives = DirectiveOptions()
    private val smartPunctuation = SmartPunctuationOptions()

    var positions: Boolean = false
    var attributes: Boolean = false
    var headingAttributes: Boolean = false
    var wikilinks: Boolean = false
    var definitionLists: Boolean = false
    var superscript: Boolean = false
    var subscript: Boolean = false
    var hardBreaks: Boolean = false
    var cjkFriendlyEmphasis: Boolean = false

    fun gfm(configure: GfmOptions.() -> Unit) {
        gfm.apply(configure)
    }

    fun frontmatter(configure: FrontmatterOptions.() -> Unit) {
        frontmatter.apply(configure)
    }

    fun math(configure: MathOptions.() -> Unit) {
        math.enabled = true
        math.apply(configure)
    }

    fun directives(configure: DirectiveOptions.() -> Unit) {
        directives.enabled = true
        directives.apply(configure)
    }

    fun smartPunctuation(configure: SmartPunctuationOptions.() -> Unit) {
        smartPunctuation.enabled = true
        smartPunctuation.apply(configure)
    }

    class GfmOptions {
        /** Reset or enable all four upstream GFM features together. */
        var enabled: Boolean
            get() = autolinks && tables && taskLists && strikethrough
            set(value) {
                autolinks = value
                tables = value
                taskLists = value
                strikethrough = value
            }

        /** Upstream's autolink switch implies the other three GFM features. */
        var autolinks: Boolean = true
        var tables: Boolean = true
        var taskLists: Boolean = true
        var strikethrough: Boolean = true
        var footnotes: Boolean = false
        var alerts: Boolean = false
    }

    class FrontmatterOptions {
        var yaml: Boolean = false
        var toml: Boolean = false
    }

    class MathOptions {
        var enabled: Boolean
            get() = singleDollarText && multiDollar
            set(value) {
                singleDollarText = value
                multiDollar = value
            }

        var singleDollarText: Boolean = false
        var multiDollar: Boolean = false
    }

    class DirectiveOptions {
        var enabled: Boolean
            get() = container && leaf && text
            set(value) {
                container = value
                leaf = value
                text = value
            }

        var container: Boolean = false
        var leaf: Boolean = false
        var text: Boolean = false
    }

    class SmartPunctuationOptions {
        var enabled: Boolean
            get() = quotes && dashes && ellipses
            set(value) {
                quotes = value
                dashes = value
                ellipses = value
            }

        var quotes: Boolean = false
        var dashes: Boolean = false
        var ellipses: Boolean = false
    }

    internal val flags: Int
        get() {
            require(!gfm.autolinks || gfm.enabled) {
                "Upstream GFM autolinks require tables, taskLists and strikethrough; disable autolinks to select a subset"
            }
            return listOf(
                    ParseFlags.GFM to gfm.autolinks,
                    ParseFlags.TABLES to (!gfm.autolinks && gfm.tables),
                    ParseFlags.FOOTNOTES to gfm.footnotes,
                    ParseFlags.STRIKETHROUGH to (!gfm.autolinks && gfm.strikethrough),
                    ParseFlags.TASKLISTS to (!gfm.autolinks && gfm.taskLists),
                    ParseFlags.GITHUB_ALERTS to gfm.alerts,
                    ParseFlags.YAML_STYLE_METADATA_BLOCKS to frontmatter.yaml,
                    ParseFlags.PLUSES_DELIMITED_METADATA_BLOCKS to frontmatter.toml,
                    ParseFlags.MATH to math.enabled,
                    ParseFlags.MATH_SINGLE_DOLLAR to (!math.enabled && math.singleDollarText),
                    ParseFlags.MATH_MULTI_DOLLAR to (!math.enabled && math.multiDollar),
                    ParseFlags.DIRECTIVE to directives.enabled,
                    ParseFlags.CONTAINER_DIRECTIVE to (!directives.enabled && directives.container),
                    ParseFlags.LEAF_DIRECTIVE to (!directives.enabled && directives.leaf),
                    ParseFlags.TEXT_DIRECTIVE to (!directives.enabled && directives.text),
                    ParseFlags.SMART_PUNCTUATION to smartPunctuation.enabled,
                    ParseFlags.SMART_QUOTES to
                        (!smartPunctuation.enabled && smartPunctuation.quotes),
                    ParseFlags.SMART_DASHES to
                        (!smartPunctuation.enabled && smartPunctuation.dashes),
                    ParseFlags.SMART_ELLIPSES to
                        (!smartPunctuation.enabled && smartPunctuation.ellipses),
                    ParseFlags.ATTRIBUTES to attributes,
                    ParseFlags.HEADING_ATTRIBUTES to headingAttributes,
                    ParseFlags.WIKILINKS to wikilinks,
                    ParseFlags.DEFINITION_LIST to definitionLists,
                    ParseFlags.SUPERSCRIPT to superscript,
                    ParseFlags.SUBSCRIPT to subscript,
                    ParseFlags.BREAKS to hardBreaks,
                    ParseFlags.CJK_FRIENDLY_EMPHASIS to cjkFriendlyEmphasis,
                    ParseFlags.SKIP_POSITIONS to !positions,
                )
                .fold(0) { flags, (bit, enabled) -> if (enabled) flags or bit else flags }
        }
}
