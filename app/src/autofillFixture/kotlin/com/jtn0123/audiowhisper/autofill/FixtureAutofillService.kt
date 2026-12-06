package com.jtn0123.audiowhisper.autofill

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi

/**
 * Compiled only with -PautofillFixture=true (E52). Answers the render probe's login form, and no
 * other app, with [ACCOUNTS] synthetic accounts, each an inline chip, so the keyboard's row holds
 * more chips than it shows and has to scroll. A chip fills both fields with fixed synthetic text
 * whose lengths name its account (see [account]), so a check can tell which chip filled the form by
 * the fields' lengths alone. Nothing is saved, and nothing the form holds is read: only its
 * fields' hints and ids.
 */
class FixtureAutofillService : AutofillService() {
    override fun onFillRequest(request: FillRequest, cancellationSignal: CancellationSignal, callback: FillCallback) {
        val inline = request.inlineSuggestionsRequest ?: return callback.onSuccess(null)
        val structure = request.fillContexts.last().structure
        val ids = HashMap<String, AutofillId>()
        if (structure.activityComponent.packageName == PROBE) {
            for (i in 0 until structure.windowNodeCount) collect(structure.getWindowNodeAt(i).rootViewNode, ids)
        }
        val user = ids[View.AUTOFILL_HINT_USERNAME]
        val password = ids[View.AUTOFILL_HINT_PASSWORD]
        val specs = inline.inlinePresentationSpecs
        if (user == null || password == null || specs.isEmpty()) return callback.onSuccess(null)
        val response = FillResponse.Builder()
        var offered = 0
        for (n in 1..minOf(ACCOUNTS, inline.maxSuggestionCount)) {
            // The keyboard's specs apply in order, and the last to every suggestion after them.
            val spec = specs[minOf(n, specs.size) - 1]
            if (UiVersions.INLINE_UI_VERSION_1 !in UiVersions.getVersions(spec.style)) continue
            response.addDataset(account(n, spec, user, password))
            offered++
        }
        callback.onSuccess(if (offered == 0) null else response.build())
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) = callback.onSuccess()

    private fun collect(node: AssistStructure.ViewNode, ids: MutableMap<String, AutofillId>) {
        val id = node.autofillId
        if (id != null) node.autofillHints?.forEach { ids.putIfAbsent(it, id) }
        for (i in 0 until node.childCount) collect(node.getChildAt(i), ids)
    }

    /** Account [n]'s chip: its username is [USER] and n characters more, its password [PASSWORD] and 2n more. */
    private fun account(n: Int, spec: InlinePresentationSpec, user: AutofillId, password: AutofillId): Dataset {
        val title = "$TITLE $n"
        // Android requires an attribution intent for a chip; it runs only on a long press, which the check never makes.
        val attribution = PendingIntent.getService(this, n, Intent(this, FixtureAutofillService::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val chip = InlineSuggestionUi.newContentBuilder(attribution).setTitle(title).setContentDescription(title).build()
        val menu = RemoteViews(packageName, android.R.layout.simple_list_item_1)
        menu.setTextViewText(android.R.id.text1, title)
        val shown = Presentations.Builder()
            .setInlinePresentation(InlinePresentation(chip.slice, spec, false))
            .setMenuPresentation(menu)
            .build()
        return Dataset.Builder(shown)
            .setField(user, Field.Builder().setValue(AutofillValue.forText(USER + "u".repeat(n))).build())
            .setField(password, Field.Builder().setValue(AutofillValue.forText(PASSWORD + "p".repeat(2 * n))).build())
            .build()
    }

    private companion object {
        const val PROBE = "com.jtn0123.renderprobe"
        const val ACCOUNTS = 8
        const val TITLE = "Fixture account"
        const val USER = "fixture-user-"
        const val PASSWORD = "fixture-pass-"
    }
}
