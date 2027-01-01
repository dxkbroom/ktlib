package io.github.dxkbroom.examples.code.playground

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowDownToLine
import com.composables.icons.lucide.ArrowUpToLine
import com.composables.icons.lucide.Code
import com.composables.icons.lucide.FileCode
import com.composables.icons.lucide.Layers
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Moon
import com.composables.icons.lucide.Palette
import com.composables.icons.lucide.PanelLeft
import com.composables.icons.lucide.PanelRight
import com.composables.icons.lucide.Sun
import io.github.dxkbroom.code.compose.BlockDecoration
import io.github.dxkbroom.code.compose.Code as StyledCode
import io.github.dxkbroom.code.compose.CodeBlock
import io.github.dxkbroom.code.compose.CodeFile
import io.github.dxkbroom.code.compose.CodeTheme
import io.github.dxkbroom.code.compose.GutterDecoration
import io.github.dxkbroom.code.compose.InlineDecoration
import io.github.dxkbroom.code.compose.LineTarget
import io.github.dxkbroom.code.compose.LocalSyntaxHighlighter
import io.github.dxkbroom.code.compose.SourceFile
import io.github.dxkbroom.code.compose.SpanDecoration
import io.github.dxkbroom.code.compose.SpanTarget
import io.github.dxkbroom.code.compose.rememberCodeFileState
import io.github.dxkbroom.code.compose.rememberSyntaxTheme
import io.github.dxkbroom.lumis.Lumis
import io.github.dxkbroom.lumis.SyntaxTheme
import io.github.dxkbroom.lumis.nieve.NieveLanguagePack
import io.github.dxkbroom.uikit.AdaptiveSidebar
import io.github.dxkbroom.uikit.Appearance
import io.github.dxkbroom.uikit.IconButton
import io.github.dxkbroom.uikit.LocalUIKitTheme
import io.github.dxkbroom.uikit.NavigationRow
import io.github.dxkbroom.uikit.ThemeTransitionHost
import io.github.dxkbroom.uikit.UIKitDefaults
import io.github.dxkbroom.uikit.UIKitTheme
import io.github.dxkbroom.uikit.rememberThemeTransitionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val KotlinSource =
    """
    data class Greeting(val name: String)

    suspend fun greet(greeting: Greeting): String =
        "Hello, ${'$'}{greeting.name} 🌱"

    val message = Greeting("Gerson")
    """
        .trimIndent()

private val TypeScriptSource =
    """
    type Result<T> = { ok: true; value: T } | { ok: false; error: Error }

    export async function load(id: string): Promise<Result<string>> {
        const response = await fetch(`/api/${'$'}{id}`)
        return { ok: true, value: await response.text() }
    }
    """
        .trimIndent()

private val RustSource =
    """
    pub fn fibonacci(n: u32) -> u64 {
        let (mut a, mut b) = (0, 1);
        for _ in 0..n {
            (a, b) = (b, a + b);
        }
        a
    }
    """
        .trimIndent()

/** A host example slot for repository and diff workbench demos. */
class PlaygroundExample(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val content: @Composable () -> Unit,
)

@Composable
fun Playground(
    onAppearanceChange: (Appearance) -> Unit = {},
    additionalExamples: List<PlaygroundExample> = emptyList(),
) {
    val lumis = remember { Lumis(listOf(NieveLanguagePack())) }
    val explorerExample = rememberExplorerExample(lumis)
    var dark by rememberSaveable { mutableStateOf(true) }
    var selected by rememberSaveable { mutableStateOf("primitives") }
    var darkTheme by rememberSaveable { mutableStateOf("github_dark") }
    var lightTheme by rememberSaveable { mutableStateOf("github_light") }
    val themeName = if (dark) darkTheme else lightTheme
    val transition = rememberThemeTransitionState()
    LaunchedEffect(dark) { onAppearanceChange(if (dark) Appearance.Dark else Appearance.Light) }
    UIKitTheme(if (dark) UIKitDefaults.dark else UIKitDefaults.light) {
        ThemeTransitionHost(transition) {
            val fallback = rememberSyntaxTheme()
            val syntax =
                key(themeName) {
                    produceState<SyntaxTheme?>(null, themeName) {
                            value =
                                try {
                                    lumis.theme(themeName)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    null
                                }
                        }
                        .value
                }
            CompositionLocalProvider(LocalSyntaxHighlighter provides lumis) {
                CodeTheme(syntax ?: fallback, lumis) {
                    val examples =
                        listOf(
                            PlaygroundExample("primitives", "Code surfaces", Lucide.Code) {
                                Primitives()
                            },
                            PlaygroundExample("decorations", "Decorations", Lucide.Layers) {
                                Decorations()
                            },
                            PlaygroundExample("large", "Large file", Lucide.FileCode) {
                                LargeFile()
                            },
                            PlaygroundExample("themes", "Syntax themes", Lucide.Palette) {
                                ThemePicker(
                                    lumis.themes.filter {
                                        if (dark)
                                            !it.contains("light") &&
                                                it != "catppuccin_latte" &&
                                                it != "tokyonight_day"
                                        else
                                            it.contains("light") ||
                                                it == "catppuccin_latte" ||
                                                it == "tokyonight_day"
                                    },
                                    themeName,
                                ) { name ->
                                    transition.change {
                                        if (dark) darkTheme = name else lightTheme = name
                                    }
                                }
                            },
                        ) +
                            explorerExample +
                            ReaderLabExample +
                            DiffReviewExample +
                            additionalExamples
                    val example = examples.firstOrNull { it.id == selected } ?: examples.first()
                    val colors = LocalUIKitTheme.current
                    BoxWithConstraints(
                        Modifier.fillMaxSize().background(colors.surface).safeDrawingPadding(),
                    ) {
                        val mobile = maxWidth < colors.metrics.panelBreakpoint
                        var desktopOpen by rememberSaveable { mutableStateOf(true) }
                        var mobileOpen by rememberSaveable { mutableStateOf(false) }
                        val open = if (mobile) mobileOpen else desktopOpen
                        fun setOpen(value: Boolean) {
                            if (mobile) mobileOpen = value else desktopOpen = value
                        }
                        AdaptiveSidebar(
                            open = open,
                            onOpenChange = ::setOpen,
                            sidebar = {
                                Column(
                                    Modifier.fillMaxSize().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Caption(
                                            "Code Playground",
                                            Modifier.weight(1f),
                                            title = true,
                                        )
                                        IconButton(
                                            if (mobile) Lucide.PanelRight else Lucide.PanelLeft,
                                            "Close navigation",
                                            { setOpen(false) },
                                        )
                                    }
                                    examples.forEach { candidate ->
                                        NavigationRow(
                                            candidate.icon,
                                            candidate.title,
                                            selected = candidate.id == example.id,
                                        ) {
                                            selected = candidate.id
                                            if (mobile) setOpen(false)
                                        }
                                    }
                                }
                            },
                        ) { compact ->
                            Column(Modifier.fillMaxSize()) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (!compact && !open)
                                        IconButton(
                                            Lucide.PanelLeft,
                                            "Open navigation",
                                            { setOpen(true) },
                                        )
                                    Caption(
                                        example.title,
                                        Modifier.weight(1f).padding(horizontal = 8.dp),
                                        title = true,
                                    )
                                    IconButton(
                                        if (dark) Lucide.Sun else Lucide.Moon,
                                        "Toggle light or dark",
                                        { transition.change { dark = !dark } },
                                    )
                                    if (compact)
                                        IconButton(
                                            Lucide.PanelRight,
                                            "Open navigation",
                                            { setOpen(true) },
                                        )
                                }
                                Box(
                                    Modifier.weight(1f)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    key(example.id) { example.content() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Primitives() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Caption("Bare Code", title = true)
        Caption("Only styled native text; no frame or actions.")
        StyledCode("val answer = 42", "kotlin")
        Caption("CodeBlock", title = true)
        Caption("Content-first snippets, original source copied with animated feedback.")
        CodeBlock(KotlinSource, "kotlin", Modifier.fillMaxWidth())
        CodeBlock(TypeScriptSource, "typescript", Modifier.fillMaxWidth())
        CodeBlock(RustSource, "rust", Modifier.fillMaxWidth())
        Caption("Additional language pack")
        CodeBlock("fn greet() -> String { return \"Hola 🌱\"; }", "nieve", Modifier.fillMaxWidth())
    }
}

@Composable
private fun Decorations() {
    val colors = LocalUIKitTheme.current
    val decorations =
        remember(colors) {
            listOf(
                SpanDecoration(
                    SpanTarget.Scope("string"),
                    SpanStyle(
                        background = colors.success.copy(alpha = .18f),
                        fontWeight = FontWeight.Bold,
                    ),
                ),
                InlineDecoration(LineTarget.Line(1)) { Badge("data model", colors.focus) },
                GutterDecoration(LineTarget.Line(4), colors.warning, "Plugin diagnostic"),
                BlockDecoration(LineTarget.Line(4)) {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(colors.warning.copy(alpha = .12f), RoundedCornerShape(6.dp))
                            .padding(8.dp),
                    ) {
                        Caption("API advisory", title = true)
                        Caption("The interpolated greeting retains its original Unicode source.")
                    }
                },
            )
        }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Caption(
            "Typed placements: span, inline, gutter, block. Each shares the same native source.",
        )
        CodeFile(
            SourceFile("src/Greeting.kt", KotlinSource, "kotlin"),
            Modifier.weight(1f).fillMaxWidth(),
            decorations = decorations,
        )
    }
}

@Composable
private fun LargeFile() {
    val count = 50_000
    val text = remember { (1..count).joinToString("\n") { "val item$it = $it" } }
    val state = rememberCodeFileState()
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Caption("50,000 logical lines · visible rows only", Modifier.weight(1f))
            IconButton(
                Lucide.ArrowUpToLine,
                "Jump to first line",
                { scope.launch { state.scrollToLine(1) } },
            )
            IconButton(
                Lucide.ArrowDownToLine,
                "Jump to last line",
                { scope.launch { state.scrollToLine(count) } },
            )
        }
        CodeFile(
            SourceFile("generated/Items.txt", text, "plaintext"),
            Modifier.weight(1f).fillMaxWidth(),
            state,
        )
    }
}

@Composable
private fun ThemePicker(names: List<String>, selected: String, onSelect: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Caption("Real Lumis themes", title = true)
        CodeBlock(RustSource, "rust", Modifier.fillMaxWidth())
        names.sorted().forEach { name ->
            NavigationRow(Lucide.Palette, name.replace('_', ' '), selected = name == selected) {
                onSelect(name)
            }
        }
    }
}

@Composable
private fun Badge(label: String, color: Color) {
    Box(
        Modifier.border(1.dp, color.copy(alpha = .5f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        BasicText(
            label,
            style = LocalUIKitTheme.current.typography.small.copy(color = color),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier, title: Boolean = false) {
    val colors = LocalUIKitTheme.current
    BasicText(
        text,
        modifier,
        style =
            if (title) colors.typography.title.copy(color = colors.text)
            else colors.typography.body.copy(color = colors.muted),
    )
}
