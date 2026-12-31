package io.github.dxkbroom.examples.code.playground

import io.github.dxkbroom.code.explorer.RangeVerification
import io.github.dxkbroom.code.explorer.configureGitHubSources
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js

internal actual fun createExplorerHttpClient(): HttpClient =
    HttpClient(Js) { configureGitHubSources() }

internal actual val explorerRangeVerification: RangeVerification = RangeVerification.BrowserCors
