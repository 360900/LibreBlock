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

package org.libreblock.data.registries.blocks.types.fluid

import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.properties.FluidWalker
import org.libreblock.data.registries.blocks.light.CustomLightProperties
import org.libreblock.data.registries.blocks.properties.list.MapPropertyList
import org.libreblock.data.registries.blocks.properties.primitives.IntProperty
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.properties.LightedBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.models.loader.legacy.CustomModel
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.versions.Version

abstract class FluidBlock(identifier: ResourceLocation, settings: BlockSettings) : Block(identifier, settings), FluidHolder, OutlinedBlock, LightedBlock, CustomModel, TintedBlock {
    override val modelName: ResourceLocation? get() = null

    override var tintProvider: TintProvider? = null

    override fun initTint(manager: TintManager) {
        val tinted = fluid.nullCast<TintedBlock>() ?: return
        tinted.initTint(manager)
        this.tintProvider = tinted.tintProvider
    }

    override fun getOutlineShape(session: PlaySession, position: BlockPosition, state: BlockState): Shape? = null

    /** The liquid's collision shape for [context], relative to [position]: the liquid-standing shape of a fluid walker whose bottom ([EntityCollisionContext.entityBottom]) is above it, otherwise none. */
    fun getCollisionShape(world: World, context: CollisionContext?, position: BlockPosition, state: BlockState): Shape? {
        if (context !is EntityCollisionContext) return null
        val walker = context.entity as? FluidWalker ?: return null
        if (!walker.canWalkOnFluid(fluid, state)) return null
        val above = if (fluid.matches(world[position + Directions.UP])) identifier else null
        return BlockShapes[identifier]?.collision(state.shapeProperties(), position, ShapeContext.of(context).copy(fluidWalker = true, fluidAbove = above))
    }

    override val lightProperties get() = LIGHT_PROPERTIES

    override fun registerProperties(version: Version, list: MapPropertyList) {
        super.registerProperties(version, list)
        list += LEVEL
    }

    companion object {
        val LIGHT_PROPERTIES = CustomLightProperties(true, false, true)
        val LEVEL = IntProperty("level", 0..15)
    }
}
