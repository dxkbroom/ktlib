use satteri_arena::{Arena, ArenaKind, Hast, Mdast, NodePosition, OffsetUnit};
use satteri_ast::{
    hast::{self, HastNodeType as H},
    mdast::{self, MdastNodeType as M},
    walk::{Subscription, walk_hast, walk_mdast},
};
use satteri_parser::{Options, parse};
use satteri_plugin_api::{apply_hast_commands, apply_mdast_commands};
use std::{
    collections::{HashMap, HashSet},
    sync::{Mutex, OnceLock},
};

const MAX_INPUT: usize = 1024 * 1024;
const MAX_NODES: usize = 100_000;
const MAX_DEPTH: usize = 128;
const MAX_OUTPUT: usize = 16 * 1024 * 1024;
const MAX_HANDLES: usize = 32;
const MAX_ARENA_BYTES: usize = 32 * 1024 * 1024;

enum Tree {
    Markdown(Arena<Mdast>),
    Html(Arena<Hast>),
}

#[derive(Default)]
struct Registry {
    next: u32,
    trees: HashMap<u32, Tree>,
}

impl Registry {
    fn insert(&mut self, tree: Tree) -> Result<u32, String> {
        if self.trees.len() >= MAX_HANDLES {
            return Err("Too many live Satteri arenas".into());
        }
        self.next = self
            .next
            .checked_add(1)
            .ok_or("Satteri handle IDs exhausted")?;
        self.trees.insert(self.next, tree);
        Ok(self.next)
    }
}

static HANDLES: OnceLock<Mutex<Registry>> = OnceLock::new();

fn parse_options(gfm: bool) -> Options {
    if gfm {
        Options::ENABLE_GFM
            | Options::ENABLE_TABLES
            | Options::ENABLE_STRIKETHROUGH
            | Options::ENABLE_TASKLISTS
    } else {
        Options::empty()
    }
}

fn validate<K: ArenaKind>(arena: &Arena<K>) -> Result<(), String> {
    if arena.is_empty() || arena.len() > MAX_NODES || arena.retained_bytes() > MAX_ARENA_BYTES {
        return Err("Satteri arena exceeds bounds".into());
    }
    let mut seen = HashSet::new();
    let mut stack = vec![(0u32, 0usize)];
    while let Some((id, depth)) = stack.pop() {
        if depth > MAX_DEPTH || id as usize >= arena.len() || !seen.insert(id) {
            return Err("Invalid Satteri tree depth, node ID or repeated node".into());
        }
        stack.extend(
            arena
                .get_children(id)
                .iter()
                .map(|&child| (child, depth + 1)),
        );
    }
    Ok(())
}

fn parse_arena(source: &str, opts: Options) -> Result<Arena<Mdast>, String> {
    let (mut arena, errors) = parse(source, opts);
    if let Some(error) = errors.first() {
        return Err(error.to_string());
    }
    arena.parse_options = opts.bits();
    validate(&arena)?;
    normalize_references(&mut arena);
    Ok(arena)
}

// Kotlin's public AST has ordinary Link/Image nodes, not reference-definition nodes.
// Preserve upstream reference semantics by resolving identifiers in the native arena.
fn normalize_references(arena: &mut Arena<Mdast>) {
    let mut definitions = HashMap::new();
    for id in 0..arena.len() as u32 {
        if arena.get_node(id).node_type == M::Definition as u8 {
            let d = mdast::decode_definition_data(arena.get_type_data(id));
            definitions
                .entry(arena.get_str(d.identifier).to_owned())
                .or_insert((d.url, d.title));
        }
    }
    for id in 0..arena.len() as u32 {
        let kind = arena.get_node(id).node_type;
        if kind != M::LinkReference as u8 && kind != M::ImageReference as u8 {
            continue;
        }
        let r = mdast::decode_reference_data(arena.get_type_data(id));
        let Some(&(url, title)) = definitions.get(arena.get_str(r.identifier)) else {
            continue;
        };
        if kind == M::LinkReference as u8 {
            arena.set_node_type(id, M::Link as u8);
            arena.set_type_data(id, &mdast::LinkData { url, title }.to_bytes());
        } else {
            let alt = mdast::decode_image_reference_alt(arena.get_type_data(id));
            arena.set_node_type(id, M::Image as u8);
            arena.set_type_data(id, &mdast::ImageData { url, alt, title }.to_bytes());
        }
    }
}

fn read_u16(bytes: &[u8], at: &mut usize) -> Result<u16, String> {
    let end = at.checked_add(2).ok_or("Invalid wire length")?;
    let value = u16::from_le_bytes(
        bytes
            .get(*at..end)
            .ok_or("Truncated wire")?
            .try_into()
            .unwrap(),
    );
    *at = end;
    Ok(value)
}
fn get_u32(bytes: &[u8], at: usize) -> Result<u32, String> {
    Ok(u32::from_le_bytes(
        bytes
            .get(at..at.checked_add(4).ok_or("Invalid wire offset")?)
            .ok_or("Truncated wire")?
            .try_into()
            .unwrap(),
    ))
}
fn read_subscriptions(input: &[u8]) -> Result<Vec<Subscription>, String> {
    let count = *input.first().ok_or("Missing subscription count")? as usize;
    let mut pos = 1;
    let mut subs = Vec::with_capacity(count);
    for _ in 0..count {
        let node_type = *input.get(pos).ok_or("Missing subscription type")?;
        pos += 1;
        let tags = read_u16(input, &mut pos)? as usize;
        let mut tag_filter = Vec::with_capacity(tags.min(64));
        if tags > 64 {
            return Err("Too many tag filters".into());
        }
        for _ in 0..tags {
            let len = read_u16(input, &mut pos)? as usize;
            let end = pos.checked_add(len).ok_or("Invalid tag length")?;
            let tag = std::str::from_utf8(input.get(pos..end).ok_or("Truncated tag")?)
                .map_err(|_| "Invalid tag UTF-8")?
                .to_owned();
            pos = end;
            tag_filter.push(tag);
        }
        subs.push(Subscription {
            node_type,
            tag_filter,
        });
    }
    if pos != input.len() {
        return Err("Trailing subscription bytes".into());
    }
    Ok(subs)
}

fn pad<K: ArenaKind>(arena: &Arena<K>, id: u32) -> u8 {
    let parent = arena.get_node(id).parent;
    if parent == u32::MAX || parent as usize >= arena.len() {
        return 0x7f;
    }
    let p = arena.get_node(parent).node_type;
    let header = K::KIND_TAG == Mdast::KIND_TAG
        && p == M::Table as u8
        && arena.get_children(parent).first() == Some(&id);
    p | if header { 0x80 } else { 0 }
}

struct Match<'a> {
    id: u32,
    sub: u8,
    data: &'a [u8],
}
fn read_matches(bytes: &[u8]) -> Result<Vec<Match<'_>>, String> {
    let count = get_u32(bytes, 0)? as usize;
    let base = 4usize
        .checked_add(count.checked_mul(10).ok_or("Invalid index length")?)
        .ok_or("Invalid index length")?;
    if base > bytes.len() {
        return Err("Truncated match index".into());
    }
    let mut matches = Vec::with_capacity(count);
    for index in 0..count {
        let at = 4 + index * 10;
        let start = get_u32(bytes, at + 6)? as usize;
        let end = if index + 1 == count {
            bytes.len()
        } else {
            get_u32(bytes, at + 16)? as usize
        };
        if start < base || end < start || end > bytes.len() {
            return Err("Invalid match payload bounds".into());
        }
        matches.push(Match {
            id: get_u32(bytes, at)?,
            sub: bytes[at + 4],
            data: &bytes[start..end],
        });
    }
    Ok(matches)
}

fn encode_matches<K: ArenaKind>(arena: &Arena<K>, entries: &[Match<'_>]) -> Vec<u8> {
    let mut out = Vec::new();
    out.extend_from_slice(&(entries.len() as u32).to_le_bytes());
    let mut offset = (4 + entries.len() * 10) as u32;
    for entry in entries {
        out.extend_from_slice(&entry.id.to_le_bytes());
        out.push(entry.sub);
        out.push(pad(arena, entry.id));
        out.extend_from_slice(&offset.to_le_bytes());
        offset += entry.data.len() as u32;
    }
    for entry in entries {
        out.extend_from_slice(entry.data);
    }
    out
}

// Bound duplication from repeated subscriptions before upstream allocates its output.
fn check_walk_budget<K: ArenaKind>(arena: &Arena<K>, subs: &[Subscription]) -> Result<(), String> {
    let mut counts = [0usize; 256];
    for sub in subs {
        counts[sub.node_type as usize] += 1;
    }
    let mut total = 4usize;
    for node in &arena.nodes {
        let repetitions = counts[node.node_type as usize];
        if repetitions == 0 {
            continue;
        }
        let mut data = arena.get_type_data(node.id).to_vec();
        let mut bytes = 80usize
            .saturating_add(data.len())
            .saturating_add(arena.get_children(node.id).len().saturating_mul(5))
            .saturating_add(arena.get_node_data(node.id).map_or(0, |d| d.len()));
        let mut start = None;
        K::remap_string_refs(node.node_type, &mut data, &mut |offset| {
            if let Some(begin) = start.take() {
                bytes = bytes.saturating_add((offset - begin) as usize);
            } else {
                start = Some(offset);
            }
            offset
        });
        total = total.saturating_add(bytes.saturating_mul(repetitions));
        if total > MAX_OUTPUT {
            return Err("Arena match output exceeds 16 MiB budget".into());
        }
    }
    Ok(())
}

fn postorder<K: ArenaKind>(arena: &Arena<K>, bytes: &[u8]) -> Result<Vec<u8>, String> {
    let matches = read_matches(bytes)?;
    let mut rank = HashMap::new();
    let mut stack = vec![(0u32, false)];
    while let Some((id, visited)) = stack.pop() {
        if visited {
            rank.insert(id, rank.len());
        } else {
            stack.push((id, true));
            stack.extend(
                arena
                    .get_children(id)
                    .iter()
                    .rev()
                    .map(|&child| (child, false)),
            );
        }
    }
    let mut sorted = matches;
    sorted.sort_by_key(|m| rank.get(&m.id).copied().unwrap_or(usize::MAX));
    Ok(encode_matches(arena, &sorted))
}

// Public upstream walk is type-filtered, not ID-filtered. Build a tiny shallow
// arena referencing only the requested node and its direct children; then reuse
// the upstream serializer and translate the child IDs back to native originals.
fn copy_node<K: ArenaKind>(
    from: &Arena<K>,
    to: &mut Arena<K>,
    id: u32,
    copy_data: bool,
) -> (u32, (u32, u32)) {
    let node = from.get_node(id);
    let new = to.alloc_node(node.node_type);
    let mut data = if copy_data {
        from.get_type_data(id).to_vec()
    } else {
        vec![]
    };
    let mut start = None;
    K::remap_string_refs(node.node_type, &mut data, &mut |offset| {
        if let Some(old_start) = start.take() {
            let value = from.get_str(satteri_arena::StringRef::new(old_start, offset - old_start));
            to.alloc_string(value);
            to.pool_len() as u32
        } else {
            start = Some(offset);
            to.pool_len() as u32
        }
    });
    to.set_type_data(new, &data);
    to.set_position(new, NodePosition::from_node(node));
    if let Some(bytes) = from.get_node_data(id).filter(|_| copy_data) {
        to.set_node_data(new, bytes.to_vec());
    }
    let offsets = from
        .utf16_offsets
        .get(id as usize)
        .copied()
        .unwrap_or_else(|| {
            let source = from.source();
            let map = |off: u32| {
                source
                    .get(..off as usize)
                    .map(|x| x.encode_utf16().count() as u32)
                    .unwrap_or(off)
            };
            (map(node.start_offset), map(node.end_offset))
        });
    (new, offsets)
}

fn one_node<K: ArenaKind>(
    arena: &Arena<K>,
    id: u32,
    walk: fn(&Arena<K>, &[Subscription]) -> Vec<u8>,
) -> Result<Vec<u8>, String> {
    if id as usize >= arena.len() {
        return Err("Unknown node ID".into());
    }
    let mut shallow = Arena::<K>::new(String::new());
    let (_, root_offsets) = copy_node(arena, &mut shallow, id, true);
    let children = arena.get_children(id);
    let (stub_ids, mut offsets): (Vec<_>, Vec<_>) = children
        .iter()
        .map(|&c| {
            let kind = arena.get_node(c).node_type;
            copy_node(
                arena,
                &mut shallow,
                c,
                kind == arena.get_node(id).node_type
                    || (K::KIND_TAG == Hast::KIND_TAG && kind == H::Element as u8),
            )
        })
        .unzip();
    offsets.insert(0, root_offsets);
    shallow.set_children(0, &stub_ids);
    shallow.utf16_offsets = offsets;
    let bytes = walk(
        &shallow,
        &[Subscription {
            node_type: arena.get_node(id).node_type,
            tag_filter: vec![],
        }],
    );
    let entries = read_matches(&bytes)?;
    let matched = entries.first().ok_or("Node could not be materialized")?;
    let mut data = matched.data.to_vec();
    let data_len = get_u32(&data, 0)? as usize;
    let child_base = 4 + data_len + 24 + 4;
    if get_u32(&data, child_base - 4)? as usize != children.len() {
        return Err("Unexpected child count".into());
    }
    for (i, &child) in children.iter().enumerate() {
        data[child_base + 4 * i..child_base + 4 * i + 4].copy_from_slice(&child.to_le_bytes());
    }
    Ok(encode_matches(
        arena,
        &[Match {
            id,
            sub: 0,
            data: &data,
        }],
    ))
}

fn literal_raw(arena: &mut Arena<Hast>) {
    for id in 0..arena.len() as u32 {
        if arena.get_node(id).node_type == H::Raw as u8 {
            arena.set_node_type(id, H::Text as u8);
        }
    }
}

pub(crate) fn arena_dispatch(op: u32, handle: u32, input: &[u8]) -> Result<Vec<u8>, String> {
    if input.len() > MAX_OUTPUT {
        return Err("Arena input too large".into());
    }
    let mut registry = HANDLES
        .get_or_init(|| Mutex::new(Registry::default()))
        .lock()
        .map_err(|_| "Arena registry poisoned")?;
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(
        || -> Result<Vec<u8>, String> {
            let result = match op {
                1 => {
                    if handle != 0 || input.len() > MAX_INPUT + 1 {
                        return Err("Invalid parse request".into());
                    }
                    let flag = *input.first().ok_or("Missing GFM flag")?;
                    if flag > 1 {
                        return Err("Invalid GFM flag".into());
                    }
                    let source =
                        std::str::from_utf8(&input[1..]).map_err(|_| "Invalid Markdown UTF-8")?;
                    let arena = parse_arena(source, parse_options(flag != 0))?;
                    registry
                        .insert(Tree::Markdown(arena))?
                        .to_le_bytes()
                        .to_vec()
                }
                2 => {
                    if !input.is_empty() {
                        return Err("Unexpected close payload".into());
                    }
                    registry
                        .trees
                        .remove(&handle)
                        .ok_or("Unknown arena handle")?;
                    vec![]
                }
                3 => {
                    let subs = read_subscriptions(input)?;
                    match registry.trees.get(&handle).ok_or("Unknown arena handle")? {
                        Tree::Markdown(a) => {
                            check_walk_budget(a, &subs)?;
                            postorder(a, &walk_mdast(a, &subs))?
                        }
                        Tree::Html(a) => {
                            check_walk_budget(a, &subs)?;
                            postorder(a, &walk_hast(a, &subs))?
                        }
                    }
                }
                4 => {
                    if input.len() != 4 {
                        return Err("Invalid node request".into());
                    }
                    let id = get_u32(input, 0)?;
                    match registry.trees.get(&handle).ok_or("Unknown arena handle")? {
                        Tree::Markdown(a) => one_node(a, id, walk_mdast)?,
                        Tree::Html(a) => one_node(a, id, walk_hast)?,
                    }
                }
                5 => {
                    let tree = registry
                        .trees
                        .get_mut(&handle)
                        .ok_or("Unknown arena handle")?;
                    // Transactional: upstream consumes the old arena on error; clone only
                    // when applying mutations, never on the no-plugin path.
                    match tree {
                        Tree::Markdown(a) => {
                            let opts = Options::from_bits_truncate(a.parse_options);
                            let mut updated = apply_mdast_commands(a.clone(), input, &|source| {
                                parse(source, opts).0
                            })
                            .map_err(|e| e.to_string())?;
                            updated.parse_options = opts.bits();
                            validate(&updated)?;
                            normalize_references(&mut updated);
                            *a = updated;
                        }
                        Tree::Html(a) => {
                            let updated =
                                apply_hast_commands(a.clone(), input).map_err(|e| e.to_string())?;
                            validate(&updated)?;
                            *a = updated;
                        }
                    }
                    vec![]
                }
                6 => {
                    if !input.is_empty() {
                        return Err("Unexpected convert payload".into());
                    }
                    let Tree::Markdown(a) =
                        registry.trees.get(&handle).ok_or("Unknown arena handle")?
                    else {
                        return Err("MDAST required".into());
                    };
                    let mut html = hast::mdast_arena_to_hast_arena(a);
                    validate(&html)?;
                    literal_raw(&mut html);
                    registry.insert(Tree::Html(html))?.to_le_bytes().to_vec()
                }
                7 => {
                    if !input.is_empty() {
                        return Err("Unexpected render payload".into());
                    }
                    let tree = registry.trees.get(&handle).ok_or("Unknown arena handle")?;
                    let html = match tree {
                        Tree::Markdown(a) => hast::mdast_arena_to_hast_arena(a),
                        Tree::Html(a) => a.clone(),
                    };
                    validate(&html)?;
                    crate::safe_html::render_safe(&html)?.into_bytes()
                }
                8 => {
                    if !input.is_empty() {
                        return Err("Unexpected materialize payload".into());
                    }
                    match registry.trees.get(&handle).ok_or("Unknown arena handle")? {
                        Tree::Markdown(a) => a.to_raw_buffer_in(OffsetUnit::Byte),
                        Tree::Html(a) => a.to_raw_buffer_in(OffsetUnit::Byte),
                    }
                }
                9 => {
                    if handle != 0 || input.len() > MAX_INPUT + 1 {
                        return Err("Invalid fused parse request".into());
                    }
                    let flag = *input.first().ok_or("Missing GFM flag")?;
                    if flag > 1 {
                        return Err("Invalid GFM flag".into());
                    }
                    let source =
                        std::str::from_utf8(&input[1..]).map_err(|_| "Invalid Markdown UTF-8")?;
                    let arena = parse_arena(source, parse_options(flag != 0))?;
                    let html = hast::mdast_arena_to_hast_arena(&arena);
                    validate(&html)?;
                    crate::safe_html::render_safe(&html)?.into_bytes()
                }
                _ => return Err("Unknown arena operation".into()),
            };
            if result.len() > MAX_OUTPUT {
                return Err("Arena output too large".into());
            }
            Ok(result)
        },
    ))
    .map_err(|_| "Satteri arena operation panicked".to_string())??;
    Ok(result)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn handle(source: &str) -> u32 {
        let mut bytes = vec![1];
        bytes.extend_from_slice(source.as_bytes());
        get_u32(&arena_dispatch(1, 0, &bytes).unwrap(), 0).unwrap()
    }

    fn find_kind(h: u32, kind: u8) -> Vec<u8> {
        arena_dispatch(3, h, &[1, kind, 0, 0]).unwrap()
    }

    #[test]
    fn walk_wire_keeps_postorder_node_ids_and_unicode_positions() {
        let source = "# Héllo 🌱\n\nA `code` and **strong**.\n";
        let h = handle(source);
        let bytes =
            arena_dispatch(3, h, &[2, M::Root as u8, 0, 0, M::InlineCode as u8, 0, 0]).unwrap();
        let matches = read_matches(&bytes).unwrap();
        assert_eq!(matches.len(), 2);
        assert_eq!(matches[1].id, 0);
        let id = matches[0].id;
        let single = arena_dispatch(4, h, &id.to_le_bytes()).unwrap();
        let single = read_matches(&single).unwrap();
        assert_eq!(single[0].id, id);
        assert_eq!(single[0].data, matches[0].data);
        let position = 4 + get_u32(single[0].data, 0).unwrap() as usize;
        let start = source.find("`code`").unwrap();
        let end = start + "`code`".len();
        // The lookup's shallow arena must preserve UTF-16 source offsets, not byte offsets.
        assert_eq!(
            get_u32(single[0].data, position).unwrap(),
            source[..start].encode_utf16().count() as u32,
        );
        assert_eq!(
            get_u32(single[0].data, position + 4).unwrap(),
            source[..end].encode_utf16().count() as u32,
        );
        let root = arena_dispatch(4, h, &0u32.to_le_bytes()).unwrap();
        let root_matches = read_matches(&root).unwrap();
        assert_eq!(root_matches.len(), 1);
        assert_eq!(root_matches[0].data, matches[1].data);
        let raw = arena_dispatch(8, h, &[]).unwrap();
        assert_eq!(&raw[..4], b"MDAR");
        arena_dispatch(2, h, &[]).unwrap();
    }

    #[test]
    fn subscription_transfer_size_excludes_unrelated_text() {
        let h1 = handle("One `tiny` code.");
        let h2 = handle(&format!(
            "One `tiny` code.\n\n{}",
            "unrelated paragraph. ".repeat(10_000)
        ));
        let small = find_kind(h1, M::InlineCode as u8);
        let large = find_kind(h2, M::InlineCode as u8);
        assert_eq!(small.len(), large.len());
        assert_eq!(get_u32(&small, 0).unwrap(), 1);
        assert_eq!(get_u32(&large, 0).unwrap(), 1);
        arena_dispatch(2, h1, &[]).unwrap();
        arena_dispatch(2, h2, &[]).unwrap();
    }

    #[test]
    fn command_boundary_rejects_invalid_edits_and_commits_valid_edits() {
        let h = handle("Use `native` now.");
        let bytes = find_kind(h, M::InlineCode as u8);
        let id = read_matches(&bytes).unwrap()[0].id;
        assert!(arena_dispatch(5, h, &[0xff]).is_err());
        assert_eq!(get_u32(&find_kind(h, M::InlineCode as u8), 0).unwrap(), 1);
        // Upstream replace command, typed text OPSTREAM.
        let mut ops = vec![1, M::Text as u8, 5, 0];
        ops.extend_from_slice(&6u32.to_le_bytes());
        ops.extend_from_slice(b"native");
        ops.push(2);
        let mut command = vec![0x0b];
        command.extend_from_slice(&id.to_le_bytes());
        command.push(0x14);
        command.extend_from_slice(&(ops.len() as u32).to_le_bytes());
        command.extend_from_slice(&ops);
        arena_dispatch(5, h, &command).unwrap();
        assert_eq!(get_u32(&find_kind(h, M::InlineCode as u8), 0).unwrap(), 0);
        let converted = arena_dispatch(6, h, &[]).unwrap();
        let html = get_u32(&converted, 0).unwrap();
        let rendered = String::from_utf8(arena_dispatch(7, html, &[]).unwrap()).unwrap();
        assert!(rendered.contains("Use native now."));
        assert!(!rendered.contains("<code>"));
        arena_dispatch(2, h, &[]).unwrap();
        arena_dispatch(2, html, &[]).unwrap();
    }

    #[test]
    fn kotlin_projection_normalizes_references_and_marks_table_headers() {
        let h = handle("[link][id] ![alt][id]\n\n[id]: /page \"Title\"\n\n| A |\n| --- |\n| B |\n");
        assert_eq!(get_u32(&find_kind(h, M::Link as u8), 0).unwrap(), 1);
        assert_eq!(get_u32(&find_kind(h, M::Image as u8), 0).unwrap(), 1);
        assert_eq!(
            get_u32(&find_kind(h, M::LinkReference as u8), 0).unwrap(),
            0
        );
        let rows = find_kind(h, M::TableRow as u8);
        assert_eq!(get_u32(&rows, 0).unwrap(), 2);
        assert_ne!(rows[9] & 0x80, 0);
        assert_eq!(rows[19] & 0x80, 0);
        arena_dispatch(2, h, &[]).unwrap();
    }
}
