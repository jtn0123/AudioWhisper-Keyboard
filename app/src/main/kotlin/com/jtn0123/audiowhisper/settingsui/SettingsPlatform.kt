package com.jtn0123.audiowhisper.settingsui

import android.content.res.Configuration
import androidx.compose.material3.contentColorFor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import dev.patrickgold.florisboard.app.AppTheme
import dev.patrickgold.florisboard.app.FlorisAppActivity
import dev.patrickgold.florisboard.app.FlorisPreferenceModel
import dev.patrickgold.florisboard.lib.util.InputMethodUtils
import dev.patrickgold.jetpref.datastore.model.PreferenceData
import org.florisboard.lib.android.systemVibratorOrNull
import org.florisboard.lib.android.vibrate
import org.florisboard.lib.color.neutralDynamicColorScheme

/** Android facts and effects. No navigation/widget policy is implemented here. */
internal class SettingsPlatform(private val activity: FlorisAppActivity, private val prefs: FlorisPreferenceModel, persisted: () -> Unit) {
    /** The writes go through the process's queue, so they land even if this activity is destroyed first. */
    private val writes = SettingsWrites(activity.lifecycleScope, prefs, persisted)
    val pending get() = writes.pending
    fun palette(): IntArray {
        val theme = prefs.other.settingsTheme.get()
        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val dark = theme == AppTheme.DARK || theme == AppTheme.AMOLED_DARK || (night && (theme == AppTheme.AUTO || theme == AppTheme.AUTO_AMOLED))
        val accent = prefs.other.accentColor.get().let {
            if (it.isUnspecified) Color(activity.resources.getColor(android.R.color.system_accent1_500, activity.theme)) else it
        }
        val colors = neutralDynamicColorScheme(accent, dark, theme == AppTheme.AMOLED_DARK || theme == AppTheme.AUTO_AMOLED)
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).isAppearanceLightStatusBars = !dark
        return intArrayOf(colors.background.toArgb(), colors.onSurface.toArgb(), colors.onSurfaceVariant.toArgb(),
            colors.primary.toArgb(), colors.primaryContainer.toArgb(), colors.surfaceContainerHighest.toArgb(),
            colors.onPrimary.toArgb(), colors.outline.toArgb(), colors.surface.toArgb(),
            colors.secondary.toArgb(), colors.outlineVariant.toArgb(), colors.surfaceContainerHigh.toArgb(), colors.surfaceContainer.toArgb(),
            // M3 Card's content colour, as Material resolves it for this scheme.
            colors.contentColorFor(colors.surfaceContainerHighest).toArgb(),
            // The libraries' license badge text and row text.
            colors.onPrimaryContainer.toArgb(), colors.onBackground.toArgb(),
            // The time picker's selected period and the colour field's error.
            colors.tertiaryContainer.toArgb(), colors.onTertiaryContainer.toArgb(), colors.error.toArgb())
    }
    /** The dialog theme's minimum window width in whole pixels, as `DecorView.onMeasure` reads it; 0 where it has none. */
    fun dialogMinWidth(): Float {
        val value = android.util.TypedValue()
        val configuration = activity.resources.configuration
        val attr = if (configuration.orientation == Configuration.ORIENTATION_PORTRAIT)
            android.R.attr.windowMinWidthMinor else android.R.attr.windowMinWidthMajor
        if (!android.app.Dialog(activity).context.theme.resolveAttribute(attr, value, true)) return 0f
        val metrics = activity.resources.displayMetrics
        val available = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, configuration.screenWidthDp.toFloat(), metrics)
        return (if (value.type == android.util.TypedValue.TYPE_FRACTION) value.getFraction(available, available)
            else android.util.TypedValue.complexToDimension(value.data, metrics)).toInt().toFloat()
    }
    /** The smallest width in dp and the screen size class, which pick the platform's dialog width in Rust. */
    fun screenClass() = activity.resources.configuration.let {
        arrayOf(it.smallestScreenWidthDp.toString(), (it.screenLayout and Configuration.SCREENLAYOUT_SIZE_MASK).toString())
    }
    fun facts() = arrayOf(InputMethodUtils.isFlorisboardEnabled(activity).toString(), InputMethodUtils.isFlorisboardSelected(activity).toString())
    private val vibrator = activity.systemVibratorOrNull()
    /** Whether the device vibrates, and whether it has amplitude control: Input feedback enables its haptic rows on these. */
    fun vibratorFacts() = arrayOf((vibrator?.hasVibrator() == true).toString(), (vibrator?.hasAmplitudeControl() == true).toString())
    /** A haptic slider's `onPreviewSelectedValue`. */
    fun vibrate(duration: Int, strength: Int) { vibrator?.vibrate(duration, strength) }
    private fun <T : Any> raw(pref: PreferenceData<T>) = pref.serializer.serialize(pref.get()).orEmpty()
    fun snapshot() = prefs.declaredPreferenceEntries.values.flatMap { listOf(it.key, raw(it)) }.toTypedArray()
    fun enqueue(effects: List<List<String>>) = writes.enqueue(effects)
}
