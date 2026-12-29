package io.github.dxkbroom.examples.cli

import io.github.dxkbroom.measure.formatBytes
import io.github.dxkbroom.text.slugify

fun main(args: Array<String>) {
    require(args.size == 2) { "Usage: <name> <bytes>" }
    System.out.println("${slugify(args[0])}: ${formatBytes(args[1].toLong())}")
}
