package io.github.dxkbroom.examples.code.playground

import io.github.dxkbroom.code.explorer.SourcePath
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class DesktopRecentProjects(private val file: Path) : RecentProjectStore {
    override suspend fun load(): List<RecentProject> =
        withContext(Dispatchers.IO) {
            try {
                val properties = Properties()
                Files.newInputStream(file).use { properties.load(it) }
                (0 until RecentProjectLimit)
                    .mapNotNull { index ->
                        val path =
                            properties.getProperty("project.$index") ?: return@mapNotNull null
                        if (path.isBlank()) return@mapNotNull null
                        val lastFile =
                            properties.getProperty("file.$index")?.let {
                                runCatching { SourcePath.of(it) }.getOrNull()
                            }
                        RecentProject(path, lastFile)
                    }
                    .distinctBy { it.path }
            } catch (_: IOException) {
                emptyList()
            } catch (_: IllegalArgumentException) {
                emptyList()
            } catch (_: SecurityException) {
                emptyList()
            }
        }

    override suspend fun save(projects: List<RecentProject>) {
        withContext(Dispatchers.IO) {
            try {
                val properties = Properties()
                projects.forEachIndexed { index, project ->
                    properties.setProperty("project.$index", project.path)
                    project.lastFile?.let { properties.setProperty("file.$index", it.value) }
                }
                Files.createDirectories(file.parent)
                val temporary = Files.createTempFile(file.parent, "recent-", ".tmp")
                try {
                    Files.newOutputStream(temporary).use { properties.store(it, null) }
                    Files.move(
                        temporary,
                        file,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } finally {
                    Files.deleteIfExists(temporary)
                }
            } catch (_: IOException) {
                // Keep the in-memory history when the settings directory is unavailable.
            } catch (_: SecurityException) {
                // The playground can still open repositories without persistent history.
            }
        }
    }
}
