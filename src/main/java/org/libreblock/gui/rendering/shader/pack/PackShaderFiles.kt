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

package org.libreblock.gui.rendering.shader.pack

import de.bixilon.kutil.stream.InputStreamUtil.readAsString
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.session.packRevision
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException

/** The shader files of the selected packs as they were at one [revision] of the assets, null for those that can not be read, and the client's own ones for all others: those of the game are not used */
class PackShaderFiles(val revision: Any? = null, private val texts: Map<ResourceLocation, String?> = emptyMap()) : (ResourceLocation) -> PackShaderSource.File? {
    /** Whether a selected pack has any */
    val supplied get() = texts.isNotEmpty()

    override fun invoke(file: ResourceLocation): PackShaderSource.File? {
        if (file !in texts) return PackShaders.builtin(file)
        val text = texts[file]
        if (text == null) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Failed to load shader source at $file" }
        return PackShaderSource.File(text, true)
    }

    companion object {
        private val SUFFIXES = listOf(".vsh", ".fsh", ".glsl")

        fun read(assets: AssetsManager): PackShaderFiles {
            val revision = assets.packRevision
            val packs = (assets as? SessionAssetsManager)?.packs ?: return PackShaderFiles(revision)
            return PackShaderFiles(revision, SUFFIXES.flatMap { packs.listAssets("shaders/", it) }.filter(packs::supplies).associateWith { text(packs, it) })
        }

        private fun text(assets: AssetsManager, file: ResourceLocation) = try {
            assets.getOrNull(file)?.readAsString()
        } catch (_: IOException) {
            null
        }
    }
}
