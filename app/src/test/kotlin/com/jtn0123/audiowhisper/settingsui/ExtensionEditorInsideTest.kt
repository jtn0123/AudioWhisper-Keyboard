package com.jtn0123.audiowhisper.settingsui

import java.io.File
import java.nio.file.Files
import kotlin.test.*

/**
 * `inside`, which every path of the extension editor's file work goes through (E113): Add, Rename, Delete, Create
 * component's copy and Save's stylesheets. A path names a file inside the workspace's folder, or is refused, however
 * it would leave: through `..`, through a symbolic link, or into a sibling folder whose name starts with the folder's.
 */
class ExtensionEditorInsideTest {
    private val base: File = Files.createTempDirectory("ext-inside").toFile()
    private val ext = File(base, "ext").apply { mkdirs() }
    private val outside = File(base, "outside").apply { mkdirs() }
    private val root = ext.canonicalFile

    @AfterTest fun clean() {
        base.deleteRecursively()
    }

    @Test fun aPathInsideIsTheFileItNames() {
        assertEquals(File(root, "fonts/a.ttf"), inside(ext, "fonts/a.ttf"))
        // Up and back down without leaving stays inside.
        assertEquals(File(root, "fonts/a.ttf"), inside(ext, "images/../fonts/a.ttf"))
    }

    @Test fun aPathLeavingThroughDotDotIsRefused() {
        for (path in listOf("..", "../outside/a.ttf", "fonts/../../outside/a.ttf", "fonts/../..")) {
            assertNull(inside(ext, path), path)
        }
    }

    @Test fun aSiblingWhoseNameStartsWithTheFoldersIsRefused() {
        File(base, "ext-other").mkdirs()
        assertNull(inside(ext, "../ext-other/a.ttf"))
    }

    @Test fun theFolderItselfIsRefused() {
        for (path in listOf("", ".", "fonts/..")) assertNull(inside(ext, path), path)
    }

    /** An absolute path does not leave: `File(folder, path)` reads it under the folder, as Android's `File` does. */
    @Test fun anAbsolutePathIsReadUnderTheFolder() {
        val elsewhere = File(outside, "a.ttf").absolutePath
        assertEquals(File(root, elsewhere.removePrefix("/")), inside(ext, elsewhere))
        assertNull(inside(ext, "/../outside/a.ttf"))
    }

    @Test fun aSymbolicLinkLeavingIsRefused() {
        Files.createSymbolicLink(File(ext, "fonts").toPath(), outside.toPath())
        File(outside, "a.ttf").writeText("")
        Files.createSymbolicLink(File(ext, "b.ttf").toPath(), File(outside, "a.ttf").toPath())
        assertNull(inside(ext, "fonts/a.ttf"))
        assertNull(inside(ext, "b.ttf"))
    }

    @Test fun aSymbolicLinkStayingInsideIsTheFileItLeadsTo() {
        File(ext, "images").mkdirs()
        Files.createSymbolicLink(File(ext, "pictures").toPath(), File(ext, "images").toPath())
        assertEquals(File(root, "images/a.png"), inside(ext, "pictures/a.png"))
    }
}
