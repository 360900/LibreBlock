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
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.FaceBaker
import org.libreblock.gui.rendering.models.block.element.ModelElement
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedFaceArrays
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.BakingUtil.compact
import org.libreblock.gui.rendering.models.block.state.baked.BakingUtil.compactProperties
import org.libreblock.gui.rendering.models.block.state.baked.Shades
import org.libreblock.gui.rendering.models.block.state.baked.Shades.Companion.shade
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.FaceProperties
import org.libreblock.gui.rendering.models.loader.BlockLoader
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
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
        if (blockAtlasOnly && usesItemsAtlas(textures)) {
            model = BlockModel.MISSING.copy()
        }
        particle = model.getOrNullTexture("#particle", textures)
        if (model.elements == null) return

        for (element in model.elements) {
            element.load(model, textures)
        }
    }

    /** Whether a face that bakes names a sprite the model lookup finds in the items atlas, which a block model cannot draw. */
    private fun usesItemsAtlas(textures: TextureManager): Boolean {
        val atlases = textures.atlases ?: return false
        val items = atlases[TextureAtlasType.ITEMS] ?: return false
        val blocks = atlases[TextureAtlasType.BLOCKS] ?: return false
        val elements = model.elements ?: return false
        for (element in elements) {
            for ((direction, face) in element.faces) {
                if (!FaceBaker.shouldBake(element, direction)) continue
                val file = model.resolve(face.texture) as? ResourceLocation ?: continue
                val id = ResourceLocation(file.namespace, file.path.removePrefix("textures/").removeSuffix(".png"))
                if (TextureLookups.resolveModelTexture(items, blocks, id).atlas == TextureAtlasType.ITEMS) return true
            }
        }
        return false
    }

    override fun bake(): BakedModel? {
        cache?.let { return it }
        if (model.elements == null) return particleOnly()

        val bakedFaces: Array<MutableList<BakedFace>> = Array(Directions.SIZE) { mutableListOf() }
        val properties: Array<MutableList<FaceProperties>> = Array(Directions.SIZE) { mutableListOf() }
        val quads: MutableList<BakedFace> = mutableListOf()

        for (element in model.elements) {
            for ((direction, face) in element.faces) {
                if (!FaceBaker.shouldBake(element, direction)) continue
                val baked = bake(element, direction, face) ?: continue
                quads += baked
                bakedFaces[baked.direction.ordinal] += baked
                properties[baked.direction.ordinal] += baked.properties ?: continue
            }
        }

        val baked = BakedModel(bakedFaces.compact(), properties.compactProperties(), model.display, this.particle, model.ambientOcclusion, quads.toTypedArray())
        this.cache = baked
        return baked
    }

    /** A texture-only model draws nothing but keeps its particle texture (other/gaps-11 statements 9 and 10). */
    private fun particleOnly(): BakedModel? {
        val particle = this.particle ?: return null
        return BakedModel(Array(Directions.SIZE) { emptyArray() }, arrayOfNulls(Directions.SIZE), model.display, particle, model.ambientOcclusion, emptyArray()).also { cache = it }
    }

    private fun bake(element: ModelElement, direction: Directions, face: ModelFace): BakedFace? {
        val texture = model.getTexture(face.texture) ?: return null
        val quad = FaceBaker.bake(element, direction, face, rotation, uvLock)

        val positions = FloatArray(12)
        val uv = FloatArray(8)
        for (index in 0 until 4) {
            val corner = BakedFace.corner(index)
            quad.positions.copyInto(positions, index * 3, corner * 3, corner * 3 + 3)
            val transformed = texture.transformUV(Vec2f(quad.uv[corner * 2], quad.uv[corner * 2 + 1]))
            uv[index * 2 + 0] = transformed.x
            uv[index * 2 + 1] = transformed.y
        }

        val rect = face.uv ?: ModelFace.fallbackUV(direction, element.from, element.to)
        val transparency = if (model.isForcedTranslucent(face.texture)) TextureTransparencies.TRANSLUCENT else texture.getTransparency(rect.start.x, rect.start.y, rect.end.x, rect.end.y)
        val properties = if (element.rotation == null) positions.properties(quad.direction, transparency) else null
        val shade = if (element.shade) (element.shadeDirection ?: quad.direction) else null

        return BakedFace(BakedFaceArrays.intern(positions), UnpackedUVArray(BakedFaceArrays.intern(uv)), shade?.shade ?: Shades.NONE, face.tintIndex, quad.cull, texture, properties, quad.direction, shade, element.lightEmission, transparency)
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
            val model = loader.loadBlock(data["model"].toString().toResourceLocation()) ?: return null

            return deserialize(model, data)
        }
    }
}
