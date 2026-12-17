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

package org.libreblock.gui.rendering.skeletal.model

import com.fasterxml.jackson.annotation.JsonIgnore
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.skeletal.baked.SkeletalBakeContext
import org.libreblock.gui.rendering.skeletal.mesh.AbstractSkeletalMeshBuilder
import org.libreblock.gui.rendering.skeletal.model.animations.SkeletalAnimation
import org.libreblock.gui.rendering.skeletal.model.elements.SkeletalElement
import org.libreblock.gui.rendering.skeletal.model.textures.*
import org.libreblock.gui.rendering.skeletal.model.transforms.SkeletalTransform
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import java.util.concurrent.atomic.AtomicInteger

data class SkeletalModel(
    val elements: Map<String, SkeletalElement>,
    val textures: Map<ResourceLocation, SkeletalTexture>,
    val animations: Map<String, SkeletalAnimation> = emptyMap(),
    val transforms: Map<String, SkeletalTransform> = emptyMap(),
) {
    @JsonIgnore
    val loadedTextures: MutableSkeletalInstanceTextureMap = mutableMapOf()

    fun load(context: RenderContext, skip: Set<ResourceLocation>) {
        for ((name, properties) in this.textures) {
            if (name in skip) continue

            val file = name.texture()
            if (file in skip) continue

            val type = context.textures.atlases?.spriteAtlas(name)
            val texture = if (type != null) {
                context.textures.static.sprite(type, name, file = file)
            } else {
                context.textures.static.create(file)
            }
            this.loadedTextures[name] = SkeletalTextureInstance(properties, texture)
        }
    }

    private fun buildTextures(override: SkeletalTextureMap): SkeletalInstanceTextureMap {
        val textures: MutableSkeletalInstanceTextureMap = this.loadedTextures.toMutableMap()

        for ((name, texture) in override) {
            val instance = textures[name]
            if (instance != null) {
                instance.texture = texture
            } else {
                val properties = this.textures[name] ?: continue
                textures[name] = SkeletalTextureInstance(properties, texture)
            }
        }

        return textures
    }

    private fun buildTransforms(): Pair<BakedSkeletalTransform, Int> {
        val transforms: MutableMap<String, BakedSkeletalTransform> = mutableMapOf()

        val transformId = AtomicInteger(1)
        for ((name, transform) in this.transforms) {
            transforms[name] = transform.bake(transformId)
        }
        val baseTransform = BakedSkeletalTransform(0, Vec3f.EMPTY, transforms)

        return Pair(baseTransform, transformId.get())
    }

    private fun buildElements(consumer: AbstractSkeletalMeshBuilder, textures: SkeletalInstanceTextureMap, transform: BakedSkeletalTransform) {
        val context = SkeletalBakeContext(transform = transform, textures = textures, consumer = consumer)

        for ((name, element) in elements) {
            element.bake(context, name)
        }
    }

    fun bake(override: SkeletalTextureMap, mesh: AbstractSkeletalMeshBuilder): BakedSkeletalModel {
        val textures = buildTextures(override)
        val (transform, count) = buildTransforms()
        buildElements(mesh, textures, transform)

        return BakedSkeletalModel(mesh.bake(), transform, count, animations)
    }
}
