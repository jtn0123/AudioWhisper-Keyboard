package com.jtn0123.audiowhisper.settingsui

import android.view.accessibility.AccessibilityNodeInfo
import com.jtn0123.audiowhisper.rust.SettingsUiEdit

/**
 * The edit an accessibility [action] on edit node [id] asks of Rust, as an EditText takes the action, or null when an
 * edit node does not take it. Text and selection name the node's field, which takes the editor first, as a tap hands
 * it; every edit then goes through Rust's edit path, so the field saves and checks it as it does what is typed.
 */
internal fun accessibilityEdit(id: Int, action: Int, text: CharSequence?, start: Int, end: Int): Pair<SettingsUiEdit, Array<String>>? =
    when (action) {
        AccessibilityNodeInfo.ACTION_FOCUS -> SettingsUiEdit.FOCUS to arrayOf("$id")
        AccessibilityNodeInfo.ACTION_CLEAR_FOCUS -> SettingsUiEdit.BLUR to emptyArray()
        AccessibilityNodeInfo.ACTION_SET_TEXT -> SettingsUiEdit.SET to arrayOf(text?.toString().orEmpty(), "$id")
        AccessibilityNodeInfo.ACTION_SET_SELECTION -> SettingsUiEdit.SELECT to arrayOf("$start", "$end", "$id")
        else -> null
    }
