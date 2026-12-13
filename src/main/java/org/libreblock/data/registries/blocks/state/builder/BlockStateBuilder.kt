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

package org.libreblock.data.registries.blocks.state.builder

import de.bixilon.kutil.enums.inline.IntInlineSet
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.blocks.base.BlockBases
import org.libreblock.data.registries.blocks.light.*
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.properties.list.BlockPropertyList
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.building.FenceBlock
import org.libreblock.data.registries.blocks.types.building.StairsBlock
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.PixLyzerBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.ShapeInterner
import org.libreblock.data.registries.shapes.ShapeRegistry
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition

class BlockStateBuilder(
    val properties: Map<BlockProperty<*>, Any>,
    val luminance: Int,
    val collisionShape: Shape?,
    val outlineShape: Shape?,
    val lightProperties: LightProperties,
    val flags: IntInlineSet,
) {

    fun build(block: Block) = BlockState(block, properties, flags, luminance, collisionShape, outlineShape, lightProperties)

    fun build(block: Block, luminance: Int = this.luminance, collisionShape: Shape? = this.collisionShape, outlineShape: Shape? = this.outlineShape, lightProperties: LightProperties = this.lightProperties, flags: IntInlineSet = this.flags): BlockState {
        return BlockState(block, properties, flags, luminance, collisionShape, outlineShape, lightProperties)
    }

    companion object {

        private fun Any.getFromShapes(shapes: ShapeRegistry) = shapes[this]

        private fun JsonObject.getCollisionShape(shapes: ShapeRegistry): Shape? {
            this["is_collision_shape_full_block"]?.toBoolean()?.let { if (it) return Shape.FULL else null }

            this["collision_shape"]?.getFromShapes(shapes)?.let { return it }

            return null
        }

        private fun JsonObject.getOutlineShape(shapes: ShapeRegistry): Shape? {
            this["outline_shape"]?.getFromShapes(shapes)?.let { return it }

            return null
        }

        private fun JsonObject.getProperties(list: BlockPropertyList?, unknown: Map<String, BlockProperty<*>>): Map<BlockProperty<*>, Any>? {
            val data = this["properties"]?.toJsonObject() ?: return null
            if (data.isEmpty()) return null

            val properties: MutableMap<BlockProperty<*>, Any> = HashMap(data.size)

            for ((group, json) in data) {
                try {
                    val raw = if (json is String) json.lowercase() else json
                    var property: BlockProperty<*>
                    var value: Any

                    val listProperty = list?.get(group) ?: unknown[group]
                    if (listProperty == null) {
                        val pair = BlockProperties.parseFallbackProperty(group, raw)
                        property = pair.first; value = pair.second
                    } else {
                        property = listProperty; value = listProperty.parse(raw)!!
                    }

                    properties[property] = value
                } catch (exception: NullPointerException) {
                    throw NullPointerException("Invalid block property $group or value $json")
                }
            }

            return properties
        }

        /** The state's `luminance`, else the light emission of block/properties for its properties. */
        private fun JsonObject.getLuminance(block: Block): Int {
            this["luminance"]?.toInt()?.let { return it }
            if (!IntegratedAssets.DEFAULT.loaded) return 0
            val properties = this["properties"]?.toJsonObject()?.entries?.associate { (key, value) -> key to value.toString().lowercase() } ?: emptyMap()
            return BlockBases[block.identifier]?.light?.get(properties) ?: 0
        }

        private fun JsonObject.getLightProperties(outlineShape: Shape?): LightProperties {
            val opaque = this["is_opaque"]?.toBoolean() ?: true
            val translucent = this["translucent"]?.toBoolean() ?: true

            var lightProperties = when {
                outlineShape == null || (!opaque && translucent) -> TransparentProperty
                outlineShape == Shape.FULL -> OpaqueProperty
                else -> DirectedProperty.of(outlineShape, opaque, false)
            }

            if (lightProperties is OpaqueProperty && !opaque) {
                lightProperties = CustomLightProperties(propagatesLight = true, skylightEnters = false, !translucent)
            }

            return lightProperties
        }

        fun of(block: Block, properties: BlockPropertyList, flags: IntInlineSet, registries: Registries, data: JsonObject, unknown: Map<String, BlockProperty<*>> = emptyMap()): BlockStateBuilder {
            val implemented = !(block is PixLyzerBlock || block is FenceBlock || block is StairsBlock)
            val properties = data.getProperties(properties, unknown) ?: emptyMap()
            val shape = BlockShapes[block.identifier]
            val shapeProperties = properties.mapKeys { it.key.name }.mapValues { it.value }
            val collisionShape = if (!implemented) ShapeInterner.intern(shape?.collision(shapeProperties, BlockPosition.EMPTY, ShapeContext.EMPTY, offset = false) ?: data.getCollisionShape(registries.shape)) else null
            val outlineShape = if (!implemented) ShapeInterner.intern(shape?.outline(shapeProperties, BlockPosition.EMPTY, ShapeContext.EMPTY, offset = false) ?: data.getOutlineShape(registries.shape)) else null


            var flags = BlockStateFlags.update(flags, properties)


            if (!implemented && data["solid_render"]?.toBoolean() == true) flags += BlockStateFlags.FULL_OPAQUE


            val lightProperties = when {
                BlockStateFlags.FULL_OPAQUE in flags -> OpaqueProperty
                BlockStateFlags.WATERLOGGED in flags -> FluidBlock.LIGHT_PROPERTIES
                !implemented -> data.getLightProperties(outlineShape)
                BlockStateFlags.OUTLINE in flags && block is OutlinedBlock -> data.getLightProperties(block.outlineShape) // TODO: get outline shape by block state?
                else -> TransparentProperty
            }

            return BlockStateBuilder(
                properties = properties,
                luminance = data.getLuminance(block),
                collisionShape = collisionShape,
                outlineShape = outlineShape,
                lightProperties = lightProperties,
                flags = flags,
            )
        }
    }
}
