use satteri_arena::{Arena, ArenaKind, Hast, Mdast, NodePosition, OffsetUnit};
use satteri_ast::{
    hast::{self, HastNodeType as H},
    mdast::{self, MdastNodeType as M},
    walk::{Subscription, walk_hast, walk_mdast},
};
use satteri_parser::{Options, Positions, parse_document as upstream_parse};
use satteri_plugin_api::{apply_hast_commands, apply_mdast_commands};
use std::{
    collections::{HashMap, HashSet},
    sync::{Arc, Mutex, OnceLock},
};

const MAX_INPUT: usize = 1024 * 1024;
const MAX_NODES: usize = 100_000;
const MAX_DEPTH: usize = 128;
const MAX_OUTPUT: usize = 16 * 1024 * 1024;
const MAX_HANDLES: usize = 32;
const SKIP_POSITIONS: u32 = 1 << 31;
const MAX_ARENA_BYTES: usize = 32 * 1024 * 1024;

enum Tree {
    Markdown(Arena<Mdast>),
    Html(Arena<Hast>),
}

#[derive(Default)]
struct Registry {
    next: u32,
    trees: HashMap<u32, Arc<Mutex<Tree>>>,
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
        self.trees.insert(self.next, Arc::new(Mutex::new(tree)));
        Ok(self.next)
    }
}

static HANDLES: OnceLock<Mutex<Registry>> = OnceLock::new();

fn parse_options(flags: u32) -> Result<Options, String> {
    let opts = Options::from_bits(flags & !SKIP_POSITIONS).ok_or("Unknown parser option bits")?;
    if opts.contains(Options::ENABLE_MDX) {
        return Err("MDX is not supported by this bridge".into());
    }
    Ok(opts)
}

fn conversion_options(bytes: &[u8]) -> Result<hast::ConvertOptions, String> {
    if bytes.is_empty() {
        return Ok(hast::ConvertOptions::default());
    }
    let mut offset = 0usize;
    let mut string = || -> Result<String, String> {
        let len = get_u32(bytes, offset)? as usize;
        offset += 4;
        if len > 4096 {
            return Err("Conversion option exceeds 4096 bytes".into());
        }
        let end = offset
            .checked_add(len)
            .ok_or("Invalid conversion option length")?;
        let text = std::str::from_utf8(
            bytes
                .get(offset..end)
                .ok_or("Truncated conversion option")?,
        )
        .map_err(|_| "Invalid conversion option UTF-8")?
        .to_owned();
        offset = end;
        Ok(text)
    };
    let clobber_prefix = string()?;
    let footnote_label = string()?;
    let footnote_back_content = hast::Backref::Template(string()?);
    let footnote_back_label = hast::Backref::Template(string()?);
    if offset != bytes.len() {
        return Err("Unexpected conversion options suffix".into());
    }
    if !clobber_prefix.starts_with("user-content-")
        || clobber_prefix.len() > 128
        || !clobber_prefix
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')
    {
        return Err(
            "Clobber prefix must start with user-content- and use ASCII identifier characters"
                .into(),
        );
    }
    Ok(hast::ConvertOptions {
        clobber_prefix,
        footnote_label,
        footnote_back_content,
        footnote_back_label,
    })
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

fn positions(flags: u32) -> Positions {
    if flags & SKIP_POSITIONS != 0 {
        Positions::Skip
    } else {
        Positions::Track
    }
}
fn parse_arena(source: &str, flags: u32) -> Result<Arena<Mdast>, String> {
    let (doc, errors) = upstream_parse(source, parse_options(flags)?, positions(flags), None);
    let mut arena = doc.into_owned();
    if let Some(error) = errors.first() {
        return Err(error.to_string());
    }
    arena.parse_options = flags;
    validate(&arena)?;
    Ok(arena)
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
    let mut by_type: [Vec<&Subscription>; 256] = std::array::from_fn(|_| Vec::new());
    for sub in subs {
        by_type[sub.node_type as usize].push(sub);
    }
    let mut total = 4usize;
    let mut stack = vec![0u32];
    while let Some(id) = stack.pop() {
        // Match the upstream walk's template/descendant exclusion before bounding its transfer.
        if hast::is_template_content(arena, id) {
            continue;
        }
        stack.extend(arena.get_children(id).iter().copied());
        let node = arena.get_node(id);
        let subscriptions = &by_type[node.node_type as usize];
        if subscriptions.is_empty() {
            continue;
        }
        let tag = if K::KIND_TAG == Hast::KIND_TAG
            && node.node_type == H::Element as u8
            && subscriptions.iter().any(|s| !s.tag_filter.is_empty())
            && arena.get_type_data(id).len() >= 8
        {
            Some(arena.get_str(hast::codec::decode_element_tag(arena.get_type_data(id))))
        } else {
            None
        };
        let repetitions = subscriptions
            .iter()
            .filter(|s| {
                s.tag_filter.is_empty()
                    || tag.is_some_and(|tag| s.tag_filter.iter().any(|filter| filter == tag))
            })
            .count();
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

fn check_live_node<K: ArenaKind>(arena: &Arena<K>, mut id: u32) -> Result<(), String> {
    for _ in 0..=MAX_DEPTH {
        if id as usize >= arena.len() {
            return Err("Unknown or detached node ID".into());
        }
        if id == 0 {
            return Ok(());
        }
        id = arena.get_node(id).parent;
    }
    Err("Invalid node ancestry".into())
}

fn one_node<K: ArenaKind>(
    arena: &Arena<K>,
    id: u32,
    walk: fn(&Arena<K>, &[Subscription]) -> Vec<u8>,
) -> Result<Vec<u8>, String> {
    check_live_node(arena, id)?;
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

type ResultBytes = Result<Vec<u8>, String>;

fn registry() -> &'static Mutex<Registry> {
    HANDLES.get_or_init(|| Mutex::new(Registry::default()))
}

fn insert(tree: Tree) -> ResultBytes {
    let id = registry()
        .lock()
        .map_err(|_| "Arena registry poisoned")?
        .insert(tree)?;
    Ok(id.to_le_bytes().to_vec())
}

// The registry mutex is released before locking the individual document. Once a
// handle is closed, no new lookup can succeed; calls which already acquired its
// Arc may finish. No global lock is held across parsing, traversal, or rendering.
fn document(handle: u32, action: impl FnOnce(&mut Tree) -> ResultBytes) -> ResultBytes {
    let doc = registry()
        .lock()
        .map_err(|_| "Arena registry poisoned")?
        .trees
        .get(&handle)
        .cloned()
        .ok_or("Unknown arena handle")?;
    let mut tree = doc.lock().map_err(|_| "Arena document poisoned")?;
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| action(&mut tree)))
        .map_err(|_| "Satteri arena operation panicked".to_owned())?
}

fn parsed(input: &[u8], flags: u32) -> Result<Arena<Mdast>, String> {
    if input.len() > MAX_INPUT {
        return Err("Markdown input exceeds 1 MiB".into());
    }
    let source = std::str::from_utf8(input).map_err(|_| "Invalid Markdown UTF-8")?;
    parse_arena(source, flags)
}

pub(crate) fn parse_document(input: &[u8], flags: u32) -> ResultBytes {
    insert(Tree::Markdown(parsed(input, flags)?))
}

pub(crate) fn close_document(handle: u32) -> ResultBytes {
    registry()
        .lock()
        .map_err(|_| "Arena registry poisoned")?
        .trees
        .remove(&handle)
        .ok_or("Unknown arena handle")?;
    Ok(vec![])
}

pub(crate) fn walk_document(handle: u32, input: &[u8]) -> ResultBytes {
    let subs = read_subscriptions(input)?;
    document(handle, |tree| match tree {
        Tree::Markdown(a) => {
            check_walk_budget(a, &subs)?;
            postorder(a, &walk_mdast(a, &subs))
        }
        Tree::Html(a) => {
            check_walk_budget(a, &subs)?;
            postorder(a, &walk_hast(a, &subs))
        }
    })
}

fn selected_nodes<K: ArenaKind>(
    arena: &Arena<K>,
    ids: &[u32],
    walk: fn(&Arena<K>, &[Subscription]) -> Vec<u8>,
) -> ResultBytes {
    let mut buffers = Vec::with_capacity(ids.len());
    let mut size = 4usize.saturating_add(ids.len().saturating_mul(10));
    for &id in ids {
        let buffer = one_node(arena, id, walk)?;
        size = size.saturating_add(buffer.len() - 14);
        if size > MAX_OUTPUT {
            return Err("Arena selected node output exceeds 16 MiB budget".into());
        }
        buffers.push(buffer);
    }
    let matches = buffers
        .iter()
        .map(|buf| {
            let entries = read_matches(buf)?;
            entries
                .into_iter()
                .next()
                .ok_or("Missing selected node".into())
        })
        .collect::<Result<Vec<_>, String>>()?;
    Ok(encode_matches(arena, &matches))
}

pub(crate) fn get_nodes(handle: u32, input: &[u8]) -> ResultBytes {
    let len = get_u32(input, 0)? as usize;
    if len > MAX_NODES || input.len() != 4 + len * 4 {
        return Err("Invalid selected node request".into());
    }
    let ids = (0..len)
        .map(|i| get_u32(input, 4 + 4 * i))
        .collect::<Result<Vec<_>, _>>()?;
    document(handle, |tree| match tree {
        Tree::Markdown(a) => selected_nodes(a, &ids, walk_mdast),
        Tree::Html(a) => selected_nodes(a, &ids, walk_hast),
    })
}

fn node_relation<K: ArenaKind>(arena: &Arena<K>, id: u32) -> ResultBytes {
    check_live_node(arena, id)?;
    let parent = arena.get_node(id).parent;
    let (kind, index) = if parent == u32::MAX {
        (u8::MAX, u32::MAX)
    } else {
        if parent as usize >= arena.len() {
            return Err("Invalid parent ID".into());
        }
        let index = arena
            .get_children(parent)
            .iter()
            .position(|&child| child == id)
            .ok_or("Parent does not contain child")? as u32;
        (arena.get_node(parent).node_type, index)
    };
    let mut result = Vec::with_capacity(9);
    result.extend_from_slice(&parent.to_le_bytes());
    result.push(kind);
    result.extend_from_slice(&index.to_le_bytes());
    Ok(result)
}

pub(crate) fn relation(handle: u32, input: &[u8]) -> ResultBytes {
    if input.len() != 4 {
        return Err("Invalid node relation request".into());
    }
    let id = get_u32(input, 0)?;
    document(handle, |tree| match tree {
        Tree::Markdown(a) => node_relation(a, id),
        Tree::Html(a) => node_relation(a, id),
    })
}

pub(crate) fn text_content(handle: u32, input: &[u8]) -> ResultBytes {
    if input.len() != 8 {
        return Err("Invalid text-content request".into());
    }
    let id = get_u32(input, 0)?;
    let flags = get_u32(input, 4)?;
    if flags > 3 {
        return Err("Unknown text-content option bits".into());
    }
    document(handle, |tree| {
        let value = match tree {
            Tree::Markdown(a) => {
                check_live_node(a, id)?;
                mdast::text_content_with_options(
                    a,
                    id,
                    &mdast::TextContentOptions {
                        include_image_alt: flags & 1 != 0,
                        include_html: flags & 2 != 0,
                    },
                )
            }
            Tree::Html(a) => {
                check_live_node(a, id)?;
                if flags != 3 {
                    return Err("MDAST text-content options require an MDAST handle".into());
                }
                hast::text_content(a, id)
            }
        };
        if value.len() > MAX_OUTPUT {
            return Err("Text content exceeds 16 MiB budget".into());
        }
        Ok(value.into_bytes())
    })
}

/// Extract the first direct root YAML/TOML node, matching the pinned upstream NAPI helper.
pub(crate) fn frontmatter(handle: u32) -> ResultBytes {
    document(handle, |tree| {
        let Tree::Markdown(arena) = tree else {
            return Err("MDAST required".into());
        };
        for &child in arena.get_children(0) {
            let kind = match M::from_u8(arena.get_node(child).node_type) {
                Some(M::Yaml) => 1,
                Some(M::Toml) => 2,
                _ => continue,
            };
            let data = arena.get_type_data(child);
            if data.len() < 8 {
                continue;
            }
            let value = arena
                .get_str(satteri_arena::StringRef::from_bytes(&data[..8]))
                .as_bytes();
            if value.len() > MAX_OUTPUT - 5 {
                return Err("Frontmatter exceeds 16 MiB budget".into());
            }
            let mut result = Vec::with_capacity(value.len() + 5);
            result.push(kind);
            result.extend_from_slice(&(value.len() as u32).to_le_bytes());
            result.extend_from_slice(value);
            return Ok(result);
        }
        Ok(vec![0; 5])
    })
}

fn edited_markdown(a: &Arena<Mdast>, input: &[u8]) -> Result<Arena<Mdast>, String> {
    let flags = a.parse_options;
    let opts = parse_options(flags)?;
    let mut updated = apply_mdast_commands(a.clone(), input, &|source| {
        upstream_parse(source, opts, positions(flags), None)
            .0
            .into_owned()
    })
    .map_err(|e| e.to_string())?;
    updated.parse_options = flags;
    validate(&updated)?;
    Ok(updated)
}

fn edited_html(a: &Arena<Hast>, input: &[u8]) -> Result<Arena<Hast>, String> {
    let updated = apply_hast_commands(a.clone(), input).map_err(|e| e.to_string())?;
    validate(&updated)?;
    Ok(updated)
}

pub(crate) fn apply_document(handle: u32, input: &[u8]) -> ResultBytes {
    document(handle, |tree| {
        match tree {
            Tree::Markdown(a) => *a = edited_markdown(a, input)?,
            Tree::Html(a) => *a = edited_html(a, input)?,
        }
        Ok(vec![])
    })
}

fn converted(a: &Arena<Mdast>, options: &hast::ConvertOptions) -> Result<Arena<Hast>, String> {
    let html = hast::mdast_arena_to_hast_arena_with_options(a, options);
    validate(&html)?;
    Ok(html)
}

pub(crate) fn convert_document(handle: u32, options: &[u8]) -> ResultBytes {
    let options = conversion_options(options)?;
    document(handle, |tree| {
        let Tree::Markdown(a) = tree else {
            return Err("MDAST required".into());
        };
        insert(Tree::Html(converted(a, &options)?))
    })
}

pub(crate) fn render_document(handle: u32) -> ResultBytes {
    document(handle, |tree| {
        let Tree::Html(a) = tree else {
            return Err("HAST required".into());
        };
        Ok(crate::safe_html::render_safe(a)?.into_bytes())
    })
}

pub(crate) fn apply_convert(handle: u32, commands: &[u8], options: &[u8]) -> ResultBytes {
    let options = conversion_options(options)?;
    document(handle, |tree| {
        let Tree::Markdown(a) = tree else {
            return Err("MDAST required".into());
        };
        let updated = edited_markdown(a, commands)?;
        let output = insert(Tree::Html(converted(&updated, &options)?))?;
        *a = updated;
        Ok(output)
    })
}

pub(crate) fn apply_render(handle: u32, commands: &[u8]) -> ResultBytes {
    document(handle, |tree| {
        let Tree::Html(a) = tree else {
            return Err("HAST required".into());
        };
        let updated = edited_html(a, commands)?;
        let html = crate::safe_html::render_safe(&updated)?.into_bytes();
        *a = updated;
        Ok(html)
    })
}

pub(crate) fn compile(handle: u32, options: &[u8]) -> ResultBytes {
    let options = conversion_options(options)?;
    document(handle, |tree| {
        let Tree::Markdown(a) = tree else {
            return Err("MDAST required".into());
        };
        let html = converted(a, &options)?;
        Ok(crate::safe_html::render_safe(&html)?.into_bytes())
    })
}

pub(crate) fn apply_compile(handle: u32, commands: &[u8], options: &[u8]) -> ResultBytes {
    let options = conversion_options(options)?;
    document(handle, |tree| {
        let Tree::Markdown(a) = tree else {
            return Err("MDAST required".into());
        };
        let updated = edited_markdown(a, commands)?;
        let html = converted(&updated, &options)?;
        let rendered = crate::safe_html::render_safe(&html)?.into_bytes();
        *a = updated;
        Ok(rendered)
    })
}

pub(crate) fn materialize(handle: u32) -> ResultBytes {
    document(handle, |tree| {
        Ok(match tree {
            Tree::Markdown(a) => a.to_raw_buffer_in(OffsetUnit::Byte),
            Tree::Html(a) => a.to_raw_buffer_in(OffsetUnit::Byte),
        })
    })
}

pub(crate) fn parse_render(input: &[u8], flags: u32, options: &[u8]) -> ResultBytes {
    let options = conversion_options(options)?;
    let arena = parsed(input, flags)?;
    let html = converted(&arena, &options)?;
    Ok(crate::safe_html::render_safe(&html)?.into_bytes())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn handle(source: &str) -> u32 {
        get_u32(
            &parse_document(source.as_bytes(), Options::ENABLE_GFM.bits()).unwrap(),
            0,
        )
        .unwrap()
    }

    fn find_kind(h: u32, kind: u8) -> Vec<u8> {
        walk_document(h, &[1, kind, 0, 0]).unwrap()
    }

    #[test]
    fn walk_wire_keeps_postorder_node_ids_and_unicode_positions() {
        let source = "# Héllo 🌱\n\nA `code` and **strong**.\n";
        let h = handle(source);
        let bytes = walk_document(h, &[2, M::Root as u8, 0, 0, M::InlineCode as u8, 0, 0]).unwrap();
        let matches = read_matches(&bytes).unwrap();
        assert_eq!(matches.len(), 2);
        assert_eq!(matches[1].id, 0);
        let id = matches[0].id;
        let single = get_nodes(h, &[1u32.to_le_bytes(), id.to_le_bytes()].concat()).unwrap();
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
        let batched = get_nodes(
            h,
            &[2u32.to_le_bytes(), 0u32.to_le_bytes(), id.to_le_bytes()].concat(),
        )
        .unwrap();
        let batch = read_matches(&batched).unwrap();
        assert_eq!(batch.len(), 2);
        assert_eq!(batch[0].id, 0);
        assert_eq!(batch[1].id, id);
        assert_eq!(batch[1].data, single[0].data);
        let root = get_nodes(h, &[1u32.to_le_bytes(), 0u32.to_le_bytes()].concat()).unwrap();
        let root_matches = read_matches(&root).unwrap();
        assert_eq!(root_matches.len(), 1);
        assert_eq!(root_matches[0].data, matches[1].data);
        let raw = materialize(h).unwrap();
        assert_eq!(&raw[..4], b"MDAR");
        close_document(h).unwrap();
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
        close_document(h1).unwrap();
        close_document(h2).unwrap();
    }

    #[test]
    fn command_boundary_rejects_invalid_edits_and_commits_valid_edits() {
        let h = handle("Use `native` now.");
        let bytes = find_kind(h, M::InlineCode as u8);
        let id = read_matches(&bytes).unwrap()[0].id;
        assert!(apply_document(h, &[0xff]).is_err());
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
        assert!(apply_convert(h, &command, &[0xff]).is_err());
        assert_eq!(get_u32(&find_kind(h, M::InlineCode as u8), 0).unwrap(), 1);
        let only_mdast = handle("Use `native` now.");
        assert!(apply_compile(only_mdast, &[0xff], &[]).is_err());
        assert!(
            String::from_utf8(compile(only_mdast, &[]).unwrap())
                .unwrap()
                .contains("<code>")
        );
        assert!(apply_compile(only_mdast, &command, &[0xff]).is_err());
        assert_eq!(
            get_u32(&find_kind(only_mdast, M::InlineCode as u8), 0).unwrap(),
            1
        );
        let compiled = apply_compile(only_mdast, &command, &[]).unwrap();
        assert_eq!(
            get_u32(&find_kind(only_mdast, M::InlineCode as u8), 0).unwrap(),
            0
        );
        close_document(only_mdast).unwrap();
        let converted = apply_convert(h, &command, &[]).unwrap();
        assert_eq!(get_u32(&find_kind(h, M::InlineCode as u8), 0).unwrap(), 0);
        let html = get_u32(&converted, 0).unwrap();
        let rendered = String::from_utf8(render_document(html).unwrap()).unwrap();
        assert!(rendered.contains("Use native now."));
        assert_eq!(compiled, rendered.as_bytes());
        assert!(compile(html, &[]).is_err());
        assert!(apply_compile(html, &[], &[]).is_err());
        assert!(!rendered.contains("<code>"));
        assert!(render_document(h).is_err());
        assert!(convert_document(html, &[]).is_err());
        assert!(apply_render(html, &[0xff]).is_err());
        assert_eq!(
            String::from_utf8(apply_render(html, &[]).unwrap()).unwrap(),
            rendered
        );
        close_document(h).unwrap();
        close_document(html).unwrap();
    }

    #[test]
    fn native_projection_preserves_reference_identity_and_marks_table_headers() {
        let h = handle("[link][id] ![alt][id]\n\n[id]: /page \"Title\"\n\n| A |\n| --- |\n| B |\n");
        assert_eq!(get_u32(&find_kind(h, M::Link as u8), 0).unwrap(), 0);
        assert_eq!(
            get_u32(&find_kind(h, M::ImageReference as u8), 0).unwrap(),
            1
        );
        assert_eq!(
            get_u32(&find_kind(h, M::LinkReference as u8), 0).unwrap(),
            1
        );
        let rows = find_kind(h, M::TableRow as u8);
        assert_eq!(get_u32(&rows, 0).unwrap(), 2);
        assert_ne!(rows[9] & 0x80, 0);
        assert_eq!(rows[19] & 0x80, 0);
        let rendered = String::from_utf8(compile(h, &[]).unwrap()).unwrap();
        assert!(rendered.contains("href=\"/page\""), "{rendered}");
        assert!(rendered.contains("src=\"/page\""), "{rendered}");
        close_document(h).unwrap();
    }
    #[test]
    fn position_flag_and_conversion_options_cross_the_native_boundary() {
        let flags = Options::ENABLE_FOOTNOTES.bits();
        let h = get_u32(&parse_document(b"word", flags | SKIP_POSITIONS).unwrap(), 0).unwrap();
        let root = get_nodes(h, &[1u32.to_le_bytes(), 0u32.to_le_bytes()].concat()).unwrap();
        let records = read_matches(&root).unwrap();
        let pos = 4 + get_u32(records[0].data, 0).unwrap() as usize;
        assert_eq!(&records[0].data[pos + 8..pos + 24], &[0; 16]);
        close_document(h).unwrap();

        let options = [
            "user-content-demo-",
            "Notes",
            "Return",
            "Back to {reference}",
        ];
        let mut wire = Vec::new();
        for option in options {
            wire.extend_from_slice(&(option.len() as u32).to_le_bytes());
            wire.extend_from_slice(option.as_bytes());
        }
        let html =
            String::from_utf8(parse_render(b"Text[^a]\n\n[^a]: Note.", flags, &wire).unwrap())
                .unwrap();
        assert!(html.contains("id=\"user-content-demo-fn-a\""), "{html}");
        assert!(
            html.contains("Notes") && html.contains("Return") && html.contains("Back to 1"),
            "{html}"
        );
        assert!(parse_render(b"hello", 1, &[]).is_err());
    }

    #[test]
    fn unrelated_documents_do_not_share_an_operation_lock() {
        use std::{sync::mpsc, time::Duration};
        let h1 = handle("one");
        let h2 = handle("two");
        let (entered, ready) = mpsc::channel();
        let (release, leave) = mpsc::channel();
        let worker = std::thread::spawn(move || {
            document(h1, |_| {
                entered.send(()).unwrap();
                leave.recv().unwrap();
                Ok(vec![])
            })
        });
        ready.recv().unwrap();
        let (done, complete) = mpsc::channel();
        let other = std::thread::spawn(move || done.send(materialize(h2)).unwrap());
        let independent = complete.recv_timeout(Duration::from_secs(2));
        release.send(()).unwrap();
        worker.join().unwrap().unwrap();
        other.join().unwrap();
        assert!(independent.unwrap().is_ok());
        close_document(h1).unwrap();
        close_document(h2).unwrap();
        assert!(materialize(h2).is_err());
    }
    #[test]
    fn generated_parser_option_bits_match_pinned_upstream() {
        let mut descriptors = HashMap::new();
        for line in include_str!("../parse-options.tsv").lines().skip(1) {
            let (name, bit) = line.split_once('\t').unwrap();
            let value = 1u32 << bit.parse::<u32>().unwrap();
            assert!(
                descriptors.insert(name, value).is_none(),
                "duplicate flag {name}"
            );
        }
        assert_eq!(descriptors.remove("SKIP_POSITIONS"), Some(SKIP_POSITIONS));
        let upstream = Options::all()
            .iter_names()
            .filter_map(|(name, flag)| {
                let name = name.strip_prefix("ENABLE_").unwrap();
                (name != "MDX").then_some((name, flag.bits()))
            })
            .collect::<HashMap<_, _>>();
        assert_eq!(descriptors, upstream);
    }
    #[test]
    fn native_relation_and_text_are_lazy_stage_checked_operations() {
        let h = handle("A `code` ![alt](/image) <b>raw</b>");
        let bytes = find_kind(h, M::InlineCode as u8);
        let id = read_matches(&bytes).unwrap()[0].id;
        let parent = relation(h, &id.to_le_bytes()).unwrap();
        assert_eq!(parent.len(), 9);
        assert_eq!(parent[4], M::Paragraph as u8);
        assert_eq!(get_u32(&parent, 5).unwrap(), 1);
        let root = relation(h, &0u32.to_le_bytes()).unwrap();
        assert_eq!(root, vec![255; 9]);
        let text = |id: u32, flags: u32| {
            String::from_utf8(
                text_content(h, &[id.to_le_bytes(), flags.to_le_bytes()].concat()).unwrap(),
            )
            .unwrap()
        };
        assert_eq!(text(id, 3), "code");
        assert!(text(0, 3).contains("alt") && text(0, 3).contains("<b>"));
        assert!(!text(0, 0).contains("alt") && !text(0, 0).contains("<b>"));
        assert!(relation(h, &u32::MAX.to_le_bytes()).is_err());
        assert!(text_content(h, &[0u32.to_le_bytes(), 4u32.to_le_bytes()].concat()).is_err());
        let removed = handle("A `gone`");
        let matches = find_kind(removed, M::InlineCode as u8);
        let gone = read_matches(&matches).unwrap()[0].id;
        let mut command = vec![1]; // CMD_REMOVE
        command.extend_from_slice(&gone.to_le_bytes());
        apply_document(removed, &command).unwrap();
        assert!(relation(removed, &gone.to_le_bytes()).is_err());
        assert!(text_content(removed, &[gone.to_le_bytes(), 3u32.to_le_bytes()].concat()).is_err());
        assert!(get_nodes(removed, &[1u32.to_le_bytes(), gone.to_le_bytes()].concat()).is_err());
        close_document(removed).unwrap();
        let hast = get_u32(&convert_document(h, &[]).unwrap(), 0).unwrap();
        let raw = walk_document(hast, &[1, H::Raw as u8, 0, 0]).unwrap();
        assert!(get_u32(&raw, 0).unwrap() > 0, "raw node identity retained");
        let output = String::from_utf8(render_document(hast).unwrap()).unwrap();
        assert!(
            !output.contains("<b>") && output.contains("&lt;b"),
            "{output}"
        );
        assert!(text_content(hast, &[0u32.to_le_bytes(), 2u32.to_le_bytes()].concat()).is_err());
        assert!(
            String::from_utf8(
                text_content(hast, &[0u32.to_le_bytes(), 3u32.to_le_bytes()].concat()).unwrap()
            )
            .unwrap()
            .contains("code")
        );
        close_document(hast).unwrap();
        close_document(h).unwrap();
        assert!(relation(h, &0u32.to_le_bytes()).is_err());
    }
    #[test]
    fn element_tag_filter_and_wrap_are_native_wire_operations() {
        let h = handle("One *emphasis* and **strong**");
        let html = get_u32(&convert_document(h, &[]).unwrap(), 0).unwrap();
        let subscription = [1, H::Element as u8, 1, 0, 2, 0, b'e', b'm'];
        let matches = walk_document(html, &subscription).unwrap();
        assert_eq!(get_u32(&matches, 0).unwrap(), 1);
        let id = read_matches(&matches).unwrap()[0].id;
        let mut wrap = vec![0x09];
        wrap.extend_from_slice(&id.to_le_bytes());
        wrap.push(0x14);
        let mut ops = vec![1, H::Element as u8, 5, 15];
        ops.extend_from_slice(&4u32.to_le_bytes());
        ops.extend_from_slice(b"span");
        ops.push(2);
        wrap.extend_from_slice(&(ops.len() as u32).to_le_bytes());
        wrap.extend_from_slice(&ops);
        apply_document(html, &wrap).unwrap();
        let rendered = String::from_utf8(render_document(html).unwrap()).unwrap();
        assert!(
            rendered.contains("<span><em>emphasis</em></span>"),
            "{rendered}"
        );
        // An anchor beyond the original length is rejected by the official command reader.
        wrap[1..5].copy_from_slice(&u32::MAX.to_le_bytes());
        assert!(apply_document(html, &wrap).is_err());
        assert_eq!(
            String::from_utf8(render_document(html).unwrap()).unwrap(),
            rendered
        );
        close_document(h).unwrap();
        close_document(html).unwrap();
    }
    #[test]
    fn frontmatter_reads_post_edit_native_root_data() {
        let flags = Options::ENABLE_YAML_STYLE_METADATA_BLOCKS.bits()
            | Options::ENABLE_PLUSES_DELIMITED_METADATA_BLOCKS.bits();
        let h = get_u32(
            &parse_document(b"---\ntitle: Example\n---\n\nArticle", flags).unwrap(),
            0,
        )
        .unwrap();
        let wire = frontmatter(h).unwrap();
        assert_eq!(wire[0], 1);
        assert_eq!(get_u32(&wire, 1).unwrap() as usize, wire.len() - 5);
        assert_eq!(&wire[5..], b"title: Example");
        let matched = find_kind(h, M::Yaml as u8);
        let id = read_matches(&matched).unwrap()[0].id;
        let mut command = vec![1];
        command.extend_from_slice(&id.to_le_bytes());
        apply_document(h, &command).unwrap();
        assert_eq!(frontmatter(h).unwrap(), vec![0; 5]);
        let html = get_u32(&convert_document(h, &[]).unwrap(), 0).unwrap();
        assert!(frontmatter(html).is_err());
        close_document(html).unwrap();
        close_document(h).unwrap();
        let h = get_u32(
            &parse_document(b"+++\ntitle = \"Example\"\n+++\n", flags).unwrap(),
            0,
        )
        .unwrap();
        let wire = frontmatter(h).unwrap();
        assert_eq!(wire[0], 2);
        assert_eq!(&wire[5..], b"title = \"Example\"");
        close_document(h).unwrap();
    }
}
