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

package org.libreblock.gui.rendering.models.block.state.apply

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.FaceBaker
import org.libreblock.gui.rendering.models.block.element.FaceCutter
import org.libreblock.gui.rendering.models.block.element.ModelElement
import org.libreblock.gui.rendering.models.block.element.PackedElements
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedFaceArrays
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.BakingUtil.compact
import org.libreblock.gui.rendering.models.block.state.baked.BakingUtil.compactProperties
import org.libreblock.gui.rendering.models.block.state.baked.Shades.Companion.shade
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.FaceProperties
import org.libreblock.gui.rendering.models.loader.BlockLoader
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.sprite
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.atlas.TextureLookups
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.util.KUtil.toResourceLocation

data class SingleBlockStateApply(
    var model: BlockModel,
    val uvLock: Boolean = false,
    val x: Int = 0,
    val y: Int = 0,
    val z: Int = 0,
    val blockAtlasOnly: Boolean = true,
) : BlockStateApply {
    private var particle: Texture? = null
    private var cache: BakedModel? = null
    val rotation = BlockRotation(x, y, z)

    override fun load(textures: TextureManager) {
        if (model.nameless) return
        if (blockAtlasOnly && usesItemsAtlas(textures)) {
            model = BlockModel.MISSING.copy()
        }
        particle = model.getTexture(BlockModel.PARTICLE, textures)
        if (model.elements == null) return

        (model.elements as? PackedElements)?.let { packed ->
            for (name in packed.textures) model.getTexture(name, textures)
            return
        }
        for (element in model.elements) {
            element.load(model, textures)
        }
    }

    /** Whether a face that bakes names a sprite the model lookup finds in the items atlas, which a block model cannot draw. */
    private fun usesItemsAtlas(textures: TextureManager): Boolean {
        val atlases = textures.atlases ?: return false
        val items = atlases[TextureAtlasType.ITEMS] ?: return false
        val blocks = atlases[TextureAtlasType.BLOCKS] ?: return false
        return model.bakedTextures.any { name -> model.resolve(name)?.let { TextureLookups.resolveModelTexture(items, blocks, it.sprite()).atlas == TextureAtlasType.ITEMS } == true }
    }

    override fun bake(): BakedModel? {
        cache?.let { return it }
        if (model.nameless) throw IllegalArgumentException("A face of model ${model.id} has an empty texture name")
        val elements = model.elements ?: return particleOnly()
        val baked = if (elements is PackedElements) {
            BakedModel(model.display, particle, model.ambientOcclusion) { geometry(elements) { it } }
        } else {
            val geometry = geometry(elements, BakedFaceArrays::intern)
            BakedModel(geometry.faces, geometry.sides.properties, model.display, particle, model.ambientOcclusion, culled = geometry.culled)
        }
        this.cache = baked

        return baked
    }

    private fun geometry(elements: List<ModelElement>, share: (FloatArray) -> FloatArray): BakedModel.Geometry {

        val bakedFaces: Array<MutableList<BakedFace>> = Array(Directions.SIZE) { mutableListOf() }
        val properties: Array<MutableList<FaceProperties>> = Array(Directions.SIZE) { mutableListOf() }
        val quads: MutableList<BakedFace> = mutableListOf()

        for (element in elements) {
            for ((direction, face) in element.faces) {
                if (!FaceBaker.shouldBake(element, direction)) continue
                val baked = bake(element, direction, face, share)
                quads += baked
                val first = baked.firstOrNull() ?: continue
                bakedFaces[first.direction.ordinal] += baked
                properties[first.direction.ordinal] += first.properties ?: continue
            }
        }

        return BakedModel.Geometry(bakedFaces.compact(), properties.compactProperties(), BakedModel.group(quads.toTypedArray()))
    }

    /** A texture-only model draws nothing but keeps its particle texture (other/gaps-11 statements 9 and 10). */
    private fun particleOnly(): BakedModel? {
        if (particle == null) return null
        return empty().also { cache = it }
    }

    fun empty() = BakedModel(Array(Directions.SIZE) { emptyArray() }, arrayOfNulls(Directions.SIZE), model.display, particle, model.ambientOcclusion, emptyArray())

    private fun bake(element: ModelElement, direction: Directions, face: ModelFace, share: (FloatArray) -> FloatArray): List<BakedFace> {
        val texture = model.getTexture(face.texture) ?: return emptyList()
        val quad = FaceBaker.bake(element, direction, face, rotation, uvLock)

        val rect = face.uv ?: ModelFace.fallbackUV(direction, element.from, element.to)
        val transparency = if (model.isForcedTranslucent(face.texture)) TextureTransparencies.TRANSLUCENT else texture.getTransparency(rect.start.x, rect.start.y, rect.end.x, rect.end.y)
        val properties = if (element.rotation == null) quad.positions.properties(quad.direction, transparency) else null
        val shade = element.shadeDirection ?: quad.direction

        return FaceCutter.cut(quad.positions, quad.uv).map { part ->
            val positions = FloatArray(12)
            val uv = FloatArray(8)
            for (index in 0 until 4) {
                val corner = BakedFace.corner(index)
                part.positions.copyInto(positions, index * 3, corner * 3, corner * 3 + 3)
                val transformed = texture.transformUV(Vec2f(part.uv[corner * 2], part.uv[corner * 2 + 1]))
                uv[index * 2 + 0] = transformed.x
                uv[index * 2 + 1] = transformed.y
            }
            BakedFace(share(positions), UnpackedUVArray(share(uv)), shade.shade, face.tintIndex, quad.cull, texture, properties, quad.direction, shade, element.lightEmission, transparency, part.cut, share)
        }
    }

    private fun FloatArray.properties(direction: Directions, transparency: TextureTransparencies): FaceProperties? {
        val axis = direction.axis.ordinal
        val value = if (direction.negative) 0.0f else 1.0f
        for (index in 0 until 4) {
            if (this[index * 3 + axis] != value) return null
        }
        val first = if (axis == 0) 1 else 0
        val second = if (axis == 2) 1 else 2

        return FaceProperties(
            start = Vec2f(minOf(this[first], this[3 + first], this[6 + first], this[9 + first]), minOf(this[second], this[3 + second], this[6 + second], this[9 + second])),
            end = Vec2f(maxOf(this[first], this[3 + first], this[6 + first], this[9 + first]), maxOf(this[second], this[3 + second], this[6 + second], this[9 + second])),
            transparency = transparency,
        )
    }

    companion object {

        fun deserialize(model: BlockModel, data: JsonObject): SingleBlockStateApply {
            val uvLock = data["uvlock"]?.toBoolean() ?: false

            val x = BlockRotation.quarters(data["x"]?.toInt() ?: 0)
            val y = BlockRotation.quarters(data["y"]?.toInt() ?: 0)
            val z = BlockRotation.quarters(data["z"]?.toInt() ?: 0)

            return SingleBlockStateApply(model, uvLock, x, y, z)
        }

        fun deserialize(loader: BlockLoader, data: JsonObject): SingleBlockStateApply? {
            val model = loader.loadUsed(data["model"].toString().toResourceLocation()) ?: return null

            return deserialize(model, data)
        }
    }
}
