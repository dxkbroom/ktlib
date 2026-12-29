//! Restrict the actual upstream HAST arena before invoking its HTML renderer.
use satteri_arena::{Arena, ArenaBuilder, Hast, StringRef};
use satteri_ast::hast::{HastNodeType as Kind, codec::*, hast_arena_to_html, join_token_list};
use satteri_ast::shared::{
    PROP_BOOL_FALSE, PROP_BOOL_TRUE, PROP_INT, PROP_SPACE_SEP, PROP_STRING, PROP_TOKEN_LIST,
};
use std::collections::BTreeMap;

fn safe_url(value: &str, image: bool) -> bool {
    if value
        .chars()
        .any(|c| c.is_whitespace() || c.is_control() || c == '\\')
        || value.starts_with("//")
    {
        return false;
    }
    if let Some((scheme, rest)) = value.split_once(':') {
        let valid_scheme = scheme
            .as_bytes()
            .first()
            .is_some_and(u8::is_ascii_alphabetic)
            && scheme
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'+' | b'-' | b'.'));
        if valid_scheme {
            return match scheme.to_ascii_lowercase().as_str() {
                "http" | "https" => rest
                    .strip_prefix("//")
                    .is_some_and(|r| !r.split(['/', '?', '#']).next().unwrap_or("").is_empty()),
                "mailto" => !image && !rest.is_empty(),
                _ => false,
            };
        }
    }
    true
}

fn allowed_tag(tag: &str) -> bool {
    matches!(
        tag,
        "p" | "h1"
            | "h2"
            | "h3"
            | "h4"
            | "h5"
            | "h6"
            | "blockquote"
            | "ul"
            | "ol"
            | "li"
            | "pre"
            | "code"
            | "hr"
            | "br"
            | "strong"
            | "em"
            | "del"
            | "a"
            | "img"
            | "table"
            | "thead"
            | "tbody"
            | "tr"
            | "th"
            | "td"
            | "input"
            | "span"
            | "div"
            | "sup"
            | "sub"
            | "dl"
            | "dt"
            | "dd"
            | "section"
    )
}

fn safe_attr(tag: &str, name: &str, value: &str) -> Option<(u8, String)> {
    let text = |v: &str| Some((PROP_STRING, v.replace('\0', "�")));
    let boolean = || Some((PROP_BOOL_TRUE, String::new()));
    match name {
        "class" | "className" | "title" | "aria-label" => text(value),
        "aria-describedby" if tag == "a" && value == "footnote-label" => text(value),
        "data-footnote-ref" | "data-footnote-backref" if tag == "a" => boolean(),
        "data-footnotes" if tag == "section" => boolean(),
        "id" => {
            // Upstream footnote heading has a fixed safe ID; other IDs remain namespaced.
            if tag == "h2" && value == "footnote-label" {
                return text(value);
            }
            let suffix = value.strip_prefix("user-content-")?;
            (!suffix.is_empty()
                && suffix
                    .bytes()
                    .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_'))
            .then(|| (PROP_STRING, value.to_owned()))
        }
        "href" if tag == "a" && safe_url(value, false) => text(value),
        "src" if tag == "img" && safe_url(value, true) => text(value),
        "alt" if tag == "img" => text(value),
        "start" if tag == "ol" => value.parse::<i32>().ok().map(|v| (PROP_INT, v.to_string())),
        "type" if tag == "input" && value == "checkbox" => text(value),
        "checked" if tag == "input" && matches!(value, "" | "checked" | "true") => boolean(),
        "disabled" if tag == "input" => boolean(),
        "align" if matches!(tag, "th" | "td") && matches!(value, "left" | "center" | "right") => {
            text(value)
        }
        "colspan" | "rowspan" if matches!(tag, "th" | "td") => value
            .parse::<i32>()
            .ok()
            .filter(|v| (1..=1000).contains(v))
            .map(|v| (PROP_INT, v.to_string())),
        _ => None,
    }
}

fn copy_node(
    arena: &Arena<Hast>,
    out: &mut ArenaBuilder<Hast>,
    id: u32,
    depth: usize,
    visited: &mut usize,
) -> Result<(), String> {
    *visited += 1;
    if depth > 256 || *visited > 100_000 {
        return Err("HAST exceeds rendering limits".into());
    }
    if id as usize >= arena.len() {
        return Err("Invalid HAST node id".into());
    }
    let kind = Kind::from_u8(arena.get_node(id).node_type).ok_or("Invalid HAST kind")?;
    let data = arena.get_type_data(id);
    match kind {
        Kind::Root => {
            for &child in arena.get_children(id) {
                copy_node(arena, out, child, depth + 1, visited)?;
            }
        }
        Kind::Text | Kind::Raw => {
            if data.len() < 8 {
                return Err("Invalid HAST text data".into());
            }
            let value = arena.get_str(decode_text_data(data)).replace('\0', "�");
            let sr = out.alloc_string(&value);
            out.add_leaf_with_position(Kind::Text as u8, Default::default(), &encode_text_data(sr));
        }
        Kind::Comment | Kind::Doctype => {}
        Kind::Element => {
            if data.len() < 16 {
                return Err("Invalid HAST element data".into());
            }
            let tag = arena.get_str(decode_element_tag(data)).to_ascii_lowercase();
            if !allowed_tag(&tag) {
                for &child in arena.get_children(id) {
                    copy_node(arena, out, child, depth + 1, visited)?;
                }
                return Ok(());
            }
            let count = decode_element_prop_count(data);
            if count as usize > (data.len() - 16) / 20 {
                return Err("Invalid HAST property count".into());
            }
            let mut props = BTreeMap::new();
            for i in 0..count {
                let (name, kind, value) = decode_element_prop(data, i);
                let name = arena.get_str(name);
                let name = match name {
                    "className" => "class",
                    "colSpan" => "colspan",
                    "rowSpan" => "rowspan",
                    "ariaLabel" => "aria-label",
                    "ariaDescribedBy" => "aria-describedby",
                    "dataFootnoteRef" => "data-footnote-ref",
                    "dataFootnoteBackref" => "data-footnote-backref",
                    "dataFootnotes" => "data-footnotes",
                    _ => name,
                };
                if kind == PROP_BOOL_FALSE {
                    continue;
                }
                let value = match kind {
                    PROP_BOOL_TRUE
                        if matches!(
                            name,
                            "checked"
                                | "disabled"
                                | "data-footnote-ref"
                                | "data-footnote-backref"
                                | "data-footnotes"
                        ) =>
                    {
                        String::new()
                    }
                    PROP_STRING | PROP_INT | PROP_SPACE_SEP => arena.get_str(value).to_owned(),
                    PROP_TOKEN_LIST if name == "class" => {
                        join_token_list("className", false, arena.get_str(value))
                    }
                    PROP_TOKEN_LIST if name == "aria-describedby" => {
                        join_token_list("ariaDescribedBy", false, arena.get_str(value))
                    }
                    _ => continue,
                };
                if let Some(prop) = safe_attr(&tag, name, &value) {
                    props.entry(name).or_insert(prop);
                }
            }
            if tag == "input" {
                if !props.get("type").is_some_and(|(_, v)| v == "checkbox") {
                    return Ok(());
                }
                props.insert("disabled", (PROP_BOOL_TRUE, String::new()));
            }
            let tagref = out.alloc_string(&tag);
            let props = props
                .into_iter()
                .map(|(name, (kind, value))| {
                    let name = out.alloc_string(name);
                    let value = if kind == PROP_BOOL_TRUE {
                        StringRef::empty()
                    } else {
                        out.alloc_string(&value)
                    };
                    (name, kind, value)
                })
                .collect::<Vec<_>>();
            let encoded = encode_element_data(tagref, &props);
            out.open_node_with_position(Kind::Element as u8, Default::default(), &encoded);
            if !matches!(tag.as_str(), "img" | "hr" | "br" | "input") {
                for &child in arena.get_children(id) {
                    copy_node(arena, out, child, depth + 1, visited)?;
                }
            }
            out.close_node();
        }
        _ => return Err("MDX nodes are not permitted in safe Markdown HTML".into()),
    }
    Ok(())
}

pub fn render_safe(arena: &Arena<Hast>) -> Result<String, String> {
    if arena.is_empty() || arena.get_node(0).node_type != Kind::Root as u8 {
        return Err("HAST document root missing".into());
    }
    let mut output = ArenaBuilder::<Hast>::new(String::new());
    output.open_node(Kind::Root as u8);
    copy_node(arena, &mut output, 0, 0, &mut 0)?;
    output.close_node();
    let result = hast_arena_to_html(&output.finish());
    if result.len() > 16 * 1024 * 1024 {
        return Err("HTML exceeds maximum output (16 MiB)".into());
    }
    Ok(result)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fused_boundary_escapes_raw_html_and_filters_unsafe_links() {
        let html = String::from_utf8(
            crate::arena_runtime::parse_render(
                b"<script>alert(1)</script>\n\n[x](javascript:alert%281%29) [ok](https://example.com)\n",
                0,
                &[],
            )
            .unwrap(),
        )
        .unwrap();
        assert!(!html.contains("<script>"));
        assert!(html.contains("&lt;script>") || html.contains("&lt;script&gt;"));
        assert!(!html.contains("javascript:"));
        assert!(html.contains("href=\"https://example.com\""));
    }

    #[test]
    fn sanitizer_filters_plugin_added_hast_properties() {
        let mut b = ArenaBuilder::<Hast>::new(String::new());
        b.open_node(Kind::Root as u8);
        let tag = b.alloc_string("a");
        let props = [
            ("href", "data:text/html,<script>"),
            ("onClick", "alert(1)"),
            ("style", "position:fixed"),
            ("id", "location"),
            ("title", "safe"),
        ]
        .map(|(k, v)| (b.alloc_string(k), PROP_STRING, b.alloc_string(v)));
        b.open_node_with_position(
            Kind::Element as u8,
            Default::default(),
            &encode_element_data(tag, &props),
        );
        let text = b.alloc_string("hello");
        b.add_leaf_with_position(
            Kind::Text as u8,
            Default::default(),
            &encode_text_data(text),
        );
        b.close_node();
        b.close_node();
        let html = render_safe(&b.finish()).unwrap();
        assert_eq!(html, "<a title=\"safe\">hello</a>\n");
    }
}
