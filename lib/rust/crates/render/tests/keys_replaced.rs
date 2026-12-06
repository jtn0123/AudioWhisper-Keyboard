//! A keyboard replaced under the fingers (decided 2026-12-06, docs/keyboard-replaced-touch.md):
//! a finger on a key the new keyboard still has goes on with it at its new index, and its press,
//! its long-press popup and its press bubble follow it there; a finger on a key that is gone is
//! let go of, and takes them away. `keys_replaced` runs before the new keys' scene update, as
//! the native session's does.
use keys::{Bounds, Rect};
use render::{
    gesture_config::GestureConfig,
    press_bubble::mark,
    protocol::*,
    scene::{Key, Popup, Scene},
    touch::{Action, Motion, Touch},
};

/// A row of letter keys, `codes`, each 100 square under a strip 20 tall and showing a bubble.
fn scene(codes: &[i32]) -> Scene {
    let keys = codes
        .iter()
        .enumerate()
        .map(|(i, &code)| {
            let touch = Rect {
                left: i as f32 * 100.0,
                right: (i + 1) as f32 * 100.0,
                top: 0.0,
                bottom: 100.0,
            };
            Key {
                code,
                bounds: Bounds {
                    touch,
                    visible: touch,
                },
                label: String::new(),
                hint: String::new(),
                icon: String::new(),
                styles: Default::default(),
                hints: Default::default(),
                enabled: true,
            }
        })
        .collect();
    let mut scene = Scene {
        width: 100 * codes.len() as u16,
        height: 120,
        strip: 20.0,
        keyboard_height: 100.0,
        desired_key: [100.0, 100.0],
        keys,
        ..Scene::default()
    };
    mark(
        &mut scene,
        "characters",
        &vec!["character".into(); codes.len()],
    );
    scene
}

/// No swipe actions, glide off, the press bubble on.
fn touch() -> Touch {
    let values = [1., 32., 0., 0., 0., 1., 200., 32., 1900., 0., 0., 1.];
    let mut touch = Touch::default();
    touch.configure(GestureConfig::decode(&values, vec!["NO_ACTION".into(); 9]).unwrap());
    touch
}

/// Finger 0's `action` at `x`, in the keys' middle row, `at` ms after it went down.
fn finger(touch: &mut Touch, scene: &mut Scene, action: i32, at: i64, x: f32) -> Vec<Action> {
    let motion = Motion {
        action,
        index: 0,
        ids: vec![0],
        times: vec![0, at * 1_000_000],
        coords: vec![x, 70.0],
    };
    touch.event(scene, &motion)
}

/// Finger 0 holds b, the middle of a, b and c, with its long-press popup open as Kotlin opens it.
fn holding_b() -> (Touch, Scene) {
    let (mut touch, mut scene) = (touch(), scene(&[97, 98, 99]));
    finger(&mut touch, &mut scene, 0, 0, 150.0);
    assert_eq!(
        (scene.pressed.clone(), scene.bubble.as_ref().map(|b| b.key)),
        (vec![1], Some(1))
    );
    scene.popup = Some(Popup {
        key: 1,
        labels: vec!["b".into()],
        selected: 0,
    });
    (touch, scene)
}

/// Replaces the keys with `codes`, old key `i` at `kept[i]`: the actions that makes.
fn replace(touch: &mut Touch, scene: &mut Scene, codes: &[i32], kept: &[i32]) -> Vec<Action> {
    let actions = touch.keys_replaced(scene, kept);
    scene.keys = self::scene(codes).keys;
    actions
}

#[test]
fn a_kept_keys_press_popup_and_bubble_follow_it_to_its_new_index() {
    let (mut touch, mut scene) = holding_b();
    assert_eq!(
        replace(&mut touch, &mut scene, &[98, 97, 99], &[1, 0, 2]),
        vec![]
    );
    assert_eq!(scene.pressed, vec![0]);
    assert_eq!(scene.popup.as_ref().map(|p| p.key), Some(0));
    assert_eq!(scene.bubble.as_ref().map(|b| b.key), Some(0));
    // The lift chooses from the popup, which is still b's.
    let lift = finger(&mut touch, &mut scene, 1, 16, 150.0);
    assert!(lift.iter().any(|a| a.0 == POPUP_SELECT), "{lift:?}");
}

#[test]
fn a_gone_keys_finger_is_let_go_of_and_takes_its_press_popup_and_bubble_away() {
    let (mut touch, mut scene) = holding_b();
    let actions = replace(&mut touch, &mut scene, &[97, 120, 99], &[0, -1, 2]);
    // The cancel names b's old index, which Kotlin still reads on the old keys.
    assert_eq!(actions, vec![Action(KEY_CANCEL, 1, 0)]);
    assert!(scene.pressed.is_empty() && scene.popup.is_none() && scene.bubble.is_none());
    // Its touch has ended: neither a slide onto a key nor the lift does anything.
    let after = [
        finger(&mut touch, &mut scene, 2, 16, 50.0),
        finger(&mut touch, &mut scene, 1, 32, 50.0),
    ];
    assert_eq!(after, [vec![], vec![]]);
}
