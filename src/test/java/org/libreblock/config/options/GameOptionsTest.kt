/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.options

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.test.FailingDisk
import org.libreblock.config.SettingsNotices
import org.libreblock.input.controls.ScrollInput
import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import kotlin.math.pow
import kotlin.math.sqrt

class GameOptionsTest {

    private fun options() = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false)

    private fun loaded(vararg lines: String) = options().apply { load(listOf("version:5136", *lines)) }

    private fun saved(options: GameOptions) = options.lines().associate { it.substringBefore(':') to it.substringAfter(':') }

    @Test
    fun `fov encodes 70, 30 and 110 degrees as 0, -1 and 1`() {
        val options = options()
        for ((fov, stored) in listOf(70 to "0.0", 30 to "-1.0", 110 to "1.0")) {
            options.fov.set(fov)
            assertEquals(stored, saved(options)["fov"])
        }
    }

    @Test
    fun `the options without a row keep their lines`() {
        for (value in listOf("true", "false")) {
            val saved = saved(loaded("preferDXGIPresent:$value", "macFullscreenMenuVisibility:$value"))
            assertEquals(value, saved["preferDXGIPresent"])
            assertEquals(value, saved["macFullscreenMenuVisibility"])
        }
    }

    @Test
    fun `fov 0_5 decodes to 90 degrees`() {
        assertEquals(90, loaded("fov:0.5").fov.value)
    }

    @Test
    fun `darkness effect scale squares on load while fov effect scale stays linear`() {
        val options = loaded("darknessEffectScale:0.5", "fovEffectScale:0.5")
        assertEquals(0.25, options.darknessEffectScale.value)
        assertEquals(0.5, OptionsSpec.quadraticSlider(options.darknessEffectScale.value))
        assertEquals(0.5, options.fovEffectScale.value)
        assertEquals(sqrt(0.5), OptionsSpec.quadraticSlider(options.fovEffectScale.value), 1e-12)
        assertEquals("0.5", saved(options)["darknessEffectScale"])
    }

    @Test
    fun `darkness effect scale takes booleans, fov effect scale does not`() {
        val options = loaded("darknessEffectScale:false", "fovEffectScale:false")
        assertEquals(0.0, options.darknessEffectScale.value)
        assertEquals(1.0, options.fovEffectScale.value)
    }

    @Test
    fun `stepped values quantize on load`() {
        val options = loaded("maxFps:125", "entityDistanceScaling:1.1")
        assertEquals(120, options.maxFps.value)
        assertEquals(1.0, options.entityDistanceScaling.value)
    }

    @Test
    fun `every wheel sensitivity step survives setting and loading`() {
        val options = options()
        for (index in -200..100) {
            val expected = 10.0.pow(index / 100.0)
            options.mouseWheelSensitivity.set(expected)
            assertEquals(expected, options.mouseWheelSensitivity.value, "setting step $index")
            assertEquals(expected, loaded("mouseWheelSensitivity:${options.mouseWheelSensitivity.write()}").mouseWheelSensitivity.value, "loading step $index")
            assertEquals(index, OptionsSpec.wheelIndex(expected), "index of step $index")
            assertEquals(index, ScrollInput.wheelSlider(expected), "slider position of step $index")
        }
    }

    @Test
    fun `wheel sensitivity between steps quantizes down`() {
        for (index in -199..99) {
            val step = 10.0.pow(index / 100.0)
            val previous = 10.0.pow((index - 1) / 100.0)
            assertEquals(previous, loaded("mouseWheelSensitivity:${Math.nextDown(step)}").mouseWheelSensitivity.value, "below step $index")
            assertEquals(step, loaded("mouseWheelSensitivity:${Math.nextUp(step)}").mouseWheelSensitivity.value, "above step $index")
        }
    }

    @Test
    fun `unknown keys are dropped and max plus one resets to the default`() {
        val options = loaded("someModOption:true", "mipmapLevels:5")
        assertEquals(4, options.mipmapLevels.value)
        val lines = options.lines()
        assertTrue("mipmapLevels:4" in lines)
        assertFalse(lines.any { it.startsWith("someModOption") })
    }

    @Test
    fun `integer slider maps 2 of 0 to 4 to the middle and back`() {
        assertEquals(0.5, OptionsSpec.sliderPosition(2, 0, 4))
        assertEquals(2, OptionsSpec.sliderValue(0.5, 0, 4))
        assertEquals(0.0, OptionsSpec.sliderPosition(0, 0, 4))
        assertEquals(1.0, OptionsSpec.sliderPosition(4, 0, 4))
        assertEquals(4, OptionsSpec.sliderValue(1.0, 0, 4))
    }

    @Test
    fun `save writes the version first and every option in canonical order`() {
        val lines = options().lines()
        assertEquals("version:5136", lines[0])
        assertEquals("ao:true", lines[1])
        assertEquals("biomeBlendRadius:2", lines[2])
        assertEquals("chunkSectionFadeInTime:0.75", lines[3])
        assertEquals("weatherRadius:10", lines[42])
        assertEquals("autoJump:false", lines[43])
        assertEquals("musicFrequency:\"DEFAULT\"", lines[115])
        val keyCount = GameOptions.KEYS.size
        assertEquals("key_key.attack:key.mouse.left", lines[116])
        assertEquals("key_key.debug.improvedTransparency:key.keyboard.x", lines[116 + 62 - 1])
        assertEquals("key_key.debug.environmentAttributeOptions:key.keyboard.5", lines[116 + 62])
        assertEquals("key_key.zoom:key.keyboard.c", lines[116 + 62 + 1])
        assertEquals("soundCategory_master:1.0", lines[116 + keyCount + 1])
        assertEquals("modelPart_hat:true", lines.last())
        assertEquals("key_key.friends:key.keyboard.o", lines[116 + keyCount])
        assertEquals(116 + keyCount + 1 + 11 + 7, lines.size)
        val saved = saved(options())
        assertEquals("\"fancy\"", saved["graphicsPreset"])
        assertEquals("0.4375", saved["chatHeightUnfocused"])
        assertEquals("[]", saved["resourcePacks"])
        assertEquals("en_us", saved["lang"])
        assertEquals("", saved["lastServer"])
        assertEquals("movement", saved["tutorialStep"])
        assertEquals("false", saved["syncChunkWrites"])
    }

    /** LibreBlock has no friends list, the original game reads the same file. */
    @Test
    fun `settings of the friends list are only kept in the file`() {
        for (presence in listOf("limited", "from a newer game")) {
            val lines = listOf("key_key.friends:key.keyboard.j", "inGameNotification:later", "sharePresence:\"$presence\"", "saveChatDrafts:true")
            val options = loaded(*lines.toTypedArray())
            assertTrue("key.friends" !in options.keys)
            assertEquals(lines.toSet(), options.lines().filter { it in lines }.toSet())
        }
    }

    @Test
    fun `fullscreen resolution is written last only when set`() {
        val options = loaded("fullscreenResolution:{\"width\":1920,\"height\":1080,\"red_bits\":8,\"green_bits\":8,\"blue_bits\":8,\"refresh_rate\":60.0}")
        assertEquals(FullscreenResolutionOption.VideoMode(1920, 1080, 8, 8, 8, 60.0f), options.fullscreenResolution.mode())
        assertTrue(options.lines().last().startsWith("fullscreenResolution:{"))
        for (invalid in listOf("1920x1080", "{\"width\":1920}", "")) {
            val unset = loaded("fullscreenResolution:$invalid")
            assertNull(unset.fullscreenResolution.mode())
            assertTrue(unset.lines().none { it.startsWith("fullscreenResolution") })
        }
    }

    @Test
    fun `lines split on the first colon, lines without one are skipped and later lines win`() {
        val options = loaded("lastServer:127.0.0.1:25565", "garbage", "gamma:0.2", "gamma:0.7")
        assertEquals("127.0.0.1:25565", options.lastServer.value)
        assertEquals(0.7, options.gamma.value)
    }

    @Test
    fun `a json syntax error aborts the rest of the load`() {
        val options = loaded("gamma:[1", "renderDistance:4", "key_key.jump:key.keyboard.j", "soundCategory_music:0.5")
        assertEquals(0.5, options.gamma.value)
        assertEquals(12, options.renderDistance.value)
        assertEquals("key.keyboard.space", options.keys["key.jump"]!!.value)
        assertEquals(1.0, options.sounds["music"]!!.value)
    }

    @Test
    fun `a codec type mismatch keeps only that option at its default`() {
        val options = loaded("ao:7", "renderDistance:4", "renderClouds:fast", "particles:5", "narrator:-1")
        assertTrue(options.ao.value)
        assertEquals(4, options.renderDistance.value)
        assertEquals("fast", options.renderClouds.value)
        assertEquals(2, options.particles.value)
        assertEquals(3, options.narrator.value)
    }

    @Test
    fun `malformed resource pack lists abort the load`() {
        val options = loaded("resourcePacks:[vanilla]", "lang:de_de")
        assertEquals(emptyList<String>(), options.resourcePacks.value)
        assertEquals("en_us", options.lang.value)
        assertEquals(listOf("vanilla", "file/x.zip"), loaded("resourcePacks:[\"vanilla\",\"file/x.zip\"]").resourcePacks.value)
    }

    @Test
    fun `raw booleans are true only for lowercase true`() {
        val options = loaded("pauseOnLostFocus:True", "hideServerAddress:true", "modelPart_cape:1")
        assertFalse(options.pauseOnLostFocus.value)
        assertTrue(options.hideServerAddress.value)
        assertFalse(options.skinParts["cape"]!!.value)
    }

    @Test
    fun `raw integers keep their default on bad text`() {
        val options = loaded("overrideWidth:abc", "overrideHeight:600")
        assertEquals(0, options.overrideWidth.value)
        assertEquals(600, options.overrideHeight.value)
    }

    @Test
    fun `unit doubles take booleans and reject values outside 0 to 1`() {
        assertEquals(1.0, loaded("gamma:true").gamma.value)
        assertEquals(0.5, loaded("gamma:1.5").gamma.value)
        assertEquals(0.0, loaded("chatOpacity:false").chatOpacity.value)
    }

    @Test
    fun `gui scale clamps to the current maximum`() {
        val options = options()
        options.maxGuiScale = { 3 }
        options.load(listOf("guiScale:9", "debugGuiScale:-1"))
        assertEquals(3, options.guiScale.value)
        assertEquals(-1, options.debugGuiScale.value)
    }

    @Test
    fun `tutorial step maps unknown text to none`() {
        assertEquals("punch_tree", loaded("tutorialStep:punch_tree").tutorialStep.value)
        assertEquals("none", loaded("tutorialStep:dance").tutorialStep.value)
    }

    @Test
    fun `key bindings resolve names, numeric values and unknown text`() {
        val options = loaded("key_key.jump:key.keyboard.61", "key_key.attack:key.mouse.5", "key_key.use:key.mouse.3", "key_key.drop:nonsense", "key_key.chat:key.keyboard.x", "key_key.left:key.keyboard.4", "key_key.right:key.keyboard.999")
        assertEquals("key.keyboard.f4", options.keys["key.jump"]!!.value)
        assertEquals("key.keyboard.4", options.keys["key.left"]!!.value)
        assertEquals("key.keyboard.999", options.keys["key.right"]!!.value)
        assertEquals("key.mouse.5", options.keys["key.attack"]!!.value)
        assertEquals("key.mouse.right", options.keys["key.use"]!!.value)
        assertEquals(KeyNames.UNKNOWN, options.keys["key.drop"]!!.value)
        assertEquals("key.keyboard.x", options.keys["key.chat"]!!.value)
    }

    @Test
    fun `key names skip one character after the prefix and bad integers only unbind`() {
        val options = loaded("key_key.forward:key.keyboardX7", "key_key.attack:key.mouseX9", "key_key.jump:key.keyboard.abc", "key_key.drop:key.keyboard.-5", "soundCategory_music:0.5")
        assertEquals("key.keyboard.d", options.keys["key.forward"]!!.value)
        assertEquals("key.mouse.9", options.keys["key.attack"]!!.value)
        assertEquals(KeyNames.UNKNOWN, options.keys["key.jump"]!!.value)
        assertEquals("key.keyboard.-5", options.keys["key.drop"]!!.value)
        assertEquals(0.5, options.sounds["music"]!!.value)
    }

    @Test
    fun `bare key prefixes abort the rest of loading`() {
        for (prefix in listOf("key.keyboard", "key.mouse")) {
            val options = options()
            assertFalse(options.load(listOf("version:5136", "key_key.forward:key.keyboard.d", "key_key.jump:$prefix", "key_key.drop:key.keyboard.j", "soundCategory_music:0.5")))
            assertEquals("key.keyboard.d", options.keys["key.forward"]!!.value)
            assertEquals("key.keyboard.space", options.keys["key.jump"]!!.value)
            assertEquals("key.keyboard.q", options.keys["key.drop"]!!.value)
            assertEquals(1.0, options.sounds["music"]!!.value)
        }
    }

    @Test
    fun `old graphics mode splits into the new options`() {
        val fast = options().apply { load(listOf("version:4000", "graphicsMode:0")) }
        assertEquals("custom", fast.graphicsPreset.value)
        assertFalse(fast.cutoutLeaves.value)
        assertEquals(5, fast.weatherRadius.value)
        assertFalse(fast.vignette.value)
        assertFalse(fast.improvedTransparency.value)
        val fabulous = options().apply { load(listOf("version:4000", "graphicsMode:2")) }
        assertTrue(fabulous.cutoutLeaves.value)
        assertEquals(10, fabulous.weatherRadius.value)
        assertTrue(fabulous.improvedTransparency.value)
        val fancy = options().apply { load(listOf("version:4000")) }
        assertEquals("custom", fancy.graphicsPreset.value)
        assertFalse(fancy.improvedTransparency.value)
    }

    @Test
    fun `old music toast, graphics backend and social key are migrated`() {
        val options = options().apply { load(listOf("version:4655", "showNowPlayingToast:false", "preferredGraphicsBackend:\"vulkan\"", "key_key.socialInteractions:key.keyboard.y")) }
        assertEquals("never", options.musicToast.value)
        assertEquals("default", options.preferredGraphicsBackend.value)
        assertEquals("key.keyboard.y", options.keys["key.otherPlayers"]!!.value)
        assertEquals("pause_and_toast", options().apply { load(listOf("version:4655", "showNowPlayingToast:true")) }.musicToast.value)
        assertEquals("vulkan", loaded("preferredGraphicsBackend:\"vulkan\"").preferredGraphicsBackend.value)
    }

    @Test
    fun `startup preset overwrites the quality options`() {
        val options = loaded("graphicsPreset:\"fancy\"", "renderDistance:4")
        assertEquals(4, options.renderDistance.value)
        options.applyPreset(anisotropyQuirk = false)
        assertEquals(16, options.renderDistance.value)
        assertEquals("fancy", options.graphicsPreset.value)
        assertEquals(1, options.textureFiltering.value)
        options.applyPreset(GameOptions.FABULOUS, anisotropyQuirk = true)
        assertEquals(1, options.textureFiltering.value)
        assertEquals(32, options.renderDistance.value)
    }

    @Test
    fun `changing a quality option switches the preset to custom`() {
        val options = options()
        options.vignette.set(false)
        assertEquals("fancy", options.graphicsPreset.value)
        options.improvedFog.set(false)
        assertEquals("custom", options.graphicsPreset.value)
    }

    @Test
    fun `render distance range depends on the heap`() {
        assertEquals(32, options().renderDistance.max)
        assertEquals(16, GameOptions(maxHeap = 999_999_999L).renderDistance.max)
        assertEquals(12, GameOptions(maxHeap = 999_999_999L).apply { load(listOf("renderDistance:20")) }.renderDistance.value)
        assertEquals(5, options().simulationDistance.min)
    }

    @Test
    fun `japanese glyph variants follow the locale`() {
        assertTrue(GameOptions(locale = Locale.JAPANESE).japaneseGlyphVariants.value)
        assertFalse(options().japaneseGlyphVariants.value)
    }

    @Test
    fun `a crashed startup clears fullscreen`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        Files.writeString(file, "version:5136\nfullscreen:true\nstartedCleanly:false\nfullscreenResolution:{}\nfoo:bar\n")
        val options = GameOptions(file)
        options.load()
        assertFalse(options.beginStartup())
        assertFalse(options.fullscreen.value)
        assertNull(options.fullscreenResolution.value)
        val written = Files.readAllLines(file)
        assertTrue("startedCleanly:false" in written)
        assertFalse(written.any { it.startsWith("foo") })
        options.finishStartup()
        assertTrue("startedCleanly:true" in Files.readAllLines(file))

        val clean = GameOptions(file).apply { load() }
        clean.fullscreen.set(true)
        assertTrue(clean.beginStartup())
        assertTrue(clean.fullscreen.value)
    }

    @Test
    fun `a crashed startup clears fullscreen in a newer file and keeps its other lines`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        Files.writeString(file, "version:6000\nfullscreen:true\nstartedCleanly:true\nfullscreenResolution:{}\nfutureOption:keep:this\n")
        assertTrue(GameOptions(file).apply { load() }.beginStartup())
        assertEquals(listOf("version:6000", "fullscreen:true", "startedCleanly:false", "fullscreenResolution:{}", "futureOption:keep:this"), Files.readAllLines(file))

        val options = GameOptions(file).apply { load() }
        assertFalse(options.beginStartup())
        assertFalse(options.fullscreen.value)
        options.finishStartup()
        assertEquals(listOf("version:6000", "fullscreen:false", "startedCleanly:true", "futureOption:keep:this"), Files.readAllLines(file))
        assertTrue(GameOptions(file).apply { load() }.beginStartup())
    }

    @Test
    fun `a newer file whose load aborts stays windowed after a crash`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        for (flag in listOf("startedCleanly:true\n", "")) {
            Files.writeString(file, "version:6000\nfullscreen:true\ngamma:[1\nfutureOption:keep:this\n$flag")
            val first = GameOptions(file)
            assertFalse(first.load())
            assertTrue(first.beginStartup())
            assertTrue(first.fullscreen.value)

            // every start from here on crashes before it finishes
            repeat(4) {
                val crashed = GameOptions(file)
                assertFalse(crashed.load())
                assertFalse(crashed.beginStartup())
                assertFalse(crashed.fullscreen.value)
                assertEquals(listOf("version:6000", "fullscreen:false", "gamma:[1", "futureOption:keep:this", "startedCleanly:false"), Files.readAllLines(file))
            }

            val recovered = GameOptions(file).apply { load(); beginStartup(); finishStartup() }
            recovered.fullscreen.set(true)
            recovered.save()
            val next = GameOptions(file)
            assertTrue(next.load())
            assertTrue(next.beginStartup())
            assertTrue(next.fullscreen.value)
            assertEquals(listOf("version:6000", "fullscreen:true", "gamma:0.5", "futureOption:keep:this", "startedCleanly:false"), Files.readAllLines(file).take(5))
        }
    }

    @Test
    fun `a file a newer version wrote since the load keeps its unknown lines`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        Files.writeString(file, "version:5136\nfov:0.5\n")
        val options = GameOptions(file).apply { load() }
        Files.writeString(file, "version:6000\nfutureOption:keep:this\nfov:0.0\n")
        options.save()
        assertEquals(listOf("version:6000", "futureOption:keep:this", "fov:0.5"), Files.readAllLines(file).take(3))
        Files.writeString(file, "version:5136\noldOption:1\n")
        options.save()
        assertEquals(options.lines(), Files.readAllLines(file))
    }

    @Test
    fun `saving replaces the file in one step and keeps a link`(@TempDir dir: Path) {
        val target = Files.createDirectory(dir.resolve("dotfiles")).resolve("options.txt")
        Files.writeString(target, "fov:0.5\n")
        val link = dir.resolve("options.txt")
        assumeTrue(runCatching { Files.createSymbolicLink(link, target) }.isSuccess)
        val options = GameOptions(link)
        options.load()
        options.save()
        assertTrue(Files.isSymbolicLink(link))
        assertTrue("fov:0.5" in Files.readAllLines(target))
        assertEquals(listOf("options.txt"), FailingDisk.names(target.parent))
    }

    @Test
    fun `a write that fails keeps the old file and tells the player once`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        Files.writeString(file, "fov:0.5\n")
        val options = GameOptions(file)
        options.load()
        val before = Files.readString(file)
        val shown = ArrayList<SettingsNotices.Notice>()
        SettingsNotices.attach { shown += it }
        try {
            shown.clear()
            FailingDisk(dir).use {
                it.left = 3
                assertFalse(options.save())
                assertFalse(options.save())
            }
        } finally {
            SettingsNotices.attach(null)
        }
        assertEquals(before, Files.readString(file))
        assertEquals(listOf(SettingsNotices.NOT_SAVED), shown.map { it.key })
    }

    @Test
    fun `a save leaves the unfinished file of a second client alone`(@TempDir dir: Path) {
        val other = Files.writeString(dir.resolve("options.txt.tmp"), "other")
        assertTrue(GameOptions(dir.resolve("options.txt")).save())
        assertEquals("other", Files.readString(other))
    }

    @Test
    fun `a full disk never writes into the old file`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        Files.writeString(file, "fov:0.5\n")
        val options = GameOptions(file)
        options.load()
        FailingDisk(dir).use {
            it.left = 3
            assertFalse(options.save())
        }
        assertEquals("fov:0.5\n", Files.readString(file))
    }

    @Test
    fun `an options file that is not utf-8 keeps the defaults without rewriting the file`(@TempDir dir: Path) {
        // Policy choice: malformed UTF-8 is an I/O read failure, so the file is left untouched until a readable disk load.
        // The options spec defines startup saves for readable files and does not define an exception for failed reads.
        val file = dir.resolve("options.txt")
        val original = "version:5136\nfov:1.0\n".toByteArray() + byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x80.toByte(), '\n'.code.toByte())
        Files.write(file, original)
        val options = GameOptions(file, maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false)
        assertFalse(options.load())
        assertTrue(options.fileReadFailed)
        assertEquals(70, options.fov.value)
        assertTrue(options.beginStartup())
        assertFalse(options.startedCleanly.value)
        assertArrayEquals(original, Files.readAllBytes(file))
        options.finishStartup()
        assertTrue(options.startedCleanly.value)
        assertArrayEquals(original, Files.readAllBytes(file))

        Files.writeString(file, "version:5136\nfov:1.0\n")
        assertTrue(options.load())
        assertFalse(options.fileReadFailed)
        assertEquals(110, options.fov.value)
        assertTrue(options.beginStartup())
        assertEquals(options.lines(), Files.readAllLines(file))
    }

    @Test
    fun `a disk read that succeeds or confirms absence re-enables startup saves after an io failure`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        Files.createDirectory(file)
        val options = GameOptions(file)
        assertFalse(options.load())
        assertTrue(options.fileReadFailed)
        // In-memory line loading is not a disk recovery.
        assertTrue(options.load(listOf("version:5136", "fov:0.5")))
        assertTrue(options.fileReadFailed)
        options.save()
        assertTrue(Files.isDirectory(file))

        Files.delete(file)
        assertTrue(options.load())
        assertFalse(options.fileReadFailed)
        assertTrue(options.beginStartup())
        assertTrue(Files.isRegularFile(file))
        assertEquals(options.lines(), Files.readAllLines(file))
    }

    @Test
    fun `a readable syntax error is not a failed read`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        Files.createDirectory(file)
        val options = GameOptions(file)
        assertFalse(options.load())
        assertTrue(options.fileReadFailed)
        Files.delete(file)
        Files.writeString(file, "version:5136\nfov:0.5\ngamma:[1\nlang:de_de\n")
        assertFalse(options.load())
        assertFalse(options.fileReadFailed)
        assertEquals(90, options.fov.value)
        assertEquals("en_us", options.lang.value)
        options.beginStartup()
        assertEquals(listOf("version:5136", "fov:0.5", "gamma:[1", "lang:de_de", "startedCleanly:false"), Files.readAllLines(file))
    }

    @Test
    fun `a missing options file is created at startup`(@TempDir dir: Path) {
        val file = dir.resolve("new/options.txt")
        val options = GameOptions(file)
        assertTrue(options.load())
        assertTrue(options.beginStartup())
        assertTrue("startedCleanly:false" in Files.readAllLines(file))
        options.finishStartup()
        assertTrue("startedCleanly:true" in Files.readAllLines(file))
    }

    @Test
    fun `a dangling options link is not a new profile`(@TempDir dir: Path) {
        val target = dir.resolve("unavailable.txt")
        val file = Files.createSymbolicLink(dir.resolve("options.txt"), target)
        val options = GameOptions(file)
        assertFalse(options.load())
        options.beginStartup()
        assertTrue(Files.notExists(target))
    }

    @Test
    fun `a bad line costs only itself and the lines behind it are kept`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        val original = listOf("version:3900", "menuBackgroundBlurriness:0.7", "fov:0.5", "gamma:[1", "lang:de_de", "autoJump:true", "key_key.socialInteractions:key.keyboard.y", "startedCleanly:true")
        Files.write(file, original)
        val options = GameOptions(file)
        assertFalse(options.load())
        assertEquals(90, options.fov.value)
        assertEquals("en_us", options.lang.value)
        assertTrue(options.beginStartup())
        options.finishStartup()
        options.save()
        assertEquals(original, Files.readAllLines(file))

        options.lang.set("fr_fr")
        options.save()
        val next = GameOptions(file)
        assertTrue(next.load())
        assertEquals(90, next.fov.value)
        assertEquals(0.5, next.gamma.value)
        assertEquals("fr_fr", next.lang.value)
        assertTrue(next.autoJump.value)
        assertEquals(7, next.menuBackgroundBlurriness.value)
        assertEquals("key.keyboard.y", next.keys.getValue("key.otherPlayers").value)
    }

    @Test
    fun `a crash behind a bad line is still seen at the next start`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        Files.writeString(file, "version:5136\nfullscreen:true\ngamma:[1\nlang:de_de\nfullscreenResolution:{}\n")
        assertTrue(GameOptions(file).apply { load() }.beginStartup())
        val crashed = GameOptions(file).apply { load() }
        assertFalse(crashed.beginStartup())
        assertFalse(crashed.fullscreen.value)
        assertEquals(listOf("version:5136", "fullscreen:false", "gamma:[1", "lang:de_de", "startedCleanly:false"), Files.readAllLines(file))
    }

    @Test
    fun `saved values load back unchanged`() {
        val options = options()
        options.chunkSectionFadeInTime.set(0.15)
        options.chatDelay.set(2.3)
        options.notificationDisplayTime.set(0.7)
        options.soundDevice.set("OpenAL Soft on \"Speakers\"")
        val again = options().apply { load(options.lines()) }
        assertEquals(options.lines(), again.lines())
    }

    @Test
    fun `a file with lines or values that are left out is kept`(@TempDir dir: Path) {
        for ((index, damaged) in listOf("fov:0.5\n\u0000\u0000\u0000\n", "fov:0.5\nguiScale:\"x\"\n", "fov:0.5\nresourcePacks:[\"a\",\"b\n").withIndex()) {
            val file = Files.createDirectory(dir.resolve("$index")).resolve("options.txt")
            Files.writeString(file, "version:5136\n$damaged")
            GameOptions(file).apply {
                load()
                beginStartup()
                fov.set(80)
                save()
            }
            assertEquals("version:5136\n$damaged", Files.readString(file.resolveSibling("options.txt.corrupt")))
        }
    }

    @Test
    fun `a healthy file is not kept`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        GameOptions(file).save()
        GameOptions(file).apply { assertTrue(load()); save() }
        assertEquals(listOf("options.txt"), FailingDisk.names(dir))
    }

    @Test
    fun `a read-only file is not replaced`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        Files.writeString(file, "fov:0.5\n")
        assumeTrue(file.toFile().setWritable(false) && !Files.isWritable(file))
        val options = GameOptions(file)
        options.load()
        assertFalse(options.save())
        assertEquals("fov:0.5\n", Files.readString(file))
    }

    @Test
    fun `options cut off while they were written in place are read from the unfinished file`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        val options = GameOptions(file)
        options.save()
        options.fov.set(90)
        FailingDisk(dir).use {
            it.mounted = file
            it.killed = file
            assertFalse(options.save())
        }
        assertEquals(90, GameOptions(file).apply { assertTrue(load()) }.fov.value)
        assertEquals(options.lines(), Files.readAllLines(file))
        assertEquals(listOf("options.txt"), FailingDisk.names(dir))
    }

    @Test
    fun `errors never quote the options`() {
        for (text in listOf("[secret]", "[\"secret\"", "{\"secret\"}", "[\"a\"] secret")) {
            val error = assertThrows(OptionsSyntaxException::class.java) { OptionsJson.strict(text) }
            assertFalse("secret" in error.message!!, error.message)
        }
    }

    @Test
    fun `a value nested too deeply aborts the load like any other bad line`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        val text = "version:5136\nresourcePacks:${"[".repeat(100_000)}\nlang:de_de\n"
        Files.writeString(file, text)
        val options = GameOptions(file)
        assertFalse(options.load())
        assertEquals(text, Files.readString(dir.resolve("options.txt.corrupt")))
    }
}
