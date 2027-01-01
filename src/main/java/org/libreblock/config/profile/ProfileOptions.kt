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

package org.libreblock.config.profile

import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.terminal.RunConfiguration
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.Path

object ProfileOptions {
    var path: Path = run {
        return@run when (PlatformInfo.OS) {
            OSTypes.LINUX -> RunConfiguration.xdg("XDG_CONFIG_HOME", ".config") / "libreblock"
            else -> RunConfiguration.home
        }
    }
    var hotReloading = true
    var saving = true

    /** Creates the settings folder, nothing starts without it; returns what the user can do when that is not possible. */
    fun create(): String? = try {
        Files.createDirectories(path)
        // one that holds settings may be read-only on purpose
        if (!Files.isReadable(path)) "The settings folder $path is not readable. Change that, $OTHER"
        else if (!Files.isExecutable(path)) "The settings folder $path can not be entered. Change that, $OTHER"
        else if (Files.isWritable(path) || Files.newDirectoryStream(path).use { it.any() }) null
        else "The settings folder $path is not writable. Change that, $OTHER"
    } catch (error: IOException) {
        "Can not create the settings folder $path (${error.javaClass.simpleName}: ${error.message}). Make the folder above it writable, $OTHER"
    } catch (error: DirectoryIteratorException) {
        "The settings folder $path can not be read (${error.cause}). Change that, $OTHER"
    }

    private const val OTHER = "or choose another place with --home or --profiles."
}
