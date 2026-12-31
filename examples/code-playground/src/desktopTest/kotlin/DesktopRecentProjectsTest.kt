package io.github.dxkbroom.examples.code.playground

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.code.explorer.LocalSourceTree
import io.github.dxkbroom.code.explorer.SourcePath
import io.github.dxkbroom.code.explorer.SourceResult
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNull

val DesktopRecentProjectsTest by testSuite {
    test("recent projects survive reopening and skip a deleted last file") {
        val directory = Files.createTempDirectory("recent-projects")
        try {
            val settings = directory.resolve("settings/history.properties")
            val file = Files.writeString(directory.resolve("notes.md"), "hello")
            val project = RecentProject(directory.toString(), SourcePath.of("notes.md"))
            val other = RecentProject("another project")
            val history = listOf(project, other).promote(project)
            DesktopRecentProjects(settings).save(history)
            val reopened = DesktopRecentProjects(settings).load()
            assertEquals(listOf(project, other), reopened)
            val source = (LocalSourceTree.open(directory) as SourceResult.Ok).value
            assertEquals(project.lastFile, reopened.first().availableFile(source))
            Files.delete(file)
            assertNull(reopened.first().availableFile(source))
            DesktopRecentProjects(settings).save(reopened.drop(1))
            assertEquals(listOf(other), DesktopRecentProjects(settings).load())
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
