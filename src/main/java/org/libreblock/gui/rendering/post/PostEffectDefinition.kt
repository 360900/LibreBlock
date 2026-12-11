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

class PostEffectDefinition(
    val targets: Map<ResourceLocation, PostTarget> = emptyMap(),
    val passes: List<PostPass> = emptyList(),
) {
    val externals: Set<ResourceLocation> = passes.flatMapTo(LinkedHashSet()) { it.targets() }.apply { removeAll(targets.keys) }

    companion object {
        val MAIN = minecraft("main")
        val ENTITY_OUTLINE = minecraft("entity_outline")
    }
}

data class PostTarget(
    val width: Int? = null,
    val height: Int? = null,
    val persistent: Boolean = false,
    val clearColor: Int = 0,
) {
    val clear: FloatArray
        get() = floatArrayOf((clearColor shr 16 and 0xFF) / 255.0f, (clearColor shr 8 and 0xFF) / 255.0f, (clearColor and 0xFF) / 255.0f, (clearColor ushr 24) / 255.0f)

    fun size(main: Vec2i) = Vec2i(width ?: main.x, height ?: main.y)
}

data class PostPass(
    val vertex: ResourceLocation,
    val fragment: ResourceLocation,
    val inputs: List<PostInput> = emptyList(),
    val output: ResourceLocation,
    val uniforms: Map<String, List<UniformValue>> = emptyMap(),
) {

    fun targets(): List<ResourceLocation> = inputs.mapNotNull { (it as? PostInput.Target)?.target } + output
}

sealed interface PostInput {
    val sampler: String
    val bilinear: Boolean

    data class Texture(override val sampler: String, val location: ResourceLocation, val width: Int, val height: Int, override val bilinear: Boolean = false) : PostInput {
        val texture get() = ResourceLocation(location.namespace, "textures/effect/${location.path}.png")
    }

    data class Target(override val sampler: String, val target: ResourceLocation, val depth: Boolean = false, override val bilinear: Boolean = false) : PostInput
}
