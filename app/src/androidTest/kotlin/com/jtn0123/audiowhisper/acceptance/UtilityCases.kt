package com.jtn0123.audiowhisper.acceptance

import dev.patrickgold.florisboard.lib.FlorisLocale
import dev.patrickgold.florisboard.lib.io.FlorisRef
import java.security.MessageDigest
import org.florisboard.lib.kotlin.mimeTypeFilterOf
import org.json.JSONArray
import org.json.JSONObject

/**
 * Test APK only. The MIME filters', locales' and references' answers to fixed questions, as JSON arrays of booleans
 * and of hashes. The 2026-11-14 acceptance compared them on aw_keyboard_ssd between the build before the Rust port and
 * the port, through the renderer fixture's AcceptanceProbe; SettingsBackupDevice (E19) compares them with that
 * record. It is in a package of no fixture's own, so that each fixture that calls it has its references checked.
 */
object UtilityCases {
    @JvmStatic fun answers(): JSONObject {
        val mime = JSONArray()
        for (pattern in listOf("*/*", "text/*", "application/zip", "application/font-*", "text/pl.in")) {
            val filter = mimeTypeFilterOf(pattern)
            for (input in listOf(null, "", "text/plain", "image/png", "application/zip", "text/", "/plain")) {
                mime.put(filter.matches(input))
            }
            mime.put(filter.matchesAny(listOf("image/png", "text/plain")))
            mime.put(filter.matchesAll(listOf("text/plain", "text/html")))
            mime.put(filter.matchesOne(listOf("text/plain", "image/png")))
        }
        val locales = JSONArray()
        for (tag in listOf("en-US", "fr_FR", "tr-TR", "zh-Hant-TW", "", "en_US_POSIX")) {
            val locale = FlorisLocale.fromTag(tag)
            locales.put(hash(listOf(locale.languageTag(), locale.localeTag(),
                locale.displayName(FlorisLocale.ENGLISH)).joinToString("\n")))
        }
        val refs = JSONArray()
        for (input in listOf("assets:/ime/test.json", "internal:/synthetic/%20?q#r",
            "cache:fixture", "florisboard://assets/path", "content://synthetic/item",
            "https://example.invalid/a%20b")) {
            val ref = FlorisRef.from(input)
            refs.put(hash(listOf(ref.uri.toString(), ref.scheme, ref.authority, ref.relativePath,
                ref.isValid, ref.isExternal, ref.isAssets, ref.isInternal, ref.isCache).joinToString("\n")))
        }
        return JSONObject().put("mime", mime).put("locales", locales).put("refs", refs)
    }

    private fun hash(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
