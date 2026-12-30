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
import org.libreblock.gui.rendering.shader.pack.PackShaderSource
import org.lwjgl.system.APIUtil.apiGetFunctionAddress
import org.lwjgl.system.JNI
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.shaderc.Shaderc
import org.lwjgl.util.shaderc.Shaderc.*
import org.lwjgl.util.spvc.Spvc
import java.nio.ByteBuffer

/**
 * Compiles shaders of resource packs for Vulkan 1.2, whose rules they follow whatever draws with them, and validates the result; from any thread.
 * Only this and [SpirvTranslator] use the libraries for that. Without them ([missing]) the client draws with its own shaders, whatever the packs have.
 */
object SpirvCompiler {
    /** The library for shaderc has the validator too, which LWJGL has no functions for */
    private class Validator {
        val create = function("spvContextCreate")
        val destroy = function("spvContextDestroy")
        val environment = function("spvParseTargetEnv")
        val validate = function("spvValidateBinary")

        private fun function(name: String) = apiGetFunctionAddress(Shaderc.getLibrary(), name)
    }

    private val validator by lazy { Validator() }

    /** Why there are no libraries on this system, null if there are */
    val missing: String? = load()

    private fun load(): String? = try {
        Shaderc.getLibrary()
        Spvc.getLibrary()
        validator
        null
    } catch (error: LinkageError) {
        error.toString()
    } catch (error: NullPointerException) { // a library without the function
        error.toString()
    }

    fun compile(source: PackShaderSource, vertex: Boolean): SpirvModule {
        missing?.let { throw PackShaderException("No shader compiler on this system: $it") }
        val compiler = shaderc_compiler_initialize()
        val options = shaderc_compile_options_initialize()
        val code = MemoryUtil.memUTF8(source.vulkan, false) // too large for the stack
        val name = MemoryUtil.memUTF8(source.name)
        val entry = MemoryUtil.memUTF8("main")
        try {
            shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_2)
            shaderc_compile_options_set_auto_bind_uniforms(options, true) // the binding is no part of the contract
            shaderc_compile_options_set_auto_map_locations(options, source.older)
            shaderc_compile_options_set_optimization_level(options, shaderc_optimization_level_zero) // keeps what is not used
            shaderc_compile_options_set_suppress_warnings(options)
            val result = shaderc_compile_into_spv(compiler, code, if (vertex) shaderc_vertex_shader else shaderc_fragment_shader, name, entry, options)
            if (result == 0L) throw PackShaderException("Couldn't parse GLSL: no result")
            try {
                if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) {
                    throw PackShaderException("Couldn't parse GLSL: ${source.translate(shaderc_result_get_error_message(result).orEmpty())}")
                }
                return module(shaderc_result_get_bytes(result)!!, source.name, vertex)
            } finally {
                shaderc_result_release(result)
            }
        } finally {
            MemoryUtil.memFree(entry)
            MemoryUtil.memFree(name)
            MemoryUtil.memFree(code)
            shaderc_compile_options_release(options)
            shaderc_compiler_release(compiler)
        }
    }

    /** The interface of the compiled [code] of the shader [name], once it is valid */
    fun module(code: ByteBuffer, name: String, vertex: Boolean): SpirvModule {
        validate(code)?.let { throw PackShaderException("${if (vertex) "VERTEX" else "FRAGMENT"} shader ($name) SPIR-V failed validation with error: $it") }
        return SpirvModule(code)
    }

    /** The name of the first error in [code], null if it is valid */
    private fun validate(code: ByteBuffer): String? = MemoryStack.stackPush().use { stack ->
        val environment = stack.callocInt(1)
        JNI.invokePPI(MemoryUtil.memAddress(stack.ASCII("vulkan1.2")), MemoryUtil.memAddress(environment), validator.environment)
        val context = JNI.invokeP(environment[0], validator.create)
        try {
            val result = JNI.invokePPPPI(context, MemoryUtil.memAddress(code), code.remaining().toLong() / Int.SIZE_BYTES, 0L, validator.validate)
            if (result == 0) null else "SPV_${ERRORS.getOrNull(-result - 1) ?: "ERROR_$result"}"
        } finally {
            JNI.invokePV(context, validator.destroy)
        }
    }

    /** The errors of SPIRV-Tools by their number, -1 is the first */
    private val ERRORS = arrayOf(
        "ERROR_INTERNAL", "ERROR_OUT_OF_MEMORY", "ERROR_INVALID_POINTER", "ERROR_INVALID_BINARY", "ERROR_INVALID_TEXT", "ERROR_INVALID_TABLE", "ERROR_INVALID_VALUE", "ERROR_INVALID_DIAGNOSTIC", "ERROR_INVALID_LOOKUP",
        "ERROR_INVALID_ID", "ERROR_INVALID_CFG", "ERROR_INVALID_LAYOUT", "ERROR_INVALID_CAPABILITY", "ERROR_INVALID_DATA", "ERROR_MISSING_EXTENSION", "ERROR_WRONG_VERSION", "ERROR_FNVAR",
    )
}
