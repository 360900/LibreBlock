/*
 * OpenBlock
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

package org.openblock.data.registries.blocks.types.light.torch

import org.openblock.data.registries.blocks.light.TransparentProperty
import org.openblock.data.registries.blocks.settings.BlockSettings
import org.openblock.data.registries.blocks.state.BlockStateFlags
import org.openblock.data.registries.blocks.types.Block
import org.openblock.data.registries.blocks.types.properties.LightedBlock
import org.openblock.data.registries.blocks.types.properties.hardness.InstantBreakableBlock
import org.openblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.openblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.registries.item.items.Item
import org.openblock.data.registries.registries.Registries
import org.openblock.gui.rendering.particle.types.render.texture.simple.fire.SmokeParticle

abstract class AbstractTorchBlock(identifier: ResourceLocation, settings: BlockSettings) : Block(identifier, settings), InstantBreakableBlock, LightedBlock, BlockWithItem<Item> {
    override val flags get() = super.flags + BlockStateFlags.MINOR_VISUAL_IMPACT
    override val lightProperties get() = TransparentProperty
}
