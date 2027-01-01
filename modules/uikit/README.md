# UIKit

UIKit is ktlib's native Compose Multiplatform design system. Components own their semantics and visual defaults; Compose
Styles supplies state resolution and animation. Nothing in UIKit knows about application routes, persistence, Markdown
or source trees.

## Themes

The built-in catalog is loaded asynchronously from packaged JSON resources, without blocking or global I/O. Consumers
pick a family and the appropriate light/dark variants. Catppuccin has Latte plus Frappé, Macchiato and Mocha, Tokyo
Night has Day, Night, Storm and Moon, and Gruvbox offers independent light and dark contrast.

```kotlin
val catalog = loadBuiltinThemes()
val theme = catalog.catppuccin(dark = CatppuccinDark.Mocha)
```

```kotlin
UIKitTheme(theme = theme, mode = ThemeMode.System) {
    App()
}
```

Use `LocalUIKitTheme.current` for resolved semantic tokens. Data-driven themes can supply palette seeds and semantic
overrides; components never look up raw palette names. The included gallery demonstrates light/dark pairs, AMOLED
variants where supported and swatch previews.

Palette references: [OpenCode](https://github.com/anomalyco/opencode/tree/dev/packages/ui/src/theme/themes),
[Catppuccin](https://github.com/catppuccin/catppuccin/blob/main/docs/specs.md),
[Tokyo Night](https://github.com/folke/tokyonight.nvim), and [Gruvbox](https://github.com/morhetz/gruvbox).
ChatGPT- and Vercel-inspired palettes are UIKit interpretations, not official themes.

## Native Styles

UIKit exposes component-specific styles based on Compose Foundation's experimental `CustomStyle`, rather than
implementing another style engine or mirroring Material APIs. Use `Modifier` for layout and interaction, style for
component visual properties, and theme for defaults and semantic tokens.

```kotlin
IconButton(
    icon = Lucide.Copy,
    label = "Copy code",
    onClick = ::copy,
    style = IconButtonStyle {
        iconSize(18.dp)
        hovered { background(colors.hover) }
    },
)
```

Icon buttons, including feedback and toggle buttons, show their label on keyboard focus or after
500 ms of hover. Set `tooltip` to a custom string or pass `tooltip = null` to hide it.

Theme default styles and locally supplied styles compose using native Compose Styles. The API requires the Compose
Foundation experimental opt-in.

## Action feedback

Keep transient action state separate from the view showing it. This makes feedback work even when an action moves
between a toolbar and an overflow menu.

```kotlin
val feedback = rememberActionFeedbackState()
IconButton(
    icon = Lucide.Copy,
    label = "Copy",
    onClick = { feedback.execute { copyToClipboard() } },
    feedback = feedback,
)
```

Normal completion displays the success glyph and then resets; failure displays an error, and cancellation resets without
pretending success. Pending work prevents duplicate activation. For a persistent boolean, use `ToggleIconButton`
instead; bookmarks stay selected until the user toggles them off.

`ActionBar` arranges pinned, prioritized and overflow-only actions according to available width. It owns presentation,
not application operations or navigation history. `AdaptiveSidebar` renders a collapsible left pane on desktop and a
right drawer on narrow screens.

## Trees

Use stable, nonempty keys for occurrences. A label or a JSON value can appear more than once.
The in-memory adapter asks for the direct children of each visible item. Give the list bounded height.

```kotlin
val tree = rememberTreeState(TreeSelectionMode.Multiple)
TreeView(
    roots = listOf("project"),
    key = { it },
    children = { if (it == "project") listOf("docs", "src") else emptyList() },
    state = tree,
    modifier = Modifier.height(320.dp),
) { name ->
    TreeRow(if (expanded) Lucide.FolderOpen else Lucide.Folder, name)
}
```

The content lambda can render any composable. Use `TreeDisclosure()`, `Modifier.treeIndent()` and
`Modifier.treeGuides(color)` independently. See the
[JSON inspector](../../examples/uikit-gallery/src/commonMain/kotlin/JsonInspector.kt) for custom rows. `PanelHeader`
uses the same actions as `ActionBar`. Pass `compact = true` on pointer layouts.

For paged or asynchronous data, project only the visible rows into `TreeModel`. Its `onToggle` callback requests a
provider change. Each `TreeItem` has a depth and a nullable expansion flag. Use null for leaves and
`interactive = false` for loading messages or rows with their own controls. A controlled model owns expansion.
Use `state.scrollTo(key)` after resolving a path. See the [interaction contract](../../docs/tree-view.md) for
selection, keyboard navigation and planned drag support.

## Theme motion

```kotlin
val transition = rememberThemeTransitionState()
UIKitTheme(theme, mode) {
    ThemeTransitionHost(transition) {
        App()
    }
}
```

From a handler, call `transition.change { mode = ThemeMode.Dark }`. The transition captures the outgoing rendered UI
on demand and reveals the updated palette from the pointer location. The application composition and state stay alive.
Overlapping transitions settle safely; unsupported captures and reduced-motion preferences can skip the effect.

## Run the gallery

```sh
./gradlew :examples:uikit-gallery:run
./gradlew :examples:uikit-gallery:wasmJsBrowserDevelopmentWebpack
./gradlew :examples:uikit-gallery:androidApp:assemblePreview
```

See [Gallery](../../examples/uikit-gallery/README.md) for platform instructions and examples.
