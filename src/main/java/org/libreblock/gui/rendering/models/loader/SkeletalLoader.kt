/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.models.loader

import de.bixilon.kutil.collections.CollectionUtil.synchronizedMapOf
import de.bixilon.kutil.collections.map.SynchronizedMap
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil.extend
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMesh
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMeshBuilder
import org.libreblock.gui.rendering.skeletal.model.SkeletalModel
import org.libreblock.gui.rendering.skeletal.model.textures.SkeletalTextureMap
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class SkeletalLoader(private val loader: ModelLoader) {
    private val registered: SynchronizedMap<ResourceLocation, RegisteredModel> = synchronizedMapOf()
    private val baked: MutableMap<ResourceLocation, BakedSkeletalModel> = HashMap()
    private val custom: MutableMap<ResourceLocation, SkeletalModel> = HashMap()
    private var loaded = false

    fun load(latch: AbstractLatch?) {
        if (loaded) throw IllegalStateException("Already loaded!")
        val templates: MutableMap<ResourceLocation, SkeletalModel> = HashMap(this.registered.size, 0.1f)

        for ((_, registered) in this.registered) {
            var template = templates[registered.template]
            if (template == null) {
                template = custom[registered.template]
                    ?: loader.context.environment.assets.getOrNull(registered.template)?.readJson()
                if (template == null) {
                    Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find skeletal model ${registered.template}" }
                    continue
                }
                templates[registered.template] = template
            }

            template.load(loader.context, registered.override.keys)
            registered.model = template
        }
        loaded = true
    }

    fun bake(latch: AbstractLatch?) {
        for ((name, registered) in this.registered) {
            val baked = registered.model?.bake(registered.override, registered.mesh.buildMesh(loader.context)) ?: continue
            this.baked[name] = baked
        }
    }

    fun upload() {
        for ((_, baked) in this.baked) {
            baked.load()
        }
    }

    /** One upload per baked model, to spread them over frames */
    fun uploads(): List<() -> Unit> = baked.values.map { { it.load() } }

    /** Loads, bakes and uploads [models] after the load of the session, with the textures they need. */
    fun add(models: Map<ResourceLocation, SkeletalModel>, frames: ReloadFrames = ReloadFrames(), reload: ModelLoader.Reload = loader.Reload()) {
        if (models.isEmpty()) return
        val context = loader.context
        frames.work("equipment models") { reload.run { for (model in models.values) model.load(context, emptySet()) } }
        // Baked faces store the UVs of their texture's layer.
        context.textures.static.placeLate(frames)
        for ((name, model) in models) frames.gl("equipment models") {
            reload.run {
                val previous = baked.put(name, model.bake(emptyMap(), SkeletalMesh.buildMesh(context)).apply { load() })
                previous?.unload()
            }
        }
    }

    /** Frees the models of [names]; on the render thread. */
    fun remove(names: Collection<ResourceLocation>) {
        for (name in names) baked.remove(name)?.unload()
    }

    /** What was only needed to load; the names of the models differ between servers */
    fun cleanup() {
        this.registered.clear()
        this.custom.clear()
    }

    /** Whether a model is registered under [name] for the current load. */
    operator fun contains(name: ResourceLocation) = name in registered

    operator fun get(name: ResourceLocation): BakedSkeletalModel? {
        return this.baked[name]
    }

    fun register(name: ResourceLocation, template: ResourceLocation = name, override: SkeletalTextureMap = emptyMap(), mesh: SkeletalMeshBuilder = SkeletalMesh) {
        if (loaded) throw IllegalStateException("Already loaded!")
        val previous = this.registered.put(name, RegisteredModel(template, override, mesh))
        if (previous != null) throw IllegalArgumentException("A model with the name $name was already registered!")
    }

    fun register(name: ResourceLocation, model: SkeletalModel, override: SkeletalTextureMap = emptyMap(), mesh: SkeletalMeshBuilder = SkeletalMesh) {
        if (loaded) throw IllegalStateException("Already loaded!")
        custom[name] = model
        val previous = this.registered.put(name, RegisteredModel(name, override, mesh))
        if (previous != null) throw IllegalArgumentException("A model with the name $name was already registered!")
    }

    fun unload() = release().forEach { it() }

    /** Drops the models; the returned slices free their thousands of buffers, to spread that over frames */
    fun release(): List<() -> Unit> {
        val slices = baked.values.chunked(RELEASED) { models -> models.toList().let { { for (model in it) model.unload() } } }
        baked.clear()
        cleanup()
        loaded = false
        return slices
    }

    private data class RegisteredModel(
        val template: ResourceLocation,
        val override: SkeletalTextureMap,
        var mesh: SkeletalMeshBuilder,
        var model: SkeletalModel? = null,
    )

    companion object {
        /** Models freed at once, about a millisecond */
        private const val RELEASED = 64

        fun ResourceLocation.sModel(): ResourceLocation {
            return this.extend(prefix = "models/", suffix = ".smodel")
        }
    }
}
