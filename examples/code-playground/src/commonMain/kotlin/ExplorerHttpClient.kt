package io.github.dxkbroom.examples.code.playground

import io.github.dxkbroom.code.explorer.RangeVerification
import io.ktor.client.HttpClient

internal expect fun createExplorerHttpClient(): HttpClient

internal expect val explorerRangeVerification: RangeVerification
