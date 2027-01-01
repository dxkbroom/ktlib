# Responsive code navigation

A click moves selection in the tree. The reader continues to represent one complete window until its replacement
is readable. During a slow open the old filename, line numbers, byte controls, selection and copy action stay
together. The pending path appears separately. Reading, scrolling and copying remain possible throughout.

## Time budgets

| Time | When the requested window is still unavailable |
| --- | --- |
| On selection | Move focus and selection. Restore a cache hit synchronously. |
| First 140 ms | Keep the reader or repository home still. |
| 140 ms | Show a thin progress stroke and mark the pending row. Use a code scaffold only for an empty reader. |
| 400 ms | Name the requested file in the header. |
| On receiving text | Give the highlighter up to 40 ms to produce an indexed document. |
| After that 40 ms | Publish a readable preview and apply the outstanding result in place. |

The first two deadlines start at the click. The highlighting budget starts after decoding the window and overlaps
any remaining feedback delay. Every transition can finish early. No minimum spinner time, crossfade or simulated
delay applies to the library. Motion scale zero or a zero UIKit progress duration gives a stationary indicator.
These are scheduling targets. Blocking work on a single-threaded browser or a busy UI thread can delay a frame.

The defaults reflect a local exploratory JVM probe of Lumis highlighting plus document indexing. Across three JVM
starts a tiny first Kotlin parse took roughly 154–157 ms. Warm runs of small Kotlin took under 1 ms, a 15 KB
Kotlin sample took 17–18 ms, and 35–41 KB Kotlin and Rust samples took about 29–32 ms. A repeated 124 KB Rust
sample took about 85 ms. The 40 ms budget covers the common warm samples while bounding the wait for slower
results. Those observations exclude UI rendering, disk and network time. Use Reader lab to evaluate the interaction
on the target platform.

## Ownership and cancellation

- Code Compose prepares a theme-independent document in a child coroutine. A timeout stops waiting for the first
  result and lets the same parse continue. A failed parser degrades to plain text. A cancelled parser stays silent.
- Code Explorer owns the current snapshot, the pending request and the last failure. A new navigation cancels any
  superseded load, including a pending revision check. The current preview may finish gaining color while another
  request is pending. Publishing a replacement cancels that preview's remaining work.
- A read failure keeps the current document and its byte history. Retry repeats the failed request. A revision
  mismatch during explicit byte navigation reopens the last committed position against the latest version on retry.
- UIKit supplies the progress and placeholder primitives. The playground injects delays into a sample provider and
  highlighter. Production consumers use the same explorer.

## Restoration and memory

Each session holds up to four 128 KiB windows by default, including their indexed documents and tokens. The
current view can outlive eviction. Cache keys are scoped to a provider, path and requested byte offset. A mutable
provider checks the file identity, revision and size after a hit. Unchanged files require no second read or parse.
Changed files get a replacement window and obsolete windows are discarded. If a file shrinks past a bookmark,
reading resumes at the start. Failed checks mark the visible snapshot as possibly stale and offer retry.
Only providers guaranteeing immutable content for their entire lifetime may implement `ImmutableSourceTree`.

Separate bounded maps retain the last byte window and back history for 128 paths, and the top row and pixel
offset for 128 windows. They hold no source text, token lists or active Compose lists. Scroll positions are
relative to a window and can move with edits or reflow. A repository session also owns the folder pages, tree
selection, focus and tree viewport. The workspace keeps three sessions by default and cancels evicted jobs.
The host owns provider resources and chooses repository keys. A restored GitHub session stays on its original
commit until the host replaces or removes it. All these caches are in memory.

## Verify the behavior

Run `./gradlew :modules:code-compose:jvmTest :modules:code-explorer:jvmTest` for virtual-time checks. Open
**Reader lab** in the [Code Playground](../examples/code-playground/README.md) for interactive checks.

1. Use **Slow** and **Cold start**. Watch the empty reader gain a scaffold, then the filename.
2. Scroll in Routes.kt and choose Timetable.kt. While it opens, the old title and copy button still refer
   to Routes.kt. Return to Routes.kt and check the scroll offset and unchanged read count.
3. Switch quickly between two uncached files. Only the last selection should replace the current document.
4. Use **Local** and enable the extra syntax delay. Scroll before color arrives. The viewport stays put.
5. Open journeys.txt, advance a byte window, switch files, evict the cache and return. The read counter
   increases and the byte window and scroll offset return.
6. Use **Edit source** to change the revision. **Fail once** targets the other Kotlin file. With cached
   content it exercises failed validation. With an empty cache it exercises a failed open. Retry from the header.
