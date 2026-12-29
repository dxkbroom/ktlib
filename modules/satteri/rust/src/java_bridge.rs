use crate::arena_runtime::*;
use jni::{
    JNIEnv,
    objects::{JByteArray, JClass},
    sys::{jbyteArray, jint},
};
use std::ptr;

fn bytes(env: &JNIEnv<'_>, input: JByteArray<'_>) -> Result<Vec<u8>, String> {
    let length = env.get_array_length(&input).map_err(|e| e.to_string())? as usize;
    if length > crate::MAX_OUTPUT {
        return Err("Arena request exceeds 16 MiB".into());
    }
    env.convert_byte_array(input).map_err(|e| e.to_string())
}

fn respond(
    mut env: JNIEnv<'_>,
    run: impl FnOnce(&JNIEnv<'_>) -> Result<Vec<u8>, String>,
) -> jbyteArray {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| run(&env)))
        .unwrap_or_else(|_| Err("Satteri arena operation panicked".into()))
        .and_then(|output| {
            if output.len() > crate::MAX_OUTPUT {
                return Err("Arena output too large".into());
            }
            env.byte_array_from_slice(&output)
                .map(|array| array.into_raw())
                .map_err(|e| e.to_string())
        });
    match result {
        Ok(array) => array,
        Err(error) => {
            if !env.exception_check().unwrap_or(true) {
                let _ = env.throw_new("java/lang/IllegalArgumentException", error);
            }
            ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_parse(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    input: JByteArray<'_>,
    flags: jint,
) -> jbyteArray {
    respond(env, |env| parse_document(&bytes(env, input)?, flags as u32))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_close(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
) -> jbyteArray {
    respond(env, |_env| close_document(handle as u32))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_walk(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
    input: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| walk_document(handle as u32, &bytes(env, input)?))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_getNodes(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
    input: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| get_nodes(handle as u32, &bytes(env, input)?))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_apply(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
    input: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| {
        apply_document(handle as u32, &bytes(env, input)?)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_convert(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
    options: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| {
        convert_document(handle as u32, &bytes(env, options)?)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_render(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
) -> jbyteArray {
    respond(env, |_env| render_document(handle as u32))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_applyConvert(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
    input: JByteArray<'_>,
    options: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| {
        apply_convert(handle as u32, &bytes(env, input)?, &bytes(env, options)?)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_applyRender(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
    input: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| apply_render(handle as u32, &bytes(env, input)?))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_materialize(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
) -> jbyteArray {
    respond(env, |_env| materialize(handle as u32))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_parseRender(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    input: JByteArray<'_>,
    flags: jint,
    options: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| {
        parse_render(&bytes(env, input)?, flags as u32, &bytes(env, options)?)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_compile(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
    options: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| compile(handle as u32, &bytes(env, options)?))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_applyCompile(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
    input: JByteArray<'_>,
    options: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| {
        apply_compile(handle as u32, &bytes(env, input)?, &bytes(env, options)?)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_relation(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
    input: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| relation(handle as u32, &bytes(env, input)?))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_textContent(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
    input: JByteArray<'_>,
) -> jbyteArray {
    respond(env, |env| text_content(handle as u32, &bytes(env, input)?))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_frontmatter(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    handle: jint,
) -> jbyteArray {
    respond(env, |_env| frontmatter(handle as u32))
}
