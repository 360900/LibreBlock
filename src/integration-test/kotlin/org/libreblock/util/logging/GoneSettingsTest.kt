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

package org.libreblock.util.logging

import de.bixilon.kutil.concurrent.queue.Queue
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackResourcesOpener
import org.libreblock.config.options.FullscreenResolutionOption
import org.libreblock.config.options.GameOptions
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileTestUtil
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.config.profile.test.TestProfileManager
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.frame.WindowStartup
import org.libreblock.gui.rendering.sound.OpenALBackend
import org.libreblock.test.LogCapture
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.div
import kotlin.io.path.writeText

/** What a setting or a pack names and is not there gets one line in the log. */
@Test(groups = ["profiles"])
class GoneSettingsTest {

    fun `a language no pack has is logged once until a pack has it`() {
        fun assets(meta: String) = MemoryAssetsManager().apply {
            push(minecraft("pack.mcmeta"), meta)
            push(minecraft("lang/en_us.json"), "{}")
            push(minecraft("lang/qq_qq.json"), "{}")
        }
        val without = assets("""{"language": {"en_us": {"name": "E", "region": "E"}}}""")
        val with = assets("""{"language": {"en_us": {"name": "E", "region": "E"}, "qq_qq": {"name": "Q", "region": "Q"}}}""")
        fun warnings(vararg assets: MemoryAssetsManager) = LogCapture.warnings("qq_qq") { for (manager in assets) LanguageUtil.loadGame("qq_qq", manager) }.size
        assertEquals(warnings(without, without), 1)
        assertEquals(warnings(with, with), 0)
        assertEquals(warnings(without), 1)
        assertEquals(LogCapture.warnings("en_us") { LanguageUtil.loadGame("en_us", without) }, emptyList<String>())
    }

    fun `an overlay without its folder is logged once`() {
        fun overlay(directory: String) = """{"directory": "$directory", "min_format": 70, "max_format": 9999}"""
        val meta = """{"pack": {"description": "d", "min_format": 70, "max_format": 9999}, "overlays": {"entries": [${overlay("there")}, ${overlay("gone")}]}}"""
        val metadata = PackMetadata.read(meta.toByteArray())!!
        assertEquals(metadata.activeOverlays(), listOf("there", "gone"))
        val root = Files.createTempDirectory("overlays")
        val folder = Files.createDirectories(root / "folder")
        Files.createDirectories(folder / "there" / "assets")
        (folder / "pack.mcmeta").writeText(meta)
        val zip = root / "pack.zip"
        ZipOutputStream(Files.newOutputStream(zip)).use {
            it.putNextEntry(ZipEntry("there/assets/a/b.json"))
            it.closeEntry()
        }
        try {
            for (pack in listOf(folder, zip)) {
                val warnings = LogCapture.warnings("overlay") { repeat(2) { PackResourcesOpener.open(pack, metadata).close() } }
                assertEquals(warnings, listOf("Pack $pack has no folder for its overlay gone"))
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    fun `a fullscreen mode the monitor lost is logged once`() {
        val desktop = WindowStartup.VideoMode(1920, 1080, 8, 8, 8, 60)
        fun warnings(width: Int) = LogCapture.warnings("fullscreen mode") {
            repeat(2) { WindowStartup.chooseVideoMode(listOf(desktop), FullscreenResolutionOption.VideoMode(width, 1080, 8, 8, 8, 60.0f), desktop) }
        }.size
        assertEquals(warnings(1234), 1)
        assertEquals(warnings(1920), 0)
    }

    fun `a fullscreen resolution that can not be read is logged`() {
        val home = Files.createTempDirectory("resolution")
        fun warnings(line: String): List<String> {
            val file = (home / "options.txt").apply { writeText("version:${GameOptions.DATA_VERSION}\n$line\n") }
            return LogCapture.warnings("fullscreen resolution") { GameOptions(file).run { load(); repeat(2) { fullscreenResolution.mode() } } }
        }
        try {
            for (broken in listOf("1920x1080", "{\"width\":1920}")) assertEquals(warnings("fullscreenResolution:$broken"), listOf("Can not read the fullscreen resolution $broken, using the mode of the desktop"))
            val mode = FullscreenResolutionOption.VideoMode(1920, 1080, 8, 8, 8, 60.0f).write()
            for (line in listOf("", "fullscreenResolution:", "fullscreenResolution:$mode")) assertEquals(warnings(line), emptyList<String>())
        } finally {
            home.toFile().deleteRecursively()
        }
    }

    fun `a sound device that is gone is logged once until it is back`() {
        var preferred: String? = "No such device"
        val backend = OpenALBackend({ MemoryAssetsManager() }, Queue(), preferred = { preferred })
        fun warnings() = LogCapture.warnings("sound device") { backend.open(); backend.close() }.size
        val first = warnings()
        if (LogCapture.warnings("No usable") { backend.open(); backend.close() }.isNotEmpty()) throw SkipException("No sound device")
        assertEquals(first, 1)
        assertEquals(warnings(), 0)
        preferred = null
        assertEquals(warnings(), 0)
        preferred = "No such device"
        assertEquals(warnings(), 1)
    }

    fun `a selected profile without its file is logged`() {
        val base = ProfileOptions.path / "libreblock" / "test"
        Files.createDirectories(base)
        try {
            fun warnings(selected: String): List<String> {
                (base / "selected").writeText(selected)
                return LogCapture.warnings("selected") { TestProfileManager().load() }
            }
            (base / "There.json").writeText("""{"version": 2, "key": 1}""")
            assertEquals(warnings("There"), emptyList<String>())
            assertEquals(warnings("Gone"), listOf("The selected test profile Gone does not exist, using a new one named Gone"))
        } finally {
            base.toFile().deleteRecursively()
        }
    }

    fun `a profile for connections that is gone is logged and the selected one stays`() {
        val profiles = ProfileTestUtil.createProfiles()
        lateinit var overriding: SelectedProfiles
        val warnings = LogCapture.warnings("connections") { overriding = profiles.overriding(mapOf(GUIProfile to "No such profile")) }
        assertEquals(warnings.size, 1)
        assertSame(overriding.gui, profiles.gui)
    }

    fun `the id of an account that is gone is known`() {
        val profile = AccountProfile()
        assertNull(profile.absent)
        Jackson.MAPPER.readerForUpdating(profile).readValue<AccountProfile>("""{"selected": "gone"}""")
        assertEquals(profile.absent, "gone")
        assertNull(profile.selected)
    }
}
