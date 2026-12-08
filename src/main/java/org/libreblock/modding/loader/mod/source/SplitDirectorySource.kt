/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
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

import de.bixilon.kutil.latch.ParentLatch
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.data.text.formatting.TextFormattable
import org.libreblock.modding.loader.LoaderUtil
import org.libreblock.modding.loader.mod.LibreBlockMod
import java.io.File
import java.io.FileInputStream

class SplitDirectorySource(
    val classes: File,
    val resources: File,
) : ModSource, TextFormattable {

    override fun process(mod: LibreBlockMod) {
        processResources(mod)

        val classes = classes.listFiles()!!

        for (sub in classes) {
            DirectorySource.scanClasses(mod, this.classes, sub)
        }
    }

    override fun toString(): String {
        return "directory:$classes | $resources"
    }

    override fun toText(): Any {
        return BaseComponent("directory:", TextComponent(classes.path).clickEvent(OpenFileClickEvent(classes)), " | ", TextComponent(resources.path).clickEvent(OpenFileClickEvent(resources)))
    }

    private fun processResources(mod: LibreBlockMod) {
        val assets = DirectoryAssetsManager(resources.toPath())
        assets.load(ParentLatch(0, mod.latch))
        mod.assetsManager = assets

        val manifestPath = File(resources.path + "/" + LoaderUtil.MANIFEST)
        mod.manifest = FileInputStream(manifestPath).readJson()
    }
}
