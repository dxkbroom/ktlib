package io.github.dxkbroom.examples.code.playground

import io.github.dxkbroom.code.explorer.SourceEntry
import io.github.dxkbroom.code.explorer.SourcePath
import io.github.dxkbroom.code.explorer.SourceResult
import io.github.dxkbroom.code.explorer.SourceTree

internal const val RecentProjectLimit = 10

internal data class RecentProject(val path: String, val lastFile: SourcePath? = null)

internal interface RecentProjectStore {
    suspend fun load(): List<RecentProject>

    suspend fun save(projects: List<RecentProject>)
}

internal fun List<RecentProject>.promote(project: RecentProject): List<RecentProject> =
    (listOf(project) + filterNot { it.path == project.path }).take(RecentProjectLimit)

internal suspend fun RecentProject.availableFile(source: SourceTree): SourcePath? =
    lastFile?.takeIf {
        (source.stat(it) as? SourceResult.Ok)?.value is SourceEntry.File
    }
