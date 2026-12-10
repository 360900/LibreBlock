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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.skeletal.model.SkeletalModel
import org.libreblock.gui.rendering.skeletal.model.elements.SkeletalElement
import org.libreblock.gui.rendering.skeletal.model.elements.SkeletalFace
import org.libreblock.gui.rendering.skeletal.model.textures.SkeletalTexture
import org.libreblock.gui.rendering.skeletal.model.transforms.SkeletalTransform

object SkeletalModelBuilder {
    fun build(model: BlockEntityModel): SkeletalModel {
        val elements = LinkedHashMap<String, SkeletalElement>()
        val transforms = LinkedHashMap<String, SkeletalTransform>()
        val textures = LinkedHashMap<ResourceLocation, SkeletalTexture>()

        for ((name, part) in model.parts) {
            elements[name] = part.element(name, transforms, textures, true)
        }

        return SkeletalModel(elements, textures, transforms = transforms)
    }

    private fun ModelPart.element(path: String, transforms: MutableMap<String, SkeletalTransform>, textures: MutableMap<ResourceLocation, SkeletalTexture>, root: Boolean): SkeletalElement {
        val children = LinkedHashMap<String, SkeletalElement>()
        for ((index, cube) in cubes.withIndex()) {
            children["cube$index"] = cube.element(textures)
        }
        for ((name, child) in this.children) {
            children[name] = child.element(name, transforms, textures, false)
        }
        val pivot = if (root) pivot.centered() else pivot
        transforms[path] = SkeletalTransform(
            pivot = pivot,
            children = this.children.mapValues { (name, child) -> child.transform(name) },
        )
        return SkeletalElement(
            from = Vec3f.EMPTY,
            to = Vec3f.EMPTY,
            offset = pivot,
            transform = path,
            faces = emptyMap(),
            children = children,
        )
    }

    private fun ModelPart.transform(path: String): SkeletalTransform = SkeletalTransform(
        pivot = pivot,
        children = children.mapValues { (name, child) -> child.transform(name) },
    )

    private fun ModelCube.element(textures: MutableMap<ResourceLocation, SkeletalTexture>): SkeletalElement {
        val faces = LinkedHashMap<Directions, SkeletalFace>()
        for (quad in quads()) {
            faces[quad.direction] = SkeletalFace(
                texture = texture,
                customPositions = quad.positions.copyOf(),
                customUvs = quad.uvs.copyOf(),
                customNormal = quad.normal,
            )
        }
        textures[texture] = SkeletalTexture(textureSize)
        return SkeletalElement(
            from = Vec3f.EMPTY,
            to = Vec3f.EMPTY,
            faces = faces,
        )
    }

    /** Model part pivots are centered around the block origin for the skeletal pipeline. */
    private fun Vec3f.centered() = Vec3f(x - BLOCK_SIZE / 2, y, z - BLOCK_SIZE / 2)
}
