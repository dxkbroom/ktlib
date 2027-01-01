package io.github.dxkbroom.examples.code.playground

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.*
import io.github.dxkbroom.code.compose.LocalSyntaxHighlighter
import io.github.dxkbroom.code.explorer.*
import io.github.dxkbroom.lumis.SyntaxHighlighter
import io.github.dxkbroom.uikit.LocalUIKitTheme
import kotlinx.coroutines.delay

val ReaderLabExample = PlaygroundExample("reader", "Reader lab", Lucide.Timer) { ReaderLab() }

private val first = SourcePath.of("Routes.kt")
private val second = SourcePath.of("Timetable.kt")

private fun sample(revision: Int): MemorySourceTree {
    val routes = buildString {
        appendLine("package transit")
        appendLine()
        appendLine("const val revision = $revision")
        appendLine("data class Route(val id: Int, val stops: List<String>)")
        appendLine()
        appendLine("val services = listOf(")
        repeat(120) { i ->
            appendLine("    Route($i, listOf(\"Harbor\", \"Pier $i\", \"Station\")),")
        }
        appendLine(")")
    }
    val timetable = buildString {
        appendLine("package transit")
        appendLine()
        appendLine("const val revision = $revision")
        appendLine("data class Departure(val hour: Int, val minute: Int)")
        appendLine()
        appendLine("val departures = listOf(")
        repeat(24) { hour ->
            for (minute in 0..59 step 15) appendLine("    Departure($hour, $minute),")
        }
        appendLine(")")
    }
    return MemorySourceTree(
        "lab",
        mapOf(
            first to routes.encodeToByteArray(),
            second to timetable.encodeToByteArray(),
            SourcePath.of("settings.json") to
                """{"revision": $revision, "service": "night"}""".encodeToByteArray(),
            SourcePath.of("journeys.txt") to
                buildString {
                    repeat(8000) {
                        appendLine("Trip $it    Harbor to Station    Revision $revision")
                    }
                }
                    .encodeToByteArray(),
        ),
        SourceRevision(revision.toString()),
    )
}

private enum class Latency(val label: String, val millis: Long) {
    Local("Local · 12 ms", 12),
    Network("Network · 240 ms", 240),
    Slow("Slow · 1.6 s", 1600),
}

private class LabSource(private val initial: MemorySourceTree = sample(1)) : SourceTree by initial {
    var latency by mutableStateOf(Latency.Slow)
    var slowSyntax by mutableStateOf(false)
    var reads by mutableIntStateOf(0)
    var failNext = false
    private var revision = 1
    private var tree = initial

    fun edit() {
        tree = sample(++revision)
    }

    override suspend fun stat(path: SourcePath): SourceResult<SourceEntry> {
        if (path == SourcePath.Root) return initial.stat(path)
        val fail = failNext
        failNext = false
        delay(latency.millis)
        if (fail) return SourceResult.Unavailable(SourceProblem.Transport("Simulated outage"))
        return tree.stat(path)
    }

    override suspend fun read(file: SourceEntry.File, range: ByteRange): SourceResult<BytePage> {
        reads++
        return tree.read(file, range)
    }

    fun parser(delegate: SyntaxHighlighter) =
        object : SyntaxHighlighter by delegate {
            override suspend fun highlight(source: String, language: String) = run {
                if (slowSyntax) delay(1200)
                delegate.highlight(source, language)
            }
        }
}

@Composable
private fun ReaderLab() {
    var run by remember { mutableIntStateOf(0) }
    val source = remember { LabSource() }
    val parser = LocalSyntaxHighlighter.current
    val delayed = remember(source, parser) { source.parser(parser) }
    val state = key(run) { rememberCodeExplorerState(source, highlighter = delayed) }
    val colors = LocalUIKitTheme.current
    LaunchedEffect(state) { state.open(first) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Latency.entries.forEach { option ->
                LabButton(option.label, source.latency == option) {
                    source.latency = option
                    state.clearDocumentCache()
                    state.open(if (state.activePath == first) second else first)
                }
            }
            LabButton("Syntax +1.2 s", source.slowSyntax) {
                source.slowSyntax = !source.slowSyntax
                state.clearDocumentCache()
                state.open(state.activePath ?: first)
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LabButton("Cold start") { run++ }
            LabButton("Evict cache") { state.clearDocumentCache() }
            LabButton("Edit source") {
                source.edit()
                state.open(state.activePath ?: first)
            }
            LabButton("Fail once") {
                source.failNext = true
                state.open(if (state.activePath == first) second else first)
            }
            BasicText(
                "Reads ${source.reads} · Scroll, switch files, then return",
                Modifier.align(Alignment.CenterVertically).padding(start = 4.dp),
                style = colors.typography.small.copy(color = colors.muted),
            )
        }
        CodeExplorer(state, Modifier.weight(1f))
    }
}

@Composable
private fun LabButton(label: String, active: Boolean = false, onClick: () -> Unit) {
    val colors = LocalUIKitTheme.current
    val shape = RoundedCornerShape(6.dp)
    BasicText(
        label,
        Modifier.clip(shape)
            .background(if (active) colors.selection else colors.raised)
            .border(1.dp, if (active) colors.focus else colors.border, shape)
            .semantics { selected = active }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        style = colors.typography.body.copy(color = if (active) colors.focus else colors.text),
    )
}
