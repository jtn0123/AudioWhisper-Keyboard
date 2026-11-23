package dev.patrickgold.florisboard.lib.io

import com.jtn0123.audiowhisper.rust.BackupPolicy
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Archives without directory entries, as `zip -D` and many tools write them: every file still
 * lands under its parents, which the extraction makes (Rust names them), and nothing escapes the
 * destination, not even a directory made for an entry that is skipped.
 */
class ZipParentsTest {
    private val base = File("build/zip-parents").apply { deleteRecursively(); mkdirs() }

    /** A ZIP of [entries] in order, with only the directory entries listed among them. */
    private fun archive(name: String, entries: List<Pair<String, String>>) = File(base, "$name.zip").also { file ->
        ZipOutputStream(file.outputStream()).use { out ->
            for ((entry, content) in entries) {
                out.putNextEntry(ZipEntry(entry))
                out.write(content.toByteArray())
                out.closeEntry()
            }
        }
    }

    private fun into(name: String) = File(base, name).resolve("into").apply { mkdirs() }

    private fun files(root: File) = root.walkTopDown().filter { it.isFile }
        .associate { it.relativeTo(root).invariantSeparatorsPath to it.readBytes().toList() }.toSortedMap()

    @Test fun aThemeWithoutDirectoryEntriesExtractsEveryFile() {
        val entries = listOf("extension.json" to "{\"manifest\":1}", "stylesheets/fixture.json" to "{\"sheet\":1}",
            "stylesheets/night/fixture.json" to "{\"sheet\":2}")
        val dst = into("theme")
        ZipUtils.unzip(archive("theme", entries), dst)
        assertEquals(entries.associate { (n, c) -> n to c.toByteArray().toList() }.toSortedMap(), files(dst))
    }

    @Test fun nestedDirectoryEntriesWithoutTheirParentsAreMade() {
        val dst = into("nested")
        ZipUtils.unzip(archive("nested", listOf("a/b/c/" to "", "x/y/" to "", "x/y/z.txt" to "z")), dst)
        assertTrue(File(dst, "a/b/c").isDirectory)
        assertTrue(File(dst, "x/y").isDirectory)
        assertContentEquals("z".toByteArray(), File(dst, "x/y/z.txt").readBytes())
    }

    @Test fun aDotDotThroughAMissingDirectoryLandsWhereItResolves() {
        val dst = into("dotdot")
        ZipUtils.unzip(archive("dotdot", listOf("gone/../inside.txt" to "in", "deep/er/../file.txt" to "f")), dst)
        assertEquals(mapOf("deep/file.txt" to "f".toByteArray().toList(), "inside.txt" to "in".toByteArray().toList()),
            files(dst))
        assertFalse(File(dst, "gone").exists())
        assertFalse(File(dst, "deep/er").exists())
    }

    @Test fun traversalMakesNothingOutsideTheDestination() {
        val parent = File(base, "slip").apply { mkdirs() }
        val dst = File(parent, "into").apply { mkdirs() }
        val entries = listOf("../made/escape.txt" to "out", "a/../../made2/escape.txt" to "out",
            "../made3/" to "", "/abs/inside.txt" to "abs", "ok.txt" to "ok")
        ZipUtils.unzip(archive("slip", entries), dst)
        assertEquals(setOf("into"), parent.list()!!.toSet())
        assertEquals(mapOf("abs/inside.txt" to "abs".toByteArray().toList(), "ok.txt" to "ok".toByteArray().toList()),
            files(dst))
        assertFalse(File(dst, "a").exists())
    }

    @Test fun aBackupWithoutDirectoryEntriesRestoresEveryFile() {
        val entries = listOf("backup_metadata.json" to "{}", "files/ime/theme/sample" to "fixture",
            "clipboard/clipboard_text_items.json" to "[]")
        val dst = into("backup")
        ZipUtils.unzip(archive("backup", entries), dst, BackupPolicy::archive)
        assertEquals(entries.associate { (n, c) -> n to c.toByteArray().toList() }.toSortedMap(), files(dst))
    }
}
