/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.post

import de.bixilon.kutil.stream.InputStreamUtil.readAsString
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation

/**
 * Resource pack shader source: `assets/<namespace>/shaders/<path>.<extension>`, with `#moj_import <namespace:path>` (from `shaders/include/`) and `#moj_import "path"` (relative to the importing file),
 * or with `#include` and the whole identifier of the file in `shaders/include/`.
 */
object PostShaderSource {
    private val IMPORT = Regex("^\\s*#moj_import\\s*([<\"])([^>\"]+)[>\"]\\s*$")
    private val INCLUDE = Regex("^\\s*#\\s*include\\s*[<\"]([^>\"]+)[>\"]\\s*(?://.*)?$")

    private fun include(path: String) = ResourceLocation.of(path.trim()).let { ResourceLocation(it.namespace, "shaders/include/${it.path}") }

    fun load(assets: AssetsManager, id: ResourceLocation, extension: String): String {
        val file = ResourceLocation(id.namespace, "shaders/${id.path}.$extension")
        return resolve(file, HashSet()) { assets.getOrNull(it)?.readAsString() }
    }

    fun resolve(file: ResourceLocation, imported: MutableSet<ResourceLocation>, read: (ResourceLocation) -> String?): String {
        val source = read(file) ?: throw PostShaderException("Missing shader $file")
        val output = StringBuilder()
        for (line in source.lines()) {
            INCLUDE.matchEntire(line)?.let {
                val include = include(it.groupValues[1])
                if (imported.add(include)) output.append(resolve(include, imported, read))
                continue
            }
            val match = IMPORT.matchEntire(line)
            if (match == null) {
                output.appendLine(line)
                continue
            }
            val (kind, path) = match.destructured
            val include = if (kind == "<") {
                include(path)
            } else {
                ResourceLocation(file.namespace, file.path.substringBeforeLast('/') + "/" + path)
            }
            if (imported.add(include)) output.append(resolve(include, imported, read))
        }
        return output.toString()
    }
}
