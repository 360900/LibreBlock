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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.ModelCube
import org.libreblock.gui.rendering.chunk.entities.model.ModelPart

/**
 * Code-built entity meshes of rendering/entity-models, in model pixels with Y pointing down.
 * Every mesh has one top part named `root`; part names are unique within a mesh.
 */
object EntityMesh {
    const val ROOT = "root"
    val PLACEHOLDER = minecraft("entity/placeholder")

    /** Pivot Y offset of a mesh scale: 24.016 × (1 − s). */
    fun scaleOffset(scale: Float) = 24.016f * (1.0f - scale)

    fun mesh(width: Int, height: Int, inflate: Float = 0.0f, scale: Float = 1.0f, block: PartBuilder.() -> Unit): BlockEntityModel {
        val builder = PartBuilder(Vec2i(width, height), inflate)
        builder.block()
        val root = builder.build(Vec3f.EMPTY, Vec3f.EMPTY)
        return BlockEntityModel(mapOf(ROOT to root)).scaled(scale)
    }

    /** Applies a further mesh scale: root pivot and scale times [scale], then pivot Y plus 24.016 × (1 − [scale]). */
    fun BlockEntityModel.scaled(scale: Float): BlockEntityModel {
        if (scale == 1.0f) return this
        val root = parts[ROOT]!!
        val pivot = root.pivot * scale
        return BlockEntityModel(mapOf(ROOT to root.copy(pivot = Vec3f(pivot.x, pivot.y + scaleOffset(scale), pivot.z), scale = root.scale * scale)))
    }

    /** A plain root scale with no pivot offset. */
    fun BlockEntityModel.rootScaled(scale: Float) = BlockEntityModel(mapOf(ROOT to parts[ROOT]!!.copy(scale = Vec3f(scale))))

    fun BlockEntityModel.retexture(texture: ResourceLocation): BlockEntityModel = BlockEntityModel(parts.mapValues { it.value.retexture(texture) })

    private fun ModelPart.retexture(texture: ResourceLocation): ModelPart = copy(
        cubes = cubes.map { it.copy(texture = texture) },
        children = children.mapValues { it.value.retexture(texture) },
    )

    /** Keeps the cubes of the parts selected by [keep] and empties every other part; [descendants] keeps the cubes below a kept part too. */
    fun BlockEntityModel.retain(descendants: Boolean = true, keep: (String) -> Boolean) = BlockEntityModel(parts.mapValues { (name, part) -> part.retain(name, false, descendants, keep) })

    private fun ModelPart.retain(name: String, parentKept: Boolean, descendants: Boolean, keep: (String) -> Boolean): ModelPart {
        val kept = keep(name) || (parentKept && descendants)
        return copy(cubes = if (kept) cubes else emptyList(), children = children.mapValues { (child, part) -> part.retain(child, kept, descendants, keep) })
    }

    /** Replaces the part named [name] anywhere in the mesh. */
    fun BlockEntityModel.replace(name: String, transform: (ModelPart) -> ModelPart) = BlockEntityModel(parts.mapValues { (key, part) -> part.replace(key, name, transform) })

    private fun ModelPart.replace(own: String, name: String, transform: (ModelPart) -> ModelPart): ModelPart {
        val part = copy(children = children.mapValues { (key, child) -> child.replace(key, name, transform) })
        return if (own == name) transform(part) else part
    }

    fun BlockEntityModel.find(name: String): ModelPart? = parts.entries.firstNotNullOfOrNull { (key, part) -> part.find(key, name) }

    private fun ModelPart.find(own: String, name: String): ModelPart? {
        if (own == name) return this
        return children.entries.firstNotNullOfOrNull { (key, child) -> child.find(key, name) }
    }

    class PartBuilder(val textureSize: Vec2i, val g: Float) {
        private val cubes = ArrayList<ModelCube>()
        private val children = LinkedHashMap<String, ModelPart>()

        /** A box at texture offset [u],[v] from [x],[y],[z] with size [w],[h],[d], inflated by [inflate] (the layer inflation unless given). */
        fun box(u: Number, v: Number, x: Number, y: Number, z: Number, w: Number, h: Number, d: Number, inflate: Number = g, mirror: Boolean = false, uScale: Float = 1.0f, vScale: Float = 1.0f, faces: Set<Directions> = Directions.VALUES.toSet(), normal: Vec3f? = null) {
            cubes += ModelCube(PLACEHOLDER, textureSize, Vec2i(u.toInt(), v.toInt()), Vec3f(x.toFloat(), y.toFloat(), z.toFloat()), Vec3f(w.toFloat(), h.toFloat(), d.toFloat()), inflate.toFloat(), mirror, faces, uScale = uScale, vScale = vScale, normal = normal)
        }

        /** A box with a separate inflation per axis. */
        fun box(u: Number, v: Number, x: Number, y: Number, z: Number, w: Number, h: Number, d: Number, inflate: Vec3f, mirror: Boolean = false) {
            cubes += ModelCube(PLACEHOLDER, textureSize, Vec2i(u.toInt(), v.toInt()), Vec3f(x.toFloat(), y.toFloat(), z.toFloat()), Vec3f(w.toFloat(), h.toFloat(), d.toFloat()), 0.0f, mirror, inflateAxes = inflate)
        }

        fun part(name: String, x: Number = 0, y: Number = 0, z: Number = 0, pitch: Number = 0, yaw: Number = 0, roll: Number = 0, scale: Number = 1, block: PartBuilder.() -> Unit = {}) {
            val builder = PartBuilder(textureSize, g)
            builder.block()
            children[name] = builder.build(Vec3f(x.toFloat(), y.toFloat(), z.toFloat()), Vec3f(pitch.toFloat(), yaw.toFloat(), roll.toFloat()), scale.toFloat())
        }

        fun build(pivot: Vec3f, rotation: Vec3f, scale: Float = 1.0f) = ModelPart(pivot, rotation, Vec3f(scale), cubes.toList(), children.toMap())
    }
}
