use satteri_arena::{Arena, Mdast, StringRef};
use satteri_ast::mdast::{MdastNodeType as Kind, *};
use satteri_parser::{Options, parse};
use serde_json::{Map, Value, json};
use std::{panic::catch_unwind, ptr, slice, str};

const MAX_INPUT: usize = 1024 * 1024;
const MAX_DEPTH: usize = 128;
const MAX_NODES: usize = 100_000;
const MAX_OUTPUT: usize = 16 * 1024 * 1024;

fn node(arena: &Arena<Mdast>, id: u32, depth: usize) -> Result<Value, String> {
    if depth > MAX_DEPTH {
        return Err("Markdown tree exceeds maximum depth (128)".into());
    }
    let kind =
        Kind::from_u8(arena.get_node(id).node_type).ok_or("Unknown upstream Satteri node type")?;
    let data = arena.get_type_data(id);
    let string = |r: StringRef| arena.get_str(r);
    let optional = |r: StringRef| (!r.is_empty()).then(|| arena.get_str(r));
    let mut object = Map::new();
    object.insert("type".into(), json!(kind.name()));
    macro_rules! field {
        ($key:literal, $value:expr) => {
            object.insert($key.into(), json!($value));
        };
    }
    match kind {
        Kind::Root
        | Kind::Paragraph
        | Kind::Blockquote
        | Kind::Emphasis
        | Kind::Strong
        | Kind::Delete
        | Kind::TableRow
        | Kind::TableCell => {}
        Kind::Heading => {
            field!("depth", decode_heading_data(data).depth);
        }
        Kind::ThematicBreak | Kind::Break => {}
        Kind::Html | Kind::Text | Kind::InlineCode => {
            field!("value", string(decode_string_ref_data(data)));
        }
        Kind::Code => {
            let value = decode_code_data(data);
            field!("value", string(value.value));
            field!("lang", optional(value.lang));
            field!("meta", optional(value.meta));
        }
        Kind::List => {
            let value = decode_list_data(data);
            field!("ordered", value.ordered);
            field!("start", value.ordered.then_some(value.start));
            field!("spread", value.spread);
        }
        Kind::ListItem => {
            let value = decode_list_item_data(data);
            field!(
                "checked",
                match value.checked {
                    0 => Some(false),
                    1 => Some(true),
                    _ => None,
                }
            );
            field!("spread", value.spread);
        }
        Kind::Link => {
            let value = decode_link_data(data);
            field!("url", string(value.url));
            field!("title", optional(value.title));
        }
        Kind::Image => {
            let value = decode_image_data(data);
            field!("url", string(value.url));
            field!("alt", string(value.alt));
            field!("title", optional(value.title));
        }
        Kind::Definition => {
            let value = decode_definition_data(data);
            field!("identifier", string(value.identifier));
            field!("label", string(value.label));
            field!("url", string(value.url));
            field!("title", optional(value.title));
        }
        Kind::LinkReference | Kind::ImageReference => {
            let value = decode_reference_data(data);
            field!("identifier", string(value.identifier));
            field!("label", string(value.label));
            field!(
                "referenceType",
                match value.reference_kind {
                    0 => "shortcut",
                    1 => "collapsed",
                    _ => "full",
                }
            );
            if kind == Kind::ImageReference {
                field!("alt", string(decode_image_reference_alt(data)));
            }
        }
        Kind::Table => {
            field!(
                "align",
                decode_table_alignments(data)
                    .iter()
                    .map(|a| match a {
                        ColumnAlign::None => None,
                        ColumnAlign::Left => Some("left"),
                        ColumnAlign::Center => Some("center"),
                        ColumnAlign::Right => Some("right"),
                    })
                    .collect::<Vec<_>>()
            );
        }
        _ => return Err(format!("Unsupported MDAST node: {}", kind.name())),
    }
    if matches!(
        kind,
        Kind::Root
            | Kind::Paragraph
            | Kind::Heading
            | Kind::Blockquote
            | Kind::List
            | Kind::ListItem
            | Kind::Emphasis
            | Kind::Strong
            | Kind::Delete
            | Kind::Link
            | Kind::LinkReference
            | Kind::Table
            | Kind::TableRow
            | Kind::TableCell
    ) {
        let children = arena
            .get_children(id)
            .iter()
            .map(|&child| node(arena, child, depth + 1))
            .collect::<Result<Vec<_>, _>>()?;
        field!("children", children);
    }
    Ok(Value::Object(object))
}

/// CommonMark or GFM parsed directly by the pinned upstream Satteri arena.
pub fn parse_mdast(source: &str, gfm: bool) -> Result<String, String> {
    if source.len() > MAX_INPUT {
        return Err("Markdown exceeds maximum UTF-8 input (1 MiB)".into());
    }
    let options = if gfm {
        Options::ENABLE_GFM
            | Options::ENABLE_TABLES
            | Options::ENABLE_STRIKETHROUGH
            | Options::ENABLE_TASKLISTS
    } else {
        Options::empty()
    };
    let (arena, errors) = parse(source, options);
    if let Some(error) = errors.first() {
        return Err(error.to_string());
    }
    if arena.len() > MAX_NODES {
        return Err("Markdown tree exceeds maximum node count (100000)".into());
    }
    let result = serde_json::to_string(&node(&arena, 0, 0)?).map_err(|e| e.to_string())?;
    if result.len() > MAX_OUTPUT {
        return Err("MDAST JSON exceeds maximum output (16 MiB)".into());
    }
    Ok(result)
}

fn guarded_parse(source: &str, gfm: bool) -> Result<String, String> {
    catch_unwind(|| parse_mdast(source, gfm))
        .unwrap_or_else(|_| Err("Satteri parser panicked".into()))
}

fn into_owned(bytes: Vec<u8>) -> *mut u8 {
    Box::into_raw(bytes.into_boxed_slice()).cast()
}

#[unsafe(no_mangle)]
pub extern "C" fn ktlib_satteri_alloc(len: usize) -> *mut u8 {
    if len > MAX_INPUT + 8 {
        return ptr::null_mut();
    }
    into_owned(vec![0; len])
}

/// # Safety
/// Pointer and length must describe an allocation returned by this library and not yet freed.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_free(ptr: *mut u8, len: usize) {
    if !ptr.is_null() {
        unsafe { drop(Box::from_raw(ptr::slice_from_raw_parts_mut(ptr, len))) };
    }
}

/// # Safety
/// Nonempty input must point to len readable bytes; metadata pointers must be writable.
/// Returned pointer belongs to caller and must be freed exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_parse(
    input: *const u8,
    len: usize,
    gfm: u32,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    if out_len.is_null() || status.is_null() {
        return ptr::null_mut();
    }
    let result = if len > MAX_INPUT {
        Err("Markdown exceeds maximum UTF-8 input (1 MiB)".into())
    } else if gfm > 1 {
        Err("gfm must be 0 or 1".into())
    } else if input.is_null() && len != 0 {
        Err("Null input with nonzero length".into())
    } else {
        let bytes = if len == 0 {
            &[]
        } else {
            unsafe { slice::from_raw_parts(input, len) }
        };
        str::from_utf8(bytes)
            .map_err(|_| "Invalid UTF-8".into())
            .and_then(|source| guarded_parse(source, gfm == 1))
    };
    let (code, value) = match result {
        Ok(value) => (0, value),
        Err(error) => (1, error),
    };
    unsafe {
        out_len.write_unaligned(value.len());
        status.write_unaligned(code);
    }
    into_owned(value.into_bytes())
}

#[cfg(feature = "jni")]
mod java {
    use super::*;
    use jni::{
        JNIEnv,
        objects::{JClass, JString},
        sys::{jboolean, jstring},
    };

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_parse(
        mut env: JNIEnv<'_>,
        _class: JClass<'_>,
        source: JString<'_>,
        gfm: jboolean,
    ) -> jstring {
        let result = (|| -> Result<jstring, String> {
            let source: String = env.get_string(&source).map_err(|e| e.to_string())?.into();
            let output = guarded_parse(&source, gfm != 0)?;
            env.new_string(output)
                .map(|s| s.into_raw())
                .map_err(|e| e.to_string())
        })();
        match result {
            Ok(value) => value,
            Err(error) => {
                if !env.exception_check().unwrap_or(true) {
                    let _ = env.throw_new("java/lang/IllegalArgumentException", error);
                }
                ptr::null_mut()
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tree(source: &str, gfm: bool) -> Value {
        serde_json::from_str(&parse_mdast(source, gfm).unwrap()).unwrap()
    }

    #[test]
    fn commonmark_unicode_entities_and_inline() {
        let value = tree(
            "# Héllo 🌱\n\n**Strong** *emphasis* &amp; `inline`\n",
            false,
        );
        assert_eq!(value["children"][0]["depth"], 1);
        assert_eq!(value["children"][0]["children"][0]["value"], "Héllo 🌱");
        let inline = value["children"][1]["children"].as_array().unwrap();
        assert!(inline.iter().any(|n| n["type"] == "strong"));
        assert!(inline.iter().any(|n| n["type"] == "emphasis"));
        assert!(inline.iter().any(|n| n["type"] == "inlineCode"));
        assert!(
            inline
                .iter()
                .any(|n| n["value"].as_str().is_some_and(|s| s.contains('&')))
        );
    }

    #[test]
    fn gfm_list_table_and_delete() {
        let value = tree(
            "- [x] Done\n- [ ] TODO\n\n| a | b |\n| :-- | --: |\n| ~~gone~~ | ok |\n",
            true,
        );
        assert_eq!(value["children"][0]["children"][0]["checked"], true);
        assert_eq!(value["children"][0]["children"][1]["checked"], false);
        let table = &value["children"][1];
        assert_eq!(table["align"], json!(["left", "right"]));
        assert_eq!(
            table["children"][1]["children"][0]["children"][0]["type"],
            "delete"
        );
        assert_ne!(
            tree("~~gone~~", false)["children"][0]["children"][0]["type"],
            "delete"
        );
    }

    #[test]
    fn reference_and_fence_and_untrusted_html() {
        let value = tree(
            "[link][id] ![alt][id]\n\n[id]: /page \"Title\"\n\n```rust label\nfn main() {}\n```\n\n<script>no()</script>\n",
            false,
        );
        let inline = value["children"][0]["children"].as_array().unwrap();
        assert_eq!(inline[0]["type"], "linkReference");
        assert_eq!(inline[0]["referenceType"], "full");
        assert_eq!(inline[2]["alt"], "alt");
        assert_eq!(value["children"][1]["type"], "definition");
        assert_eq!(value["children"][1]["title"], "Title");
        assert_eq!(value["children"][2]["lang"], "rust");
        assert_eq!(value["children"][2]["meta"], "label");
        assert_eq!(value["children"][3]["type"], "html");
    }

    #[test]
    fn ffi_ownership_errors_empty_and_unaligned_metadata() {
        let mut out = [0u8; 32];
        let out_len = unsafe { out.as_mut_ptr().add(1).cast::<usize>() };
        let status = unsafe { out.as_mut_ptr().add(1 + size_of::<usize>()).cast::<u32>() };
        for (data, len, flag, expect_status) in [
            (ptr::null(), 0, 0, 0),
            ([0xffu8].as_ptr(), 1, 0, 1),
            (ptr::null(), MAX_INPUT + 1, 0, 1),
            (ptr::null(), 0, 2, 1),
        ] {
            let buffer = unsafe { ktlib_satteri_parse(data, len, flag, out_len, status) };
            assert!(!buffer.is_null());
            let len = unsafe { out_len.read_unaligned() };
            assert_eq!(unsafe { status.read_unaligned() }, expect_status);
            let bytes = unsafe { slice::from_raw_parts(buffer, len) };
            assert!(str::from_utf8(bytes).is_ok());
            unsafe { ktlib_satteri_free(buffer, len) };
        }
        let bytes = ktlib_satteri_alloc(64);
        assert_eq!(unsafe { slice::from_raw_parts(bytes, 64) }, &[0; 64]);
        unsafe { ktlib_satteri_free(bytes, 64) };
    }

    #[test]
    fn limits() {
        assert!(parse_mdast(&"a".repeat(MAX_INPUT + 1), false).is_err());
        assert!(parse_mdast(&format!("{}deep", "> ".repeat(MAX_DEPTH + 1)), false).is_err());
    }
}
