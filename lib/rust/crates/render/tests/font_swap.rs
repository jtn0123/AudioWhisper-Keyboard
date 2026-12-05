//! E73: a keyboard made before the platform has answered for every script draws with the faces of
//! its subtypes' scripts, then is given the rest. From then on it draws as one made with them all.
use keys::Bounds;
use render::{
    panels::rect,
    raster::Raster,
    scene::{Key, Scene},
    style::Style,
    text::{Fallback, FontBlob, Fonts},
};

const ROBOTO: &[u8] = include_bytes!("../../../../../fastlane/staging/fonts/Roboto-Light.ttf");
const ARABIC: &[u8] = include_bytes!("fixtures/noto-naskh-arabic-ui-subset.ttf");

fn fonts(arabic: bool) -> Fonts {
    Fonts {
        base: vec![FontBlob::from(ROBOTO.to_vec())],
        fallbacks: arabic
            .then(|| Fallback {
                font: FontBlob::from(ARABIC.to_vec()),
                index: 0,
                script: *b"Arab",
            })
            .into_iter()
            .collect(),
    }
}

/// One key labelled in Arabic, which Roboto does not draw.
fn scene() -> Scene {
    let bounds = rect(0.0, 0.0, 200.0, 80.0);
    let style = Style {
        background: 0xffffffff,
        foreground: 0xff000000,
        size: 40.0,
        ..Default::default()
    };
    Scene {
        width: 200,
        height: 80,
        keyboard_height: 80.0,
        background: 0xffffffff,
        keys: vec![Key {
            code: 1593,
            bounds: Bounds {
                touch: bounds,
                visible: bounds,
            },
            label: "العربية".into(),
            hint: String::new(),
            icon: String::new(),
            styles: [style.clone(), style],
            hints: Default::default(),
            enabled: true,
        }],
        ..Default::default()
    }
}

fn drawn(raster: &mut Raster) -> Vec<u8> {
    raster.draw(&scene(), rect(0.0, 0.0, 200.0, 80.0)).unwrap();
    raster.pixels().to_vec()
}

#[test]
fn a_keyboard_given_the_rest_of_its_fonts_draws_as_one_made_with_them() {
    let whole = drawn(&mut Raster::shared(200, 80, fonts(true)));
    let mut given = Raster::shared(200, 80, fonts(false));
    let before = drawn(&mut given);
    assert_ne!(before, whole, "the Arabic face changes the label");
    given.set_fonts(fonts(true));
    assert_eq!(drawn(&mut given), whole);
}

/// What the old fonts laid out does not survive them: the same label, given back its first fonts,
/// draws as it first did.
#[test]
fn nothing_laid_out_with_the_old_fonts_is_kept() {
    let mut raster = Raster::shared(200, 80, fonts(false));
    let first = drawn(&mut raster);
    raster.set_fonts(fonts(true));
    drawn(&mut raster);
    raster.set_fonts(fonts(false));
    assert_eq!(drawn(&mut raster), first);
}
