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
import org.libreblock.properties.LibreBlockProperties
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.terminal.RunConfiguration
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

    private class Storage : CliktCommand() {
        val storage by StorageArgument()
        override fun run() = Unit
    }

    @Test
    fun `the resource pack folder is a launch option, by default in the game directory`(@TempDir dir: Path) {
        val home = RunConfiguration.home
        val assets = AssetsOptions.path
        val profiles = ProfileOptions.path
        val folder = PackService.folder
        try {
            Storage().apply { parse(listOf("--home", dir.toString())) }.storage.apply()
            assertEquals(dir / "resourcepacks", PackService.folder)
            Storage().apply { parse(listOf("--home", dir.toString(), "--resource-packs", (dir / "packs").toString())) }.storage.apply()
            assertEquals(dir / "packs", PackService.folder)
        } finally {
            RunConfiguration.home = home
            AssetsOptions.path = assets
            ProfileOptions.path = profiles
            PackService.folder = folder
        }
    }
}
