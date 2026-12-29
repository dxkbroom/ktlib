//! Native Satteri arena transport. All returned buffers belong to the caller.
mod arena_runtime;
#[cfg(feature = "jni")]
mod java_bridge;
mod safe_html;

use arena_runtime::*;
use std::{ptr, slice};

const MAX_OUTPUT: usize = 16 * 1024 * 1024;

fn into_owned(bytes: Vec<u8>) -> *mut u8 {
    Box::into_raw(bytes.into_boxed_slice()).cast()
}

#[unsafe(no_mangle)]
pub extern "C" fn ktlib_satteri_alloc(len: usize) -> *mut u8 {
    if len > MAX_OUTPUT {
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

unsafe fn input_bytes<'a>(input: *const u8, len: usize) -> Result<&'a [u8], String> {
    if len > MAX_OUTPUT {
        return Err("Arena request exceeds 16 MiB".into());
    }
    if len == 0 {
        return Ok(&[]);
    }
    if input.is_null() {
        return Err("Null input with nonzero length".into());
    }
    Ok(unsafe { slice::from_raw_parts(input, len) })
}

unsafe fn respond(
    out_len: *mut usize,
    status: *mut u32,
    operation: impl FnOnce() -> Result<Vec<u8>, String>,
) -> *mut u8 {
    if out_len.is_null() || status.is_null() {
        return ptr::null_mut();
    }
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(operation))
        .unwrap_or_else(|_| Err("Satteri arena operation panicked".into()))
        .and_then(|bytes| {
            if bytes.len() > MAX_OUTPUT {
                Err("Arena output too large".into())
            } else {
                Ok(bytes)
            }
        });
    let (code, bytes) = match result {
        Ok(bytes) => (0, bytes),
        Err(error) => (1, error.into_bytes()),
    };
    unsafe {
        out_len.write_unaligned(bytes.len());
        status.write_unaligned(code);
    }
    into_owned(bytes)
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_parse(
    input: *const u8,
    input_len: usize,
    flags: u32,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            parse_document(input_bytes(input, input_len)?, flags)
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_close(
    handle: u32,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe { respond(out_len, status, || close_document(handle)) }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_walk(
    handle: u32,
    input: *const u8,
    input_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            walk_document(handle, input_bytes(input, input_len)?)
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_get_nodes(
    handle: u32,
    input: *const u8,
    input_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            get_nodes(handle, input_bytes(input, input_len)?)
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_apply(
    handle: u32,
    input: *const u8,
    input_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            apply_document(handle, input_bytes(input, input_len)?)
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_convert(
    handle: u32,
    options: *const u8,
    options_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            convert_document(handle, input_bytes(options, options_len)?)
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_render(
    handle: u32,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe { respond(out_len, status, || render_document(handle)) }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_apply_convert(
    handle: u32,
    input: *const u8,
    input_len: usize,
    options: *const u8,
    options_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            apply_convert(
                handle,
                input_bytes(input, input_len)?,
                input_bytes(options, options_len)?,
            )
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_apply_render(
    handle: u32,
    input: *const u8,
    input_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            apply_render(handle, input_bytes(input, input_len)?)
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_materialize(
    handle: u32,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe { respond(out_len, status, || materialize(handle)) }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_parse_render(
    input: *const u8,
    input_len: usize,
    flags: u32,
    options: *const u8,
    options_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            parse_render(
                input_bytes(input, input_len)?,
                flags,
                input_bytes(options, options_len)?,
            )
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_compile(
    handle: u32,
    options: *const u8,
    options_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            compile(handle, input_bytes(options, options_len)?)
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_apply_compile(
    handle: u32,
    input: *const u8,
    input_len: usize,
    options: *const u8,
    options_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            apply_compile(
                handle,
                input_bytes(input, input_len)?,
                input_bytes(options, options_len)?,
            )
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_relation(
    handle: u32,
    input: *const u8,
    input_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            relation(handle, input_bytes(input, input_len)?)
        })
    }
}

/// # Safety
/// Input buffers must be readable and metadata pointers writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_text_content(
    handle: u32,
    input: *const u8,
    input_len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe {
        respond(out_len, status, || {
            text_content(handle, input_bytes(input, input_len)?)
        })
    }
}

/// # Safety
/// Metadata pointers must be writable. Free the result exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_frontmatter(
    handle: u32,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    unsafe { respond(out_len, status, || frontmatter(handle)) }
}

#[cfg(test)]
mod tests {
    use super::*;

    unsafe fn result(call: impl FnOnce(*mut usize, *mut u32) -> *mut u8) -> (u32, Vec<u8>) {
        let mut len = usize::MAX;
        let mut status = u32::MAX;
        let output = call(&mut len, &mut status);
        assert!(!output.is_null());
        let copy = unsafe { slice::from_raw_parts(output, len).to_vec() };
        unsafe { ktlib_satteri_free(output, len) };
        (status, copy)
    }

    #[test]
    fn named_c_abi_owns_buffers_and_reports_invalid_inputs() {
        assert!(ktlib_satteri_alloc(MAX_OUTPUT + 1).is_null());
        let source = b"hello";
        let input = ktlib_satteri_alloc(source.len());
        unsafe {
            ptr::copy_nonoverlapping(source.as_ptr(), input, source.len());
            let (status, bytes) =
                result(|len, status| ktlib_satteri_parse(input, source.len(), 0, len, status));
            ktlib_satteri_free(input, source.len());
            assert_eq!(status, 0);
            let handle = u32::from_le_bytes(bytes.try_into().unwrap());
            assert_eq!(
                result(|len, status| ktlib_satteri_close(handle, len, status)),
                (0, vec![])
            );
            let (status, error) =
                result(|len, status| ktlib_satteri_materialize(handle, len, status));
            assert_eq!(status, 1);
            assert_eq!(String::from_utf8(error).unwrap(), "Unknown arena handle");
            for bad in [&b"\xff"[..], &vec![1; 1024 * 1024 + 1]] {
                let (status, error) = result(|len, status| {
                    ktlib_satteri_parse(bad.as_ptr(), bad.len(), 0, len, status)
                });
                assert_eq!(status, 1);
                assert!(!String::from_utf8(error).unwrap().is_empty());
            }
        }
    }
    #[test]
    fn operation_descriptors_match_named_c_declarations() {
        let header = include_str!("../include/ktlib_satteri.h");
        let declared = header
            .lines()
            .filter_map(|line| line.trim().strip_prefix("uint8_t *ktlib_satteri_"))
            .filter_map(|line| line.split_once('(').map(|(name, _)| name))
            .filter(|name| *name != "alloc")
            .collect::<std::collections::BTreeSet<_>>();
        let names = include_str!("../operations.tsv")
            .lines()
            .skip(1)
            .map(|line| line.split_once('\t').unwrap().0)
            .collect::<std::collections::BTreeSet<_>>();
        assert_eq!(names, declared);
        assert!(!names.contains("arena_op"));
    }
}
