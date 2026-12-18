/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.entities.model

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** rendering/block-entity-models: the brushable block lights its item from the hit neighbour's levels with its own emissive rendering and emission. */
@Test(groups = ["rendering"])
class BrushableLightTest {
    private val session = EntityRendererTestUtil.createContext().requireSession()

    private fun state(name: String, luminance: Int = 0): BlockState {
        val block = session.registries.block[minecraft(name)]!!
        return BlockState(block, emptyMap(), BlockStateFlags.of(block), luminance)
    }

    fun `neighbour levels are kept without emission`() {
        assertEquals(BlockEntityRenderLogic.brushableLight(state("suspicious_sand"), LightLevel(5, 7)), LightLevel(5, 7))
    }

    fun `own emission raises the block channel and keeps the sky channel`() {
        assertEquals(BlockEntityRenderLogic.brushableLight(state("suspicious_sand", 12), LightLevel(3, 9)), LightLevel(12, 9))
        assertEquals(BlockEntityRenderLogic.brushableLight(state("suspicious_gravel", 2), LightLevel(6, 1)), LightLevel(6, 1))
    }

    fun `own emissive rendering is full bright`() {
        assertEquals(BlockEntityRenderLogic.brushableLight(state("magma_block"), LightLevel(0, 0)), LightLevel.MAX)
    }
}
