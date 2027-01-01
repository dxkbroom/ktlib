# Satteri Code

Optional native syntax highlighting for Satteri Compose code fences. Add the
adapter only in applications that want Lumis; the base markdown renderer
remains independent of the native highlighter.

```kotlin
val renderers = SatteriRenderers {
    syntaxCodeFences()
}

SatteriMarkdown(markdown, renderers = renderers)
```

Only the exact `MdCode` node renderer changes. Markdown remains read-only;
code is never executed. The original parsed code value is rendered directly
as native Compose text, and the copy action retains its exact text.
Untagged fences use plaintext; unsupported languages are displayed safely
as plain text. The Markdown style's selectable flag applies to code as well.

The adapter follows a surrounding UIKit theme and CodeTheme highlighter/theme
provider. For a Material-only host it derives the UIKit controls from the
active Material color scheme. An explicitly supplied SyntaxTheme overrides
the inherited one. The existing registry remains available for other
overrides:

```kotlin
val renderers = SatteriRenderers {
    block<MdCode> { node, scope ->
        Column {
            Text("Example")
            SyntaxCodeFence(node, scope)
        }
    }
}
```

No parser plugin, HTML injection, or replacement grammar is needed.
