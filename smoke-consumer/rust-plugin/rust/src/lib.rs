/// The square of a signed integer, or -1 on overflow.
/// The sentinel cannot collide with a successful square.
#[unsafe(no_mangle)]
pub extern "C" fn checked_square(value: i32) -> i32 {
    value.checked_mul(value).unwrap_or(-1)
}

// This primitive-only JNI signature does not need to dereference JNIEnv.
#[cfg(feature = "jni")]
#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dxkbroom_rustfixture_internal_NativeMath_square(
    _env: *mut std::ffi::c_void,
    _class: *mut std::ffi::c_void,
    value: i32,
) -> i32 {
    checked_square(value)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn boundary_cases() {
        assert_eq!(checked_square(-12), 144);
        assert_eq!(checked_square(46_340), 2_147_395_600);
        assert_eq!(checked_square(46_341), -1);
        assert_eq!(checked_square(i32::MIN), -1);
    }
}
