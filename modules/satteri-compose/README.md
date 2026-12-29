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
