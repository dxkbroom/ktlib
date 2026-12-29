package io.github.dxkbroom.satteri.internal

internal actual fun parseMdastJson(source: String, gfm: Boolean): String =
    NativeSatteri.parse(source, gfm)
