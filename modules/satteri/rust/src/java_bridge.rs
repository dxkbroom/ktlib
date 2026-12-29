use crate::arena_dispatch;
use jni::{
    JNIEnv,
    objects::{JByteArray, JClass},
    sys::{jbyteArray, jint},
};
use std::{panic::catch_unwind, ptr};

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_satteri_internal_NativeSatteri_arenaOp(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    op: jint,
    handle: jint,
    input: JByteArray<'_>,
) -> jbyteArray {
    let result = (|| -> Result<jbyteArray, String> {
        let input = env.convert_byte_array(input).map_err(|e| e.to_string())?;
        let output = catch_unwind(|| arena_dispatch(op as u32, handle as u32, &input))
            .unwrap_or_else(|_| Err("Satteri arena operation panicked".into()))?;
        env.byte_array_from_slice(&output)
            .map(|array| array.into_raw())
            .map_err(|e| e.to_string())
    })();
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
