use jni::objects::JClass;
use jni::sys::{jlong, jstring};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

fn to_jstring(env: &mut JNIEnv, s: &str) -> jstring {
    match env.new_string(s) {
        Ok(j) => j.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_rustgamebooster_NativeEngine_nativeSnapshot(mut env: JNIEnv, _c: JClass, now_ns: jlong) -> jstring {
    let json = catch_unwind(AssertUnwindSafe(|| crate::global_snapshot(now_ns)))
        .unwrap_or_else(|_| "{\"error\":\"panic\"}".to_string());
    to_jstring(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_rustgamebooster_NativeEngine_nativeFrameTick(_env: JNIEnv, _c: JClass, ts_ns: jlong) {
    let _ = catch_unwind(AssertUnwindSafe(|| crate::global_frame_tick(ts_ns)));
}

#[no_mangle]
pub extern "system" fn Java_com_rustgamebooster_NativeEngine_nativeResetFps(_env: JNIEnv, _c: JClass) {
    let _ = catch_unwind(AssertUnwindSafe(|| crate::global_reset_fps()));
}

#[no_mangle]
pub extern "system" fn Java_com_rustgamebooster_NativeEngine_nativeVersion(mut env: JNIEnv, _c: JClass) -> jstring {
    to_jstring(&mut env, env!("CARGO_PKG_VERSION"))
}
