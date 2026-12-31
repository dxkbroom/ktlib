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
