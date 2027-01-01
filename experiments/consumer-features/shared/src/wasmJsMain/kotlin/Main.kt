@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.dxkbroom.spike

import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

private fun publish(result: String): Unit =
    js("document.getElementById('result').textContent = result")

fun main() {
    MainScope().launch {
        try {
            publish(probe())
        } catch (error: Throwable) {
            publish("FAIL: ${error.message}")
            throw error
        }
    }
}
