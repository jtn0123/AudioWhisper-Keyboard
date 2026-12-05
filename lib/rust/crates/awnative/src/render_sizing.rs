//! Which scene the keyboard's render thread draws while the scene and its buffers can differ in
//! size (E72, docs/cold-start-blank.md).
//!
//! The buffers are the size the view's surface had when the worker was attached, or when
//! `surfaceChanged` last resized them. The scene can grow first: on a cold start the keys, and
//! with them the popups' headroom, come after the first surface is made, so the scene is taller
//! than its buffers until the layout makes the surface taller too. A frame of the wrong size
//! cannot be posted (`Window::post`), and the surface's queue would drop it if it were, so such a
//! scene is held, undrawn, and drawn as soon as the buffers are its size. The render thread used
//! to draw it, fail to post it and end; the view then made a second worker. Kept pure so the host
//! can test it.

/// A width and a height in pixels.
pub(crate) type Size = (u16, u16);

/// The render thread's buffer size and the scene it holds until its buffers fit it.
#[derive(Debug)]
pub(crate) struct Sizing<S> {
    buffers: Size,
    held: Option<(S, Size)>,
}

impl<S> Sizing<S> {
    pub(crate) fn new(buffers: Size) -> Self {
        Self {
            buffers,
            held: None,
        }
    }

    /// One wake of the render thread: the surface's new size if it was resized, and the newest
    /// scene, with its size, if one came. Returns the scene to draw now: the newest, or else the
    /// one held, when it is the buffers' size. A scene of another size is held instead, and any
    /// scene held before it is dropped, as the newest replaces it.
    pub(crate) fn wake(&mut self, resized: Option<Size>, newest: Option<(S, Size)>) -> Option<S> {
        if let Some(size) = resized {
            self.buffers = size;
        }
        let next = newest.or_else(|| self.held.take());
        self.held = None;
        match next {
            Some((scene, size)) if size == self.buffers => Some(scene),
            next => {
                self.held = next;
                None
            }
        }
    }
    /// As [`Sizing::wake`], when what was `drawn` last must be drawn again, as after the fonts
    /// change: it is, unless a newer scene came or one is held, which is drawn or held instead.
    pub(crate) fn redraw(
        &mut self,
        resized: Option<Size>,
        newest: Option<(S, Size)>,
        drawn: Option<(S, Size)>,
    ) -> Option<S> {
        let newest = newest.or_else(|| self.held.take()).or(drawn);
        self.wake(resized, newest)
    }
}

#[cfg(test)]
mod tests {
    use super::{Size, Sizing};
    use crate::render::{self, session};
    use crate::render_input::gestures;

    fn utf16(texts: &[&str]) -> Vec<Vec<u16>> {
        texts.iter().map(|t| t.encode_utf16().collect()).collect()
    }

    /// A renderer 100 wide with a keyboard 140 tall, whose desired key is 50 by 60.
    fn renderer() -> i64 {
        let native = render::create(&[], &[], &[], &[]).unwrap();
        let json = r#"{"$schema":"https://schemas.florisboard.org/snygg/v2/stylesheet"}"#;
        let json: Vec<u16> = json.encode_utf16().collect();
        render::theme(native, &json, &[], &[], &[1.0, 1.0, 1.0], &[]).unwrap();
        let values = [1., 32., 0., 0., 0., 0., 200., 32., 1900., 0., 0., 1.];
        gestures(native, &values, &utf16(&["NO_ACTION"; 9])).unwrap();
        native
    }

    /// The keyboard as Kotlin hands it over: with no keys, as before the layouts are read on a
    /// cold start, or with q above a.
    fn update(native: i64, keys: bool) {
        let (geometry, meta, labels): (&[f32], _, _) = if keys {
            (
                &[
                    0., 0., 50., 60., 0., 0., 50., 60., 1., 113., //
                    0., 60., 50., 120., 0., 60., 50., 120., 1., 97.,
                ],
                utf16(&["characters", "unshifted", "character", "character"]),
                utf16(&["q", "", "", "a", "", ""]),
            )
        } else {
            (&[], utf16(&["characters", "unshifted"]), Vec::new())
        };
        let size = [100., 140., 20., 50., 60.];
        render::update(native, &size, &meta, &[], geometry, &labels, &[]).unwrap();
    }

    /// The scene's size after an update, with the headroom Kotlin then asks for: what the worker
    /// makes its buffers when it is attached, and what the scene is when it is submitted.
    fn size(native: i64) -> Size {
        render::headroom(native, false).unwrap();
        session(native, |s| Ok((s.scene.width, s.scene.buffer_height()))).unwrap()
    }

    #[test]
    fn a_cold_starts_keys_are_held_until_the_surface_grows_then_drawn() {
        let native = renderer();
        update(native, false);
        let empty = size(native);
        update(native, true);
        let keys = size(native);
        render::close(native).unwrap();
        assert_eq!(empty, (100, 140), "no keys, no headroom");
        assert!(
            keys.0 == 100 && keys.1 > 140,
            "the keys' popups need headroom"
        );

        // Attached to the first surface, made for the scene without keys.
        let mut sizing = Sizing::new(empty);
        assert_eq!(sizing.wake(None, Some(("empty", empty))), Some("empty"));
        // The keys come and outgrow the buffers: nothing is drawn, so nothing fails to post.
        assert_eq!(sizing.wake(None, Some(("keys", keys))), None);
        // The layout grows the surface, and surfaceChanged resizes the same worker's buffers.
        assert_eq!(sizing.wake(Some(keys), None), Some("keys"));
        assert_eq!(sizing.wake(None, None), None, "drawn once");
    }

    #[test]
    fn a_newer_scene_that_comes_with_the_resize_is_drawn_in_the_held_ones_place() {
        let mut sizing = Sizing::new((100, 140));
        assert_eq!(sizing.wake(None, Some(("held", (100, 200)))), None);
        assert_eq!(
            sizing.wake(Some((100, 200)), Some(("newer", (100, 200)))),
            Some("newer")
        );
        assert_eq!(sizing.wake(None, None), None, "the held scene is dropped");
    }

    #[test]
    fn a_fitting_scene_drops_the_one_held_before_it() {
        let mut sizing = Sizing::new((100, 140));
        assert_eq!(sizing.wake(None, Some(("taller", (100, 200)))), None);
        assert_eq!(sizing.wake(None, Some(("fits", (100, 140)))), Some("fits"));
        // The surface grows after all: the scene it was growing for is no longer the newest.
        assert_eq!(sizing.wake(Some((100, 200)), None), None);
    }

    #[test]
    fn a_held_scene_waits_for_the_resize_that_fits_it() {
        let mut sizing = Sizing::new((100, 140));
        assert_eq!(sizing.wake(None, Some(("held", (100, 200)))), None);
        assert_eq!(sizing.wake(Some((100, 180)), None), None, "still too short");
        assert_eq!(sizing.wake(Some((100, 200)), None), Some("held"));
    }

    #[test]
    fn a_scene_is_held_whichever_way_it_differs() {
        for size in [(100, 120), (90, 140), (110, 140)] {
            let mut sizing = Sizing::new((100, 140));
            assert_eq!(sizing.wake(None, Some(("other", size))), None, "{size:?}");
            assert_eq!(sizing.wake(Some(size), None), Some("other"), "{size:?}");
        }
    }

    #[test]
    fn a_resize_with_nothing_held_draws_nothing() {
        let mut sizing = Sizing::<&str>::new((100, 140));
        assert_eq!(sizing.wake(Some((100, 200)), None), None);
        assert_eq!(sizing.wake(None, Some(("fits", (100, 200)))), Some("fits"));
    }
    /// E73: a keyboard given the rest of its fonts draws what it last drew again with them.
    #[test]
    fn what_was_drawn_is_drawn_again_when_nothing_newer_came() {
        let mut sizing = Sizing::new((100, 140));
        let drawn = Some(("drawn", (100, 140)));
        assert_eq!(sizing.redraw(None, None, drawn), Some("drawn"));
    }

    #[test]
    fn a_newer_scene_is_drawn_instead_of_what_was_drawn() {
        let mut sizing = Sizing::new((100, 140));
        let (newer, drawn) = (Some(("newer", (100, 140))), Some(("drawn", (100, 140))));
        assert_eq!(sizing.redraw(None, newer, drawn), Some("newer"));
        assert_eq!(sizing.wake(None, None), None, "what was drawn is not kept");
    }

    /// A scene held for a resize is newer than what was drawn: it stays held, and is drawn once
    /// the buffers fit it, rather than what was drawn taking its place.
    #[test]
    fn a_held_scene_is_not_replaced_by_what_was_drawn() {
        let mut sizing = Sizing::new((100, 140));
        assert_eq!(sizing.wake(None, Some(("held", (100, 200)))), None);
        assert_eq!(sizing.redraw(None, None, Some(("drawn", (100, 140)))), None);
        assert_eq!(sizing.wake(Some((100, 200)), None), Some("held"));
        let mut sizing = Sizing::new((100, 140));
        assert_eq!(sizing.wake(None, Some(("held", (100, 200)))), None);
        let drawn = Some(("drawn", (100, 140)));
        assert_eq!(sizing.redraw(Some((100, 200)), None, drawn), Some("held"));
    }

    #[test]
    fn with_nothing_drawn_a_redraw_is_a_wake() {
        let mut sizing = Sizing::<&str>::new((100, 140));
        assert_eq!(sizing.redraw(None, None, None), None);
        assert_eq!(
            sizing.redraw(None, Some(("fits", (100, 140))), None),
            Some("fits")
        );
    }
}
