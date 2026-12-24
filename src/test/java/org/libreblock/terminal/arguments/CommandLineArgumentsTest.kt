/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.terminal.arguments

import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertFalse
import org.libreblock.properties.git.GitP
import org.libreblock.properties.general.GeneralP
import org.libreblock.properties.LibreBlockP
import org.libreblock.gui.rendering.system.window.WindowFactory
import org.libreblock.gui.rendering.system.base.RenderSystemFactory
import org.libreblock.gui.eros.Eros
import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.modding.loader.ModOptions
import org.libreblock.properties.LibreBlockProperties
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.terminal.RunConfiguration
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div

class CommandLineArgumentsTest {

    @Test
    fun `no error during creation`() {
        CommandLineArguments.parse(emptyArray())
    }

    @Test
    fun `version before the build info is loaded`() {
        assertEquals(0, assertThrows<ProgramResult> { CommandLineArguments.parse(listOf("--version")) }.statusCode)
        assertEquals(LibreBlockPropertiesLoader.read()!!.general.name, LibreBlockProperties.general.name)
    }

    @Test
    fun `unknown launch options are ignored`() {
        CommandLineArguments.parse(listOf("--accessToken", "token", "--userType", "--quickPlayFoo=1", "extra"))
    }

    @Test
    fun `a version value is a launcher option and does not print the version`() {
        CommandLineArguments.parse(listOf("--version", "26.4", "--gameDir", "game"))
        assertEquals(0, assertThrows<ProgramResult> { CommandLineArguments.parse(listOf("--version", "--no-color")) }.statusCode)
    }

    @Test
    fun `two worlds to join are a usage error`() {
        try {
            assertThrows<UsageError> { CommandLineArguments.parse(listOf("--local", "--singleplayer", "00000000-0000-0000-0000-000000000001")) }
        } finally {
            CommandLineArguments.parse(listOf())
        }
    }

    @Test
    fun `without a window or graphics library rendering has to be off`() {
        val window = WindowFactory.factory
        val system = RenderSystemFactory.factory
        val eros = Eros.disabled
        try {
            for (option in listOf("--window-api", "--render-api")) {
                val error = assertThrows<UsageError> { CommandLineArguments.parse(listOf(option, "none")) }
                assertEquals(option, error.paramName)
                CommandLineArguments.parse(listOf(option, "none", "--no-rendering"))
                CommandLineArguments.parse(listOf(option, "none", "--headless"))
            }
        } finally {
            CommandLineArguments.parse(listOf())
            Eros.disabled = eros
            WindowFactory.factory = window
            RenderSystemFactory.factory = system
        }
    }

    @Test
    fun `every option has a description`() {
        assertEquals(emptyList<String>(), CommandLineArguments.registeredOptions().filter { it.optionHelp(CommandLineArguments.currentContext).isBlank() }.map { it.names.toString() })
    }

    @Test
    fun `a build from a tag looks for updates, one from another branch does not`() {
        val previous: LibreBlockP? = LibreBlockProperties
        fun canUpdate(branch: String?, updates: Boolean = true, dirty: Boolean = false): Boolean {
            LibreBlockProperties = LibreBlockP(GeneralP("1.0", 0L, true, updates), GitP(branch, "0123456789abcdef", "0123456789", dirty))
            return LibreBlockProperties.canUpdate()
        }
        try {
            assertTrue(canUpdate(null))
            assertTrue(canUpdate("master"))
            assertFalse(canUpdate("feature"))
            assertFalse(canUpdate(null, updates = false))
            assertFalse(canUpdate(null, dirty = true))
        } finally {
            LibreBlockProperties = previous ?: LibreBlockPropertiesLoader.UNKNOWN
        }
    }

    @Test
    fun `the build info names the commit, also of a checked out tag`() {
        assumeTrue(Files.exists(Path.of(".git")))
        val git = LibreBlockPropertiesLoader.read()!!.git
        assertNotNull(git)
        assertNotEquals("HEAD", git!!.branch)
    }

    private class Storage : CliktCommand() {
        val storage by StorageArgument()
        override fun run() = Unit
    }

    private fun <T> withStorageState(action: () -> T): T {
        val home = RunConfiguration.home
        val assets = AssetsOptions.path
        val profiles = ProfileOptions.path
        val folder = PackService.folder
        val mods = ModOptions.path
        try {
            return action()
        } finally {
            RunConfiguration.home = home
            AssetsOptions.path = assets
            ProfileOptions.path = profiles
            PackService.folder = folder
            ModOptions.path = mods
        }
    }

    @Test
    fun `the resource pack folder is a launch option, by default in the game directory`(@TempDir dir: Path) = withStorageState {
        Storage().apply { parse(listOf("--home", dir.toString())) }.storage.apply()
        assertEquals(dir / "resourcepacks", PackService.folder)
        Storage().apply { parse(listOf("--home", dir.toString(), "--resource-packs", (dir / "packs").toString())) }.storage.apply()
        assertEquals(dir / "packs", PackService.folder)
    }

    @Test
    fun `home redirects every derived directory`(@TempDir dir: Path) = withStorageState {
        Storage().apply { parse(listOf("--home", dir.toString())) }.storage.apply()
        assertEquals(dir, RunConfiguration.home)
        assertEquals(dir / "assets", AssetsOptions.path)
        assertEquals(dir / "profiles", ProfileOptions.path)
        assertEquals(dir / "mods", ModOptions.path)
        assertEquals(dir / "resourcepacks", PackService.folder)
    }

    @Test
    fun `explicit assets and profiles override home defaults`(@TempDir dir: Path) = withStorageState {
        val home = dir / "home"
        val assets = dir / "custom-assets"
        val profiles = dir / "custom-profiles"
        Files.createDirectories(home)
        Files.createDirectories(assets)
        Files.createDirectories(profiles)
        Storage().apply {
            parse(listOf(
                "--home", home.toString(),
                "--assets", assets.toString(),
                "--profiles", profiles.toString(),
            ))
        }.storage.apply()
        assertEquals(home, RunConfiguration.home)
        assertEquals(assets, AssetsOptions.path)
        assertEquals(profiles, ProfileOptions.path)
        assertEquals(home / "mods", ModOptions.path)
        assertEquals(home / "resourcepacks", PackService.folder)
    }

    @Test
    fun `only the explicitly overridden directory is redirected away from home`(@TempDir dir: Path) = withStorageState {
        val home = dir / "home"
        val assets = dir / "custom-assets"
        Files.createDirectories(home)
        Files.createDirectories(assets)
        Storage().apply {
            parse(listOf("--home", home.toString(), "--assets", assets.toString()))
        }.storage.apply()
        assertEquals(assets, AssetsOptions.path)
        assertEquals(home / "profiles", ProfileOptions.path)

        val profiles = dir / "custom-profiles"
        Files.createDirectories(profiles)
        Storage().apply {
            parse(listOf("--home", home.toString(), "--config", profiles.toString()))
        }.storage.apply()
        assertEquals(home / "assets", AssetsOptions.path)
        assertEquals(profiles, ProfileOptions.path)
    }

    @Test
    fun `storage folders need not exist yet`(@TempDir dir: Path) = withStorageState {
        for (option in listOf("--home", "--assets", "--profiles")) {
            Storage().apply { parse(listOf(option, (dir / "new" / "folder").toString())) }.storage.apply()
        }
        assertEquals(dir / "new" / "folder", RunConfiguration.home)
        assertEquals(dir / "new" / "folder" / "assets", AssetsOptions.path)
    }

    @Test
    fun `a file or an unreadable folder is no storage folder`(@TempDir dir: Path) = withStorageState {
        val file = Files.createFile(dir / "file")
        assertThrows<UsageError> { Storage().parse(listOf("--assets", file.toString())) }
        val locked = Files.createDirectory(dir / "locked").toFile()
        if (!locked.setReadable(false) || locked.canRead()) return@withStorageState // root reads everything
        try {
            assertThrows<UsageError> { Storage().parse(listOf("--assets", locked.path)) }
        } finally {
            locked.setReadable(true)
        }
    }
}
