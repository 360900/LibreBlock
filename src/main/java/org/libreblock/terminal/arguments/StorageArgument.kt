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

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.RawOption
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.validate
import com.github.ajalt.clikt.parameters.types.file
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.modding.loader.ModOptions
import org.libreblock.terminal.RunConfiguration
import java.io.File
import kotlin.io.path.div

/** A folder that need not exist yet; one that does must be readable. */
private fun RawOption.folder() = file(mustExist = false, canBeFile = false).validate { if (it.exists() && !it.canRead()) fail("directory \"$it\" is not readable.") }

class StorageArgument : OptionGroup(), AppliedArgument {
    private val homeOption by option("--home", help = "Folder for everything LibreBlock stores").folder()
    private val assetsOption by option("--assets", help = "Folder for downloaded assets").folder()
    private val profilesOption by option("--profiles", "--config", help = "Folder for the settings profiles").folder()
    val resourcePacks by option("--resource-packs", help = "Folder for resource packs").file(mustExist = false, canBeFile = false)

    val home: File get() = homeOption ?: RunConfiguration.home.toFile()

    override fun apply() {
        RunConfiguration.home = home.toPath()
        AssetsOptions.path = assetsOption?.toPath() ?: (RunConfiguration.home / "assets")
        ProfileOptions.path = profilesOption?.toPath() ?: if (homeOption != null) RunConfiguration.home / "profiles" else ProfileOptions.path
        ModOptions.path = RunConfiguration.home / "mods"
        PackService.folder = resourcePacks?.toPath() ?: (RunConfiguration.home / "resourcepacks")
    }
}
