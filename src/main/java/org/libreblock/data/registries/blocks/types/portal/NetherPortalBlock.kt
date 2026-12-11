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

package org.libreblock.data.registries.blocks.types.portal

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.exception.Broken
import org.libreblock.data.Axes
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.light.TransparentProperty
import org.libreblock.data.registries.blocks.properties.EnumProperty
import org.libreblock.data.registries.blocks.properties.list.MapPropertyList
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.builder.BlockStateBuilder
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.types.render.texture.simple.PortalParticle
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.versions.Version

open class NetherPortalBlock(identifier: ResourceLocation = NetherPortalBlock.identifier, settings: BlockSettings) : Block(identifier, settings), OutlinedBlock, BlockWithItem<Item>, EntityCollisionHandler {
    override val item: Item = this::item.inject(this.identifier)
    val particle: ParticleType = this::particle.inject(PortalParticle)

    override val lightProperties get() = TransparentProperty

    override fun onEntityCollision(entity: Entity, physics: EntityPhysics<*>, position: BlockPosition, state: BlockState) {
        if (entity is LocalPlayerEntity) entity.distortion.insidePortal = true
    }

    override fun registerProperties(version: Version, list: MapPropertyList) {
        super.registerProperties(version, list)
        list += AXIS
    }

    override fun buildState(version: Version, settings: BlockStateBuilder): BlockState {
        val axis = settings.properties[AXIS]
        val shape = when (axis) {
            Axes.X -> SHAPE_X
            Axes.Z -> SHAPE_Z
            else -> Broken("impossible")
        }
        return settings.build(this.unsafeCast(), outlineShape = shape)
    }

    companion object : BlockFactory<NetherPortalBlock> {
        override val identifier = minecraft("nether_portal")

        val AXIS = EnumProperty("axis", Axes, Axes.set(Axes.X, Axes.Z))


        private val SHAPE_X = AABB(0.0, 0.0, 0.375, 1.0, 1.0, 0.625)
        private val SHAPE_Z = AABB(0.375, 0.0, 0.0, 0.625, 1.0, 1.0)

        override fun build(registries: Registries, settings: BlockSettings) = NetherPortalBlock(settings = settings)
    }
}
