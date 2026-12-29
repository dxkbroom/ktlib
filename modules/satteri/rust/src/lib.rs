//! Native Satteri arena transport. All public buffers are owned by the caller.
mod arena_runtime;
#[cfg(feature = "jni")]
mod java_bridge;
mod safe_html;

pub(crate) use arena_runtime::arena_dispatch;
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

/// # Safety
/// Nonempty input must point to len readable bytes; metadata pointers must be writable.
/// Returned pointer belongs to caller and must be freed exactly once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn ktlib_satteri_arena_op(
    op: u32,
    handle: u32,
    input: *const u8,
    len: usize,
    out_len: *mut usize,
    status: *mut u32,
) -> *mut u8 {
    if out_len.is_null() || status.is_null() {
        return ptr::null_mut();
    }
    let result = if len > MAX_OUTPUT {
        Err("Arena request exceeds 16 MiB".into())
    } else if input.is_null() && len != 0 {
        Err("Null input with nonzero length".into())
    } else {
        let bytes = if len == 0 {
            &[]
        } else {
            unsafe { slice::from_raw_parts(input, len) }
        };
        arena_dispatch(op, handle, bytes)
    };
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

#[cfg(test)]
mod tests {
    use super::*;

    // Exercise the exported C ownership/status contract rather than the internal dispatcher.
    fn call(op: u32, handle: u32, bytes: &[u8]) -> (u32, Vec<u8>) {
        let mut len = usize::MAX;
        let mut status = u32::MAX;
        let input = ktlib_satteri_alloc(bytes.len());
        assert!(!input.is_null());
        unsafe {
            ptr::copy_nonoverlapping(bytes.as_ptr(), input, bytes.len());
            let output =
                ktlib_satteri_arena_op(op, handle, input, bytes.len(), &mut len, &mut status);
            assert!(!output.is_null());
            let copy = slice::from_raw_parts(output, len).to_vec();
            ktlib_satteri_free(output, len);
            ktlib_satteri_free(input, bytes.len());
            (status, copy)
        }
    }

    #[test]
    fn c_abi_owns_buffers_and_reports_invalid_handle_or_input() {
        assert!(ktlib_satteri_alloc(MAX_OUTPUT + 1).is_null());
        let (status, bytes) = call(1, 0, b"\x01hello");
        assert_eq!(status, 0);
        let handle = u32::from_le_bytes(bytes.try_into().unwrap());
        assert_eq!(call(2, handle, &[]), (0, vec![]));
        let (status, error) = call(8, handle, &[]);
        assert_eq!(status, 1);
        assert_eq!(String::from_utf8(error).unwrap(), "Unknown arena handle");
        for bad in [
            &b"\x02invalid flag"[..],
            &b"\x01\xff"[..],
            &vec![1; 1024 * 1024 + 2],
        ] {
            let (status, error) = call(1, 0, bad);
            assert_eq!(status, 1);
            assert!(!String::from_utf8(error).unwrap().is_empty());
        }
    }
}
