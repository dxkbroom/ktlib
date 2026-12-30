# Visitor and plugin reference

The public Kotlin API processes Markdown using the pinned native Satteri
parser and Rust edit engine. It does not execute Markdown, MDX, JavaScript,
or an npm remark/rehype plugin. All callbacks are ordinary Kotlin supplied
by an application.

See [Node reference](node-reference.md) for the typed trees, fields,
metadata and property values.

## Declare and register plugins

```kotlin
val headings = defineMdastPlugin("headings") {
    heading { node, ctx ->
        if (node.depth == 1) ctx.setField(node, MdHeading::depth, 2)
    }
}

val decorate = defineHastPlugin("decorate") {
    element(setOf("h2", "h3")) { node, ctx ->
        ctx.setProperty(node, "className", HastProperty.Tokens(
            listOf(HastToken.Text("section-title")),
        ))
    }
}

val processor = Satteri {
    mdast(headings)
    hast(decorate)
}
val html = processor.markdownToHtml("# Title")
```

| API | Purpose |
| --- | --- |
| defineMdastPlugin(name, configure) | Build MdastPlugin using MdastPluginBuilder. |
| defineHastPlugin(name, configure) | Build HastPlugin using HastPluginBuilder. |
| MdastPlugin.name / HastPlugin.name | Plugin label used in diagnostics. |
| options { position = true } | Requests source-position tracking for the entire document, including other visitors. |
| Satteri.Configuration.mdast(plugin) | Register a Markdown-stage plugin. |
| Satteri.Configuration.hast(plugin) | Register an HTML-stage plugin. |

Each plugin can have a `before` phase, normal visitors, and an `after`
phase. MDAST plugins run before conversion; HAST plugins run after. Plugins
run in registration order within their stage. Normal matching uses native
filtered traversal in post-order. Newly inserted/replaced nodes are not
automatically re-visited during that same normal pass. Later plugins see
committed edits. The `before` phase edits are committed before normal
visitors start; `after` sees the committed normal-pass result.

Before/after each receive the root and root-typed context. Register at most
one of each per plugin.

## MDAST selector methods

All selector methods take a typed `(node, context) -> Unit` handler.
The context's generic type is the content category for structural edits such
as replacement or sibling insertion; child operations validate the parent and
child types at runtime.

| Method | Node | Context category |
| --- | --- | --- |
| before / after | MdRoot | MdRoot |
| paragraph | MdParagraph | MdBlock |
| heading | MdHeading | MdBlock |
| blockQuote | MdBlockQuote | MdBlock |
| list | MdList | MdBlock |
| listItem | MdListItem | MdListItem |
| code | MdCode | MdBlock |
| thematicBreak | MdThematicBreak | MdBlock |
| rawHtml | MdRawHtml | MdBlock |
| table | MdTable | MdBlock |
| tableRow | MdTableRow | MdTableRow |
| tableCell | MdTableCell | MdTableCell |
| text | MdText | MdInline |
| inlineCode | MdInlineCode | MdInline |
| emphasis | MdEmphasis | MdInline |
| strong | MdStrong | MdInline |
| delete | MdDelete | MdInline |
| link | MdLink | MdInline |
| image | MdImage | MdInline |
| lineBreak | MdBreak | MdInline |
| inlineHtml | MdInlineHtml | MdInline |
| definition | MdDefinition | MdBlock |
| linkReference | MdLinkReference | MdInline |
| imageReference | MdImageReference | MdInline |
| footnoteDefinition | MdFootnoteDefinition | MdBlock |
| footnoteReference | MdFootnoteReference | MdInline |
| yaml | MdYaml | MdBlock |
| toml | MdToml | MdBlock |
| math | MdMath | MdBlock |
| inlineMath | MdInlineMath | MdInline |
| containerDirective | MdContainerDirective | MdBlock |
| leafDirective | MdLeafDirective | MdBlock |
| textDirective | MdTextDirective | MdInline |
| superscript | MdSuperscript | MdInline |
| subscript | MdSubscript | MdInline |
| descriptionList | MdDescriptionList | MdBlock |
| descriptionTerm | MdDescriptionTerm | MdDescriptionItem |
| descriptionDetails | MdDescriptionDetails | MdDescriptionItem |
| custom | MdCustom | MdNode |

Direct links and references have different selectors; use both if the rule
applies to both types. Reference definitions can be edited independently.

## HAST selector methods

| Method | Node | Context category |
| --- | --- | --- |
| before / after | HastRoot | HastRoot |
| element(handler) | HastElement | HastNode |
| element(tags: Set<String>, handler) | HastElement | HastNode |
| text | HastText | HastNode |
| comment | HastComment | HastNode |
| raw | HastRaw | HastNode |
| doctype | HastDoctype | HastNode |

The tag-set overload filters by element tag name in Rust, not by recursively
walking every Kotlin element. It is not a CSS selector: provide tag names
such as `setOf("a", "img")`.

## Context methods

`NodeTransformContext<N>` is scoped to the current visitor pass. A node
argument used as a target must refer to the live pass-owned node instance,
not an independently constructed equal data class. Supplied content may
be newly constructed nodes; supported structural edits also accept live
nodes for native moves. The native engine validates node kinds and structural
constraints. Invalid edits are errors rather than silent reinterpretation.

### Observe

| Member | Return | Purpose |
| --- | --- | --- |
| source | String | Original Markdown, leading BOM omitted; not regenerated from edits. |
| fileURL | String? | Optional caller-supplied source URL, not a network request. |
| sourceFormat | String | "markdown". |
| data | MutableMap<String, Any?> | Shared per-document Kotlin data bag, available to MDAST/HAST plugins. |
| parent(node: MdNode) | MdNode? | Live parent, null for root. |
| parent(node: HastNode) | HastNode? | Live parent, null for root. |
| indexOf(node: MdNode or HastNode) | Int? | Original child index within this pass; null for root. |
| textContent(node: MdNode, includeImageAlt=true, includeHtml=true) | String | Native textual content of pass snapshot; opt out of image alternative text or HTML source text. |
| textContent(node: HastNode) | String | Native HAST text content of pass snapshot. |
| report(message: String, severity: DiagnosticSeverity = Error) / report(message, node: MdNode or HastNode, severity = Error) | Unit | Append plugin-tagged diagnostic, optionally with node source position. |
| getDiagnostics() | List<VisitorDiagnostic> | Snapshot of collected diagnostics so far. |

`DiagnosticSeverity`: `Error`, `Warning`, `Info`. Reporting a diagnostic does not automatically abort compilation.
`VisitorDiagnostic` contains `message: String`, `severity: DiagnosticSeverity`, `position: SourcePosition?`
`plugin: String`, and `nodeId: Int?`. A node ID is the original native pass identity, useful for correlating diagnostics
in that pass; it is not a stable document ID. Reports without a pass-owned node have no node ID.

### Edit structure

| Method | Meaning |
| --- | --- |
| replaceNode(node: N, replacement: N) | Replace a live node with one node. |
| replaceNode(node: N, replacement: List<N>) | Replace by ordered sequence; empty removes. |
| removeNode(node: N) | Remove target. |
| replaceMarkdown(node: MdNode, source: String) | Parse a Markdown fragment with the same native parser options and replace the target. |
| insertMarkdownBefore(node: MdNode, source: String) | Parse a Markdown fragment and insert before the target. |
| insertMarkdownAfter(node: MdNode, source: String) | Parse a Markdown fragment and insert after the target. |
| insertBefore(node: N, content: N or List<N>) | Insert sibling(s) before anchor. |
| insertAfter(node: N, content: N or List<N>) | Insert sibling(s) after anchor. |
| wrapNode(node: N, wrapper: N) | Wrap target as first child of a newly constructed parent. |
| prependChild(node: MdNode, child: MdNode or List<MdNode>) or HAST equivalents | Insert child/children at start. |
| appendChild(node: MdNode, child: MdNode or List<MdNode>) or HAST equivalents | Insert child/children at end. |
| insertChildAt(node: MdNode, index: Int, content: MdNode or List<MdNode>) or HAST equivalents | Insert at child index. Negative indices count from end; clamp to valid insertion range. |
| removeChildAt(node: MdNode or HastNode, index: Int) | Remove direct child at index; negative indices count from end; out-of-range does nothing. |

Raw Markdown fragment edits use the native Markdown parser with the document flags, a 1 MiB cap and normal structural
validation. They do not parse or execute raw HAST/HTML. The root cannot be removed, wrapped or have siblings. When root
replacement is allowed, its replacement must be exactly one root. A wrapper must be new and must accept the target's
node kind. Leaf nodes cannot be given arbitrary children. The document tree should remain structurally valid.

Example:

```kotlin
val footer = defineMdastPlugin("footer") {
    after { root, ctx ->
        ctx.appendChild(root, MdParagraph(listOf(MdText("End of document."))))
    }
}
```

### Edit fields and metadata

| Method | Meaning |
| --- | --- |
| setField(node: T, field: KProperty1<T,V>, value: V), T : MdNode or T : HastNode | Set a supported native field by typed Kotlin property reference. |
| setData(node: MdNode or HastNode, value: JsonObject?) | Set or clear per-node JSON metadata. |
| setProperty(node: HastElement, name: String, value: HastProperty) | Set one typed HAST property; use Null to clear. |
| setAttribute(node: MdContainerDirective, name: String, value: String) | Set one directive attribute. |
| setAttribute(node: MdLeafDirective, name: String, value: String) | Set one leaf directive attribute. |
| setAttribute(node: MdTextDirective, name: String, value: String) | Set one text directive attribute. |

`setField` is a native field-edit operation, not arbitrary Kotlin reflection:
the target field must be supported by the Rust node kind. Kotlin property
references constrain the value type; native validation still checks eligible
fields, child types and values (e.g. heading depth 1–6). Use `setData` for
node metadata data, distinct from the shared per-document `ctx.data` bag.
To change complete collections, reference the corresponding field, such as
`MdParagraph::children`, `MdTable::rows`, `MdList::items`,
`MdTable::alignments`, or `HastElement::properties`. Template content uses
`HastElement::content` with a root for an eligible template.

## Compile with document context

```kotlin
val lint = defineMdastPlugin("heading-check") {
    heading { node, ctx ->
        val label = ctx.textContent(node)
        if (label.isBlank()) {
            ctx.report("Empty heading", node, DiagnosticSeverity.Warning)
        }
        ctx.data["headingCount"] = ((ctx.data["headingCount"] as? Int) ?: 0) + 1
    }
}
val result = Satteri {
    parser { positions = true }
    mdast(lint)
}.compile(
    source = "# Example",
    fileURL = "file:///notes/example.md",
    data = mapOf("headingCount" to 0),
)
```

`Satteri.compile(source: String, fileURL: String? = null, data:
Map<String, Any?> = emptyMap()): MarkdownResult` returns:

| Field | Type | Meaning |
| --- | --- | --- |
| html | String | Final safe HTML. |
| frontmatter | Frontmatter? | First native root YAML/TOML block after MDAST edits; null if absent. |
| data | Map<String, Any?> | Snapshot of the per-document data bag, initially copied from the caller. |
| diagnostics | List<VisitorDiagnostic> | Snapshot of reports from all executed plugins. |

`Frontmatter` contains `kind: FrontmatterKind` (Yaml or Toml) and `value: String` (raw content, not parsed as
YAML/TOML). Rich compile reads native metadata after all MDAST mutations; the simpler fused HTML path never requests it.
The map snapshot is shallow; nested values remain host-owned. The simpler `markdownToHtml(source)` returns only HTML.
`markdownToMdast(source)` and `markdownToHast(source)` materialize transformed trees; `parse(source)` returns the
pre-plugin tree. Use compile to retrieve diagnostics or final document data along with HTML.

## Pass lifetime and data ownership

The parser holds native arenas. Visitors receive filtered node records,
with children materialized lazily when accessed. A plugin can use multiple
context operations in the same callback. Edits are queued as native commands;
queries such as index, parent and native text content describe the pass
snapshot, not a freshly re-parsed edited document. A later committed phase
or plugin can observe the new tree.

Do not keep a live visitor node, lazy child collection or context for later use, and do not store them in the shared
data bag. Their lifetime ends at the pass boundary. Extract ordinary detached values you need (strings, numbers,
metadata or your own records). If you need a complete long-lived public tree, call the materializing processor API.
Position tracking is optional: either set `parser { positions = true }` globally or add `options { position = true }` to
any active plugin builder. A bare `parse` uses only parser settings; MDAST-only processing considers MDAST plugins,
while HAST/HTML processing considers both stages. A report without a position still carries message, severity, plugin
name and native node ID when applicable.

The data bag is different from per-node metadata: it exists for this document,
is shared across stages and can contain host Kotlin values. It is not
serialized into HTML and is not an authorization mechanism.

## Safety and scope

The HTML renderer applies its safety policy independently of plugin
operations. Constructing event attributes, executable URL schemes or raw HTML
does not cause execution. The native Compose renderer accepts MDAST, so HAST
plugins affect HTML/HAST conversion, not the Compose MDAST view.

This is a typed Kotlin visitor API built on Satteri's native edit engine;
it is not a promise of JavaScript ABI compatibility.

### Deliberate differences from upstream TypeScript

Visitors are synchronous Kotlin callbacks with explicit queued mutations. Invalid or conflicting native edits fail
rather than silently dropping commands. The JavaScript plugin factory/Promise machinery and warning-suppression option
are not currently exposed. No MDX or arbitrary JavaScript evaluation is performed.

## Testing a visitor

Use the common tests in [the parser module](../src/commonTest/kotlin) to check tree shape, source positions and edits
across JVM, Android host, JS, Wasm and Linux. Include a second pass to check that edits are visible and handles from the
previous pass cannot be reused. Run `mise run test` from the repository root to exercise the native bridges and renderer
together.
