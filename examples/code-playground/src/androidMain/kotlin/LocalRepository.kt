package io.github.dxkbroom.examples.code.playground

import io.github.dxkbroom.code.explorer.LocalSourceTree
import io.github.dxkbroom.code.explorer.SourceProblem
import io.github.dxkbroom.code.explorer.SourceResult
import io.github.dxkbroom.code.explorer.SourceTree
import java.nio.file.InvalidPathException
import java.nio.file.Paths

internal actual val localRepositoryPickerAvailable: Boolean = false

internal actual suspend fun pickLocalRepositoryDirectory(): String? = null

internal actual suspend fun openLocalRepositoryTree(path: String): SourceResult<SourceTree> =
    try {
        LocalSourceTree.open(Paths.get(path))
    } catch (_: InvalidPathException) {
        SourceResult.Unavailable(SourceProblem.Transport("Invalid local repository path"))
    }
