use lumis::{
    highlights::HIGHLIGHT_NAMES,
    vendor::tree_sitter_highlight::{
        HighlightConfiguration, HighlightEvent, Highlighter, Interrupt,
    },
};
use serde_json::{Value, json};
use std::{slice, str, sync::OnceLock};
use tree_sitter_language::LanguageFn;

unsafe extern "C" {
    fn tree_sitter_nieve() -> *const ();
}

fn configuration() -> Result<&'static HighlightConfiguration, String> {
    static CONFIG: OnceLock<Result<HighlightConfiguration, String>> = OnceLock::new();
    CONFIG
        .get_or_init(|| {
            let lang = unsafe { LanguageFn::from_raw(tree_sitter_nieve) }.into();
            let mut config = HighlightConfiguration::new(
                lang,
                "nieve",
                include_str!("../../queries/highlights.scm"),
                "",
                "",
            )
            .map_err(|e| e.to_string())?;
            let mut names = HIGHLIGHT_NAMES.to_vec();
            names.push("none");
            config.configure(&names);
            Ok(config)
        })
        .as_ref()
        .map_err(Clone::clone)
}

fn highlight(source: &str) -> Result<Value, String> {
    let mut highlighter = Highlighter::new();
    let mut tokens = Vec::new();
    let mut scopes = Vec::new();
    let mut byte_offset = 0;
    let mut char_offset = 0;
    for event in highlighter
        .highlight(
            configuration()?,
            source.as_bytes(),
            Interrupt::none(),
            |_| None,
        )
        .map_err(|e| format!("{e:?}"))?
    {
        match event.map_err(|e| format!("{e:?}"))? {
            HighlightEvent::HighlightStart { highlight, .. } => {
                scopes.push(HIGHLIGHT_NAMES.get(highlight.0).copied().unwrap_or(""))
            }
            HighlightEvent::HighlightEnd => {
                scopes.pop();
            }
            HighlightEvent::Source { start, end } => {
                if start != byte_offset
                    || !source.is_char_boundary(start)
                    || !source.is_char_boundary(end)
                {
                    return Err("Invalid Nieve token boundary".into());
                }
                let end_offset = char_offset + source[start..end].encode_utf16().count();
                if end_offset > char_offset {
                    tokens.push(json!([
                        char_offset,
                        end_offset,
                        scopes.last().copied().unwrap_or("")
                    ]));
                }
                byte_offset = end;
                char_offset = end_offset;
            }
        }
    }
    if byte_offset != source.len() {
        return Err("Incomplete Nieve token coverage".into());
    }
    Ok(json!(tokens))
}
fn response(operation: &str, language: &str, input: &[u8]) -> Vec<u8> {
    let result = if operation == "highlight" && language == "nieve" {
        str::from_utf8(input)
            .map_err(|e| e.to_string())
            .and_then(highlight)
    } else {
        Err("Unsupported Nieve request".into())
    };
    match result {
        Ok(value) => json!({"value":value}),
        Err(message) => json!({"error":message}),
    }
    .to_string()
    .into_bytes()
}

/// # Safety
/// Each pointer must refer to its stated number of readable bytes. The caller owns
/// the returned allocation and must release it with `ktlib_lumis_nieve_free`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_lumis_nieve_request(
    operation: *const u8,
    operation_len: usize,
    language: *const u8,
    language_len: usize,
    input: *const u8,
    input_len: usize,
    output_len: *mut usize,
) -> *mut u8 {
    if output_len.is_null() {
        return std::ptr::null_mut();
    }
    let output = std::panic::catch_unwind(|| {
        let operation = unsafe { slice::from_raw_parts(operation, operation_len) };
        let language = unsafe { slice::from_raw_parts(language, language_len) };
        let input = unsafe { slice::from_raw_parts(input, input_len) };
        match (str::from_utf8(operation), str::from_utf8(language)) {
            (Ok(operation), Ok(language)) => response(operation, language, input),
            _ => br#"{"error":"Invalid UTF-8 request"}"#.to_vec(),
        }
    })
    .unwrap_or_else(|_| br#"{"error":"Nieve native panic"}"#.to_vec())
    .into_boxed_slice();
    unsafe { *output_len = output.len() };
    Box::into_raw(output).cast::<u8>()
}

/// # Safety
/// `pointer` and `length` must match a live allocation returned by request.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_lumis_nieve_free(pointer: *mut u8, length: usize) {
    if !pointer.is_null() {
        unsafe {
            drop(Box::from_raw(std::ptr::slice_from_raw_parts_mut(
                pointer, length,
            )))
        };
    }
}

#[cfg(feature = "jni")]
mod jni_bridge {
    use super::response;
    use jni::{
        JNIEnv,
        objects::{JByteArray, JClass},
        sys::jbyteArray,
    };

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_io_github_dxkbroom_lumis_nieve_internal_NativeNieve_request(
        mut env: JNIEnv<'_>,
        _class: JClass<'_>,
        operation: JByteArray<'_>,
        language: JByteArray<'_>,
        input: JByteArray<'_>,
    ) -> jbyteArray {
        let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            let operation = env.convert_byte_array(&operation)?;
            let language = env.convert_byte_array(&language)?;
            let source = env.convert_byte_array(&input)?;
            let output = response(
                std::str::from_utf8(&operation).unwrap_or(""),
                std::str::from_utf8(&language).unwrap_or(""),
                &source,
            );
            env.byte_array_from_slice(&output)
                .map(|array| array.into_raw())
        }));
        match result {
            Ok(Ok(array)) => array,
            Ok(Err(error)) => {
                let _ = env.throw_new("java/lang/IllegalStateException", error.to_string());
                std::ptr::null_mut()
            }
            Err(_) => {
                let _ = env.throw_new("java/lang/IllegalStateException", "Nieve native panic");
                std::ptr::null_mut()
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn offsets_and_scopes() {
        let source = "fn greet() -> String { return \"Hola 🌱\"; }";
        let tokens = highlight(source).unwrap();
        let tokens = tokens.as_array().unwrap();
        let mut previous = 0;
        for t in tokens {
            assert_eq!(t[0].as_u64().unwrap() as usize, previous);
            previous = t[1].as_u64().unwrap() as usize;
        }
        assert_eq!(previous, source.encode_utf16().count());
        assert!(tokens.iter().any(|t| t[2] == "string"));
    }
    #[test]
    fn interpolation_clears_parent_string_scope() {
        let source = r#"const MESSAGE = "a \(name)";"#;
        let output = highlight(source).unwrap();
        let tokens = output.as_array().unwrap();
        let span = tokens
            .iter()
            .find(|token| {
                let start = token[0].as_u64().unwrap() as usize;
                let end = token[1].as_u64().unwrap() as usize;
                &source[start..end] == "name"
            })
            .expect("interpolation name token");
        assert_eq!(span[2], "");
    }
    #[test]
    fn empty_source() {
        assert_eq!(highlight("").unwrap(), json!([]));
    }
}
