package io.github.dxkbroom.examples.code.playground

import io.github.dxkbroom.code.explorer.SourceProblem
import io.github.dxkbroom.code.explorer.SourceResult
import io.github.dxkbroom.code.explorer.SourceTree

internal actual val localRepositoryPickerAvailable: Boolean = false

internal actual suspend fun pickLocalRepositoryDirectory(): String? = null

internal actual suspend fun openLocalRepositoryTree(path: String): SourceResult<SourceTree> =
    SourceResult.Unavailable(
        SourceProblem.Transport("Local repositories are only available on desktop"),
    )
