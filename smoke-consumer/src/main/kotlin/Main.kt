package io.github.dxkbroom.smoke

import io.github.dxkbroom.measure.formatBytes
import io.github.dxkbroom.text.slugify

fun main() {
    check(slugify("Hello, Kotlin!") == "hello-kotlin")
    check(formatBytes(1536) == "1.5 KiB")
    System.out.println("Standalone Maven consumer resolved and executed both published packages")
}
