package io.github.dxkbroom.examples.code.playground

import androidx.compose.runtime.Composable
import io.github.dxkbroom.code.explorer.SourcePath
import io.github.dxkbroom.code.explorer.SourceProblem
import io.github.dxkbroom.code.explorer.SourceResult
import io.github.dxkbroom.code.explorer.SourceTree
import io.github.dxkbroom.uikit.Action

internal actual val recentProjectStore: RecentProjectStore? = null

internal actual suspend fun pickLocalRepositoryDirectory(): String? = null

internal actual suspend fun openLocalRepositoryTree(path: String): SourceResult<SourceTree> =
    SourceResult.Unavailable(
        SourceProblem.Transport("Local repositories are only available on desktop"),
    )

@Composable
internal actual fun localEntryActions(source: SourceTree): (List<SourcePath>) -> List<Action> = {
    emptyList()
}
