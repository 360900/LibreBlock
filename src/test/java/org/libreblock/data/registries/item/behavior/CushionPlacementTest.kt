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

package org.libreblock.data.registries.item.behavior

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** entity/types, Placing a cushion (step 4), as item/client-behavior statement 29.12 uses it. */
class CushionPlacementTest {
    private val stone = BlockPosition(0, 64, 0)
    private val onStone = CushionPlacement.box(0.5, 65.0, 0.5, 1.0f, 0.25f)

    private fun outlines(vararg boxes: Pair<BlockPosition, AABB>): (BlockPosition) -> AABB? = { position -> boxes.firstOrNull { it.first == position }?.second }

    @Test
    fun box() {
        assertEquals(AABB(0.0, 65.0, 0.0, 1.0, 65.25, 1.0), onStone)
    }

    @Test
    fun `on top of a full block`() {
        assertTrue(CushionPlacement.fits(onStone, outlines(stone to AABB(0.0, 64.0, 0.0, 1.0, 65.0, 1.0)), { emptyList() }, { false }))
    }

    @Test
    fun `nothing below`() {
        assertFalse(CushionPlacement.fits(onStone, outlines(), { emptyList() }, { false }))
    }

    @Test
    fun `rail outline anchors`() {
        val rail = BlockPosition(0, 65, 0)
        val box = CushionPlacement.box(0.5, 65.125, 0.5, 1.0f, 0.25f)
        assertTrue(CushionPlacement.fits(box, outlines(rail to AABB(0.0, 65.0, 0.0, 1.0, 65.125, 1.0)), { emptyList() }, { false }))
    }

    @Test
    fun `buried bottom sliver`() {
        val outline = outlines(stone to AABB(0.0, 64.0, 0.0, 1.0, 65.0, 1.0))
        assertFalse(CushionPlacement.fits(onStone, outline, { listOf(AABB(0.0, 65.0, 0.0, 1.0, 66.0, 1.0)) }, { false }))
        assertTrue(CushionPlacement.fits(onStone, outline, { listOf(AABB(0.0, 65.0, 0.0, 0.5, 66.0, 1.0)) }, { false }))
    }

    @Test
    fun suffocating() {
        assertFalse(CushionPlacement.fits(onStone, outlines(stone to AABB(0.0, 64.0, 0.0, 1.0, 65.0, 1.0)), { emptyList() }, { true }))
    }

    @Test
    fun covered() {
        val region = AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0)
        assertTrue(CushionPlacement.covered(region, listOf(AABB(0.0, 0.0, 0.0, 0.5, 1.0, 1.0), AABB(0.5, 0.0, 0.0, 1.0, 1.0, 1.0))))
        assertFalse(CushionPlacement.covered(region, listOf(AABB(0.0, 0.0, 0.0, 0.5, 1.0, 1.0), AABB(0.5, 0.0, 0.0, 1.0, 1.0, 0.75))))
        assertFalse(CushionPlacement.covered(region, emptyList()))
    }
}
