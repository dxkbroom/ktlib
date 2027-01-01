package io.github.dxkbroom.examples.code.playground

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalClipboard
import com.composables.icons.lucide.*
import io.github.dxkbroom.code.explorer.LocalSourceTree
import io.github.dxkbroom.code.explorer.SourcePath
import io.github.dxkbroom.code.explorer.SourceProblem
import io.github.dxkbroom.code.explorer.SourceResult
import io.github.dxkbroom.code.explorer.SourceTree
import io.github.dxkbroom.uikit.Action
import io.github.dxkbroom.uikit.plainTextClipEntry
import io.github.dxkbroom.uikit.rememberActionFeedbackState
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.nio.file.InvalidPathException
import java.nio.file.Paths
import java.util.concurrent.TimeUnit
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual val recentProjectStore: RecentProjectStore? =
    DesktopRecentProjects(
        Paths.get(
            System.getProperty("user.home"),
            ".code-playground",
            "recent-projects.properties",
        ),
    )

private var lastLocalDirectory: String? = null

private sealed interface PickerResult {
    data class Selected(val path: String) : PickerResult

    data object Cancelled : PickerResult

    data object Unavailable : PickerResult
}

internal actual suspend fun pickLocalRepositoryDirectory(): String? {
    val selected =
        when (val result = chooseNativeDirectory()) {
            is PickerResult.Selected -> result.path
            PickerResult.Cancelled -> null
            PickerResult.Unavailable -> chooseFallbackDirectory()
        } ?: return null
    lastLocalDirectory = File(selected).parentFile?.absolutePath ?: selected
    return selected
}

private suspend fun chooseNativeDirectory(): PickerResult {
    val osName = System.getProperty("os.name").lowercase()
    return when {
        osName.contains("mac") || osName.contains("darwin") ->
            runPicker(
                listOf(
                    "osascript",
                    "-e",
                    "POSIX path of (choose folder with prompt \"Open local repository\")",
                ),
            )
        osName.contains("win") ->
            runPicker(
                listOf(
                    "powershell",
                    "-NoProfile",
                    "-STA",
                    "-Command",
                    "Add-Type -AssemblyName System.Windows.Forms; " +
                        "${'$'}dialog = New-Object System.Windows.Forms.FolderBrowserDialog; " +
                        "${'$'}dialog.Description = 'Open local repository'; " +
                        "if (${'$'}dialog.ShowDialog() -eq " +
                        "[System.Windows.Forms.DialogResult]::OK) " +
                        "{ [Console]::Out.Write(${'$'}dialog.SelectedPath) }",
                ),
            )
        else -> chooseLinuxDirectory()
    }
}

private suspend fun chooseLinuxDirectory(): PickerResult {
    val python = if (File("/usr/bin/python3").canExecute()) "/usr/bin/python3" else "python3"
    val portal = runPicker(listOf(python, "-c", PortalPickerScript, lastLocalDirectory.orEmpty()))
    if (portal != PickerResult.Unavailable) return portal
    val zenity = buildList {
        addAll(listOf("zenity", "--file-selection", "--directory", "--title=Open local repository"))
        lastLocalDirectory?.let { add("--filename=${it.trimEnd('/')}/") }
    }
    val zenityResult = runPicker(zenity)
    if (zenityResult != PickerResult.Unavailable) return zenityResult
    val kdialog = buildList {
        addAll(listOf("kdialog", "--title", "Open local repository", "--getexistingdirectory"))
        lastLocalDirectory?.let(::add)
    }
    return runPicker(kdialog)
}

private suspend fun runPicker(command: List<String>): PickerResult =
    withContext(Dispatchers.IO) {
        val process =
            try {
                ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            } catch (_: IOException) {
                return@withContext PickerResult.Unavailable
            }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val exitCode = process.waitFor()
        when (exitCode) {
            0 -> {
                val path = output.trimEnd('\r', '\n')
                if (path.isEmpty()) PickerResult.Cancelled else PickerResult.Selected(path)
            }
            1 -> PickerResult.Cancelled
            else -> PickerResult.Unavailable
        }
    }

private suspend fun chooseFallbackDirectory(): String? =
    withContext(Dispatchers.IO) {
        var selected: String? = null
        val choose = Runnable {
            val chooser =
                JFileChooser(lastLocalDirectory).apply {
                    dialogTitle = "Open local repository"
                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                    isAcceptAllFileFilterUsed = false
                }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                selected = chooser.selectedFile?.absolutePath
            }
        }
        if (SwingUtilities.isEventDispatchThread()) choose.run()
        else SwingUtilities.invokeAndWait(choose)
        selected
    }

internal actual suspend fun openLocalRepositoryTree(path: String): SourceResult<SourceTree> =
    try {
        LocalSourceTree.open(Paths.get(path))
    } catch (_: InvalidPathException) {
        SourceResult.Unavailable(SourceProblem.Transport("Invalid local repository path"))
    }

private val PortalPickerScript =
    """
    import secrets
    import sys
    import gi

    gi.require_version("Gio", "2.0")
    from gi.repository import Gio, GLib

    token = "codeplayground" + secrets.token_hex(8)
    options = {
        "handle_token": GLib.Variant("s", token),
        "directory": GLib.Variant("b", True),
        "modal": GLib.Variant("b", True),
    }
    if len(sys.argv) > 1 and sys.argv[1]:
        options["current_folder"] = GLib.Variant(
            "ay", sys.argv[1].encode("utf-8") + b"\0"
        )

    connection = Gio.bus_get_sync(Gio.BusType.SESSION, None)
    loop = GLib.MainLoop()
    state = {"handle": None, "response": None, "results": None}

    def on_response(*args):
        object_path = args[2]
        parameters = args[5]
        if state["handle"] is not None and object_path != state["handle"]:
            return
        response, results = parameters.unpack()
        state["response"] = response
        state["results"] = results
        loop.quit()

    connection.signal_subscribe(
        "org.freedesktop.portal.Desktop",
        "org.freedesktop.portal.Request",
        "Response",
        None,
        None,
        Gio.DBusSignalFlags.NONE,
        on_response,
    )
    request = GLib.Variant(
        "(ssa{sv})", ("", "Open local repository", options)
    )
    try:
        reply = connection.call_sync(
            "org.freedesktop.portal.Desktop",
            "/org/freedesktop/portal/desktop",
            "org.freedesktop.portal.FileChooser",
            "OpenFile",
            request,
            GLib.VariantType.new("(o)"),
            Gio.DBusCallFlags.NONE,
            -1,
            None,
        )
    except GLib.Error as error:
        sys.stderr.write(str(error) + "\n")
        sys.exit(2)
    state["handle"] = reply.unpack()[0]
    loop.run()
    if state["response"] != 0:
        sys.exit(1 if state["response"] == 1 else 2)
    uris = (state["results"] or {}).get("uris") or []
    if not uris:
        sys.exit(2)
    selected = Gio.File.new_for_uri(uris[0]).get_path()
    if not selected:
        sys.exit(2)
    sys.stdout.write(selected)
    """
        .trimIndent()

@Composable
internal actual fun localEntryActions(source: SourceTree): (List<SourcePath>) -> List<Action> {
    if (source !is LocalSourceTree) return { emptyList() }
    val clipboard = LocalClipboard.current
    val copy = rememberActionFeedbackState()
    val reveal = rememberActionFeedbackState()
    suspend fun resolve(path: SourcePath): File {
        val result = source.localPath(path)
        check(result is SourceResult.Ok) { "Local entry is no longer available" }
        return result.value.toFile()
    }
    return { paths ->
        buildList {
            if (paths.size == 1)
                add(
                    Action.OneShot(
                        "reveal",
                        "Reveal in file manager",
                        Lucide.FolderSearch,
                        reveal,
                        {
                            revealInFileManager(resolve(paths.single()))
                        },
                    ),
                )
            add(
                Action.OneShot(
                    "absolute",
                    if (paths.size == 1) "Copy absolute path" else "Copy absolute paths",
                    Lucide.Copy,
                    copy,
                    {
                        val text = paths.map { resolve(it).absolutePath }.joinToString("\n")
                        clipboard.setClipEntry(plainTextClipEntry(text))
                    },
                ),
            )
        }
    }
}

internal fun revealCommand(os: String, file: File): List<String> =
    when {
        os.startsWith("Mac", true) -> listOf("open", "-R", file.absolutePath)
        os.startsWith("Windows", true) -> listOf("explorer.exe", "/select,", file.absolutePath)
        else ->
            listOf(
                "gdbus",
                "call",
                "--session",
                "--dest",
                "org.freedesktop.FileManager1",
                "--object-path",
                "/org/freedesktop/FileManager1",
                "--method",
                "org.freedesktop.FileManager1.ShowItems",
                "['${file.toPath().toUri().toASCIIString().replace("'","%27")}']",
                "",
            )
    }

private suspend fun revealInFileManager(file: File) =
    withContext(Dispatchers.IO) {
        val os = System.getProperty("os.name")
        val selected =
            try {
                val process =
                    ProcessBuilder(revealCommand(os, file))
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                if (os.startsWith("Windows", true)) true
                else if (process.waitFor(5, TimeUnit.SECONDS)) process.exitValue() == 0
                else {
                    process.destroy()
                    false
                }
            } catch (_: IOException) {
                false
            }
        if (!selected) {
            val desktop = Desktop.getDesktop()
            if (desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR))
                desktop.browseFileDirectory(file)
            else desktop.open(file.parentFile)
        }
    }
