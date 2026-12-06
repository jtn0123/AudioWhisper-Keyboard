package dev.patrickgold.florisboard.app.settings.advanced

import com.jtn0123.audiowhisper.rust.BackupPolicy
import com.jtn0123.audiowhisper.rust.SettingsUiDone
import com.jtn0123.audiowhisper.rust.SettingsUiFiles
import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.SettingsUiJob
import com.jtn0123.audiowhisper.rust.SettingsUiJobResult
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.florisboard.lib.kotlin.io.writeJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The archives Rust's Back up and Restore ask for, against what Compose's BackupScreen wrote and
 * RestoreScreen read. Compose's steps are copied below as [composeArchive]; the zip they used,
 * FlorisBoard's own ZipUtils, is written as it wrote it by [zipped], so no code under test makes the
 * fixtures. What Compose's archives held and unpacked to are golden digests
 * (docs/phase6-kotlin-references.md).
 */
class BackupFilesTest {
    private val root = File("build/backup-files-test").apply { deleteRecursively(); mkdirs() }
    private val preferences = BackupIO.preferences
    private val paths = BackupPolicy.layout(preferences)
    private val metadata = Backup.Metadata("com.jtn0123.audiowhisper.keyboard", 120, "1.2", 1_763_719_200_000)
    private val textClip = """[{"id":1,"type":"TEXT","text":"hello","uri":null,"creationTimestampMs":5,"isPinned":false,"mimeTypes":["text/plain"]}]"""

    private fun dir(name: String) = File(root, name).apply { mkdirs() }
    /** What BackupIO.backup leaves in [input] for the groups in [mask]: the same files at the same paths. */
    private fun filled(input: File, mask: Int): File {
        for ((group, path) in paths.withIndex()) {
            if ((mask and (1 shl group)) == 0) continue
            val file = File(input, path)
            when (group) {
                0 -> file.apply { checkNotNull(parentFile).mkdirs() }.writeText("""{"type":"jetpref-datastore","entries":["b;keyboard__x;true"]}""")
                1, 2 -> File(file, "org.example.$group/extension.json").apply { checkNotNull(parentFile).mkdirs() }.writeText("{\"id\":$group}")
                3 -> file.apply { checkNotNull(parentFile).mkdirs() }.writeText(textClip)
                else -> file.apply { checkNotNull(parentFile).mkdirs() }.writeText("[]")
            }
        }
        return input
    }
    /** BackupScreen's prepareBackup after BackupIO.backup, as Compose wrote it. */
    private fun composeArchive(input: File, output: File, metadata: Backup.Metadata): File {
        File(input, BackupPolicy.metadataName).writeJson(metadata)
        val zip = File(output, BackupPolicy.fileName(metadata.packageName, metadata.versionCode, metadata.timestamp))
        zipped(input, zip)
        return zip
    }
    /** [input] zipped as ZipUtils.zip wrote a folder: each folder's entry, then what it holds. */
    private fun zipped(input: File, zip: File) = ZipOutputStream(zip.outputStream()).use { out ->
        input.walkTopDown().filter { it != input }.forEach { file ->
            val path = file.relativeTo(input).invariantSeparatorsPath
            out.putNextEntry(ZipEntry(if (file.isDirectory) "$path/" else path))
            if (file.isFile) file.inputStream().use { it.copyTo(out) }
            out.closeEntry()
        }
    }
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toList()
    private fun entries(zip: File): Map<String, List<Byte>> = ZipInputStream(zip.inputStream()).use { input ->
        generateSequence { input.nextEntry }.associate { it.name to sha(input.readBytes()) }
    }
    private fun tree(dir: File) = dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir).path to sha(it.readBytes()) }
    private fun inspect(archive: File, name: String) = BackupFiles.inspect(archive, dir(name), preferences) { "made $it" }
    /** A ZIP of [entries], each after its directories' entries, as ZipUtils.zip writes them. */
    private fun archiveOf(name: String, entries: List<Pair<String, String>>) = File(dir(name), "in.zip").also { zip ->
        val folders = entries.flatMap { (path, _) -> path.split('/').dropLast(1).runningReduce { a, b -> "$a/$b" } }.distinct()
        java.util.zip.ZipOutputStream(zip.outputStream()).use { out ->
            for (folder in folders) { out.putNextEntry(java.util.zip.ZipEntry("$folder/")); out.closeEntry() }
            for ((path, content) in entries) { out.putNextEntry(java.util.zip.ZipEntry(path)); out.write(content.toByteArray()); out.closeEntry() }
        }
    }

    @Test fun aBackupIsTheArchiveComposeMadeUnderTheNameItGave() {
        // Entries in name order.
        val tape = GoldenTape("backup-packs")
        for (mask in listOf(0b111111, 0b000111, 0b000001, 0b000110, 0b111000)) {
            val compose = composeArchive(filled(dir("c$mask/in"), mask), dir("c$mask/out"), metadata)
            val ours = BackupFiles.pack(filled(dir("o$mask/in"), mask), dir("o$mask/out"), metadata)
            tape.answer("name $mask", ours.name)
            tape.answer("entries $mask", entries(ours).toSortedMap())
            assertEquals(compose.name, ours.name)
            assertEquals(entries(compose), entries(ours), "mask $mask")
        }
        tape.finish()
    }

    /** Every backup unpacks to the tree Compose's restore unpacked, in path order. */
    @Test fun everyComposeBackupUnpacksToTheTreeComposeUnpacked() {
        val tape = GoldenTape("backup-files-trees")
        for (mask in 1..63) {
            val archive = composeArchive(filled(dir("t$mask/in"), mask), dir("t$mask/out"), metadata)
            inspect(archive, "t$mask/read")
            tape.answer("tree $mask", tree(File(root, "t$mask/read")).toSortedMap())
        }
        tape.finish()
    }

    /** Every selection Compose could back up reads back whole, unpacks to the tree Compose's
     * restore unpacked, and leads to the restore plan Compose ran for the groups the backup holds. */
    @Test fun everyComposeBackupReadsAsComposeReadItAndRestoresTheSame() {
        val tape = GoldenTape("backup-files-plans")
        for (mask in 1..63) {
            val archive = composeArchive(filled(dir("m$mask/in"), mask), dir("m$mask/out"), metadata)
            val report = inspect(archive, "m$mask/read")
            assertEquals(SettingsUiFiles.DONE, report[SettingsUiDone.REPORT])
            assertEquals(SettingsUiJob.RESTORE_READ, report[SettingsUiDone.JOB])
            assertEquals(SettingsUiJobResult.OK, report[SettingsUiDone.RESULT])
            assertEquals(listOf(metadata.packageName, "120", "1.2", "made ${metadata.timestamp}", "$mask", "0"),
                listOf(SettingsUiDone.PACKAGE, SettingsUiDone.VERSION_CODE, SettingsUiDone.VERSION_NAME,
                    SettingsUiDone.DATE, SettingsUiDone.PRESENT, SettingsUiDone.DAMAGED).map { report[it] })
            // The tree it unpacks to is checked in everyComposeBackupUnpacksToTheTreeComposeUnpacked.
            val present = paths.map { File(File(root, "m$mask/read"), it).exists() }
            assertEquals((0 until 6).map { (mask and (1 shl it)) != 0 }, present)
            // The screen offers only the groups a backup holds, so its mask is the selection's part of them.
            // Compose's plan, less the erasing of groups the backup lacks, which emptied them in
            // Compose and now cannot be chosen.
            for (selection in 0..63) for (erase in listOf(false, true))
                tape.answer("$mask $selection $erase", BackupPolicy.restore(selection and mask, erase, preferences, present))
        }
        tape.finish()
    }

    @Test fun filesThatAreNotUsableBackupsSayWhy() {
        val base = listOf(BackupPolicy.metadataName to """{"package":"com.jtn0123.audiowhisper.keyboard","versionCode":120,"versionName":"1.2","timestamp":5}""",
            paths[0] to "{}", paths[3] to textClip)
        val cases = listOf(
            "photo" to listOf("DCIM/photo.jpg" to "jpeg"),
            "brace" to listOf(BackupPolicy.metadataName to "{"),
            "empty" to listOf(BackupPolicy.metadataName to "{}"),
            "words" to listOf(BackupPolicy.metadataName to """{"package":"x","versionCode":"many","versionName":"","timestamp":1}"""),
        )
        val expected = listOf(SettingsUiJobResult.NOT_BACKUP, SettingsUiJobResult.BAD_METADATA,
            SettingsUiJobResult.BAD_METADATA, SettingsUiJobResult.BAD_METADATA)
        for ((case, result) in cases.zip(expected)) {
            assertEquals(result, inspect(archiveOf(case.first, case.second), "${case.first}/read")[SettingsUiDone.RESULT], case.first)
        }
        val whole = archiveOf("whole", base)
        // Bytes that are no ZIP at all, an empty file and a ZIP cut short cannot be unpacked.
        val broken = listOf(byteArrayOf(1, 2, 3), ByteArray(0), whole.readBytes().copyOf(40), whole.readBytes().copyOf(200))
        assertEquals(List(4) { SettingsUiJobResult.UNREADABLE }, broken.mapIndexed { i, bytes ->
            inspect(File(dir("broken$i"), "in.zip").apply { writeBytes(bytes) }, "broken$i/read")[SettingsUiDone.RESULT]
        })
        assertEquals(SettingsUiJobResult.UNREADABLE, inspect(File(root, "missing.zip"), "missing/read")[SettingsUiDone.RESULT])
        // A damaged clipboard file is held, and marked, so Restore can leave it out before changing anything.
        val damaged = inspect(archiveOf("damaged", base.map { (p, c) -> p to if (p == paths[3]) "corrupt" else c }), "damaged/read")
        assertEquals(listOf(SettingsUiJobResult.OK, "9", "8"),
            listOf(damaged[SettingsUiDone.RESULT], damaged[SettingsUiDone.PRESENT], damaged[SettingsUiDone.DAMAGED]))
        // A newer backup reads; Rust says it is newer.
        val newer = inspect(archiveOf("newer", base.map { (p, c) -> p to c.replace(":120", ":999") }), "newer/read")
        assertEquals(listOf(SettingsUiJobResult.OK, "999"), listOf(newer[SettingsUiDone.RESULT], newer[SettingsUiDone.VERSION_CODE]))
    }

    /** Four workspaces in [name]: Restore's copy, a backup not saved, one shared and one a lost process left. */
    private fun workspaces(name: String) = dir(name).also { dir ->
        for (w in listOf("read", "made", "shared", "lost")) {
            File(dir, "$w/output").apply { mkdirs() }.resolve("a").writeText(w)
        }
    }

    @Test fun closingSettingsDeletesEveryWorkspaceButTheSharedArchive() {
        val dir = workspaces("closed")
        assertTrue(BackupFiles.closed(dir, "shared", running = null))
        assertEquals(listOf("shared"), dir.list()?.toList())
        assertEquals("shared", File(dir, "shared/output/a").readText())
        assertTrue(BackupFiles.closed(dir, null, running = null))
        assertFalse(dir.exists())
    }

    @Test fun closingSettingsWhileAJobRunsDeletesNothing() {
        val dir = workspaces("running")
        val jobs = listOf(SettingsUiJob.BACKUP_PREPARE, SettingsUiJob.BACKUP_WRITE, SettingsUiJob.BACKUP_SHARE,
            SettingsUiJob.RESTORE_READ, SettingsUiJob.RESTORE_APPLY)
        for (job in jobs) assertFalse(BackupFiles.closed(dir, null, running = job), job)
        assertEquals(setOf("read", "made", "shared", "lost"), dir.list()?.toSet())
    }

    @Test fun aReportFillsOnlyWhatItIsGiven() {
        val report = BackupFiles.done(SettingsUiJob.BACKUP_PREPARE, SettingsUiJobResult.OK, SettingsUiDone.NAME to "b.zip")
        assertEquals(SettingsUiDone.SIZE, report.size)
        assertEquals(listOf(SettingsUiFiles.DONE, SettingsUiJob.BACKUP_PREPARE, SettingsUiJobResult.OK, "b.zip"), report.take(4))
        assertTrue(report.drop(4).all { it.isEmpty() })
    }
}
