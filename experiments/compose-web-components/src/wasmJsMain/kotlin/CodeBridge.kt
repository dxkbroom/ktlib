@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, kotlin.js.ExperimentalJsExport::class)

package io.github.dxkbroom.experiments.webcomponents

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.ComposeViewport
import io.github.dxkbroom.code.compose.CodeFile
import io.github.dxkbroom.code.compose.GutterDecoration
import io.github.dxkbroom.code.compose.LineTarget
import io.github.dxkbroom.code.compose.SourceFile
import io.github.dxkbroom.code.compose.rememberCodeDocument
import io.github.dxkbroom.code.compose.rememberCodeFileState
import io.github.dxkbroom.lumis.Lumis
import io.github.dxkbroom.lumis.SyntaxTheme
import io.github.dxkbroom.uikit.UIKitDefaults
import io.github.dxkbroom.uikit.UIKitTheme
import kotlin.js.JsExport
import kotlin.js.JsReference
import kotlin.js.get
import kotlin.js.toJsReference
import org.w3c.dom.Element
import kotlinx.coroutines.CancellationException

private data class CodeProps(
    val path: String,
    val source: String,
    val language: String,
    val dark: Boolean,
    val theme: String,
    val markedLine: Int,
)

private data class ScrollRequest(val line: Int, val revision: Int)

class CodeMount(
    container: Element,
    path: String,
    source: String,
    language: String,
    dark: Boolean,
    theme: String,
    markedLine: Int,
    onLine: (Int) -> Unit,
    onHighlight: (String, Int) -> Unit,
    onLifecycle: (Boolean) -> Unit,
) {
    private var props by mutableStateOf(CodeProps(path, source, language, dark, theme, markedLine))
    private var scroll by mutableStateOf(ScrollRequest(1, 0))
    var firstVisibleLine = 1
        private set

    init {
        ComposeViewport(container) {
            val snapshot = props
            val file = remember(snapshot.path, snapshot.source, snapshot.language) {
                SourceFile(snapshot.path, snapshot.source, snapshot.language)
            }
            val document = rememberCodeDocument(file.source, file.language)
            val state = rememberCodeFileState()
            val syntaxTheme by produceState<SyntaxTheme?>(null, snapshot.theme) {
                value = if (snapshot.theme.isBlank()) null else try {
                    Lumis().theme(snapshot.theme)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
            val decorations = remember(snapshot.markedLine) {
                if (snapshot.markedLine > 0) {
                    listOf(GutterDecoration(LineTarget.Line(snapshot.markedLine), Color(0xFFEF9E44), "Marked by JavaScript"))
                } else emptyList()
            }
            DisposableEffect(Unit) {
                onLifecycle(true)
                onDispose { onLifecycle(false) }
            }
            LaunchedEffect(state) {
                snapshotFlow { state.firstVisibleLine }.collect { line ->
                    firstVisibleLine = line
                    onLine(line)
                }
            }
            LaunchedEffect(scroll, document.lineCount) {
                state.scrollToLine(scroll.line.coerceIn(1, document.lineCount))
            }
            LaunchedEffect(document) {
                onHighlight(document.status.name, document.highlighted.tokens.size)
            }
            UIKitTheme(if (snapshot.dark) UIKitDefaults.dark else UIKitDefaults.light) {
                CodeFile(file, Modifier.fillMaxSize(), state, theme = syntaxTheme, decorations = decorations, prepared = document)
            }
        }
    }

    fun update(path: String, source: String, language: String, dark: Boolean, theme: String, markedLine: Int) {
        props = CodeProps(path, source, language, dark, theme, markedLine)
    }

    fun scrollTo(line: Int) {
        scroll = ScrollRequest(line, scroll.revision + 1)
    }
}

@JsExport
fun mountCode(
    container: Element,
    path: String,
    source: String,
    language: String,
    dark: Boolean,
    theme: String,
    markedLine: Int,
    onLine: (Int) -> Unit,
    onHighlight: (String, Int) -> Unit,
    onLifecycle: (Boolean) -> Unit,
): JsReference<CodeMount> =
    CodeMount(container, path, source, language, dark, theme, markedLine, onLine, onHighlight, onLifecycle).toJsReference()

@JsExport
fun updateCode(
    mount: JsReference<CodeMount>,
    path: String,
    source: String,
    language: String,
    dark: Boolean,
    theme: String,
    markedLine: Int,
) = mount.get().update(path, source, language, dark, theme, markedLine)

@JsExport
fun scrollCode(mount: JsReference<CodeMount>, line: Int) = mount.get().scrollTo(line)

@JsExport
fun readCodeLine(mount: JsReference<CodeMount>): Int = mount.get().firstVisibleLine
