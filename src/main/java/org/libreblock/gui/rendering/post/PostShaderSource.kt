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

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.shader.pack.*

/**
 * Resource pack shader source: `assets/<namespace>/shaders/<path>.<extension>`, with `#moj_import <namespace:path>` (from `shaders/include/`) and `#moj_import "path"` (relative to the importing file),
 * or with `#include` and the whole identifier of the file in `shaders/include/`.
 */
object PostShaderSource {
    private val IMPORT = Regex("^\\s*#moj_import\\s*([<\"])([^>\"]+)[>\"]\\s*$")
    private val INCLUDE = Regex("^\\s*#\\s*include\\s*[<\"]([^>\"]+)[>\"]\\s*(?://.*)?$")

    private fun include(path: String) = ResourceLocation.of(path.trim()).let { ResourceLocation(it.namespace, "shaders/include/${it.path}") }

    /** The files of the vertex and the fragment stage of [pass] */
    fun stages(pass: PostPass) = listOf(ResourceLocation(pass.vertex.namespace, "shaders/${pass.vertex.path}.vsh"), ResourceLocation(pass.fragment.namespace, "shaders/${pass.fragment.path}.fsh"))

    /** The two stages of [pass], whose interface is all that the files of a pack can use. A stage with older imports states no locations: its values are matched by name. */
    fun load(pass: PostPass, defines: Map<String, String>, read: (ResourceLocation) -> PackShaderSource.File?): PackProgramSource {
        val (vertex, fragment) = stages(pass)
        val samplers = pass.inputs.map { it.sampler + "Sampler" }
        val variant = PackShaderVariant(pass.fragment.path, emptyMap(), emptyList(), listOf(PackBlock.GLOBALS), samplers, otherBlocks = pass.uniforms.keys + PostChain.SAMPLER_INFO)
        val family = PackShaderFamily(pass.fragment.path, vertex, fragment, 0, listOf(variant))
        try {
            return PackProgramSource(family, variant, stage(vertex, defines, read), stage(fragment, defines, read))
        } catch (error: PackShaderException) {
            throw PostShaderException((if (error.pipeline == null && !error.missing) PackProgramSource.failure(variant, error.message!!) else error).message!!)
        }
    }

    private fun stage(file: ResourceLocation, defines: Map<String, String>, read: (ResourceLocation) -> PackShaderSource.File?): PackShaderSource {
        if (read(file)?.text?.lineSequence()?.any(IMPORT::matches) != true) return PackShaderSource.resolve(file, defines, read = read)
        var pack = false
        val text = resolve(file, HashSet()) { path -> read(path)?.also { pack = pack || it.pack }?.text }
        return PackShaderSource.resolve(file, defines, older = true) { if (it == file) PackShaderSource.File(text, pack) else read(it) }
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
