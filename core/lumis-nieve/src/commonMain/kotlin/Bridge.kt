package io.github.dxkbroom.lumis.nieve

internal expect suspend fun request(operation: String, language: String, source: String): String
