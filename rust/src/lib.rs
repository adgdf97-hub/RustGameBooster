//! Rust Game Booster engine. No root, no hidden APIs: only files a normal app may read.
pub mod cpu;
pub mod engine;
pub mod fps;
pub mod mem;
pub mod thermal;
mod jni_api;

use engine::{Engine, Paths};
use std::sync::{Mutex, MutexGuard, OnceLock};

static ENGINE: OnceLock<Mutex<Engine>> = OnceLock::new();

fn lock() -> MutexGuard<'static, Engine> {
    ENGINE
        .get_or_init(|| Mutex::new(Engine::default()))
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}

pub fn global_snapshot(now_ns: i64) -> String {
    lock().snapshot_json(now_ns, &Paths::default())
}
pub fn global_frame_tick(ts_ns: i64) {
    lock().fps.tick(ts_ns)
}
pub fn global_reset_fps() {
    lock().fps.reset()
}
