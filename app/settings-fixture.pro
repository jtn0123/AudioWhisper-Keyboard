# Opt-in device suite only; retain the actual adapters exercised by the test APK.
-keep class com.jtn0123.audiowhisper.settingsui.** { *; }
-keep class com.jtn0123.audiowhisper.rust.NativeRuntime { *; }
-keep class dev.patrickgold.florisboard.app.FlorisAppActivity { *; }
-keep class dev.patrickgold.florisboard.app.FlorisPreferenceModel** { *; }
-keep class dev.patrickgold.florisboard.app.AppPrefsKt { *; }
# The harness waits for the in-process IME before editing a field.
-keep class dev.patrickgold.florisboard.FlorisImeServiceKt { *; }
# Test APK calls JVM facades which main R8 would otherwise inline or remove.
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class dev.patrickgold.jetpref.datastore.** { *; }
-keep class androidx.activity.** { *; }
# The theme walk checks which theme the keyboard made active by its name; main R8 inlines that getter away.
-keep class dev.patrickgold.florisboard.ime.theme.ThemeManager$ThemeInfo { *; }

# E96: SettingsConfigureOrderDevice finds the threads that wait inside NlpManager's configure by its name, which R8
# would inline, and changes the keyboard's state through a flag no app code reads, so R8 removes its accessors.
-keepclassmembers class dev.patrickgold.florisboard.ime.nlp.NlpManager { *** configure(...); }
-keepclassmembers class dev.patrickgold.florisboard.ime.keyboard.ObservableKeyboardState {
    *** isCharHalfWidth();
    *** setCharHalfWidth(boolean);
}
