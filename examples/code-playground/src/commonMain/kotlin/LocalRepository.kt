package io.github.dxkbroom.examples.code.playground

import androidx.compose.runtime.Composable
import io.github.dxkbroom.code.explorer.SourcePath
import io.github.dxkbroom.code.explorer.SourceResult
import io.github.dxkbroom.code.explorer.SourceTree
import io.github.dxkbroom.uikit.Action

internal expect val recentProjectStore: RecentProjectStore?

internal expect suspend fun pickLocalRepositoryDirectory(): String?

internal expect suspend fun openLocalRepositoryTree(path: String): SourceResult<SourceTree>

@Composable
internal expect fun localEntryActions(source: SourceTree): (List<SourcePath>) -> List<Action>
