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
 * [vulkan] is what a compiler for Vulkan takes; only the client's own files go to OpenGL without it, as [plain] code.
 * [files] are all files it is made of, by the number the compiler knows them under; [pack] if a selected pack supplies one of them, [older] if it states no locations.
 */
class PackShaderSource private constructor(val files: List<ResourceLocation>, val vulkan: String, val pack: Boolean, val older: Boolean) {
    val file get() = files.first()
    val name get() = name(file)

    /** One of the client's own files for OpenGL 3.3. The stages match their values by name, which needs no extension. */
    val plain: String by lazy { openGl(vulkan.replace(SEPARATE, "").replace(if (file.path.endsWith(".vsh")) VERTEX_VALUE else FRAGMENT_VALUE, "")) }

    /** The compiler's messages in [log] with the names of the files they are about */
    fun translate(log: String): String = log.trim().lines().joinToString("\n") { line ->
        for (pattern in POSITIONS) {
            val match = pattern.find(line) ?: continue
            val file = files.getOrNull(match.groupValues[1].toIntOrNull() ?: continue) ?: continue
            return@joinToString line.replaceRange(match.range, "${name(file)}:${match.groupValues[2]}: ")
        }
        line
    }

    /** [text] of a shader file, null if it can not be read; [pack] if a selected pack supplies it instead of the game */
    class File(val text: String?, val pack: Boolean)

    private class Resolver(val read: (ResourceLocation) -> File?) {
        val files = ArrayList<ResourceLocation>()
        val output = StringBuilder()
        var pack = false
            private set
        private val texts = HashMap<ResourceLocation, List<String>?>()

        private fun text(file: ResourceLocation) = texts.getOrPut(file) { read(file)?.also { pack = pack || it.pack }?.text?.lines() }
        private fun lines(file: ResourceLocation) = text(file) ?: throw PackShaderException("Couldn't find source for ${if (file.path.endsWith(".vsh")) "VERTEX" else "FRAGMENT"} shader (${name(file)})", missing = true)

        private fun line(next: Int, index: Int) = output.append("#line ").append(next).append(' ').append(index).append('\n')

        private fun header(defines: Map<String, String>) {
            for ((name, value) in defines) output.append("#define ").append(name).append(' ').append(value).append('\n')
        }

        fun main(file: ResourceLocation, defines: Map<String, String>) {
            files += file
            val lines = lines(file)
            val version = lines.indexOfFirst { VERSION.containsMatchIn(it) }
            if (version < 0) {
                header(defines)
                line(1, 0)
            }
            append(file, 0, listOf(file)) { if (it == version) { header(defines); line(it + 2, 0) } }
        }

        /** [parents] are the files that are being included, [file] the last of them */
        private fun append(file: ResourceLocation, index: Int, parents: List<ResourceLocation>, after: (Int) -> Unit = {}) {
            for ((number, line) in lines(file).withIndex()) {
                val path = INCLUDE.matchEntire(line)?.groupValues?.get(1)
                if (path == null) output.append(line).append('\n') else include(number, path, parents, index)
                if (BRANCH.containsMatchIn(line)) line(number + 2, index) // the ones in a skipped branch do not count
                if (output.length > MAX_LENGTH) throw PackShaderException("${name(file)}:${number + 1}: the shader is too large with its includes")
                after(number)
            }
        }

        private fun include(number: Int, path: String, parents: List<ResourceLocation>, index: Int) {
            // the compiler reports it, unless the line is in a branch that is not compiled
            fun fail(problem: String) = output.append("#error ").append(problem).append('\n')
            val include = include(path)
            if (include == null) {
                fail("malformed id: $path")
                return
            }
            if (include in parents) {
                output.append('\n')
                return
            }
            if (text(include) == null) {
                fail("not found: ${name(include)}")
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
        private val VERSION = Regex("^\\s*#\\s*version\\s+(\\d+)")
        private val BRANCH = Regex("^\\s*#\\s*(?:else|elif|endif)\\b")
        private val SEPARATE = Regex("(?m)^#extension GL_ARB_separate_shader_objects : require$")

        /** The location of a value between the stages: an output of a vertex file, an input of a fragment file */
        private val VERTEX_VALUE = Regex("(?m)^layout\\(location = \\d+\\) (?=(?:flat )?out )")
        private val FRAGMENT_VALUE = Regex("(?m)^layout\\(location = \\d+\\) (?=(?:flat )?in )")
        private const val ROOT = "shaders/"
        private const val INCLUDES = "shaders/include/"
        private const val MAX_LENGTH = 1 shl 22

        /** `file:line(column): `, `file:line: `, `file(line) : ` and `ERROR: file:line: ` */
        private val POSITIONS = listOf(Regex("^(\\d+):(\\d+)\\(\\d+\\):\\s*"), Regex("^(\\d+):(\\d+):\\s*(?=error|warning)"), Regex("^(\\d+)\\((\\d+)\\)\\s*:\\s*"), Regex("(?<=^(?:ERROR|WARNING): )(\\d+):(\\d+):\\s*"))

        private val VERTEX = Regex("\\bgl_VertexIndex\\b")
        private val INSTANCE = Regex("\\bgl_InstanceIndex\\b")
        private val LAYOUT = Regex("\\blayout\\s*\\(([^)]*)\\)")
        private val BINDING = Regex("^\\s*(?:binding|set|input_attachment_index|component)\\s*=")
        private val SUBPASS = Regex("\\bsubpassInput\\b")
        private val LOAD = Regex("\\bsubpassLoad\\s*\\(\\s*(\\w+)\\s*\\)")

        /** The layer of the transmittance texture the second half of the bins is in */
        private const val SECOND_BINS = "Bins1"

        /** What compiler messages call [file]: an include as it is asked for, a shader without its extension */
        fun name(file: ResourceLocation) = ResourceLocation(file.namespace, if (file.path.startsWith(INCLUDES)) file.path.removePrefix(INCLUDES) else file.path.removePrefix(ROOT).substringBeforeLast('.')).toString()

        /** The client's own GLSL for Vulkan with the names of OpenGL, without bindings */
        internal fun openGl(code: String): String {
            val named = code.replace(VERTEX, "gl_VertexID").replace(INSTANCE, "gl_InstanceID").replace(LAYOUT) { match ->
                val qualifiers = match.groupValues[1].split(',')
                val kept = qualifiers.filterNot(BINDING::containsMatchIn)
                if (kept.size == qualifiers.size) match.value else if (kept.isEmpty()) "" else kept.joinToString(",", "layout(", ")")
            }
            return named.replace(SUBPASS, "sampler2DArray").replace(LOAD) { match ->
                val name = match.groupValues[1]
                "texelFetch($name, ivec3(ivec2(gl_FragCoord.xy), ${if (name == SECOND_BINS) 1 else 0}), 0)"
            }
        }

        /** The uniform with the id of the first vertex of a draw in [counted] code */
        const val FIRST = "libreblockFirstVertex"
        private val VERTEX_ID = Regex("\\bgl_VertexID\\b")
        private val OPENED = Regex("^\\s*#\\s*if")
        private val CLOSED = Regex("^\\s*#\\s*endif\\b")
        private val HEADER = Regex("^\\s*#\\s*(?:version|extension)\\b")

        /** [code] for OpenGL whose vertex ids start where the draw says, wherever its vertices are in their buffer */
        fun counted(code: String): String {
            if (!VERTEX_ID.containsMatchIn(code)) return code
            val lines = code.replace(VERTEX_ID, "(gl_VertexID - $FIRST)").lines().toMutableList()
            var line = lines.indexOfLast(HEADER::containsMatchIn)
            var depth = lines.take(line + 1).count(OPENED::containsMatchIn) - lines.take(line + 1).count(CLOSED::containsMatchIn)
            while (depth > 0) if (CLOSED.containsMatchIn(lines[++line])) depth-- // the translation asks for extensions in branches
            lines.add(line + 1, "uniform int $FIRST;")
            return lines.joinToString("\n")
        }

        /** The files that the lines of [text] include, in branches that are not compiled too */
        fun includes(text: String) = text.lineSequence().mapNotNull { INCLUDE.matchEntire(it)?.groupValues?.get(1)?.let(::include) }

        private fun include(path: String) = try {
            ResourceLocation.of(path.trim()).let { ResourceLocation(it.namespace, INCLUDES + it.path) }
        } catch (_: IllegalArgumentException) {
            null
        }

        /** [text] of [file] that has its includes already */
        fun of(file: ResourceLocation, text: String, pack: Boolean = false) = PackShaderSource(listOf(file), text, pack, false)

        /** An [older] file does not state the locations of its values and calls the vertex id as OpenGL does */
        fun resolve(file: ResourceLocation, defines: Map<String, String>, older: Boolean = false, read: (ResourceLocation) -> File?): PackShaderSource {
            val resolver = Resolver(read)
            resolver.main(file, defines)
            val text = resolver.output.toString()
            return PackShaderSource(resolver.files, if (older) text.replace(VERTEX_ID, "gl_VertexIndex") else text, resolver.pack, older)
        }
    }
}
