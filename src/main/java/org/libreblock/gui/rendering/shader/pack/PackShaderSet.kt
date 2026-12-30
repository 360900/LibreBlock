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

import org.libreblock.data.registries.identified.ResourceLocation

/** The [sources] of the families that packs change, made of [files], and the [errors] in the variants that the [options] need, one for each pipeline */
class PackShaderSet(
    val files: PackShaderFiles, val sources: Map<PackShaderFamily, List<PackProgramSource>>, val options: PackShaderOptions,
    val errors: List<PackShaderException> = emptyList(), val unreadable: Map<PackShaderVariant, PackShaderException> = emptyMap(),
) {

    /** Every file is read once */
    private class Files(private val read: (ResourceLocation) -> PackShaderSource.File?) {
        private val files = HashMap<ResourceLocation, PackShaderSource.File?>()

        operator fun get(file: ResourceLocation) = files.getOrPut(file) { read(file) }

        /** Whether a pack supplies [file] or one of its includes, in branches that are not compiled too */
        fun supplied(file: ResourceLocation, seen: MutableSet<ResourceLocation> = HashSet()): Boolean {
            if (!seen.add(file)) return false
            val source = this[file] ?: return false
            return source.pack || PackShaderSource.includes(source.text ?: return false).any { supplied(it, seen) }
        }
    }

    companion object {
        private fun check(source: PackProgramSource): PackShaderException? = try {
            source.code
            null
        } catch (error: PackShaderException) {
            error
        }

        /** Only the families that a pack changes are resolved; [defines] are those of the device */
        fun read(shaders: PackShaderFiles, families: List<PackShaderFamily>, options: PackShaderOptions, defines: Map<String, String>, read: (ResourceLocation) -> PackShaderSource.File?): PackShaderSet {
            val files = Files(read)
            val sources = LinkedHashMap<PackShaderFamily, List<PackProgramSource>>()
            val unreadable = LinkedHashMap<PackShaderVariant, PackShaderException>()
            for (family in families) {
                if (!files.supplied(family.vertex) && !files.supplied(family.fragment)) continue
                sources[family] = family.variants.mapNotNull { variant ->
                    try {
                        PackProgramSource.of(family, variant, defines, files::get)
                    } catch (error: PackShaderException) {
                        unreadable[variant] = error
                        null
                    }
                }
            }
            val compiled = sources.values.flatten().filter { it.variant.required(options) }.parallelStream().map { source -> List(source.variant.pipelines) { check(source) } }.toList()
            val errors = unreadable.filterKeys { it.required(options) }.flatMap { (variant, error) -> List(variant.pipelines) { error } } + compiled.flatten().filterNotNull()
            return PackShaderSet(shaders, sources, options, errors, unreadable)
        }
    }
}
