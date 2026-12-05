//! The Android native window a render thread draws to: acquiring it from a `Surface`, sizing its
//! buffers, and copying a frame's damage into one and posting it. `render_window` runs the thread
//! that owns it. No window pointer escapes its render thread after acquisition.
use crate::jni::{Result, illegal};
use crate::render_sizing::Size;
use crate::render_window::{log, monotonic_ns, profile_enabled};
use crate::surface_bounds::Rect as ARect;
use jni_sys::{JNIEnv, jobject};
use keys::Rect;
use render::scene::Scene;
use std::ffi::c_void;
use std::sync::atomic::{AtomicU32, AtomicU64, Ordering};

#[repr(C)]
struct Buffer {
    width: i32,
    height: i32,
    stride: i32,
    format: i32,
    bits: *mut c_void,
    reserved: [u32; 6],
}

#[link(name = "android")]
unsafe extern "C" {
    fn ANativeWindow_fromSurface(env: *mut JNIEnv, surface: jobject) -> *mut c_void;
    fn ANativeWindow_release(window: *mut c_void);
    fn ANativeWindow_setBuffersGeometry(
        window: *mut c_void,
        width: i32,
        height: i32,
        format: i32,
    ) -> i32;
    fn ANativeWindow_lock(window: *mut c_void, buffer: *mut Buffer, dirty: *mut ARect) -> i32;
    fn ANativeWindow_unlockAndPost(window: *mut c_void) -> i32;
}

/// An acquired native window, released when dropped.
#[derive(Debug)]
pub(crate) struct Window {
    pub(crate) raw: usize,
    pub(crate) generation: u64,
}
static NEXT_GENERATION: AtomicU64 = AtomicU64::new(1);
static LIVE_WINDOWS: AtomicU32 = AtomicU32::new(0);
impl Drop for Window {
    fn drop(&mut self) {
        // SAFETY: fromSurface acquired this non-null reference; only this owner releases it, after all posts finish.
        unsafe {
            ANativeWindow_release(self.raw as *mut c_void);
        }
        let live = LIVE_WINDOWS.fetch_sub(1, Ordering::Relaxed) - 1;
        log(&format!(
            "window released generation={} live={live}",
            self.generation
        ));
    }
}

/// `surface`'s native window, as the value [`Window::raw`] holds, without keeping it: it is
/// acquired and released at once, to know a window again.
pub(crate) fn identity(env: *mut JNIEnv, surface: jobject) -> Result<usize> {
    // SAFETY: JNI Surface is a live local reference; fromSurface acquires an independent native reference.
    let window = unsafe { ANativeWindow_fromSurface(env, surface) };
    if window.is_null() {
        return Err(illegal("could not acquire surface"));
    }
    // SAFETY: the reference fromSurface just acquired; whoever compares holds its own.
    unsafe { ANativeWindow_release(window) };
    Ok(window as usize)
}

/// The damage as whole buffer pixels, clipped to the buffer (`Scene::buffer_pixels`).
pub(crate) fn dirty(scene: &Scene, damage: Rect) -> ARect {
    let r = scene.buffer_pixels(damage);
    ARect {
        left: r.left as i32,
        top: r.top as i32,
        right: r.right as i32,
        bottom: r.bottom as i32,
    }
}

impl Window {
    /// Acquires `surface`'s native window.
    pub(crate) fn acquire(env: *mut JNIEnv, surface: jobject) -> Result<Self> {
        // SAFETY: JNI Surface is a live local reference; fromSurface acquires an independent native reference.
        let window = unsafe { ANativeWindow_fromSurface(env, surface) };
        if window.is_null() {
            return Err(illegal("could not acquire surface"));
        }
        let generation = NEXT_GENERATION.fetch_add(1, Ordering::Relaxed);
        let window = Self {
            raw: window as usize,
            generation,
        };
        let live = LIVE_WINDOWS.fetch_add(1, Ordering::Relaxed) + 1;
        log(&format!(
            "window acquired generation={generation} live={live}"
        ));
        Ok(window)
    }

    /// Makes the buffers `size`, RGBA_8888 (format 1); false if the platform refuses.
    pub(crate) fn configure(&self, (width, height): Size) -> bool {
        // SAFETY: the window is live; only its owner, before its thread starts or on it, calls this.
        unsafe {
            ANativeWindow_setBuffersGeometry(
                self.raw as *mut c_void,
                width.into(),
                height.into(),
                1,
            ) == 0
        }
    }

    pub(crate) fn post(&self, scene: &Scene, pixels: &[u8], damage: Rect) -> bool {
        let window = self.raw as *mut c_void;
        let mut dirty = dirty(scene, damage);
        let mut buffer = Buffer {
            width: 0,
            height: 0,
            stride: 0,
            format: 0,
            bits: std::ptr::null_mut(),
            reserved: [0; 6],
        };
        let lock_start = monotonic_ns();
        // SAFETY: the owned window is live; NDK writes these initialized stack values and returns an exclusively locked buffer.
        if unsafe { ANativeWindow_lock(window, &mut buffer, &mut dirty) } != 0 {
            return false;
        }
        let locked = monotonic_ns();
        let valid = buffer.width == scene.width as i32
            && buffer.height == i32::from(scene.buffer_height())
            && buffer.stride >= buffer.width
            && buffer.format == 1
            && !buffer.bits.is_null();
        if valid {
            let left = dirty.left.clamp(0, buffer.width) as usize;
            let right = dirty.right.clamp(left as i32, buffer.width) as usize;
            for y in dirty.top.clamp(0, buffer.height)..dirty.bottom.clamp(0, buffer.height) {
                let source = (y as usize * scene.width as usize + left) * 4;
                let destination = (y as usize * buffer.stride as usize + left) * 4;
                // SAFETY: both rows are within validated sizes; NDK owns a buffer of stride*height RGBA pixels until unlock.
                unsafe {
                    std::ptr::copy_nonoverlapping(
                        pixels.as_ptr().add(source),
                        buffer.bits.cast::<u8>().add(destination),
                        (right - left) * 4,
                    );
                }
            }
        }
        let copied = monotonic_ns();
        // SAFETY: exactly one unlock for the successful lock above, even on unexpected dimensions/format.
        let posted = unsafe { ANativeWindow_unlockAndPost(window) } == 0;
        if profile_enabled() {
            log(&format!(
                "buffer lock_ns={} copy_ns={} unlock_ns={}",
                locked - lock_start,
                copied - locked,
                monotonic_ns() - copied
            ));
        }
        valid && posted
    }
}
