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

package org.libreblock.data.registries.blocks.types.building

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.blocks.light.DirectedProperty
import org.libreblock.data.registries.blocks.light.OpaqueProperty
import org.libreblock.data.registries.blocks.properties.EnumProperty
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.blocks.properties.list.MapPropertyList
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.builder.BlockStateBuilder
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.fluid.water.WaterloggableBlock
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.tool.axe.AxeRequirement
import org.libreblock.data.registries.item.items.tool.pickaxe.PickaxeRequirement
import org.libreblock.data.registries.item.items.tool.properties.requirement.HandBreakable
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.models.block.BlockModelPrototype
import org.libreblock.gui.rendering.models.block.state.DirectBlockModel
import org.libreblock.gui.rendering.models.block.state.apply.BlockStateApply
import org.libreblock.gui.rendering.models.block.state.variant.BlockVariant
import org.libreblock.gui.rendering.models.block.state.variant.PropertyVariantBlockModel
import org.libreblock.gui.rendering.models.loader.BlockLoader
import org.libreblock.gui.rendering.models.loader.BlockLoader.Companion.blockState
import org.libreblock.gui.rendering.models.loader.legacy.CustomModel
import org.libreblock.gui.rendering.models.loader.legacy.ModelChooser
import org.libreblock.protocol.versions.Version

abstract class SlabBlock(identifier: ResourceLocation, settings: BlockSettings) : Block(identifier, settings), OutlinedBlock, CollidableBlock, BlockWithItem<Item>, WaterloggableBlock, CustomModel, ModelChooser {
    override val item: Item = this::item.inject(identifier)

    override fun registerProperties(version: Version, list: MapPropertyList) {
        list += TYPE
        if (!version.flattened) {
            list += HALF
        }
    }

    override fun loadModel(loader: BlockLoader, version: Version): BlockModelPrototype? {
        if (version.flattened) return super.loadModel(loader, version)
        val doubleFile = ResourceLocation(identifier.namespace, identifier.path.removeSuffix("_slab") + "_double_slab").blockState()

        val double = loader.loadState(this, doubleFile) ?: return null
        val single = super.loadModel(loader, version) ?: return null

        return StonePrototype(single.model, double.model)
    }

    override fun bakeModel(context: RenderContext, model: DirectBlockModel) {
        if (context.session.version.flattened) return super.bakeModel(context, model)

        // type was renamed to half
        for (state in states) {
            val properties = state.properties
            val patched = properties.toMutableMap()
            patched.remove(TYPE)?.let { patched.put(HALF, it) }

            val apply = model.choose(patched) ?: continue
            state.model = apply.bake()
        }
    }

    override fun buildState(version: Version, settings: BlockStateBuilder): BlockState {
        val half = settings.properties[TYPE]?.unsafeCast<Halves>() ?: throw IllegalArgumentException("Half not set!")
        val shape = when (half) {
            Halves.LOWER -> BOTTOM_SHAPE
            Halves.UPPER -> TOP_SHAPE
            Halves.DOUBLE -> Shape.FULL
        }
        val light = if (half == Halves.DOUBLE) OpaqueProperty else DirectedProperty.of(shape)

        return settings.build(this, collisionShape = shape, outlineShape = shape, lightProperties = light)
    }

    companion object {
        private val BOTTOM_SHAPE = AABB(0.0, 0.0, 0.0, 1.0, 0.5, 1.0)
        private val TOP_SHAPE = AABB(0.0, 0.5, 0.0, 1.0, 1.0, 1.0)
        val TYPE = EnumProperty("type", Halves)
        val HALF = EnumProperty("half", Halves) // <1.13
    }

    private class StonePrototype(single: DirectBlockModel, val double: DirectBlockModel) : BlockModelPrototype(single) {

        override fun bake(context: RenderContext, block: Block) {
            if (block !is SlabBlock) return

            block.bakeModel(context, model)
            if (double is PropertyVariantBlockModel) {
                // butt ugly hack
                if (double.variants.size != 1) return
                val map = double.variants.unsafeCast<MutableMap<BlockVariant, BlockStateApply>>()
                map.remove(emptyMap())?.let { map[mapOf(HALF to Halves.DOUBLE)] = it }
            }
            block.bakeModel(context, double)
        }
    }

    abstract class Wooden(identifier: ResourceLocation, settings: BlockSettings) : SlabBlock(identifier, settings), AxeRequirement, HandBreakable {
        override val hardness get() = 2.0f
    }

    abstract class Stone(identifier: ResourceLocation, settings: BlockSettings) : SlabBlock(identifier, settings), PickaxeRequirement


    /*
    class PetrifiedOak(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

    class Blackstone(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

    class PolishedBlackstoneBrick(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

    class PolishedBlackstone(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

    class Tuff(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

    class PolishedTuff(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

    class TuffBrick(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

    class CobbleDeepslate(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

    class PolishedDeepslate(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

    class DeepslateTile(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

    class DeepslateBrick(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : AbstractStoneSlab(identifier, settings) {

        companion object : BlockFactory<StoneBlock> {
            override val identifier = minecraft("stone_slab")

            override fun build(registries: Registries, settings: BlockSettings) = StoneBlock(settings = settings)
        }
    }

     */
}
