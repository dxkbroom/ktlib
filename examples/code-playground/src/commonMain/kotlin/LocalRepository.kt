package io.github.dxkbroom.examples.code.playground

import io.github.dxkbroom.code.explorer.SourceResult
import io.github.dxkbroom.code.explorer.SourceTree

internal expect val recentProjectStore: RecentProjectStore?

internal expect suspend fun pickLocalRepositoryDirectory(): String?

internal expect suspend fun openLocalRepositoryTree(path: String): SourceResult<SourceTree>
