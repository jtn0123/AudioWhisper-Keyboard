//! The licence screen loaded and drawn at 240 by 640 px, and the touches, long presses and
//! selection reads its tests share.
use render::{settings_ui::Action, touch::Motion};
pub use render::{
    settings_ui::{
        App,
        project_licence::{ASSET, ERROR_KEY, ROUTE, SCROLL_ID, TEXT_ID},
    },
    text::Text,
};
pub use wire::settings_ui::text::{effect, outcome, selection};

pub const LICENCE: &str =
    include_str!("../../../../../../app/src/main/assets/license/project_license.txt");
pub const FRAME: i64 = 16_666_667;
const LONG_PRESS: i64 = 400_000_000;

pub fn roboto() -> Text {
    Text::new([
        include_bytes!("../../../../../../fastlane/staging/fonts/Roboto-Light.ttf").to_vec(),
    ])
}
/// The screen at 240 by 640 px, density 1, with the licence loaded and drawn.
pub fn screen() -> (App, Text) {
    let mut a = App {
        config: [240.0, 640.0, 1.0, 1.0],
        ..App::default()
    };
    a.strings.insert(
        ERROR_KEY.into(),
        "Error: Failed to load license text.\n-> Reason: {error_message}".into(),
    );
    a.navigate("settings/about");
    a.navigate(ROUTE);
    let mut text = roboto();
    a.scene(&mut text);
    a.set_asset(&[ASSET.into(), outcome::OK.into(), LICENCE.into()])
        .unwrap();
    a.scene(&mut text);
    a.effects.clear();
    (a, text)
}
pub fn touch(a: &mut App, action: i32, t: i64, x: f32, y: f32) {
    a.motion(&Motion {
        action,
        index: 0,
        ids: vec![0],
        times: vec![0, t],
        coords: vec![x, y],
    });
}
/// A finger point inside the word at `bytes`: its middle, a little above its line's bottom.
pub fn inside(a: &App, start: usize, end: usize) -> (f32, f32) {
    let (left, y) = a.project_point(start).unwrap();
    let (right, _) = a.project_point(end).unwrap();
    ((left + right) / 2.0, y - 3.0)
}
/// Holds a finger at (`x`, `y`) past the long press timeout, frames running, and returns the
/// time it got to.
pub fn hold(a: &mut App, text: &mut Text, x: f32, y: f32) -> i64 {
    let t = 10 * LONG_PRESS;
    touch(a, 0, t, x, y);
    a.scene(text);
    assert!(a.animating(), "the pending long press asks for frames");
    let mut now = t;
    while now < t + LONG_PRESS + FRAME {
        now += FRAME;
        a.tick(now);
        a.scene(text);
    }
    now
}
pub fn selected(a: &App) -> Option<&str> {
    let (anchor, focus) = a.project_licence.selection?;
    LICENCE.get(anchor.min(focus)..anchor.max(focus))
}
pub fn handle(a: &App, start: bool) -> Option<(f32, f32)> {
    a.controls
        .iter()
        .find(|c| c.action == Action::SelectionHandle(start))
        .map(|c| {
            (
                (c.bounds.left + c.bounds.right) / 2.0,
                (c.bounds.top + c.bounds.bottom) / 2.0,
            )
        })
}
pub fn selection_op(a: &mut App, p: &[&str]) -> Result<(), &'static str> {
    a.text_selection(&p.iter().map(|s| s.to_string()).collect::<Vec<_>>())
}
