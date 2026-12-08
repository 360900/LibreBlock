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

package org.openblock.data.registries.fluid.fluids

import de.bixilon.kutil.exception.Broken
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.registries.blocks.types.fluid.FluidBlock
import org.openblock.data.registries.fluid.Fluid
import org.openblock.data.registries.fluid.FluidFactory
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.registries.registries.Registries
import org.openblock.protocol.network.session.play.PlaySession

@Deprecated("null")
class EmptyFluid(identifier: ResourceLocation = this.identifier) : Fluid(identifier) {

    override fun getVelocityMultiplier(session: PlaySession): Double = Broken("empty")

    override fun matches(other: Fluid): Boolean {
        return other is EmptyFluid
    }

    override fun matches(other: BlockState?): Boolean {
        other ?: return true
        if (other.block !is FluidBlock) {
            return true
        }
        return matches(other.block.fluid)
    }

    @Suppress("DEPRECATION")
    companion object : FluidFactory<EmptyFluid> {
        override val identifier = minecraft("empty")

        override fun build(identifier: ResourceLocation, registries: Registries) = EmptyFluid()
    }
}
