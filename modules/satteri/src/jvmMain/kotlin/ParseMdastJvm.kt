package io.github.dxkbroom.satteri

import io.github.dxkbroom.satteri.internal.NativeSatteri

internal actual fun parseMdastJson(source: String, gfm: Boolean): String =
    NativeSatteri.parse(source, gfm)
