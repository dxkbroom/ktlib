use lumis::highlight::highlight_iter;
use lumis::languages::Language;
use serde_json::{Value, json};
use std::{io, slice, str};

fn highlight(source: &str, language: &str) -> Result<Value, String> {
    let language = language.parse::<Language>().map_err(|e| e.to_string())?;
    let mut tokens = Vec::new();
    highlight_iter(
        source,
        language,
        None,
        |_text, language, range, scope, _style| {
            tokens.push(json!([range.start, range.end, language.id_name(), scope]));
            Ok::<_, io::Error>(())
        },
    )
    .map_err(|error| error.to_string())?;
    Ok(json!(tokens))
}

fn theme(name: &str) -> Result<Value, String> {
    let theme = lumis::themes::get(name).map_err(|e| e.to_string())?;
    serde_json::to_value(theme).map_err(|e| e.to_string())
}

fn response(operation: &str, language: &str, input: &[u8]) -> Vec<u8> {
    let result = match operation {
        "highlight" => str::from_utf8(input)
            .map_err(|e| e.to_string())
            .and_then(|source| highlight(source, language)),
        "theme" => theme(language),
        _ => Err(format!("Unknown Lumis operation: {operation}")),
    };
    match result {
        Ok(value) => json!({"value": value}),
        Err(message) => json!({"error": message}),
    }
    .to_string()
    .into_bytes()
}

/// # Safety
/// Each pointer must refer to its stated number of readable bytes. The caller owns
/// the returned allocation and must release it with `ktlib_lumis_free`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_lumis_request(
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
    .unwrap_or_else(|_| br#"{"error":"Lumis native panic"}"#.to_vec())
    .into_boxed_slice();
    unsafe { *output_len = output.len() };
    Box::into_raw(output).cast::<u8>()
}

/// # Safety
/// `pointer` and `length` must match a live allocation returned by request.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_lumis_free(pointer: *mut u8, length: usize) {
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
    pub extern "system" fn Java_io_github_dxkbroom_lumis_internal_NativeLumis_request(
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
                let _ = env.throw_new("java/lang/IllegalStateException", "Lumis native panic");
                std::ptr::null_mut()
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn token_offsets_reference_original_utf8_and_theme_is_separate() {
        let source = "val greeting = \"é😀\"";
        let result = highlight(source, "kotlin").unwrap();
        let tokens = result.as_array().unwrap();
        let mut offset = 0;
        for token in tokens {
            let start = token[0].as_u64().unwrap() as usize;
            let end = token[1].as_u64().unwrap() as usize;
            assert_eq!(start, offset);
            assert!(source.is_char_boundary(start) && source.is_char_boundary(end));
            offset = end;
        }
        assert_eq!(offset, source.len());
        assert!(
            tokens
                .iter()
                .any(|token| token[3].as_str().unwrap().starts_with("string"))
        );
        assert!(theme("catppuccin_mocha").unwrap()["highlights"].is_object());
    }

    #[test]
    fn blood_is_an_actual_builtin_language() {
        let output = highlight("fn main() { let x = 1; }", "blood").unwrap();
        assert!(
            output
                .as_array()
                .unwrap()
                .iter()
                .any(|token| token[3].as_str().is_some_and(|scope| !scope.is_empty()))
        );
    }
}
