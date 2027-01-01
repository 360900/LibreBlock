/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.eros.window

import java.awt.Font
import java.awt.GraphicsEnvironment
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.lang.Character.UnicodeScript
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.TreeMap
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * The font of a report window: that of the system. Java fails without any, and one of another script may have no letters for English. Then there is one
 * with the glyphs of the font the client ships, GNU Unifont, which is made here with the letters that are needed.
 */
object WindowFont {
    /** The height of the glyphs, where each of their pixels is one of the screen. */
    const val PIXELS = 16
    private const val DESCENT = 2
    private const val UNIT = 64
    private const val EM = PIXELS * UNIT
    private const val NAME = "LibreBlock Window"
    private const val FOLDER = "libreblock-font-"
    private const val GLYPHS = "/assets_defaults/minecraft/font/unifont.zip"
    private const val FILE = "unifont.hex"

    // all that is ever in the folder
    private const val FONT = "window.ttf"
    private const val CONFIGURATION = "fontconfig.properties"

    /** How long whoever ends waits for its files to go: the file system may hang. */
    const val DELETE_MS = 500L

    /** Those that are readable as one glyph beside the other. */
    private val SCRIPTS = setOf(
        UnicodeScript.LATIN, UnicodeScript.GREEK, UnicodeScript.CYRILLIC, UnicodeScript.ARMENIAN, UnicodeScript.GEORGIAN, UnicodeScript.HEBREW,
        UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.HANGUL, UnicodeScript.COMMON,
    )

    /** What every window needs. */
    val ENGLISH by lazy { (' '..'~').joinToString("") + WindowTexts.ENGLISH.all.joinToString("") }

    /** The folder with the font that was made; null while those of the system are used. */
    @Volatile
    var own: Path? = null
        private set
    private var deleted = false

    /** Whether the own font goes by its name; else Java knows no other. */
    private var named = false

    /** What to use for the [family] of Java. */
    fun family(family: String) = if (named) NAME else family

    fun displays(text: String, family: String = Font.SANS_SERIF) = Font(family(family), Font.PLAIN, 14).canDisplayUpTo(text) < 0

    /** Makes a font for [texts] if the system has none, or none for English. */
    fun prepare(texts: () -> String) {
        val works = try {
            works()
        } catch (_: Throwable) {
            install(texts())
            check(works()) { "The font has no letters" }
            return
        }
        if (!works) try {
            register(texts())
        } catch (error: Throwable) {
            error.printStackTrace() // a window that is hard to read is better than none
        }
    }

    /** Throws when Java finds no font at all. */
    private fun works(): Boolean {
        val graphics = BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics()
        try {
            return listOf(Font.SANS_SERIF, Font.MONOSPACED).all { graphics.getFontMetrics(Font(it, Font.PLAIN, 14)).stringWidth("LibreBlock") > 0 && displays(ENGLISH, it) }
        } finally {
            graphics.dispose()
        }
    }

    /** Only this user can open the folder; the process that waits for the window hears of it, since this one may be ended by force. */
    private fun create(): Path {
        val folder = Files.createTempDirectory(FOLDER)
        own = folder
        WindowProcess.font(folder)
        Runtime.getRuntime().addShutdownHook(Thread(::delete)) // a signal ends the window too
        return folder
    }

    @Synchronized
    private fun write(name: String, bytes: ByteArray): Path {
        check(!deleted) { "The window was given up" }
        return Files.write((own ?: create()).resolve(name), bytes)
    }

    /** Java has its fonts already, and takes one more. */
    private fun register(texts: String) {
        val font = Font.createFont(Font.TRUETYPE_FONT, write(FONT, make(texts)).toFile())
        check(GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font)) { "Java does not take the font" }
        named = true
    }

    /** Java reads its fonts from the system or, before that, from a file of its own format. */
    private fun install(texts: String) {
        val font = write(FONT, make(texts))
        val name = "-libreblock-window-medium-r-normal--*-%d-*-*-p-*-iso10646-1"
        val lines = mutableListOf("version=1", "sequence.allfonts=all")
        for (family in listOf("serif", "sansserif", "monospaced", "dialog", "dialoginput")) {
            for (style in listOf("plain", "bold", "italic", "bolditalic")) lines += "$family.$style.all=$name"
        }
        val path = font.toString().map { if (it in ' '..'~' && it != '\\') "$it" else "\\u%04x".format(it.code) }.joinToString("")
        lines += "filename.$name=$path"
        val configuration = write(CONFIGURATION, lines.joinToString("\n", postfix = "\n").toByteArray())
        System.setProperty("sun.awt.fontconfig", configuration.toString())
    }

    /** The font is not needed any more: deletes it beside what the caller does. */
    fun discard(): CompletableFuture<*> {
        val done = CompletableFuture<Unit>()
        try {
            Thread({
                try {
                    synchronized(this) {
                        deleted = true
                        own?.let(::remove)
                    }
                } catch (_: Throwable) { // it stays, as the system wants it
                }
                done.complete(Unit)
            }, "Window font").apply { isDaemon = true; start() }
        } catch (_: Throwable) {
            done.complete(Unit)
        }
        return done
    }

    /** Waits until the font is gone, but no longer than [DELETE_MS]. Never fails. */
    fun delete() = await(discard(), DELETE_MS)

    fun await(discarded: CompletableFuture<*>, milliseconds: Long) {
        try {
            discarded.get(milliseconds, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
        }
    }

    /** Deletes the [folder] that the process of a window named, which has ended. */
    fun delete(folder: Path) {
        try {
            remove(folder)
        } catch (_: Throwable) { // it stays, as the system wants it
        }
    }

    /** Only the files made here, and no folder that something else took the place of. */
    private fun remove(folder: Path) {
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) return
        for (name in listOf(FONT, CONFIGURATION)) Files.deleteIfExists(folder.resolve(name))
        Files.deleteIfExists(folder)
    }

    /** A TrueType font with the letters of [texts] that Unifont has and that need nothing but their glyph. */
    internal fun make(texts: String): ByteArray {
        val wanted = texts.codePoints().toArray().filterTo(HashSet()) { UnicodeScript.of(it) in SCRIPTS }
        val glyphs = TreeMap<Int, String>()
        ZipInputStream(WindowFont::class.java.getResourceAsStream(GLYPHS)!!).use { zip ->
            while (zip.nextEntry!!.name != FILE) continue
            zip.bufferedReader().forEachLine { line ->
                val code = line.substringBefore(':').toInt(16)
                if (code in wanted) glyphs[code] = line.substringAfter(':')
            }
        }
        return font(glyphs)
    }

    private class Box(val left: Int, val right: Int, val top: Int, var bottom: Int)

    /** The set pixels of [bitmap], sixteen rows of one or two bytes, as rectangles. */
    private fun boxes(bitmap: String): List<Box> {
        val digits = bitmap.length / PIXELS
        val width = digits * 4
        val boxes = mutableListOf<Box>()
        var above = emptyList<Box>()
        for (y in 0 until PIXELS) {
            val row = bitmap.substring(y * digits, (y + 1) * digits).toInt(16)
            fun set(x: Int) = x < width && row shr (width - 1 - x) and 1 != 0
            val current = mutableListOf<Box>()
            var x = 0
            while (x < width) {
                if (!set(x)) { x++; continue }
                val left = x
                while (set(x)) x++
                val grown = above.find { it.left == left && it.right == x }?.also { it.bottom = y + 1 }
                current += grown ?: Box(left, x, y, y + 1).also(boxes::add)
            }
            above = current
        }
        return boxes
    }

    private fun bytes(write: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also { DataOutputStream(it).write() }.toByteArray()

    /** The outline of [boxes] as the OpenType specification describes it: contours of four corners, all on the curve, with coordinates of two bytes. */
    private fun outline(boxes: List<Box>): ByteArray = if (boxes.isEmpty()) ByteArray(0) else bytes {
        fun height(y: Int) = (PIXELS - DESCENT - y) * UNIT
        val points = boxes.flatMap { box ->
            val (left, right) = box.left * UNIT to box.right * UNIT
            listOf(left to height(box.bottom), left to height(box.top), right to height(box.top), right to height(box.bottom))
        }
        writeShort(boxes.size)
        for (value in listOf(points.minOf { it.first }, points.minOf { it.second }, points.maxOf { it.first }, points.maxOf { it.second })) writeShort(value)
        for (index in boxes.indices) writeShort(index * 4 + 3)
        writeShort(0) // no instructions
        for (point in points) writeByte(1)
        for (values in listOf(points.map { it.first }, points.map { it.second })) {
            var last = 0
            for (value in values) {
                writeShort(value - last)
                last = value
            }
        }
        if (size() % 2 != 0) writeByte(0)
    }

    private fun font(glyphs: TreeMap<Int, String>): ByteArray {
        val missing = "00007E424242424242424242427E0000" // the glyph of letters without one
        val bitmaps = listOf(missing) + glyphs.values
        val boxes = bitmaps.map(::boxes)
        val outlines = boxes.map(::outline)
        val ascent = (PIXELS - DESCENT) * UNIT
        val tables = TreeMap<String, ByteArray>()
        tables["cmap"] = bytes {
            writeShort(0); writeShort(1); writeShort(3); writeShort(10); writeInt(12)
            writeShort(12); writeShort(0); writeInt(16 + glyphs.size * 12); writeInt(0); writeInt(glyphs.size)
            for ((index, code) in glyphs.keys.withIndex()) { writeInt(code); writeInt(code); writeInt(index + 1) }
        }
        tables["glyf"] = bytes { outlines.forEach(::write) }
        tables["loca"] = bytes {
            var offset = 0
            for (outline in outlines) { writeInt(offset); offset += outline.size }
            writeInt(offset)
        }
        tables["head"] = bytes {
            writeInt(0x10000); writeInt(0x10000); writeInt(0); writeInt(0x5F0F3CF5); writeShort(3); writeShort(EM)
            writeLong(0L); writeLong(0L)
            writeShort(0); writeShort(-DESCENT * UNIT); writeShort(EM); writeShort(ascent)
            writeShort(0); writeShort(PIXELS); writeShort(2); writeShort(1); writeShort(0)
        }
        tables["hhea"] = bytes {
            writeInt(0x10000); writeShort(ascent); writeShort(-DESCENT * UNIT); writeShort(0); writeShort(EM)
            repeat(3) { writeShort(0) }
            writeShort(1)
            repeat(7) { writeShort(0) }
            writeShort(bitmaps.size)
        }
        tables["hmtx"] = bytes {
            for ((index, bitmap) in bitmaps.withIndex()) {
                writeShort(bitmap.length / PIXELS * 4 * UNIT)
                writeShort((boxes[index].minOfOrNull { it.left } ?: 0) * UNIT)
            }
        }
        tables["maxp"] = bytes {
            val contours = boxes.maxOf { it.size }
            writeInt(0x10000); writeShort(bitmaps.size); writeShort(contours * 4); writeShort(contours)
            writeShort(0); writeShort(0); writeShort(2)
            repeat(8) { writeShort(0) }
        }
        tables["name"] = bytes {
            val names = listOf(1 to NAME, 2 to "Regular", 4 to NAME, 6 to NAME.replace(" ", ""))
            writeShort(0); writeShort(names.size); writeShort(6 + names.size * 12)
            var offset = 0
            for ((id, name) in names) {
                writeShort(3); writeShort(1); writeShort(0x409); writeShort(id); writeShort(name.length * 2); writeShort(offset)
                offset += name.length * 2
            }
            for ((_, name) in names) writeChars(name)
        }
        tables["post"] = bytes { writeInt(0x30000); repeat(7) { writeInt(0) } }
        return assemble(tables)
    }

    private fun assemble(tables: TreeMap<String, ByteArray>) = bytes {
        fun padded(size: Int) = (size + 3) / 4 * 4
        val largest = Integer.highestOneBit(tables.size)
        writeInt(0x10000); writeShort(tables.size); writeShort(largest * 16)
        writeShort(Integer.numberOfTrailingZeros(largest)); writeShort((tables.size - largest) * 16)
        var offset = 12 + tables.size * 16
        for ((name, table) in tables) {
            writeBytes(name); writeInt(sum(table)); writeInt(offset); writeInt(table.size)
            offset += padded(table.size)
        }
        for (table in tables.values) { write(table); repeat(padded(table.size) - table.size) { writeByte(0) } }
    }

    private fun sum(table: ByteArray): Int {
        var sum = 0
        for ((index, byte) in table.withIndex()) sum += (byte.toInt() and 0xFF) shl (24 - index % 4 * 8)
        return sum
    }
}
