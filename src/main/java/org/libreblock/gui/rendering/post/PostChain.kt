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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.ResourceLocation
import java.nio.ByteBuffer

class PostChain(
    val id: ResourceLocation,
    val definition: PostEffectDefinition,
    private val backend: PostBackend,
) {
    val live = live(definition)
    private val programs = ArrayList<PostProgram>(definition.passes.size)
    private val textures = HashMap<ResourceLocation, PostSampled>()
    private val uniforms: List<Map<String, ByteBuffer>> = definition.passes.map { pass -> pass.uniforms.filterValues { it.isNotEmpty() }.mapValues { UniformValue.pack(it.value) } }
    private val persistent = HashMap<ResourceLocation, PostRenderTarget>()
    private val transient = HashMap<ResourceLocation, PostRenderTarget>()

    init {
        try {
            for (pass in definition.passes) {
                programs += backend.compile(pass)
                for (input in pass.inputs) {
                    if (input !is PostInput.Texture) continue
                    textures.getOrPut(input.location) { backend.loadTexture(input.texture) }
                }
            }
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    fun prepare(main: Vec2i) {
        for ((id, target) in definition.targets) {
            if (!target.persistent) continue
            val size = target.size(main)
            val current = persistent[id]
            if (current != null && current.size == size) continue
            current?.delete()
            persistent[id] = backend.createTarget(size).also { backend.clear(it, target.clear) }
        }
    }

    fun run(externals: Map<ResourceLocation, PostRenderTarget>, main: Vec2i, globals: ByteBuffer) {
        prepare(main)
        val cleared = HashSet<ResourceLocation>()

        fun target(id: ResourceLocation): PostRenderTarget {
            externals[id]?.let { return it }
            persistent[id]?.let { return it }
            val definition = definition.targets[id] ?: throw IllegalStateException("Missing external target $id")
            val size = definition.size(main)
            var target = transient[id]
            if (target == null || target.size != size) {
                target?.delete()
                target = backend.createTarget(size)
                transient[id] = target
            }
            if (cleared.add(id)) backend.clear(target, definition.clear)
            return target
        }

        for ((index, pass) in definition.passes.withIndex()) {
            if (!live[index]) continue
            val output = target(pass.output)
            val samplers = pass.inputs.map { input ->
                when (input) {
                    is PostInput.Texture -> PostSampler(input.sampler, textures[input.location]!!, false, input.bilinear)
                    is PostInput.Target -> {
                        val target = target(input.target)
                        if (target === output && !input.depth) throw IllegalStateException("Pass $index of $id samples its own output ${input.target}")
                        if (input.depth && !target.depth) throw IllegalStateException("Target ${input.target} of $id has no depth")
                        PostSampler(input.sampler, target, input.depth, input.bilinear)
                    }
                }
            }
            val blocks = HashMap(uniforms[index])
            blocks[GLOBALS] = globals
            blocks[SAMPLER_INFO] = UniformValue.samplerInfo(output.size.x to output.size.y, samplers.map { it.source.size.x to it.source.size.y })
            backend.draw(programs[index], output, samplers, blocks)
        }
    }

    fun destroyPersistent() {
        persistent.values.forEach { it.delete() }
        persistent.clear()
    }

    fun close() {
        destroyPersistent()
        transient.values.forEach { it.delete() }
        transient.clear()
        textures.values.forEach { it.delete() }
        textures.clear()
        programs.forEach { it.delete() }
        programs.clear()
    }

    companion object {
        const val GLOBALS = "Globals"
        const val SAMPLER_INFO = "SamplerInfo"

        fun live(definition: PostEffectDefinition): BooleanArray {
            val needed = HashSet<ResourceLocation>(definition.externals)
            needed += definition.targets.filterValues { it.persistent }.keys
            val live = BooleanArray(definition.passes.size)
            for (index in definition.passes.indices.reversed()) {
                val pass = definition.passes[index]
                if (pass.output !in needed) continue
                live[index] = true
                for (input in pass.inputs) {
                    if (input is PostInput.Target && !input.depth) needed += input.target
                }
            }
            return live
        }
    }
}
