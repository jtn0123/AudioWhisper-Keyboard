//! Measure the same rows used for painting before choosing a bounded dialog size.
use super::{
    App,
    catalogue::{Kind, languages::Lang},
};
use crate::text::Text;
impl App {
    /// `dp` in whole pixels, as Compose's `roundToPx` gives every dp padding and size.
    pub(super) fn px(&self, dp: f32) -> f32 {
        (dp * self.config[2]).round()
    }
    /// The width Android gives the `WRAP_CONTENT` window of a Compose `Dialog` with
    /// `usePlatformDefaultWidth`, as Jetpref's dialogs ask for. `ViewRootImpl.measureHierarchy`
    /// measures a window narrower than the screen at `config_prefDialogWidth`, truncated to
    /// whole pixels: 320 dp, 440 dp on a large screen and 580 dp from a smallest width of
    /// 600 dp (`values`, `values-large` and `values-sw600dp` `config.xml`, where the smallest
    /// width outranks the size). Jetpref's card fills it, and `DecorView.onMeasure` then widens
    /// the window to the dialog theme's minimum width.
    pub(super) fn dialog_window(&self) -> f32 {
        let [w, _, d, _] = self.config;
        let [smallest, size] = self.screen_class;
        let dp = if smallest >= 600.0 {
            580.0
        } else if size >= 3.0 {
            440.0
        } else {
            320.0
        };
        let base = (dp * d).trunc();
        let window = if w > base { base } else { w };
        window.max(self.dialog_min_width)
    }
    /// A choice row's text insets inside its 8 dp padding: the 52 dp radio and the 16 dp end,
    /// each rounded to whole pixels as Compose's `roundToPx` does (535 px of text, not 535.5,
    /// in the 288 dp dialog at 2.625).
    /// A dynamic colour's list keeps room at the end for its swatch.
    pub(super) fn radio_insets(&self) -> [f32; 2] {
        let [start, end] = [self.px(52.0), self.px(16.0)];
        [start, end + self.swatch_room()]
    }
    pub(super) fn dialog_rows(&self, width: f32, text: &mut Text) -> Vec<(String, String, f32)> {
        let m = self.modal.as_ref().unwrap();
        let r = self.rows()[m.row];
        let [_, _, d, _] = self.config;
        match r.kind {
            _ if self.color_picker().is_some() => {
                vec![(String::new(), String::new(), self.color_height(width, text))]
            }
            Kind::Choice(_)
            | Kind::Pick(_)
            | Kind::Lang(Lang::AllPresets | Lang::Maintainer)
            | Kind::ThemeEdit(_) => {
                let [start, end] = self.list_insets();
                let tw = width - 2.0 * self.px(8.0) - start - end;
                self.choices(m.row)
                    .iter()
                    .map(|choice| {
                        let label = self.choice_label(m.row, choice);
                        let summary = self.choice_description(m.row, choice, m.selected == *choice);
                        let rh = (self.measure(text, &label, self.sp(16), tw)
                            + self.measure(text, &summary, self.sp(14), tw)
                            + 16.0 * d)
                            .max(40.0 * d);
                        (label, summary, rh)
                    })
                    .collect()
            }
            Kind::Slider(s) => m
                .values
                .iter()
                .enumerate()
                .map(|(slot, value)| {
                    let label = if m.values.len() > 1 {
                        self.label(s.labels[slot])
                    } else {
                        String::new()
                    };
                    let value = self.value_label(&s.unit, value);
                    let rh = self
                        .measure(text, &label, self.sp(16), width - 48.0 * d)
                        .max(self.measure(text, &value, self.sp(16), width - 48.0 * d))
                        + if slot == 0 { 60.0 } else { 68.0 } * d;
                    (label, value, rh)
                })
                .collect(),
            // JetPrefAlertDialog's content: bodyLarge text in 24 dp horizontal padding.
            Kind::Confirm(ask) => {
                let mut message = self.label(ask.message);
                if !ask.name.is_empty() {
                    message = message.replace("{name}", &self.label(ask.name));
                }
                let rh = self.measure(text, &message, self.sp(16), width - 48.0 * d);
                vec![(message, String::new(), rh)]
            }
            Kind::Lang(_) => {
                let message = self.lang_message().unwrap_or_default();
                let rh = self.measure(text, &message, self.sp(16), width - 48.0 * d);
                vec![(message, String::new(), rh)]
            }
            Kind::Backup(_) => {
                let message = self.restore_question();
                let rh = self.measure(text, &message, self.sp(16), width - 48.0 * d);
                vec![(message, String::new(), rh)]
            }
            Kind::Time => vec![(String::new(), String::new(), self.time_height(text))],
            _ => Vec::new(),
        }
    }
}
