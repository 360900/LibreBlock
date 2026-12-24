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


package org.libreblock.gui.rendering.entities.model.code

import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.SkeletalModelBuilder
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.retexture
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.reload.ReloadFrames
import java.util.concurrent.ConcurrentHashMap

/** Registration of code-built entity models as skeletal models. */
object EntityModels {
    private val definitions: MutableMap<ResourceLocation, BlockEntityModel> = ConcurrentHashMap()

    /** The textured mesh registered under [name], for drawing outside the skeletal pipeline such as a GUI portrait. */
    fun definition(name: ResourceLocation) = definitions[name]

    /** The texture resource of an entity texture path below textures/entity, without extension. */
    fun texture(path: String) = minecraft("entity/$path")

    /** The registered name of a model with a texture. */
    fun name(model: String, texture: String) = libreblock("entity_model/$model/${texture.replace('/', '.')}")

    /** Registers [model] for the loader's current load; the loader outlives sessions, so each session's load registers it again. */
    fun register(loader: ModelLoader, name: ResourceLocation, model: BlockEntityModel) {
        definitions[name] = model
        if (name in loader.skeletal) return
        loader.skeletal.register(name, SkeletalModelBuilder.build(model))
    }

    /** Adds [models] to the loaded ones, such as those a resource reload finds. */
    fun add(loader: ModelLoader, models: Map<ResourceLocation, BlockEntityModel>, frames: ReloadFrames = ReloadFrames(), reload: ModelLoader.Reload = loader.Reload()) {
        definitions += models
        loader.skeletal.add(models.mapValues { SkeletalModelBuilder.build(it.value) }, frames, reload)
    }

    /** Registers [model] retextured to textures/entity/[texture].png and returns its name. */
    fun register(loader: ModelLoader, model: String, mesh: BlockEntityModel, texture: String): ResourceLocation {
        val name = name(model, texture)
        register(loader, name, mesh.retexture(texture(texture)))
        return name
    }

    /** A textured model: a mesh, its model key and its texture path, or the full texture [resource] of a synced asset id. */
    class Textured(val model: String, val mesh: BlockEntityModel, val texture: String, val resource: ResourceLocation = texture(texture)) {
        val name = name(model, texture)

        fun register(loader: ModelLoader): ResourceLocation {
            register(loader, name, build())
            return name
        }

        /** The mesh with its texture. */
        fun build() = mesh.retexture(resource)

        companion object {
            /** A model textured by a synced asset id (below textures/, without extension). */
            fun asset(model: String, mesh: BlockEntityModel, asset: ResourceLocation) = Textured(model, mesh, "${asset.namespace}/${asset.path}", asset)
        }
    }

    /** A factory for one entity type drawn by code models. */
    class Factory<E : Entity>(
        override val identifier: ResourceLocation,
        private val models: () -> Collection<Textured> = { emptyList() },
        private val extra: (ModelLoader) -> Unit = {},
        private val factory: (EntitiesRenderer, E) -> EntityRenderer<E>,
    ) : RegisteredEntityModelFactory<E> {
        override fun create(renderer: EntitiesRenderer, entity: E) = factory(renderer, entity)

        override fun register(loader: ModelLoader) {
            for (model in models()) model.register(loader)
            extra(loader)
        }
    }
}
