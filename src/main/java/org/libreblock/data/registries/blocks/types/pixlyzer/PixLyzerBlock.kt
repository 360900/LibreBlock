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
package org.libreblock.data.registries.blocks.types.pixlyzer

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.cast.CollectionCast.asAnyMap
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.FloatUtil.toFloat
import de.bixilon.kutil.primitive.IntUtil.toInt
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.data.registries.blocks.factory.PixLyzerBlockFactories
import org.libreblock.data.registries.blocks.factory.PixLyzerBlockFactory
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.fluid.water.WaterloggableBlock
import org.libreblock.data.registries.blocks.types.properties.ReplaceableBlock
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.offset.RandomOffsetBlock
import org.libreblock.data.registries.blocks.types.properties.offset.RandomOffsetTypes
import org.libreblock.data.registries.blocks.types.properties.physics.FrictionBlock
import org.libreblock.data.registries.blocks.types.properties.physics.JumpBlock
import org.libreblock.data.registries.blocks.types.properties.physics.VelocityBlock
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.factory.clazz.MultiClassFactory
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.tool.properties.requirement.ToolRequirement
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.versions.Versions

open class PixLyzerBlock(
    identifier: ResourceLocation,
    registries: Registries,
    data: Map<String, Any>,
) : Block(identifier, BlockSettings(Versions.AUTOMATIC, soundGroup = data["sound_group"]?.toInt()?.let { registries.soundGroup[it] })), FrictionBlock, JumpBlock, VelocityBlock, RandomOffsetBlock, OutlinedBlock, ReplaceableBlock, WaterloggableBlock, CollidableBlock, ToolRequirement, BlockWithItem<Item>, TintedBlock {
    override val randomOffset: RandomOffsetTypes? = data["offset_type"].nullCast<String>()?.let { RandomOffsetTypes[it] }

    override val friction = data["friction"]?.toFloat() ?: FrictionBlock.DEFAULT_FRICTION
    override val velocity = data["velocity_multiplier"]?.toFloat() ?: 1.0f // ToDo: They exist since ~1.15

    override val jumpBoost = data["jump_velocity_multiplier"]?.toFloat() ?: 1.0f
    override var tintProvider: TintProvider? = null

    override var hardness: Float = 0.0f
    val requiresTool: Boolean
    val replaceable: Boolean
    override val item: Item = unsafeNull()

    init {
        val state = data["states"]?.asAnyMap()!!.iterator().next().value.asJsonObject()
        hardness = data["hardness"]?.toFloat() ?: state["hardness"].toFloat()
        val material = registries.material[data["material"] ?: state["material"]]
        requiresTool = data["requires_tool"]?.toBoolean() ?: state["requires_tool"]?.toBoolean() ?: material?.let { !it.soft } ?: false
        replaceable = data["replaceable"]?.toBoolean() ?: material?.replaceable ?: false

        ITEM_FIELD.inject<RegistryItem>(data["item"])
    }

    @Suppress("DEPRECATION")
    override fun getCollisionShape(state: BlockState) = state.collisionShape

    @Suppress("DEPRECATION")
    override fun getOutlineShape(state: BlockState) = state.outlineShape

    override fun canReplace(session: PlaySession, state: BlockState, position: BlockPosition) = replaceable

    override fun isCorrectTool(item: Item) = false

    override fun getModelOffset(position: BlockPosition): Vec3f {
        val offset = randomOffset ?: return Vec3f.EMPTY
        return super.getModelOffset(position) + if (offset == RandomOffsetTypes.XYZ) NULL_OFFSET_MODEL_XYZ else NULL_OFFSET_MODEL_XZ  // this corrects wrong pixlyzer data
    }

    override fun getShapeOffset(position: BlockPosition): Vec3d {
        val offset = randomOffset ?: return Vec3d.EMPTY
        return super.getShapeOffset(position) + if (offset == RandomOffsetTypes.XYZ) NULL_OFFSET_SHAPE_XYZ else NULL_OFFSET_SHAPE_XZ   // this corrects wrong pixlyzer data
    }

    companion object : IdentifierCodec<Block>, PixLyzerBlockFactory<Block>, MultiClassFactory<Block> {
        private val NULL_OFFSET_MODEL_XYZ = RandomOffsetBlock.getModelOffset(BlockPosition.EMPTY, RandomOffsetTypes.XYZ)
        private val NULL_OFFSET_MODEL_XZ = RandomOffsetBlock.getModelOffset(BlockPosition.EMPTY, RandomOffsetTypes.XZ)

        private val NULL_OFFSET_SHAPE_XYZ = RandomOffsetBlock.getShapeOffset(BlockPosition.EMPTY, RandomOffsetTypes.XYZ)
        private val NULL_OFFSET_SHAPE_XZ = RandomOffsetBlock.getShapeOffset(BlockPosition.EMPTY, RandomOffsetTypes.XZ)
        private val ITEM_FIELD = PixLyzerBlock::item.field
        override val ALIASES: Set<String> = setOf("Block")

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): Block {
            check(registries != null) { "Registries is null!" }

            val className = data["class"].toString()
            val factory = PixLyzerBlockFactories[className] ?: PixLyzerBlock

            return factory.build(identifier, registries, data)
        }

        override fun build(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>): PixLyzerBlock {
            return PixLyzerBlock(identifier, registries, data)
        }
    }
}
