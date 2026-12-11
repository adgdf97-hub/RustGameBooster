package com.rustgamebooster

/** Bridge to the Rust engine (librgb_engine.so, armeabi-v7a). */
object NativeEngine {
    @Volatile
    var loaded: Boolean = false
        private set

    init {
        loaded = try {
            System.loadLibrary("rgb_engine")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    @JvmStatic private external fun nativeSnapshot(nowNs: Long): String?
    @JvmStatic private external fun nativeFrameTick(tsNs: Long)
    @JvmStatic private external fun nativeResetFps()
    @JvmStatic private external fun nativeVersion(): String?

    fun snapshot(): Snapshot? =
        if (!loaded) null else Snapshot.parse(runCatching { nativeSnapshot(System.nanoTime()) }.getOrNull())

    fun frameTick(tsNs: Long) {
        if (loaded) runCatching { nativeFrameTick(tsNs) }
    }

    fun resetFps() {
        if (loaded) runCatching { nativeResetFps() }
    }

    fun version(): String = if (!loaded) "unavailable" else runCatching { nativeVersion() }.getOrNull() ?: "?"
}
