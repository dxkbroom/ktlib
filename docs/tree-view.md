# UIKit trees

## Interaction contract

Open `src/Example.kt` and move through other rows with the arrow keys. The reader stays put. Right-click
`README.md` and choose **Reveal in file manager**. The host targets the README. **Locate open file** in the
panel header returns to Example.kt without reopening it, losing its byte offset or refreshing the source.

Four independent values matter. Focus drives keyboard navigation. Selection targets commands. The anchor starts a
range. The application owns the active document. Expanding and collapsing change visibility. The tree keeps selected
keys under collapsed ancestors. A context action inside the selection operates on that set. Outside it, the action
targets just the new row. Consumers must reset state when switching data sets and prune keys on permanent removal.

| Input | Result |
| --- | --- |
| Click or Enter | Activate a leaf or toggle a branch |
| Up / Down, Home / End | Move focus through visible interactive rows |
| Left / Right | Collapse or visit parent, expand or visit first child |
| Ctrl or Cmd click, Space | Toggle membership in multiple selection |
| Shift click or Shift + Up / Down | Select a range of visible rows |
| Ctrl or Cmd + A, Escape | Select visible rows in multiple mode, clear selection |
| Secondary click, Shift + F10 | Context actions |
| Long press | Start touch selection or show actions |
| Type a prefix | Find a visible label |

## Ownership

A single virtualized TreeView accepts a projected TreeModel or roots with key, label and children functions.
The model supplies visible items in preorder with stable string keys, depth and branch state. An in-memory adapter
uses TreeState for expansion. A controlled projection can use a provider's existing expansion state. This lets
Code Explorer cancel folder loads and Diff Review expand matching paths during search without synchronizing two
copies of the same state. Keep child access synchronous and cheap. A provider publishes loading, error, empty and
paging rows and owns cancellation, caching and retry. Avoid traversing unopened subtrees. A key identifies an
occurrence, even when two sibling values are both the string "kt".

TreeView owns keyboard traversal, selection gestures, lazy composition and context targeting. The content lambda
can render arbitrary Compose UI. TreeRow supplies optional guides, disclosure, icon, label and trailing content.
Compact pointer layouts use smaller targets than touch layouts. PanelHeader composes the existing ActionBar.
Keep provider labels and commands out of UIKit. File status, diagnostics and ignored paths come from consumers.
No hidden repository scan should be necessary to paint a row.

## Design checks

- Compare a paginated folder with a JSON array. The same navigation should work across both. Locate may need a
  different directory page. Bound work and report failure instead of blindly expanding an entire repository.
- Compare a JSON inspector with a future syntax inspector. Syntax rows can show field names and ranges and preview
  a source span on focus. Activation jumps to the range. Lumis currently supplies flat tokens. A structural parser
  and editor synchronization are separate work.
- Folding unbranched paths saves space, but a remote listing cannot prove a folder has one child before loading it.
  Only fold known chains. Each segment still needs an unambiguous context target.
- Keep filesystem writes, recursive checkbox selection and repository indexing outside the tree.

## Drag and drop

A drag starts from a primary key and an ordered selection. Moving a folder and its selected child should move only
the topmost selection. Copying paths should still include both. The model needs ancestry even when children are
hidden. Resolve a destination by stable target key and position (before, inside or after), never a stale row index.
Reject cycles and revalidate on drop. Providers choose permitted positions, payloads, move versus copy, undo and
failure behavior. File browsing stays read-only. An array reorder can accept before and after, a writable directory
could accept inside. Custom content can reserve a drag handle without changing row layout.

Treat platform transfer, external drops, auto-scroll, hover expansion and keyboard move commands as a separate
integration phase. Test scrolling off the original row, cancelling, and an asynchronous destination disappearing
before committing a move. Do not make selection imply permission to mutate data.
