use super::{
    Action, App, Control,
    catalogue::{Kind, languages::Lang},
};
use crate::{
    panels::{Panel, rect},
    text::Text,
};
impl App {
    pub(super) fn dialog(&mut self, p: &mut Panel, text: &mut Text) {
        if self.licence_modal() {
            return self.licence_dialog(p, text);
        }
        let m = self.modal.as_ref().unwrap().clone();
        let r = self.rows()[m.row];
        let [w, h, d, _] = self.config;
        let window = self.dialog_window();
        let width = if matches!(r.kind, Kind::Time) {
            self.time_width()
        } else {
            // Jetpref's card: `padding(all = 16.dp).widthIn(280.dp, 560.dp)`.
            (window - 2.0 * self.px(16.0))
                .max(self.px(280.0))
                .min(self.px(560.0))
                .min(w - 2.0 * self.px(16.0))
        };
        // The content's width inside its 24 dp padding at each side.
        let inner = width - 2.0 * self.px(24.0);
        // `Gravity.apply` centres the window in whole pixels, and the card sits in its middle.
        let left = if matches!(r.kind, Kind::Time) {
            (w - width) / 2.0
        } else {
            ((w - window) / 2.0).floor() + (window - width) / 2.0
        };
        // Compose's AlertDialog keeps 16 dp from the window edge on tall screens (measured on device: 42 px at 2.625).
        let padding = self.px(if h < 600.0 * d { 8.0 } else { 16.0 });
        let (button_height, button_widths, footer) = self.button_metrics(width, text);
        let title = match r.kind {
            Kind::Confirm(ask) => self.label(ask.title),
            _ => self.lang_title().unwrap_or_else(|| self.label(r.label)),
        };
        // JetPrefAlertDialog's title row, 24 dp in at each side: 24 dp above and 16 below, or
        // with a title switch, ListPreference's 16 above, the switch's 48 dp target setting the
        // row's height and the title centred in it. Compose rounds each dp to pixels (E104).
        let title_width = width
            - 2.0 * self.px(24.0)
            - if r.switch.is_empty() {
                0.0
            } else {
                self.px(16.0) + self.px(52.0)
            };
        let drawn_title = self.row_text(text, &title, self.sp(24), title_width, 1);
        let title_height = self.measure(text, &drawn_title, self.sp(24), title_width);
        let (title_top, title_row) = if r.switch.is_empty() {
            (self.px(24.0), title_height)
        } else {
            (self.px(16.0), title_height.max(self.px(48.0)))
        };
        let th = title_top + title_row + self.px(16.0);
        let rows = self.dialog_rows(width, text);
        let content: f32 = rows.iter().map(|row| row.2).sum();
        let dialog_height = (th + content + footer).min((h - 2.0 * padding).max(1.0));
        // `Gravity.apply` centres the window in whole pixels.
        let top = ((h - dialog_height) / 2.0).floor();
        let bottom = top + dialog_height;
        let area = rect(left, top, width, dialog_height);
        self.paint_box(p, rect(0.0, 0.0, w, h), 0x99000000, 0.0);
        self.paint_box(p, area, self.colors[11], 28.0 * d);
        self.controls.clear();
        self.paint_text(
            p,
            &drawn_title,
            rect(
                left + self.px(24.0),
                top + title_top + ((title_row - title_height) / 2.0).round(),
                title_width,
                th,
            ),
            self.sp(24),
            self.colors[1],
            area,
        );
        let clip = rect(left, top + th, width, (bottom - top - th - footer).max(1.0));
        let mut y = clip.top - super::shown(m.scroll);
        self.controls.push(Control {
            id: 4,
            bounds: clip,
            label: title.clone(),
            summary: String::new(),
            role: "scroll",
            enabled: true,
            checked: None,
            selected: false,
            action: Action::None,
            range: None,
        });
        if !r.switch.is_empty() {
            // The title Row's `Switch(Modifier.padding(start = 16.dp))`, 24 dp from the dialog's
            // end and 16 dp below its top: the 52 dp track wide by the 48 dp touch target, each
            // `roundToPx`, as Compose lays it out and reports its node (E7).
            let [track, target] = [self.px(52.0), self.px(48.0)];
            let switch_left = left + width - self.px(24.0) - track;
            self.add(
                p,
                Control {
                    id: 8,
                    bounds: rect(switch_left, top + self.px(16.0), track, target),
                    label: title.clone(),
                    summary: String::new(),
                    role: "toggle",
                    enabled: true,
                    checked: Some(m.enabled),
                    selected: false,
                    action: Action::ModalSwitch,
                    range: None,
                },
                area,
                text,
            );
        }
        // Every preset is a plain list item and a maintainer's address a link, as Compose listed
        // them; other lists are radios.
        let role = self.list_role();
        match r.kind {
            // The accent colour rows' picker, and the theme editor's for a static colour.
            _ if self.color_picker().is_some() => {
                y = self.color_content(p, text, (left, y), width, clip)
            }
            Kind::Choice(_)
            | Kind::Pick(_)
            | Kind::Lang(Lang::AllPresets | Lang::Maintainer)
            | Kind::ThemeEdit(_) => {
                for (j, choice) in self.choices(m.row).iter().enumerate() {
                    let (label, summary, rh) = rows[j].clone();
                    let bounds = rect(left + self.px(8.0), y, width - 2.0 * self.px(8.0), rh);
                    self.add(
                        p,
                        Control {
                            id: 3000 + j as i32,
                            bounds,
                            label,
                            summary,
                            role,
                            enabled: m.enabled,
                            checked: (role == "radio").then_some(m.selected == *choice),
                            selected: m.selected == *choice,
                            action: Action::Choose(choice.clone()),
                            range: None,
                        },
                        clip,
                        text,
                    );
                    self.choice_swatch(p, choice, bounds, clip);
                    self.address_icon(p, choice, bounds, clip);
                    y += rh;
                }
            }
            Kind::Slider(s) => {
                for (slot, value) in m.values.iter().enumerate() {
                    let key = if slot == 0 { r.key } else { s.second };
                    let pref = settings::catalogue::get(&settings::text(key)).unwrap();
                    let (orientation, value_label, row_height) = &rows[slot];
                    // DialogSliderPreference's label 8 dp (the second's 16 dp) above and its
                    // slider 4 dp below, each rounded to pixels.
                    let above = self.px(if slot == 0 { 8.0 } else { 16.0 });
                    y += above;
                    let rh = row_height - above - self.px(4.0) - self.px(48.0);
                    let value_width = self.android(text, value_label, self.sp(16), None).width;
                    let value_x = if orientation.is_empty() {
                        left + (width - value_width) / 2.0
                    } else {
                        left + width - self.px(24.0) - value_width
                    };
                    self.paint_text(
                        p,
                        value_label,
                        rect(value_x, y, value_width + 1.0, rh),
                        self.sp(16),
                        self.colors[2],
                        clip,
                    );
                    self.paint_text(
                        p,
                        orientation,
                        rect(left + self.px(24.0), y, inner - value_width, rh),
                        self.sp(16),
                        self.colors[2],
                        clip,
                    );
                    let label = if orientation.is_empty() {
                        value_label.clone()
                    } else {
                        format!("{orientation}: {value_label}")
                    };
                    y += rh + self.px(4.0);
                    let min: f32 = pref.min.parse().unwrap();
                    let max: f32 = pref.max.parse().unwrap();
                    let current = value
                        .parse::<f32>()
                        .ok()
                        .filter(|v| v.is_finite())
                        .unwrap_or(min)
                        .clamp(min, max);
                    self.add(
                        p,
                        Control {
                            id: 4000 + slot as i32,
                            bounds: rect(left + self.px(24.0), y, inner, self.px(48.0)),
                            label: label.clone(),
                            summary: String::new(),
                            role: "slider",
                            enabled: true,
                            checked: None,
                            selected: false,
                            action: Action::Slider(slot),
                            range: Some([min, max, current]),
                        },
                        clip,
                        text,
                    );
                    y += self.px(48.0);
                }
            }
            Kind::Time => y = self.time_content(p, text, (left, y), width, clip),
            Kind::Confirm(..) | Kind::Backup(_) | Kind::Lang(_) => {
                let (message, _, rh) = &rows[0];
                let at = rect(left + self.px(24.0), y, inner, *rh);
                self.paint_text(p, message, at, self.sp(16), self.colors[2], clip);
                // What a restore replaces, the pack a delete removes and the editor's error are
                // read out, not only drawn.
                if matches!(r.kind, Kind::Backup(_) | Kind::Lang(_)) {
                    let node = super::cards::plain(3000, at, message.clone(), "text");
                    self.push_control(node, clip);
                }
                y += rh;
            }
            _ => {}
        }
        self.max_scroll = (y + super::shown(m.scroll) - clip.bottom).max(0.0);
        self.stretch.extent = clip.height();
        self.set_scroll(m.scroll);
        self.paint_scrollbar(p, clip);
        for (id, key, action, x, button_y, button_width) in
            self.button_positions([left, bottom, width, button_height], button_widths, footer)
        {
            self.add(
                p,
                Control {
                    id,
                    bounds: rect(x, button_y, button_width, button_height),
                    label: self.label(key),
                    summary: String::new(),
                    role: "button",
                    enabled: true,
                    checked: None,
                    selected: false,
                    action,
                    range: None,
                },
                area,
                text,
            );
        }
    }
}
