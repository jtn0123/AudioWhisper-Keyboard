//! JNI transport for the Rust semantic scene. Local strings are never logged.
use crate::{
    boundary::args::RenderNativeSemanticConfig,
    jni::{Result, illegal},
    render::{session, texts},
};
use render::accessibility_labels::Labels;

pub fn semantic_cancel(native: i64) -> Result<Vec<i32>> {
    session(native, |s| {
        let actions: Vec<_> = s
            .semantics
            .dismiss(&mut s.scene)
            .into_iter()
            .flat_map(|a| [a.0, a.1, a.2])
            .collect();
        s.prepare_panel();
        Ok(actions)
    })
}

pub fn semantic_config(args: RenderNativeSemanticConfig) -> Result<()> {
    let RenderNativeSemanticConfig {
        handle,
        names,
        values,
        text,
        popups,
        removable,
        checked,
        editor,
    } = args;
    session(handle, |s| {
        let names = texts(names);
        let values = texts(values);
        if names.len() != values.len() {
            return Err(illegal("semantic resource count"));
        }
        s.semantics.labels = Labels(names.into_iter().zip(values).collect());
        s.semantics.action_text = texts(text);
        s.semantics.popup_keys = popups.iter().map(|v| *v != 0).collect();
        // A held bubble's dots follow the key's choices, which arrive after the keys.
        s.style_bubble(true);
        s.semantics.removable = removable.iter().map(|v| *v != 0).collect();
        s.semantics.checked_codes = checked.to_vec();
        s.semantics.editor = editor
            .try_into()
            .map_err(|_| illegal("editor option count"))?;
        Ok(())
    })
}
/// The accessibility tree's changes since generation `since`, the one Android holds, as JSON
/// ([`render::accessibility_changes`]); a generation Android does not hold gets the whole tree.
pub fn semantic_changes(native: i64, since: i64) -> Result<Vec<u16>> {
    session(native, |s| {
        let mut nodes: Vec<_> = s
            .semantics
            .snapshot(&s.scene, &s.shift)
            .into_iter()
            .map(|n| {
                let hold = n.hold_delay(&s.scene, s.touch.long_press_delay / 1_000_000);
                (n, hold)
            })
            .collect();
        // Only a session that shows keys speaks for the keyboard. A chrome view's session copies
        // the keyboard's mode and Shift, and would say each change a second time.
        if !s.scene.keys.is_empty() {
            s.status.observe(&s.semantics.labels, &s.mode, &s.shift);
            if since == 0 {
                s.status.quiet();
            }
            let last = nodes.last().map(|(n, _)| n.id);
            nodes.push((s.status.node(last), 0));
        }
        let changes = s.sent.changes(since, nodes);
        let popup = s.scene.panel.as_ref().is_some_and(|p| p.kind == 7)
            || s.scene
                .panel
                .as_ref()
                .and_then(|p| p.clipboard.as_ref())
                .is_some_and(|c| c.modal())
            || s.scene.popup.is_some()
            || s.scene
                .panel
                .as_ref()
                .and_then(|p| p.emoji.as_ref())
                .is_some_and(|e| e.popup.is_some());
        let text = changes.json(popup);
        Ok(text.encode_utf16().collect())
    })
}
pub fn semantic_action(native: i64, id: i32, action: i32) -> Result<Vec<i32>> {
    session(native, |s| {
        let actions: Vec<_> = s
            .semantics
            .activate(&mut s.scene, &s.shift, id, action)
            .into_iter()
            .flat_map(|a| [a.0, a.1, a.2])
            .collect();
        s.prepare_panel();
        Ok(actions)
    })
}
/// The label rules alone, for the JVM tests. Only app/src/test declares it, so the phone's library
/// leaves it out (scripts/native-declarations-check.py).
#[cfg(not(target_os = "android"))]
mod probe {
    use crate::{
        jni::{self, illegal},
        render::strings,
    };
    use jni_sys::{JNIEnv, jclass, jint, jintArray, jobjectArray, jstring};
    use render::accessibility_labels::Labels;
    use std::ptr;

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_com_jtn0123_audiowhisper_rust_SemanticRules_labels(
        env: *mut JNIEnv,
        _: jclass,
        codes: jintArray,
        labels: jobjectArray,
        shift: jstring,
        bar: jint,
    ) -> jobjectArray {
        // SAFETY: JVM local arrays/strings are copied during this invocation; output is a local array.
        unsafe {
            jni::run(env, ptr::null_mut(), |env| {
                let codes = env.read::<i32>(codes, "codes")?;
                let labels = strings(env, labels)?;
                let shift = String::from_utf16_lossy(&env.read_string(shift, "shift")?);
                if codes.len() != labels.len() {
                    return Err(illegal("semantic label count"));
                }
                let rules = Labels::default();
                let result: Vec<Vec<u16>> = codes
                    .iter()
                    .zip(labels)
                    .map(|(&code, label)| {
                        (if bar < 0 {
                            rules.key(code, &label, &shift)
                        } else {
                            rules.action(code, &label, bar)
                        })
                        .encode_utf16()
                        .collect()
                    })
                    .collect();
                env.make_strings(&result)
            })
        }
    }
}
