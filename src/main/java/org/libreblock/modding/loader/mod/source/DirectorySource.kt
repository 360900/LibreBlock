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

package org.libreblock.modding.loader.mod.source

import de.bixilon.kutil.stream.InputStreamUtil.readAll
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.data.text.formatting.TextFormattable
import org.libreblock.modding.loader.LoaderUtil
import org.libreblock.modding.loader.LoaderUtil.load
import org.libreblock.modding.loader.mod.LibreBlockMod
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.logging.LogOptions
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException

class DirectorySource(
    val directory: File,
) : ModSource, TextFormattable {

    init {
        if (!directory.isDirectory) throw FileNotFoundException("Not such directory: $directory")
    }

    override fun process(mod: LibreBlockMod) {
        val files = directory.listFiles()!!
        val assets = DirectoryAssetsManager(directory.toPath())
        assets.load()

        for (sub in files) {
            if (sub.isDirectory && sub.name == "assets") {
                continue
            }
            if (sub.isFile && sub.name == LoaderUtil.MANIFEST) {
                mod.manifest = FileInputStream(sub).readJson()
                continue
            }
            scanClasses(mod, directory, sub)
        }

        mod.assetsManager = assets
    }

    override fun toString(): String {
        return "directory:$directory"
    }

    override fun toText(): Any {
        return BaseComponent("directory:", TextComponent(directory.path).clickEvent(OpenFileClickEvent(directory)))
    }

    companion object {

        fun scanClasses(mod: LibreBlockMod, base: File, file: File) {
            if (file.isFile) {
                if (!file.name.endsWith(".class")) return

                val path = file.path.removePrefix(base.path).removePrefix(File.separator)
                if (LogOptions.verbose) {
                    Log.log(LogMessageType.MOD_LOADING, LogLevels.VERBOSE) { "Injecting class $path" }
                }
                mod.classLoader.load(path, FileInputStream(file).readAll())
            }
            if (file.isDirectory) {
                for (sub in file.listFiles()!!) {
                    scanClasses(mod, base, sub)
                }
            }
        }
    }
}
