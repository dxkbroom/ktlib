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
