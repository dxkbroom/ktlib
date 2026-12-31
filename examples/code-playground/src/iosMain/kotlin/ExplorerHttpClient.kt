package io.github.dxkbroom.examples.code.playground

import io.github.dxkbroom.code.explorer.RangeVerification
import io.github.dxkbroom.code.explorer.configureGitHubSources
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin

internal actual fun createExplorerHttpClient(): HttpClient =
    HttpClient(Darwin) { configureGitHubSources() }

internal actual val explorerRangeVerification: RangeVerification = RangeVerification.Strict
