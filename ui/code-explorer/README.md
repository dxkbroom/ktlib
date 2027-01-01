# Code Explorer

A read-only Compose Multiplatform source browser. The tree is not a filesystem.
One bounded directory page per open folder and one bounded byte window of the
selected file are visible at a time.

```kotlin
val tree = MemorySourceTree(
    sourceKey = "demo",
    files = mapOf(
        SourcePath.of("src/Example.kt") to "val answer = 42".encodeToByteArray(),
        SourcePath.of("README.md") to "# Example".encodeToByteArray(),
    ),
    revision = SourceRevision("initial"),
)
CodeExplorer(tree)
```

Use `rememberCodeExplorerState(tree)` and `CodeExplorer(state)` to own selection
and open a path programmatically. Desktop shows the expandable tree beside
the file. Narrow layouts use a dismissible Files panel opened from the header;
choosing a file dismisses the panel and preserves the code viewport.

## Responsive reading

`CodeExplorer(tree)` and `rememberCodeExplorerState(tree)` use the inherited highlighter. A cached revisit restores
text, syntax and scroll immediately. On a slow open, `displayedFile` stays readable while `pending` tracks the
target. Use `failure`, `stale` and `retry()` for a custom header. For a directly constructed `CodeExplorerState`,
pass a highlighter to prepare and reuse documents. Omitting it leaves highlighting to the view.

```kotlin
val workspace = rememberCodeExplorerWorkspace<String>(
    capacity = 3,
    policy = ReaderPolicy(cachedWindows = 4, rememberedPositions = 128),
)
var active by remember { mutableStateOf<CodeExplorerState?>(null) }
LaunchedEffect(workspace, repositoryKey) {
    val tree = workspace[repositoryKey]?.source ?: resolveTree(repositoryKey)
    active = workspace.open(repositoryKey, tree)
}
active?.let { CodeExplorer(it) }
```

Use a key that includes the repository and requested ref. Call `workspace.remove(key)` to forget a session.
See the [reader design](../../docs/responsive-code-reader.md) for timing policies, validation and memory limits.

## File panel

Use **Locate open file** to show the active file, even on another directory page. This preserves the current byte
window. **Collapse all** keeps the reader open. **Refresh source** reloads the root and requested window.
The overflow menu toggles indent guides and file sizes.

Right-click or use the row menu to copy relative paths. Ctrl/Cmd-click toggles entries and Shift-click selects a range.
Long press on narrow layouts to start multi-selection. The playground offers desktop reveal and absolute paths for
local projects. Reveal falls back to opening the enclosing folder when item selection is unavailable. GitHub links
use the resolved commit. Hosts can add actions and decorate entries without changing a provider.

```kotlin
CodeExplorer(
    state = state,
    decoration = { entry ->
        if (entry.path in modified) EntryDecoration(badge = "M") else EntryDecoration()
    },
    entryActions = { paths ->
        listOf(Action.Command("inspect", "Inspect selection", Lucide.Search, { inspect(paths) }))
    },
)
```

`entryActions` receives the full targeted selection including hidden descendants. Revalidate paths before invoking
external operations. The default `SourceTree.locate` walks bounded directory pages. Local sources find the target
page in one sorted enumeration.

## Source providers

```kotlin
interface SourceTree {
    val root: SourceEntry.Directory

    suspend fun stat(path: SourcePath): SourceResult<SourceEntry>

    suspend fun list(
        directory: SourceEntry.Directory,
        cursor: DirectoryCursor? = null,
    ): SourceResult<DirectoryPage>

    suspend fun read(
        file: SourceEntry.File,
        range: ByteRange,
    ): SourceResult<BytePage>
}
```

A path is root-relative and normalized; it is not a URL or OS path.
Provider-scoped identity is independent from revision and byte position.
Immutable snapshots and content revisions let consumers cache a particular
version without confusing a modified file with its predecessor. Missing,
changed, inaccessible, unsupported ranges and transport failures are
distinct typed outcomes. Cancellation propagates.

- **Memory:** caller supplies immutable fixture bytes and a revision.
- **Local:** desktop JVM and Android can open a caller-approved
  `java.nio.file.Path` directory with `LocalSourceTree.open(path)`. It uses
  file attributes and seekable channels, never reads a whole file to list it,
  and treats symbolic links and special files as unsupported. Filesystem
  revisions are best-effort metadata fingerprints, not cryptographic
  snapshots or a sandbox for hostile concurrently changing paths.
- **GitHub:** public repositories only, pinned to a resolved commit. Accepts a
  caller-owned, reusable Ktor client. It uses nonrecursive Git tree requests,
  checks blob sizes, and requests bounded raw byte ranges against the pinned
  revision. No token, browser cookie or redirect is required. Configure your
  client with `configureGitHubSources()`.

```kotlin
val result = GitHubSourceTree.open(
    client = client,
    owner = "MenkeTechnologies",
    repository = "strykelang",
    ref = "c3e8aad227ca2c6f890b28f1a1a324013ddb5b6b",
)
```

On Wasm browsers, use `verification = RangeVerification.BrowserCors`:
GitHub permits cross-origin access but does not expose the Content-Range
header. That explicit mode checks the immutable target, HTTP 206 and expected
byte count even when the header is hidden. Strict mode (default) also checks
the exact Content-Range. A server ignoring a range with a 200 response is
rejected for large files or nonzero offsets. On native clients, response
reads are bounded before bytes enter the explorer. Browser engine buffering
is outside this library's control.

On the pinned StrykeLang file above, a live HTTP request for bytes
1000000–1000127 of `strykelang/builtins.rs` returned HTTP 206,
`Content-Range: bytes 1000000-1000127/1992970` and exactly 128 bytes.

## Bounds and tradeoffs

- Provider reads are limited to 256 KiB per request. The viewer requests
  128 KiB windows, caches four decoded pages and can jump to a byte offset
  without scanning earlier bytes.
- Directory paging exposes 128 siblings per page. Local enumeration is
  bounded to 25,000 immediate children; GitHub tree responses are bounded
  to 4 MiB, never recursive, with a sixteen-directory/25,000-entry cache.
  Truncated or oversized metadata returns a typed error rather than hiding
  entries. Local listings enumerate that directory only, to produce stable
  sorted pages.
- Up to 64 folders can be open in the explorer at a time. Closing a
  directory releases descendants and cancels pending loads. Page controls
  replace the page instead of accumulating all entries in memory.
- UTF-8 boundaries are respected between sequential windows. Binary and
  invalid UTF-8 windows are identified rather than silently decoded.
  Nonzero byte windows use window-relative line numbers and show their
  actual byte location; syntax highlighting is scoped to the fetched text
  and may be approximate when a page starts in a multiline construct.
- The underlying CodeFile composable virtualizes displayed lines and
  copies only the loaded window for a partial file.

The contract allows later content indexes and revision-keyed caches without
requiring a real filesystem or Salsa. Revisit incremental indexing (including
Salsa) after profiling rather than requiring it as a dependency today.
Editing, writes, symlink traversal, Git submodules and repository-wide search
are deliberately excluded.
