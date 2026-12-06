# Only scripts/icon-golden.sh's app (-PiconsFixture=true) keeps these: IconGoldenDump reads every
# icon the Rust crate holds through Compose, as the app drew them before Rust did.
-keep class androidx.compose.material.icons.** { *; }
-keep class org.florisboard.lib.compose.icons.** { *; }
-keep class androidx.compose.ui.graphics.** { *; }
-keep class androidx.compose.ui.res.** { *; }
-keep class kotlin.** { *; }
# And each key token's icon, as the evaluator picked it.
-keep class dev.patrickgold.florisboard.ime.keyboard.ComputingEvaluatorKt { *; }
-keep class dev.patrickgold.florisboard.lib.compose.ImageVectorKt { *; }
# And the drawables IconGoldenDump reads through R: the app draws none of them since the Rust icons
# crate took them over, so the ordinary build drops their fields (E97, docs/fixture-references.md).
-keep class dev.patrickgold.florisboard.R$drawable {
    int ic_accessibility_one_handed;
    int ic_file_blank;
    int ic_incognito;
    int ic_incognito_off;
    int ic_keyboard_keys;
    int ic_keyboard_char_width_switcher_full;
    int ic_keyboard_char_width_switcher_half;
}
