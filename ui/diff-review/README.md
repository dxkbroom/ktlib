# Diff review

Read-only multi-file review backed by Lumis and UIKit. A desktop tree stays beside a continuous virtualized diff. Narrow
layouts use a separate full-screen changed-files panel with search.

## Use a unified patch

```kotlin
val source = PatchDiffSource.parse(patchText)
DiffReview(source)
```

Patch-only files retain real old/new line numbers and newline markers. Missing context is not reconstructed; unchanged
gaps offer no expansion action. Binary changes are explicit, not empty text files.

## Compare immutable revisions

```kotlin
val source =
    ComparisonDiffSource(
        listOf(
            TextComparison.Modified(
                DiffFileId("src/main.kt"),
                VersionedText(FileVersion("src/main.kt", "before"), InMemoryLineSource(before)),
                VersionedText(FileVersion("src/main.kt", "after"), InMemoryLineSource(after)),
            ),
        ),
    )
DiffReview(source)
```

Added, deleted, modified, and renamed changes are distinct typed cases. An existing empty revision has zero lines; a
missing side is represented by the change type. Providers list metadata separately from patches, and custom line readers
do not need a real filesystem.

Comparison uses a bounded Myers alignment with common prefixes/suffixes. Work or trace exhaustion produces a labelled
coarse replacement, not guessed unchanged lines. Line and character budgets refuse oversized comparisons rather than
returning incomplete patches.

## Context and selection

The collapse controls reveal the top, bottom, or entirety of an unchanged region. Expansion changes virtual row
intervals; actual text is fetched in bounded pages for visible rows. Stable keys preserve the viewport anchor, and
selection uses source-side numbers independent of row positions. Tap a gutter to select a line, then a second gutter on
the same side and file to extend the selection. Copy preserves recorded line endings; a patch-only selection crossing
unavailable context fails rather than omitting lines.

Full snapshots within the syntax budget receive whole-source Lumis highlighting. Patch-only hunks and larger contextual
files use fragment highlighting with potentially incomplete lexical context. Theme changes do not require reparsing.

FileDiff(document) renders a standalone change. rememberDiffReviewState(source) provides hoisted selection and layout
state.
