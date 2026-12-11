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

package org.libreblock.data.registries.blocks.types.light.torch

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.list.MapPropertyList
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.builder.BlockStateBuilder
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.models.block.state.DirectBlockModel
import org.libreblock.gui.rendering.models.loader.legacy.ModelChooser
import org.libreblock.gui.rendering.particle.ParticleFactory
import org.libreblock.gui.rendering.particle.types.render.texture.simple.fire.SmokeParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.slowing.FlameParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.slowing.SoulFireFlameParticle
import org.libreblock.protocol.versions.Version
import java.util.*

abstract class TorchBlock(identifier: ResourceLocation, registries: Registries, settings: BlockSettings) : AbstractTorchBlock(identifier, settings), ModelChooser {
    protected val smokeParticle = registries.particleType[SmokeParticle]
    protected val flameParticle = registries.particleType[flameParticleType]

    protected abstract val flameParticleType: ParticleFactory<*>?

    override val flags get() = super.flags + BlockStateFlags.MINOR_VISUAL_IMPACT

    abstract class NormalTorchBlock(identifier: ResourceLocation, registries: Registries, settings: BlockSettings) : TorchBlock(identifier, registries, settings) {
        override val flameParticleType get() = FlameParticle
        override val item: Item = this::item.inject(Standing.identifier)
        override fun buildState(version: Version, settings: BlockStateBuilder) = settings.build(this, luminance = 14)

        class Standing(identifier: ResourceLocation = Companion.identifier, registries: Registries, settings: BlockSettings) : NormalTorchBlock(identifier, registries, settings), StandingTorch {

            companion object : BlockFactory<Standing> {
                override val identifier = minecraft("torch")

                override fun build(registries: Registries, settings: BlockSettings) = Standing(registries = registries, settings = settings)
            }
        }

        class Wall(identifier: ResourceLocation = Companion.identifier, registries: Registries, settings: BlockSettings) : NormalTorchBlock(identifier, registries, settings), WallTorch {

            override fun registerProperties(version: Version, list: MapPropertyList) {
                super.registerProperties(version, list)
                list += WallTorch.FACING
            }

            companion object : BlockFactory<Wall> {
                override val identifier = minecraft("wall_torch")

                override fun build(registries: Registries, settings: BlockSettings) = Wall(registries = registries, settings = settings)
            }
        }
    }

    abstract class SoulTorchBlock(identifier: ResourceLocation, registries: Registries, settings: BlockSettings) : TorchBlock(identifier, registries, settings) {
        override val flameParticleType get() = SoulFireFlameParticle
        override val item: Item = this::item.inject(Standing.identifier)
        override fun buildState(version: Version, settings: BlockStateBuilder) = settings.build(this, luminance = 10)

        class Standing(identifier: ResourceLocation = Companion.identifier, registries: Registries, settings: BlockSettings) : SoulTorchBlock(identifier, registries, settings), StandingTorch {

            companion object : BlockFactory<Standing> {
                override val identifier = minecraft("soul_torch")

                override fun build(registries: Registries, settings: BlockSettings) = Standing(registries = registries, settings = settings)
            }
        }

        class Wall(identifier: ResourceLocation = Companion.identifier, registries: Registries, settings: BlockSettings) : SoulTorchBlock(identifier, registries, settings), WallTorch {

            override fun registerProperties(version: Version, list: MapPropertyList) {
                super.registerProperties(version, list)
                list += WallTorch.FACING
            }

            companion object : BlockFactory<Wall> {
                override val identifier = minecraft("soul_wall_torch")

                override fun build(registries: Registries, settings: BlockSettings) = Wall(registries = registries, settings = settings)
            }
        }
    }
}
