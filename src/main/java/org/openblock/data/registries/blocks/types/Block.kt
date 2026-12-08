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
package org.openblock.data.registries.blocks.types

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.openblock.data.language.LanguageUtil.translation
import org.openblock.data.language.translate.Translatable
import org.openblock.data.registries.blocks.properties.list.BlockPropertyList
import org.openblock.data.registries.blocks.properties.list.MapPropertyList
import org.openblock.data.registries.blocks.settings.BlockSettings
import org.openblock.data.registries.blocks.state.BlockStateFlags
import org.openblock.data.registries.blocks.state.manager.BlockStateManager
import org.openblock.data.registries.blocks.types.properties.LightedBlock
import org.openblock.data.registries.blocks.types.properties.StatedBlock
import org.openblock.data.registries.blocks.types.properties.hardness.HardnessBlock
import org.openblock.data.registries.blocks.types.properties.physics.PushingBlock
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.registries.registries.registry.RegistryItem
import org.openblock.gui.rendering.models.block.state.render.BlockRender

abstract class Block(
    override val identifier: ResourceLocation,
    settings: BlockSettings,
) : RegistryItem(), LightedBlock, HardnessBlock, Translatable, PushingBlock, StatedBlock {
    override val properties: BlockPropertyList = MapPropertyList().apply { registerProperties(settings.version, this) }.shrink()
    override val states: BlockStateManager = unsafeNull()

    var model: BlockRender? = null

    override val translationKey = settings.translationKey ?: identifier.translation("block")

    val soundGroup = settings.soundGroup

    open val flags get() = BlockStateFlags.of(this)

    companion object {
        val STATES = Block::states.field
    }
}
