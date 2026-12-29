package io.github.dxkbroom.tooling.lint.fixture

import kotlin.io.println as emit

class Output {
    fun println(value: String): String = value
}

fun fixture(output: Output) {
    emit("aliased Kotlin stdout") // lint: report
    kotlin.io.println("fully qualified Kotlin stdout") // lint: report
    output.println("receiver method; allowed")
    fun println(value: String): String = value
    println("local declaration; allowed")
}
