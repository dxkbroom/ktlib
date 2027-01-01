package io.github.dxkbroom.experiments.webcomponents

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.ComposeViewport
import kotlin.js.ExperimentalJsExport
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsExport
import kotlin.js.JsReference
import kotlin.js.get
import kotlin.js.toJsReference
import org.w3c.dom.Element

@OptIn(ExperimentalWasmJsInterop::class, ExperimentalJsExport::class)
class CounterMount(
    private val container: Element,
    label: String,
    value: Int,
    step: Int,
    dark: Boolean,
    private val onChange: (Int) -> Unit,
    private val onLifecycle: (Boolean) -> Unit,
) {
    private var props by mutableStateOf(CounterProps(label, value, step, dark))

    init {
        ComposeViewport(container) {
            DisposableEffect(Unit) {
                onLifecycle(true)
                onDispose { onLifecycle(false) }
            }
            Counter(props, onChange)
        }
    }

    val value: Int
        get() = props.value

    fun update(label: String, value: Int, step: Int, dark: Boolean) {
        props = CounterProps(label, value, step, dark)
    }
}

@OptIn(ExperimentalWasmJsInterop::class, ExperimentalJsExport::class)
@JsExport
fun mountCounter(
    container: Element,
    label: String,
    value: Int,
    step: Int,
    dark: Boolean,
    onChange: (Int) -> Unit,
    onLifecycle: (Boolean) -> Unit,
): JsReference<CounterMount> =
    CounterMount(container, label, value, step, dark, onChange, onLifecycle).toJsReference()

@OptIn(ExperimentalWasmJsInterop::class, ExperimentalJsExport::class)
@JsExport
fun updateCounter(
    mount: JsReference<CounterMount>,
    label: String,
    value: Int,
    step: Int,
    dark: Boolean,
) {
    mount.get().update(label, value, step, dark)
}

@OptIn(ExperimentalWasmJsInterop::class, ExperimentalJsExport::class)
@JsExport
fun readCounter(mount: JsReference<CounterMount>): Int = mount.get().value

fun main() = Unit
