//! The renderer's session, for `RenderNative`, whose generated entry points call the functions
//! here and in the other render_* modules. Kotlin's `KeyboardRenderer` holds it as a handle and
//! calls under its own lock; each call runs on the session through [`session`].
use crate::{
    handle,
    jni::{Env, Result, illegal},
};
use jni_sys::jobject;
use keys::{Bounds, Rect};
use render::{
    scene::{Key, Popup, Scene},
    touch::Touch,
};
use std::sync::Mutex;

#[derive(Debug, Default)]
pub struct Session {
    pub(crate) scene: Scene,
    pub(crate) settings: Option<render::settings_ui::App>,
    pub(crate) text: Option<render::text::Text>,
    pub(crate) touch: Touch,
    pub(crate) semantics: render::accessibility::Semantics,
    /// What the accessibility tree last sent Android, so a refresh sends only its changes.
    pub(crate) sent: render::accessibility_changes::Sent,
    /// What the keyboard has said of its mode and Shift, read by its status node.
    pub(crate) status: render::accessibility_status::Status,
    pub(crate) fonts: render::text::Fonts,
    pub(crate) bitmap: Option<render::raster::Raster>,
    pub(crate) touch_time: i64,
    pub(crate) theme: Option<render::theme::Theme>,
    pub(crate) mode: String,
    pub(crate) shift: String,
    types: Vec<String>,
    popup_codes: Vec<i32>,
    #[cfg(target_os = "android")]
    worker: Option<crate::render_window::Worker>,
}

fn rectangle(a: &[f32]) -> Rect {
    Rect {
        left: a[0],
        top: a[1],
        right: a[2],
        bottom: a[3],
    }
}

/// A new renderer with the base fonts at `paths`, and the platform's fallback faces: the face
/// `faces[i]` of the file `fallback_paths[i]` for the script `scripts[i]`, in preference order.
pub fn create(
    paths: &[Vec<u16>],
    fallback_paths: &[Vec<u16>],
    faces: &[i32],
    scripts: &[Vec<u16>],
) -> Result<i64> {
    #[cfg(target_os = "android")]
    crate::render_profile::heap(0, 0, 0);
    let mut base = Vec::new();
    for path in paths {
        let path = String::from_utf16(path).map_err(|_| illegal("invalid font path"))?;
        base.push(render::text::FontBlob::from(
            std::fs::read(path).map_err(|_| illegal("could not read system font"))?,
        ));
    }
    #[cfg(target_os = "android")]
    crate::render_profile::heap(1, base.iter().map(|f| f.len()).sum(), 0);
    let fallbacks = crate::render_fonts::fallbacks(fallback_paths, faces, scripts)?;
    let fonts = render::text::Fonts { base, fallbacks };
    Ok(handle::into_handle(Mutex::new(Session {
        text: Some(render::text::Text::shared(fonts.clone())),
        fonts,
        ..Session::default()
    })))
}

/// Draws with the platform's fallback faces `faces[i]` of `paths[i]` for `scripts[i]` from now on,
/// in place of those it was made with, and draws what it showed again with them. A renderer made
/// while only some scripts' faces were known gets the rest this way (E73). A closed renderer
/// ignores them: the faces come from another thread, which may find it closed.
pub fn fallbacks(
    native: i64,
    paths: &[Vec<u16>],
    faces: &[i32],
    scripts: &[Vec<u16>],
) -> Result<()> {
    if native == 0 {
        return Ok(());
    }
    let fallbacks = crate::render_fonts::fallbacks(paths, faces, scripts)?;
    session(native, |s| {
        s.fonts.fallbacks = fallbacks;
        s.text = Some(render::text::Text::shared(s.fonts.clone()));
        // The chrome's raster is made again, with them, when it next draws.
        s.bitmap = None;
        #[cfg(target_os = "android")]
        if let Some(worker) = &s.worker {
            worker.fonts(s.fonts.clone());
        }
        Ok(())
    })
}

/// Runs `body` on the renderer behind `native`, locked; a closed renderer throws.
pub(crate) fn session<R>(native: i64, body: impl FnOnce(&mut Session) -> Result<R>) -> Result<R> {
    // SAFETY: the synchronized Kotlin wrapper holds the renderer while it calls, and frees it
    // only on close, under the same lock, leaving 0.
    body(&mut *unsafe { handle::locked::<Session>(native, "renderer")? })
}

pub fn theme(
    native: i64,
    json: &[u16],
    names: &[Vec<u16>],
    colors: &[i32],
    scale: &[f32],
    fonts: &[Vec<u16>],
) -> Result<()> {
    session(native, |s| {
        let json = String::from_utf16(json).map_err(|_| illegal("invalid stylesheet UTF-16"))?;
        let names = texts(names);
        let mut theme = crate::render_theme::theme(&json, &names, colors, scale)?;
        theme.load_fonts(&crate::render_theme::font_files(&texts(fonts))?);
        s.theme = Some(theme);
        Ok(())
    })
}

pub fn update(
    native: i64,
    dimensions: &[f32],
    metadata: &[Vec<u16>],
    candidate_flags: &[i32],
    geometry: &[f32],
    labels: &[Vec<u16>],
    candidates: &[Vec<u16>],
) -> Result<()> {
    session(native, |session| {
        let d = dimensions;
        let meta = texts(metadata);
        let flags = candidate_flags;
        let g = geometry;
        let labels = texts(labels);
        let candidates = texts(candidates);
        if ![3, 5, 6].contains(&d.len())
            || d.iter().any(|v| !v.is_finite())
            || !(1.0..=8192.0).contains(&d[0])
            || !(1.0..=8192.0).contains(&d[1])
            || d[2] < 0.0
            || d[2] >= d[1]
            || !g.len().is_multiple_of(10)
            || g.iter().any(|v| !v.is_finite())
        {
            return Err(illegal("invalid scene dimensions"));
        }
        let count = g.len() / 10;
        if labels.len() != count * 3 || meta.len() != 2 + count || flags.len() != candidates.len() {
            return Err(illegal("invalid key scene arrays"));
        }
        let keys = g
            .as_chunks::<10>()
            .0
            .iter()
            .enumerate()
            .map(|(i, g)| Key {
                code: g[9] as i32,
                bounds: Bounds {
                    touch: rectangle(g),
                    visible: rectangle(&g[4..]),
                },
                label: labels[i * 3].clone(),
                hint: labels[i * 3 + 1].clone(),
                icon: icon(&labels[i * 3 + 2]),
                enabled: g[8] != 0.0,
                styles: Default::default(),
                hints: Default::default(),
            })
            .collect();
        if d.len() >= 5 {
            session.scene.desired_key = [d[3], d[4]];
        }
        if session.scene.width != d[0] as u16 || session.scene.height != d[1] as u16 {
            session.bitmap = None;
        }
        session.scene.keyboard_height = if d.len() == 6 { d[5] } else { d[1] - d[2] };
        session.scene.width = d[0] as u16;
        session.scene.height = d[1] as u16;
        session.scene.strip = d[2];
        session.scene.keys = keys;
        session.scene.candidates = candidates;
        session.mode = meta[0].clone();
        session.shift = meta[1].clone();
        session.types = meta[2..].to_vec();
        let theme = session
            .theme
            .as_mut()
            .ok_or_else(|| illegal("renderer theme not set"))?;
        theme.apply(
            &mut session.scene,
            &session.mode,
            &session.shift,
            &session.types,
            flags,
        );
        render::smartbar_scene::Smartbar::prepare(
            &mut session.scene,
            theme,
            &render::theme::Request {
                element: String::new(),
                mode: session.mode.clone(),
                shift: session.shift.clone(),
                code: 0,
                key_type: String::new(),
                selector: 0,
                auto_commit: false,
                popup_source: None,
            },
            session
                .text
                .as_mut()
                .ok_or_else(|| illegal("missing system fonts"))?,
            flags,
        );
        let popup = session.scene.popup.as_ref().map(|p| p.key);
        if let Some(request) = popup.and_then(|key| session.key_request(key)) {
            let theme = session.theme.as_mut().expect("theme checked above");
            theme.popup_styles(&mut session.scene, &request, &session.popup_codes);
        }
        session.style_bubble(true);
        Ok(())
    })
}

impl Session {
    /// The theme's request for key `index`: its code and type, in the keyboard's mode and shift.
    fn key_request(&self, index: usize) -> Option<render::theme::Request> {
        Some(render::theme::Request {
            element: String::new(),
            mode: self.mode.clone(),
            shift: self.shift.clone(),
            code: self.scene.keys.get(index)?.code,
            key_type: self.types.get(index)?.clone(),
            selector: 0,
            auto_commit: false,
            popup_source: None,
        })
    }

    /// Styles the bubble a press has just opened, or, `again`, the one held while the theme or
    /// the keys changed, as its key's long-press popup box. The dots show where the key has
    /// long-press choices, as the accessibility configuration was told.
    pub(crate) fn style_bubble(&mut self, again: bool) {
        let Some(key) = self.scene.bubble.as_ref().map(|b| b.key) else {
            return;
        };
        let styled = self
            .scene
            .bubble
            .as_ref()
            .is_some_and(|b| b.style.is_some());
        let Some(request) = self.key_request(key).filter(|_| again || !styled) else {
            return;
        };
        let choices = self.semantics.popup_keys.get(key) == Some(&true);
        if let Some(theme) = self.theme.as_mut() {
            theme.bubble(&mut self.scene, &request, choices);
        }
    }
}

/// The drawn icon of a key token as Kotlin wrote it (`"-5"`), "" for none or for no number.
pub(crate) fn icon(token: &str) -> String {
    icons::key_path(token.parse().unwrap_or(0)).to_owned()
}

/// `texts` as Rust strings, invalid UTF-16 shown as replacement glyphs, as `strings` reads them.
pub(crate) fn texts(texts: &[Vec<u16>]) -> Vec<String> {
    texts
        .iter()
        .map(|text| String::from_utf16_lossy(text))
        .collect()
}

/// A string array as Rust strings, as [`texts`], for the JVM test probes, which read their own.
#[cfg(not(target_os = "android"))]
pub(crate) fn strings(env: &Env, array: jni_sys::jobjectArray) -> Result<Vec<String>> {
    env.read_strings(array, "strings")?
        .into_iter()
        .map(|s| {
            // Display invalid UTF-16 as replacement glyphs; the Kotlin KeyData used for
            // committing text is untouched, as it is for Compose's text rendering.
            Ok(String::from_utf16_lossy(
                &s.ok_or_else(|| illegal("null scene string"))?,
            ))
        })
        .collect()
}

pub fn popup(native: i64, key: i32, labels: &[Vec<u16>], codes: &[i32]) -> Result<()> {
    session(native, |s| {
        let labels = texts(labels);
        if codes.len() != labels.len() {
            return Err(illegal("popup code count"));
        }
        if key < 0 || key as usize >= s.scene.keys.len() || labels.is_empty() {
            return Err(illegal("invalid popup"));
        }
        let request = s
            .key_request(key as usize)
            .ok_or_else(|| illegal("invalid popup"))?;
        s.theme
            .as_mut()
            .ok_or_else(|| illegal("renderer theme not set"))?
            .popup_styles(&mut s.scene, &request, codes);
        s.popup_codes = codes.to_vec();
        s.scene.popup_geometry = None;
        s.scene.popup = Some(Popup {
            key: key as usize,
            labels,
            selected: 0,
        });
        Ok(())
    })
}

/// Draws to `surface`, an Android `Surface`, from a worker thread, which owns the native window
/// it acquires, in buffers the scene's size. Attached again to the same surface, after a resize,
/// the worker resizes its buffers and goes on (E72, docs/cold-start-blank.md).
pub fn attach(
    env: &Env,
    native: i64,
    surface: jobject,
    hybrid: bool,
    timeline: bool,
) -> Result<()> {
    session(native, |s| {
        #[cfg(target_os = "android")]
        {
            let size = (s.scene.width, s.scene.buffer_height());
            if let Some(worker) = &s.worker
                && worker.resized(env.raw(), surface, size, (hybrid, timeline))?
            {
                return Ok(());
            }
            s.worker.take();
            s.worker = Some(crate::render_window::Worker::new(
                env.raw(),
                surface,
                s.fonts.clone(),
                size.0,
                size.1,
                hybrid,
                timeline,
            )?);
        }
        #[cfg(not(target_os = "android"))]
        {
            let _ = (env, s.fonts.base.len(), surface, hybrid, timeline);
        }
        Ok(())
    })
}

pub fn frame(native: i64, time: i64, vsync: i64) -> Result<bool> {
    session(native, |s| {
        s.prepare_panel();
        let mut animating = s.touch.animate(&mut s.scene, time);
        if let Some(g) = s.scene.panel.as_mut().and_then(|p| p.gif.as_mut())
            && (g.status == 0 || g.sending.is_some())
        {
            g.phase = (time % 1_332_000_000) as f32 / 1_332_000_000.0;
            animating = true;
        }
        if let Some(bar) = &mut s.scene.smartbar
            && bar.actions.iter().any(|a| a.warming)
        {
            bar.phase = (time % 900_000_000) as f32 / 900_000_000.0;
        }
        #[cfg(target_os = "android")]
        if let Some(worker) = &s.worker {
            worker.submit(s.scene.clone(), s.touch_time, time, vsync);
        }
        #[cfg(not(target_os = "android"))]
        {
            let _ = (s, time, vsync);
        }
        Ok(animating)
    })
}

pub fn detach(native: i64) -> Result<()> {
    session(native, |s| {
        #[cfg(target_os = "android")]
        s.worker.take();
        s.touch.cancel(&mut s.scene);
        Ok(())
    })
}

pub fn close(native: i64) -> Result<()> {
    // SAFETY: the synchronized wrapper frees its handle once, then sets it to zero.
    unsafe { handle::free::<Mutex<Session>>(native) };
    Ok(())
}

/// The rows the keyboard's surface keeps above the scene for popups laid out for `landscape`
/// (`render::popup_scene::headroom`), kept in the scene with the orientation that popups and
/// press bubbles are laid out for. The surface then draws the scene that far
/// down. Kotlin calls it after each update and makes its surface as much taller.
pub fn headroom(native: i64, landscape: bool) -> Result<i32> {
    session(native, |s| {
        s.scene.headroom = render::popup_scene::headroom(&s.scene, landscape);
        s.scene.landscape = landscape;
        Ok(i32::from(s.scene.headroom))
    })
}

pub fn popup_grid(native: i64, prioritized: i32, landscape: bool) -> Result<()> {
    session(native, |s| {
        let order = render::popup_scene::configure(&mut s.scene, prioritized, landscape)
            .ok_or_else(|| illegal("invalid popup grid"))?;
        if let Some(text) = &mut s.text {
            render::popup_scene::grow(&mut s.scene, text);
        }
        s.popup_codes = order.iter().map(|&i| s.popup_codes[i]).collect();
        Ok(())
    })
}
