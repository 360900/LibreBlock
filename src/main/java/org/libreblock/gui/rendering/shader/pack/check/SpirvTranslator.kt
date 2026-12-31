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

package org.libreblock.gui.rendering.shader.pack.check

import org.libreblock.gui.rendering.shader.pack.PackShaderException
import org.lwjgl.PointerBuffer
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.spvc.Spvc.*
import java.nio.IntBuffer

/** Turns a checked module into the GLSL 3.30 that OpenGL draws with; from any thread */
object SpirvTranslator {
    private const val VERSION = 330
    private val MAIN = Regex("""(?m)^void main\((?:void)?\)""")

    /** What an input attachment is called and the layer of its texture array, by its index */
    private val ATTACHMENTS = listOf("DepthBoundsSampler" to 0, "AccumulateSampler" to 0, "Bins0" to 0, "Bins1" to 1)

    /** OpenGL links by generated names; arrays and matrices with different declarations at the two ends are split into individual locations. */
    fun translate(module: SpirvModule, varyings: List<SpirvModule.Value>, prefix: String, split: Boolean, vertex: Boolean): String = MemoryStack.stackPush().use { stack ->
        val names = varyings.associate { it.id to if (split && it.compound) "${prefix}compound${it.location}" else "${prefix}value${it.location}" }
        val pointer = stack.mallocPointer(1)
        if (spvc_context_create(pointer) != SPVC_SUCCESS) throw PackShaderException("No memory to translate the shader")
        val context = pointer[0]
        val words = MemoryUtil.memAllocInt(module.words.size).put(module.words).flip() // too large for the stack
        try {
            val code = attachments(module, compile(context, words, pointer, module, names))
            if (split) splitVaryings(code, varyings, names, prefix, vertex) else code
        } finally {
            MemoryUtil.memFree(words)
            spvc_context_destroy(context)
        }
    }

    private fun compile(context: Long, words: IntBuffer, pointer: PointerBuffer, module: SpirvModule, names: Map<Int, String>): String {
        fun check(result: Int) {
            if (result != SPVC_SUCCESS) throw PackShaderException("Couldn't translate the shader: ${spvc_context_get_last_error_string(context)}")
        }
        check(spvc_context_parse_spirv(context, words, words.remaining().toLong(), pointer))
        check(spvc_context_create_compiler(context, SPVC_BACKEND_GLSL, pointer[0], SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, pointer))
        val compiler = pointer[0]
        check(spvc_compiler_create_compiler_options(compiler, pointer))
        val options = pointer[0]
        check(spvc_compiler_options_set_uint(options, SPVC_COMPILER_OPTION_GLSL_VERSION, VERSION))
        for ((option, value) in listOf(
            SPVC_COMPILER_OPTION_GLSL_ES to false,
            SPVC_COMPILER_OPTION_GLSL_VULKAN_SEMANTICS to false,
            SPVC_COMPILER_OPTION_GLSL_ENABLE_420PACK_EXTENSION to false,
            SPVC_COMPILER_OPTION_GLSL_SUPPORT_NONZERO_BASE_INSTANCE to false,
            SPVC_COMPILER_OPTION_GLSL_SEPARATE_SHADER_OBJECTS to false,
        )) check(spvc_compiler_options_set_bool(options, option, value))
        check(spvc_compiler_install_compiler_options(compiler, options))
        for ((id, name) in names) spvc_compiler_set_name(compiler, id, name)
        for (uniform in module.uniforms) uniform.attachment?.let { spvc_compiler_set_name(compiler, uniform.id, ATTACHMENTS[it].first) }
        check(spvc_compiler_compile(compiler, pointer))
        return MemoryUtil.memUTF8(pointer[0])
    }

    /** Keeps the original aggregate for shader code and transfers its elements at the stage boundary. */
    private fun splitVaryings(generated: String, varyings: List<SpirvModule.Value>, names: Map<Int, String>, prefix: String, vertex: Boolean): String {
        var code = generated
        val transfers = StringBuilder()
        val direction = if (vertex) "out" else "in"
        for (value in varyings.filter { it.compound }) {
            val name = names.getValue(value.id)
            val declaration = Regex("""(?m)^(.*?)\b$direction (.+) $name(\[[^\r\n;]+\])?;$""").find(code) ?: throw PackShaderException("Couldn't find the value $name of the translated shader")
            val (qualifiers, type, array) = declaration.destructured
            val numeric = value.numeric!!
            val slotType = if (numeric.columns > 1) "vec${numeric.components}" else type
            val replacement = buildString {
                appendLine("$type $name$array;")
                for (index in 0 until value.length) {
                    val element = if (value.type is SpirvModule.Array) "$name[$index]" else name
                    for (column in 0 until numeric.columns) {
                        val slot = "${prefix}value${value.location + index * numeric.columns + column}"
                        val part = if (numeric.columns > 1) "$element[$column]" else element
                        appendLine("$qualifiers$direction $slotType $slot;")
                        transfers.appendLine(if (vertex) "    $slot = $part;" else "    $part = $slot;")
                    }
                }
            }
            code = code.replaceRange(declaration.range, replacement)
        }
        if (transfers.isEmpty()) return code

        // A wrapper also copies the vertex outputs when the original entry point returns early.
        val entryPoint = "${prefix}main"
        return buildString {
            appendLine(code.replaceFirst(MAIN, "void $entryPoint()"))
            appendLine("void main()")
            appendLine("{")
            if (vertex) appendLine("    $entryPoint();")
            append(transfers)
            if (!vertex) appendLine("    $entryPoint();")
            appendLine("}")
        }
    }

    /** The attachments are layers of texture arrays here, not textures */
    private fun attachments(module: SpirvModule, code: String): String {
        var code = code
        for (index in module.uniforms.mapNotNull { it.attachment }) {
            val (name, layer) = ATTACHMENTS[index]
            code = code.replace("uniform sampler2D $name;", "uniform sampler2DArray $name;").replace("texelFetch($name, ivec2(gl_FragCoord.xy), 0)", "texelFetch($name, ivec3(ivec2(gl_FragCoord.xy), $layer), 0)")
        }
        return code
    }
}
