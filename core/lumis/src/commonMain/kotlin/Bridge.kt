package io.github.dxkbroom.lumis

internal expect suspend fun request(operation: String, language: String, source: String): String
