package io.github.dxkbroom.satteri

import io.github.dxkbroom.satteri.internal.ParseFlags

/** Syntax options passed directly to the pinned upstream Satteri parser. */
public class ParserOptions {
    private val gfm = GfmOptions()
    private val frontmatter = FrontmatterOptions()
    private val math = MathOptions()
    private val directives = DirectiveOptions()
    private val smartPunctuation = SmartPunctuationOptions()

    public var positions: Boolean = false
    public var attributes: Boolean = false
    public var headingAttributes: Boolean = false
    public var wikilinks: Boolean = false
    public var definitionLists: Boolean = false
    public var superscript: Boolean = false
    public var subscript: Boolean = false
    public var hardBreaks: Boolean = false
    public var cjkFriendlyEmphasis: Boolean = false

    public fun gfm(configure: GfmOptions.() -> Unit) {
        gfm.apply(configure)
    }

    public fun frontmatter(configure: FrontmatterOptions.() -> Unit) {
        frontmatter.apply(configure)
    }

    public fun math(configure: MathOptions.() -> Unit) {
        math.enabled = true
        math.apply(configure)
    }

    public fun directives(configure: DirectiveOptions.() -> Unit) {
        directives.enabled = true
        directives.apply(configure)
    }

    public fun smartPunctuation(configure: SmartPunctuationOptions.() -> Unit) {
        smartPunctuation.enabled = true
        smartPunctuation.apply(configure)
    }

    public class GfmOptions {
        /** Reset or enable all four upstream GFM features together. */
        public var enabled: Boolean
            get() = autolinks && tables && taskLists && strikethrough
            set(value) {
                autolinks = value
                tables = value
                taskLists = value
                strikethrough = value
            }

        /** Upstream's autolink switch implies the other three GFM features. */
        public var autolinks: Boolean = true
        public var tables: Boolean = true
        public var taskLists: Boolean = true
        public var strikethrough: Boolean = true
        public var footnotes: Boolean = false
        public var alerts: Boolean = false
    }

    public class FrontmatterOptions {
        public var yaml: Boolean = false
        public var toml: Boolean = false
    }

    public class MathOptions {
        public var enabled: Boolean
            get() = singleDollarText && multiDollar
            set(value) {
                singleDollarText = value
                multiDollar = value
            }

        public var singleDollarText: Boolean = false
        public var multiDollar: Boolean = false
    }

    public class DirectiveOptions {
        public var enabled: Boolean
            get() = container && leaf && text
            set(value) {
                container = value
                leaf = value
                text = value
            }

        public var container: Boolean = false
        public var leaf: Boolean = false
        public var text: Boolean = false
    }

    public class SmartPunctuationOptions {
        public var enabled: Boolean
            get() = quotes && dashes && ellipses
            set(value) {
                quotes = value
                dashes = value
                ellipses = value
            }

        public var quotes: Boolean = false
        public var dashes: Boolean = false
        public var ellipses: Boolean = false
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
