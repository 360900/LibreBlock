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

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import org.junit.jupiter.api.Assertions.assertEquals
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
}
