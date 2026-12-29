package io.github.dxkbroom.satteri.internal

/** Platform binding into the actual Rust Satteri parser; returns its arena-derived MDAST JSON. */
internal expect fun parseMdastJson(source: String, gfm: Boolean): String
