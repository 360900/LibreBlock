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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.ByteBuffer

/**
 * Loads post effect definitions and runs the per frame post effect list, the entity outline and the menu blur.
 */
class PostEffects(
    private val backend: PostBackend,
    private val source: (ResourceLocation) -> String?,
    private val recovery: (Throwable) -> Unit = {},
) {
    private val definitions = HashMap<ResourceLocation, PostEffectDefinition?>()
    private val chains = HashMap<ResourceLocation, PostChain?>()
    private val special = HashMap<ResourceLocation, PostChain?>()
    val failed = HashSet<ResourceLocation>()
    var applied: List<PostChain> = emptyList()
        private set
    var requested: List<ResourceLocation> = emptyList()
        private set
    var recovered = false
        private set
    private var preloading = false

    fun definition(id: ResourceLocation): PostEffectDefinition? = definitions.getOrPut(id) {
        val json = source(ResourceLocation(id.namespace, "post_effect/${id.path}.json")) ?: return@getOrPut null
        try {
            PostEffectParser.parse(json)
        } catch (error: PostEffectException) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Failed to parse post effect $id: ${error.message}" }
            null
        }
    }

    private fun recover(id: ResourceLocation, error: Throwable) {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Post effect $id is unusable: ${error.message}" }
        if (recovered) return
        recovered = true
        recovery(error)
    }

    /**
     * Requested list of [requested] ids: applies rules for missing, failing and unusable effects and returns the effects that will run.
     */
    fun apply(requested: List<ResourceLocation>, main: Vec2i): List<PostChain> {
        this.requested = requested
        val next = ArrayList<PostChain>()
        for (id in requested) {
            if (id in failed) continue
            if (id in chains) {
                chains[id]?.let { next += it }
                continue
            }
            val definition = try {
                definition(id)
            } catch (error: Throwable) {
                null
            }
            if (definition == null || definition.externals.any { it != PostEffectDefinition.MAIN }) {
                failed += id
                continue
            }
            try {
                val chain = PostChain(id, definition, backend)
                chains[id] = chain
                next += chain
            } catch (error: PostShaderException) {
                chains[id] = null
                if (!error.skipped) recover(id, error)
            } catch (error: Throwable) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not load post effect $id: $error" }
                failed += id
            }
        }
        for (chain in applied) {
            if (chain !in next) chain.destroyPersistent()
        }
        applied = next.filter { it.id !in failed && prepare(it, main) }
        return applied
    }

    private fun prepare(chain: PostChain, main: Vec2i): Boolean {
        try {
            chain.prepare(main)
            return true
        } catch (error: Throwable) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not prepare post effect ${chain.id}: $error" }
            failed += chain.id
            chain.destroyPersistent()
            return false
        }
    }

    fun clear() = apply(emptyList(), Vec2i(1, 1))

    fun run(main: PostRenderTarget, globals: ByteBuffer) {
        val externals = mapOf(PostEffectDefinition.MAIN to main)
        for (chain in applied) {
            if (chain.id in failed) continue
            try {
                chain.run(externals, main.size, globals)
            } catch (error: Throwable) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Post effect ${chain.id} failed: $error" }
                failed += chain.id
            }
        }
    }

    /**
     * Effect run outside of the post effect list (entity outline and menu blur); missing ones are skipped silently, broken ones trigger recovery.
     */
    fun special(id: ResourceLocation, allowed: Set<ResourceLocation>): PostChain? {
        if (id in special) return special[id]
        val definition = definition(id)
        if (definition == null) {
            special[id] = null
            return null
        }
        val chain = try {
            if (!allowed.containsAll(definition.externals)) throw PostShaderException("External targets ${definition.externals} are not allowed")
            PostChain(id, definition, backend)
        } catch (error: Throwable) {
            if (preloading) return null
            if ((error as? PostShaderException)?.skipped != true) recover(id, error)
            null
        }
        special[id] = chain
        return chain
    }

    /** Runs [step] ahead of the first need: a broken effect is only reported when something uses it */
    fun preload(step: () -> Unit) {
        preloading = true
        try {
            step()
        } finally {
            preloading = false
        }
    }

    /** Hands the programs of the effects any frame can need to the driver, so [special] does not wait for them */
    fun start() {
        backend.start(listOf(BLUR, ENTITY_OUTLINE).flatMap { definition(it)?.passes ?: emptyList() } + COMPOSITE)
    }

    fun startBlur() {
        definition(BLUR)?.let { backend.start(it.passes) }
    }

    fun retryFailed() {
        failed.clear()
    }

    fun reload() {
        for (chain in chains.values) chain?.close()
        for (chain in special.values) chain?.close()
        chains.clear()
        special.clear()
        definitions.clear()
        failed.clear()
        applied = emptyList()
        recovered = false
    }

    companion object {
        val END_OF_FRAME = minecraft("end_of_frame")
        val BLUR = minecraft("blur")
        val ENTITY_OUTLINE = minecraft("entity_outline")
        val MAIN_ONLY = setOf(PostEffectDefinition.MAIN)
        val OUTLINE_TARGETS = setOf(PostEffectDefinition.MAIN, PostEffectDefinition.ENTITY_OUTLINE)

        /** Outline composite: the outline colour over main by its alpha, main alpha kept (drawn with blending). */
        val COMPOSITE = PostPass(minecraft("core/screentriangle"), minecraft("post/blit"), listOf(PostInput.Target("In", PostEffectDefinition.ENTITY_OUTLINE)), PostEffectDefinition.MAIN, mapOf("BlitConfig" to listOf(UniformValue(UniformType.VEC4, doubleArrayOf(1.0, 1.0, 1.0, 1.0)))))

        fun requested(server: List<ResourceLocation>, spectated: ResourceLocation?) = buildList {
            add(END_OF_FRAME)
            addAll(server)
            spectated?.let { add(it) }
        }
    }
}
