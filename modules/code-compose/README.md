# Code Compose

Read-only Compose syntax surfaces backed by Lumis tokens rather than HTML or a
second parser.

```kotlin
Code("val answer = 42", language = "kotlin")

CodeBlock("val answer = 42", language = "kotlin")

CodeFile(
    file = SourceFile("src/Main.kt", source, "kotlin", revision = commit),
    modifier = Modifier.fillMaxSize(),
)
```

Use `Code` when only styled native text is needed. It accepts span decorations,
not gutter or block content. `CodeBlock` adds copy feedback and a bounded,
scrolling, selectable body. `CodeFile` adds file identity and absolute line
numbers for a known file window. Supply a bounded viewport for the latter.

`CodeTheme(theme, highlighter) { ... }` shares appearance and a reusable
highlighter; explicitly supplied syntax themes override the inherited choice.
Without one, the official GitHub light or dark Lumis theme is selected from
the UIKit appearance. The initial frame shows the source immediately; when
highlighting is unavailable the richer surfaces indicate plain text.

`CodeDocument` owns the indexed, immutable source and theme-independent spans.
`CodeFileState` owns scrolling only. The virtual list composes visible logical
lines, not a text composable for every line. Lines wrap on narrow screens.
`CodeLine(document, number, theme = theme)` renders a styled logical line
without repeatedly parsing the document, useful for custom diff layouts.

For navigation, call `prepareCodeDocument(source, language, highlighter)` in a cancellable coroutine. Its optional
`onPreview` callback receives plain text if the parse outlasts the configurable 40 ms head start. Pass the preview
and then the result to `CodeFile(file, prepared = document)` with the same file state. The prepared source must
match the file. The [reader design](../../docs/responsive-code-reader.md) explains how the explorer manages this.

Decorations target UTF-16 ranges or hierarchical syntax capture scopes.
Span decorations change native text styling; inline composables attach alongside
a matching logical line, gutter markers have accessibility labels, and block
composables land before or after a matching line. A line target is one-based
within the loaded snapshot. Full structural Tree-sitter queries are not part of
the Lumis token interface.

A partial file can set `firstLine` and `totalLines`, or use `firstLine = null`
and a known `byteOffset` when absolute line numbers are not available. Copy
copies the loaded window exactly, including line endings. Selection spans
composed rows; use copy for entire large windows. The file browser can load
windows independently without retaining an entire repository in memory.
Editing is deliberately out of scope.
