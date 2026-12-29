# Typed node reference

All types are in `io.github.dxkbroom.satteri`. The Kotlin data classes represent
MDAST (Markdown structure) and HAST (HTML structure). These are native Kotlin
views over the Rust Satteri parser, not JavaScript objects. The public types are
read-only; use a data-class `copy` or visitor edits rather than mutating lists
or maps supplied to nodes.

`Satteri.parse(source)` materializes a detached pre-plugin MDAST.
`markdownToMdast(source)` materializes the transformed MDAST;
`markdownToHast(source)` materializes the converted/transformed HAST.
Visiting nodes inside a plugin is different: children may be lazy, scoped
to a single native pass. See [Visitor reference](visitor-reference.md).

## Shared metadata

Every MDAST/HAST node has `metadata: NodeMetadata = NodeMetadata()`.
Source tracking is opt-in using `Satteri { parser { positions = true } }`.

| Type | Field | Meaning |
| --- | --- | --- |
| NodeMetadata | position: SourcePosition? = null | Source range; absent when not tracked, unavailable or constructed by a plugin. |
| NodeMetadata | data: JsonObject? = null | Upstream node-specific JSON metadata, including e.g. `hProperties` for attributes. |
| SourcePosition | start: SourcePoint | Inclusive start. |
| SourcePosition | end: SourcePoint | Exclusive end. |
| SourcePoint | offset: Int | Zero-based UTF-16 offset into the source. |
| SourcePoint | line: Int | One-based line. |
| SourcePoint | column: Int | One-based column. |

Metadata is not automatically transferred to an unrelated newly constructed
node. Keep it explicitly or use `copy` when that is semantically appropriate.
Positions describe original source, not a generated HTML location. Data and
attributes do not imply permission to execute code.

## MDAST

`MdNode` is the common sealed interface. `MdBlock` and `MdInline` are its
block and phrasing-content subtypes. Structural nodes such as list items,
table rows/cells and description items have narrower parent contracts.
All fields below are in addition to `metadata`. Nullable fields denote
absence, not an empty string.

### Document, blocks and structural nodes

| Kotlin type | Fields | Meaning |
| --- | --- | --- |
| MdRoot | children: List<MdBlock> | Entire Markdown document. Includes definitions. |
| MdParagraph | children: List<MdInline> | Paragraph phrasing content. |
| MdHeading | depth: Int; children: List<MdInline> | Heading level 1–6 (validated). |
| MdBlockQuote | children: List<MdBlock> | Quoted block content. |
| MdList | ordered: Boolean; start: Long? = null; items: List<MdListItem>; spread: Boolean = false | Ordered/unordered list. Start is an unsigned 32-bit marker represented by Long. Spread describes loose rather than tight list formatting. |
| MdListItem | children: List<MdBlock>; checked: Boolean? = null; spread: Boolean = false | List contents; checked null is not a task, true/false is completed/incomplete. |
| MdCode | value: String; language: String? = null; meta: String? = null | Literal fenced/indented code, optional fence language and info text. |
| MdThematicBreak | no payload | Thematic break. |
| MdRawHtml | value: String | Raw block-position source HTML. Parsing does not make it executable. |
| MdTable | rows: List<MdTableRow>; alignments: List<MdTableAlignment?> | Rows in source order; first row is header. Alignment is by column; null means unspecified. |
| MdTableRow | cells: List<MdTableCell> | Row cells, with metadata for the row itself. |
| MdTableCell | children: List<MdInline> | Phrasing content in a table cell. |
| MdDefinition | identifier: String; label: String?; url: String; title: String? = null | Reference definition. Identifier is normalized for matching, label preserves author spelling when present. Not a standalone visible link. |

`MdTableAlignment` values: `Left`, `Center`, `Right`.

### Phrasing nodes

| Kotlin type | Fields | Meaning |
| --- | --- | --- |
| MdText | value: String | Decoded literal text. |
| MdInlineCode | value: String | Literal inline code. |
| MdEmphasis | children: List<MdInline> | Emphasis. |
| MdStrong | children: List<MdInline> | Strong emphasis. |
| MdDelete | children: List<MdInline> | Strikethrough. |
| MdLink | url: String; title: String? = null; children: List<MdInline> | Direct link destination, optional title and label. |
| MdImage | url: String; alt: String?; title: String? = null | Direct image source and optional alternative text/title. |
| MdLinkReference | identifier: String; label: String?; referenceType: MdReferenceType; children: List<MdInline> | Indirect link, retains association identity separately from resolved destination. |
| MdImageReference | identifier: String; label: String?; referenceType: MdReferenceType; alt: String? | Indirect image association and optional alternative text. |
| MdBreak | no payload | Hard line break. |
| MdInlineHtml | value: String | Phrasing-position raw HTML. |

`MdReferenceType`: `Shortcut` for `[name]`; `Collapsed` for `[name][]`;
`Full` for `[label][name]`. Images have analogous forms with a leading
exclamation mark. The normalized identifier relates a reference to its
definition. A direct link/image has no reference association.

### Extensions

These are typed when their relevant parser feature is enabled. Some features
reuse existing types, such as wiki links and GitHub alerts.

| Kotlin type | Fields | Meaning |
| --- | --- | --- |
| MdFootnoteDefinition | identifier: String; label: String?; children: List<MdBlock> | Footnote content; normalized identifier and optional original label. |
| MdFootnoteReference | identifier: String; label: String? | Reference to a footnote definition. |
| MdYaml | value: String | YAML frontmatter source without delimiters. Not a parsed YAML object. |
| MdToml | value: String | TOML frontmatter source without delimiters. Not a parsed TOML object. |
| MdMath | value: String; meta: String? = null | Display math source with optional fence metadata. |
| MdInlineMath | value: String | Inline math source. |
| MdContainerDirective | name: String; attributes: Map<String,String?>; children: List<MdBlock> | Named container directive with block content. A label paragraph may carry `data.directiveLabel`. |
| MdLeafDirective | name: String; attributes: Map<String,String?>; children: List<MdInline> | Named leaf directive with phrasing label. |
| MdTextDirective | name: String; attributes: Map<String,String?>; children: List<MdInline> | Named inline directive with phrasing content. |
| MdSuperscript | children: List<MdInline> | Superscript. |
| MdSubscript | children: List<MdInline> | Subscript. |
| MdDescriptionList | children: List<MdDescriptionItem> | Ordered terms and associated details. |
| MdDescriptionTerm | children: List<MdInline> | Description term. |
| MdDescriptionDetails | children: List<MdBlock>; spread: Boolean = false | Definition content; spread indicates looseness. |

A null directive attribute value is a valueless attribute, not the string
"null". `MdDescriptionItem` is sealed over `MdDescriptionTerm` and
`MdDescriptionDetails`. Extension syntax does not imply that the Compose or
HTML renderer implements the behavior of every custom directive. Math source
is not a TeX engine.

### Plugin-defined custom nodes

| Kotlin type | Fields | Meaning |
| --- | --- | --- |
| MdCustomBlock | name: String; value: String? = null; children: List<MdNode>? = null | Plugin-defined block type. |
| MdCustomInline | name: String; value: String? = null; children: List<MdNode>? = null | Plugin-defined phrasing type. |

The type name is the custom node name in the upstream model. Optional value
and children support custom schemas. A null children list is distinct from
an empty list. The host must decide how to render custom semantics; safe
Compose displays literal content and never executes it.

## HAST

All HAST types implement `HastNode`, including the root. HAST is an HTML
structure, not an actual browser DOM; neither the node nor its properties
perform DOM effects.

| Kotlin type | Fields | Meaning |
| --- | --- | --- |
| HastRoot | children: List<HastNode> | Document root or template content fragment. |
| HastElement | tagName: String; properties: Map<String,HastProperty> = emptyMap(); children: List<HastNode> = emptyList(); content: HastRoot? = null | Element tag and typed properties; ordinary children and optional template content root. |
| HastText | value: String | Decoded literal HTML text. |
| HastComment | value: String | Comment content. Omitted by safe rendering. |
| HastRaw | value: String | Unparsed HTML source. Safe rendering emits literal text. |
| HastDoctype | no payload | HTML document type marker. Upstream permits this in documents, not patch payloads. |

### Typed HAST properties

Unlike HTML attribute strings, a HAST property keeps its primitive and
array identity. Use these constructors when editing a property.

| Variant | Fields | Meaning |
| --- | --- | --- |
| HastProperty.Text | value: String | String property. |
| HastProperty.Number | value: Double | Finite numeric property. |
| HastProperty.Boolean | value: Boolean | Boolean property. |
| HastProperty.Tokens | values: List<HastToken>; encoding: HastTokenEncoding = Schema | Ordered string/number tokens. |
| HastProperty.Null | no payload | Explicit absence/cleared property. |
| HastToken.Text | value: String | String array element. |
| HastToken.Number | value: Double | Finite number array element. |

`HastTokenEncoding`: `SpaceSeparated`, `CommaSeparated`,
`CommaSeparatedNumbers`, `Schema` (choose by property schema during rendering).
`HastProperty.asText(): String?` is a presentation-only string projection.
Text is unchanged, a finite number is formatted, true becomes an empty
presence value, false/null become absent, and tokens join using their explicit
separator (space fallback for Schema in this projection). Keep typed values
in AST edits rather than flattening them.

Example:

```kotlin
val node = HastElement(
    tagName = "code",
    properties = mapOf(
        "className" to HastProperty.Tokens(
            listOf(HastToken.Text("language-kotlin"), HastToken.Text("example")),
        ),
    ),
    children = listOf(HastText("val x = 1")),
)
```

Safe rendering applies its own HTML/URL policy. In particular, unsafe tags,
event attributes, executable URL schemes and raw markup are not granted
execution merely because a plugin constructed a HAST node.
