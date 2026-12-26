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

/**
 * One stage of a program: a shader file with its includes and defines. A line `#include <namespace:name.glsl>` stands for `assets/<namespace>/shaders/include/<name>.glsl`, as often as it is there.
 * Packs write GLSL for Vulkan: its names for vertices and instances, bindings and subpass inputs become those of OpenGL.
 * [files] are all files it is made of, by the number the compiler knows them under.
 */
class PackShaderSource private constructor(val files: List<ResourceLocation>, val code: String) {
    val file get() = files.first()

    /** The compiler's messages in [log] with the names of the files they are about */
    fun translate(log: String): String = log.trim().lines().joinToString("\n") { line ->
        for (pattern in POSITIONS) {
            val match = pattern.find(line) ?: continue
            val file = files.getOrNull(match.groupValues[1].toIntOrNull() ?: continue) ?: continue
            return@joinToString line.replaceRange(match.range, "$file:${match.groupValues[2]}: ")
        }
        line
    }

    /** The file and line that has [name] first, null if none has */
    fun find(name: String): String? {
        val word = Regex("\\b${Regex.escape(name)}\\b")
        var file = file
        var number = 1
        for (line in code.lineSequence()) {
            val place = PLACE.matchEntire(line)
            if (place != null) {
                number = place.groupValues[1].toIntOrNull() ?: 0
                file = files.getOrNull(place.groupValues[2].toIntOrNull() ?: 0) ?: file
                continue
            }
            if (word.containsMatchIn(line)) return "$file:$number"
            number++
        }
        return null
    }

    /** [text] of a shader file, [pack] if a selected pack supplies it instead of the game */
    class File(val text: String, val pack: Boolean)

    private class Resolver(val read: (ResourceLocation) -> File?) {
        val files = ArrayList<ResourceLocation>()
        val output = StringBuilder()
        private val texts = HashMap<ResourceLocation, List<String>?>()

        private fun text(file: ResourceLocation) = texts.getOrPut(file) { read(file)?.text?.lines() }
        private fun lines(file: ResourceLocation) = text(file) ?: throw PackShaderException("Missing shader file $file")

        private fun line(next: Int, index: Int) = output.append("#line ").append(next).append(' ').append(index).append('\n')

        private fun header(defines: Map<String, String>) {
            output.append(SEPARATE).append('\n')
            for ((name, value) in defines) output.append("#define ").append(name).append(' ').append(value).append('\n')
        }

        fun main(file: ResourceLocation, defines: Map<String, String>) {
            files += file
            val lines = lines(file)
            val version = lines.indexOfFirst { VERSION.containsMatchIn(it) }
            if (version < 0) {
                output.append(DEFAULT_VERSION).append('\n')
                header(defines)
                line(1, 0)
            }
            append(file, 0, listOf(file)) { if (it == version) { header(defines); line(it + 2, 0) } }
        }

        /** [parents] are the files that are being included, [file] the last of them */
        private fun append(file: ResourceLocation, index: Int, parents: List<ResourceLocation>, after: (Int) -> Unit = {}) {
            for ((number, line) in lines(file).withIndex()) {
                val path = INCLUDE.matchEntire(line)?.groupValues?.get(1)
                if (path == null) output.append(openGl(line)).append('\n') else include(number, path, parents, index)
                if (BRANCH.containsMatchIn(line)) line(number + 2, index) // the ones in a skipped branch do not count
                if (output.length > MAX_LENGTH) throw PackShaderException("$file:${number + 1}: the shader is too large with its includes")
                after(number)
            }
        }

        private fun include(number: Int, path: String, parents: List<ResourceLocation>, index: Int) {
            // the compiler reports it, unless the line is in a branch that is not compiled
            fun fail(problem: String) = output.append("#error ").append(problem).append('\n')
            val include = try {
                ResourceLocation.of(path.trim()).let { ResourceLocation(it.namespace, "shaders/include/${it.path}") }
            } catch (_: IllegalArgumentException) {
                fail("invalid include $path")
                return
            }
            if (include in parents) {
                output.append('\n')
                return
            }
            if (text(include) == null) {
                fail("missing include $include")
                return
            }
            var id = files.indexOf(include)
            if (id < 0) id = files.size.also { files += include }
            line(1, id)
            append(include, id, parents + include)
            line(number + 2, index)
        }
    }

    companion object {
        private val INCLUDE = Regex("^\\s*#\\s*include\\s*[<\"]([^>\"]+)[>\"]\\s*(?://.*)?$")
        private val VERSION = Regex("^\\s*#\\s*version\\b")
        private val BRANCH = Regex("^\\s*#\\s*(?:else|elif|endif)\\b")
        private val PLACE = Regex("#line (\\d+) (\\d+)")
        private const val DEFAULT_VERSION = "#version 330 core"

        /** The stages match their values by location, which GLSL 330 only knows with this extension */
        private const val SEPARATE = "#extension GL_ARB_separate_shader_objects : enable"
        private const val MAX_LENGTH = 1 shl 22

        /** `file:line(column): `, `file(line) : ` and `ERROR: file:line: ` */
        private val POSITIONS = listOf(Regex("^(\\d+):(\\d+)\\(\\d+\\):\\s*"), Regex("^(\\d+)\\((\\d+)\\)\\s*:\\s*"), Regex("(?<=^(?:ERROR|WARNING): )(\\d+):(\\d+):\\s*"))

        private val VERTEX = Regex("\\bgl_VertexIndex\\b")
        private val INSTANCE = Regex("\\bgl_InstanceIndex\\b")
        private val LAYOUT = Regex("\\blayout\\s*\\(([^)]*)\\)")
        private val BINDING = Regex("^\\s*(?:binding|set|input_attachment_index)\\s*=")
        private val SUBPASS = Regex("\\bsubpassInput\\b")
        private val LOAD = Regex("\\bsubpassLoad\\s*\\(\\s*(\\w+)\\s*\\)")

        /** The layer of the transmittance texture the second half of the bins is in */
        private const val SECOND_BINS = "Bins1"

        internal fun openGl(line: String): String {
            var line = line
            if ("gl_" in line) line = line.replace(VERTEX, "gl_VertexID").replace(INSTANCE, "gl_InstanceID")
            if ("layout" in line) line = line.replace(LAYOUT) { match ->
                val qualifiers = match.groupValues[1].split(',')
                val kept = qualifiers.filterNot(BINDING::containsMatchIn)
                if (kept.size == qualifiers.size) match.value else if (kept.isEmpty()) "" else kept.joinToString(",", "layout(", ")")
            }
            if ("subpass" in line) line = line.replace(SUBPASS, "sampler2DArray").replace(LOAD) { match ->
                val name = match.groupValues[1]
                "texelFetch($name, ivec3(ivec2(gl_FragCoord.xy), ${if (name == SECOND_BINS) 1 else 0}), 0)"
            }
            return line
        }

        fun resolve(file: ResourceLocation, defines: Map<String, String>, read: (ResourceLocation) -> File?): PackShaderSource {
            val resolver = Resolver(read)
            resolver.main(file, defines)
            return PackShaderSource(resolver.files, resolver.output.toString())
        }
    }
}
