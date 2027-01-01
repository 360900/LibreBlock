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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.builder.BlockStateBuilder
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.versions.Version

class LavaFluidBlock(identifier: ResourceLocation = this.identifier, settings: BlockSettings) : FluidBlock(identifier, settings) {
    override var fluid: LavaFluid = this::fluid.inject(LavaFluid)
        private set

    override fun buildState(version: Version, settings: BlockStateBuilder) = settings.build(this, luminance = 15)

    override val flags get() = super.flags + BlockStateFlags.CAVE_SURFACE

    companion object : BlockFactory<LavaFluidBlock> {
        override val identifier = LavaFluid.identifier

        override fun build(registries: Registries, settings: BlockSettings) = LavaFluidBlock(settings = settings)
    }
}
