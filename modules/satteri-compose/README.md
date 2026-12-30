# Satteri Compose

A native Compose Multiplatform presentation layer for the core Satteri library.
The core parses/transforms a typed Markdown AST and does not depend on Compose.
The renderer accepts a transformed MdRoot and displays it with Material 3
typography and Compose-native components across JVM/Android/iOS/Wasm.

The source overload accepts SatteriMarkdown(source = "# Markdown", processor =
Satteri.Default, onLinkClick = { url -> /* host navigation */ }). The alternative
overload accepts a previously transformed MdRoot directly. The source overload
remembers the processed AST by source and processor.

Supported: headings, paragraphs, emphasis, strong, strike-through, inline code,
links, line breaks, nested ordered/unordered/task lists, block quotes, horizontal
rules, simple tables, plain unhighlighted fenced code, and literal raw HTML.
Images display alt text without remote requests. Executable URLs and raw HTML do
not run, and links are inert unless the host installs its own callback.
No syntax highlighter is included.

Extension nodes are displayed natively too: YAML/TOML frontmatter as labeled
literal metadata, math as literal source (not TeX typesetting), superscript and
subscript as smaller shifted text, footnote references and labeled definitions
(without automatic navigation), directives as named callouts or inline labels,
and description lists as terms with indented details. Directive title attributes
are read as plain text only. Other attributes, node data, and source positions
have no presentation or execution authority. Wiki links and alerts follow
their ordinary resolved link/image/blockquote representations.

References remain explicit AST nodes. The renderer indexes definitions in document
order (first definition wins), hides the definition declarations, and makes
resolved reference links clickable only through the host callback and safe URL
policy. Unresolved references remain inert label text; direct/reference images
display alt text or an Image placeholder. Custom nodes show their name and
literal value/content; heterogeneous children fall back to readable text where
native block/inline presentation is unavailable. The first table row is the
header. None of these paths execute HTML or interpret arbitrary properties.

## Customize native rendering

Use the transformed-root overload when the application needs to share the same
AST with an inspector, a heading outline or other native UI. The source overload
is convenient for smaller static documents; it parses when source/processor changes.

```kotlin
val renderers = SatteriRenderers {
    block<MdCode> { node, scope ->
        // A native composable; render a code panel/header or use your own editor.
        Column {
            Text(node.language ?: "Code")
            scope.Default()
        }
    }
    inline<MdInlineCode> { node, scope ->
        scope.styled(SpanStyle(fontWeight = FontWeight.Bold)) {
            scope.append(node.value)
        }
    }
}

SatteriMarkdown(
    root = root,
    renderers = renderers,
    style = SatteriMarkdownDefaults.style().copy(
        blockSpacing = 16.dp,
        tableMinColumnWidth = 144.dp,
        selectable = true,
    ),
    onLinkClick = { url -> /* host decides what to do */ },
)
```

The registry uses exact typed class keys; the last registration for a key wins.
Root, visible block types and structural list item/table row/table cell/description
term/detail nodes have native composable slots. Definitions are hidden by default
but can be overridden. `SatteriBlockScope.Default()` bypasses the current override
while preserving descendant overrides; `Blocks(children)` and `Inline(children)`
render children through the same registry. Scope style tokens are accessible.
The caller-supplied `nodeModifier` is attached to each native block/structural
node's outer wrapper, not separately to inline text. Inline overrides compose
into the existing selectable `AnnotatedString`, so they support text/spans/link
annotations rather than arbitrary nested widgets. `Default()` and `Children()`
provide delegation; the builder remains available for advanced trusted app code.
The built-in link policy is not a sandbox for custom Kotlin renderers.

`SatteriMarkdownStyle` supplies six heading text styles, body/small/label styles,
link and panel colors, inline-code background, spacing, table column minimum,
and text selection. Start from `SatteriMarkdownDefaults.style()` inside your
Material3 theme, then copy the desired tokens. Wide tables have their own
horizontal scroll; text remains selectable by default. Code fences remain
literal by default, with `block<MdCode>` the extension point for syntax highlighting,
file labels or copy actions. No bundled highlighter or editor is required.

## Headings, navigation and Obsidian callouts

```kotlin
val processor = Satteri {
    mdast(obsidianCallouts())
}
val root = remember(markdown, processor) { processor.markdownToMdast(markdown) }
val outline = remember(root) { HeadingOutline.from(root) }
val navigation = rememberHeadingNavigationState(outline)

Column {
    HeadingToc(outline, navigation)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        SatteriMarkdown(root = root, navigation = navigation)
    }
}
```

The optional native `HeadingNavigationState` registers actual placed heading
layouts, scrolls to them without estimating pixel positions, and handles known
fragment links. Unknown safe fragment/external links stay with the host callback.
Use the same materialized `MdRoot` for the outline and preview, in a scrollable
Compose parent. Only the root overload accepts `navigation`; it rejects a
controller created from another root instead of silently dropping its anchors. Each heading has a title, level, path and document-scoped ID;
explicit valid IDs are retained, otherwise a locale-independent slug is chosen.
Suffixes disambiguate duplicates in source order (`heading`, `heading-2`, ...).
These are deterministic for the same document; inserting an earlier duplicate
can change subsequent IDs. Manually reusing one node instance at several paths
requires the explicit `navigation.anchor(entry)` overload for those layouts.

`obsidianCallouts()` transforms the first marker line of an actual typed blockquote
into display metadata; it is not a second Markdown parser. `> [!NOTE] Title` is
always open, `> [!WARNING]+ Title` starts expanded, and `> [!TIP]- Title` starts
collapsed. The title is plain text and the remaining body stays typed AST. The
default renderer recognizes the metadata, provides native accessible fold controls,
and can reveal folded ancestor callouts when navigating to a heading within them.
Custom blockquote renderers can call `scope.Default()` or use `calloutInfo(node)`
and `CalloutCard(...)` explicitly. Unknown callout types fall back to note styling;
no file embeds or remote fetches are implemented. Keep upstream GFM alerts off when
using this Obsidian marker plugin so the marker reaches the typed blockquote.

See [Obsidian callout syntax](https://help.obsidian.md/callouts) and the [shared example](../../examples/satteri-playground/README.md)
for a live editor, MDAST/HAST inspector, renderer and plugin toggles. The library
remains native Compose; no HTML/WebView renderer or Markdown grammar conformance
suite was introduced.

See [0.2.0 release notes](../../docs/releases/satteri-v0.2.0.md#verification) for actual host, browser, APK, lint and local published-consumer results.

### Sticky reading header

Place the reusable `OnThisPage` control outside the scrollable Markdown
content. It follows the visible heading and actual scroll progress; selecting
an outline entry relocates to that heading. Use the same scroll state for
both the header and the viewport:

```kotlin
val outline = remember(root) { HeadingOutline.from(root) }
val navigation = rememberHeadingNavigationState(outline)
val scroll = rememberScrollState()

Column {
    OnThisPage(navigation, scroll)
    Column(
        Modifier.weight(1f)
            .then(navigation.viewport(scroll))
            .verticalScroll(scroll)
    ) {
        SatteriMarkdown(root, navigation = navigation)
    }
}
```

The native component follows Wildfind's PageOutline behavior: a density-aware
17dp reading line below the header; 14dp landing clearance; 160ms ease-out ring
and disclosure rotation; nested indentation, selected heading highlight and
last placed heading at scroll end. Enter/Space and Down open the native menu;
selection or Escape dismisses it and restores trigger focus. The host places
the row flush outside scrollable content, or sets `inlineToolbar = true` to
share an existing compact toolbar without an extra divider. The ring displays
a numeric percentage in native Compose and maintains a 48dp touch target.

The optional `onNavigate` callback on the header and renderer receives a
`HeadingEntry` after an explicit successful user navigation (outline or
in-document fragment). Programmatic `navigation.navigateTo(id)` does not emit
that callback, so a navigation controller can restore history without pushing
a duplicate history entry. Heading depth and progress are exposed through
accessibility semantics. Callouts use a compact Material icon for each type
and retain their accessible title and folding state. The icon paths are
adapted from Google Material Icons under the included Apache-2.0 license.


## Interactive AST inspection

Both materialized tree types can be inspected with the same native Compose component:

```kotlin
val tree = remember(root) { inspectAst(root) }
SatteriAstInspector(
    tree = tree,
    modifier = Modifier.fillMaxSize(),
    onRevealSource = { position -> /* reveal position.start.offset until position.end.offset */ },
    sourceRevealEnabled = sourceIsCurrent,
)
```

`inspectAst` accepts either `MdRoot` or `HastRoot`. The inspector has independently expandable tree
rows, stable source-order path keys, typed node details and selectable field text. Use arrow keys
to navigate a focused tree (right expands, left collapses, up/down move selection); Enter or Space
toggles the current branch. On narrow panes, details sit below the scrollable tree; on wider panes
they sit beside it. Expansion and selection retain surviving paths across reparses without saving
the document itself. Projection is limited to 750 genuine nodes, and long display values are
bounded. `onSelection` receives the selected `AstRow`, whose `node` is a typed
`InspectedNode.Markdown` or `InspectedNode.Html` and whose optional `position` preserves the
original UTF-16 source range. Enable parser position tracking to offer source reveal.
The caller owns editor navigation and stale-range checks; the inspector never executes or fetches
node content and should be hosted in a bounded, non-scrolling outer pane.
