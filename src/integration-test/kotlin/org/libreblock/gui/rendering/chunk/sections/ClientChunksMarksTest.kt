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


package org.libreblock.gui.rendering.chunk.sections

import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["client-chunks"])
class ClientChunksMarksTest {

    private fun tracker(): SectionDirtyTracker {
        val tracker = SectionDirtyTracker(2, -4, 24)
        tracker.recenter(ChunkPosition(0, 0)) { }
        for (x in -2..2) for (y in -4..19) for (z in -2..2) tracker.clean(SectionPosition(x, y, z))
        return tracker
    }

    private fun SectionDirtyTracker.change(position: BlockPosition, playerCaused: Boolean) = SectionReach.forEachMarked(position) { mark(it, playerCaused) }

    private fun SectionDirtyTracker.dirty(): Set<SectionPosition> {
        val dirty = HashSet<SectionPosition>()
        for (x in -2..2) for (y in -4..19) for (z in -2..2) SectionPosition(x, y, z).let { if (isDirty(it)) dirty += it }
        return dirty
    }

    fun `reach limits`() {
        assertTrue(SectionReach.isCandidate(2, 2, 0, 2))
        assertTrue(SectionReach.isCandidate(8, 8, 0, 10))
        assertFalse(SectionReach.isCandidate(9, 8, 0, 10))
        assertTrue(SectionReach.isCandidate(10, 1, 0, 10))
        assertFalse(SectionReach.isCandidate(0, 0, 11, 10))
        assertTrue(SectionReach.isCandidate(0, 0, -10, 10))
    }

    fun `new tracker has every section dirty and not player-caused`() {
        val tracker = SectionDirtyTracker(2, -4, 24)
        tracker.recenter(ChunkPosition(0, 0)) { }
        assertTrue(tracker.isDirty(SectionPosition(-2, -4, 2)))
        assertTrue(tracker.isDirty(SectionPosition(2, 19, -2)))
        assertFalse(tracker.isPlayerCaused(SectionPosition(0, 4, 0)))
        assertFalse(SectionPosition(3, 4, 0) in tracker)
        assertFalse(SectionPosition(0, 20, 0) in tracker)
    }

    fun `block inside a section marks only that section`() {
        val tracker = tracker()
        tracker.change(BlockPosition(5, 70, 5), false)
        assertEquals(tracker.dirty(), setOf(SectionPosition(0, 4, 0)))
    }

    fun `block on an edge marks four sections`() {
        val tracker = tracker()
        tracker.change(BlockPosition(15, 70, 0), false)
        assertEquals(tracker.dirty(), setOf(SectionPosition(0, 4, -1), SectionPosition(1, 4, -1), SectionPosition(0, 4, 0), SectionPosition(1, 4, 0)))
    }

    fun `block on a corner marks eight sections`() {
        val tracker = tracker()
        tracker.change(BlockPosition(16, 64, 16), false)
        val expected = HashSet<SectionPosition>()
        for (x in 0..1) for (y in 3..4) for (z in 0..1) expected += SectionPosition(x, y, z)
        assertEquals(tracker.dirty(), expected)
    }

    fun `mark outside the tracker is ignored`() {
        val tracker = tracker()
        tracker.change(BlockPosition(60, 70, 0), false)
        assertEquals(tracker.dirty(), emptySet<SectionPosition>())
        tracker.mark(SectionPosition(0, 20, 0), true)
        assertEquals(tracker.dirty(), emptySet<SectionPosition>())
    }

    fun `server write then local break is player-caused`() {
        val tracker = tracker()
        val section = SectionPosition(0, 4, 0)
        tracker.change(BlockPosition(5, 70, 5), false)
        tracker.change(BlockPosition(6, 70, 6), true)
        assertTrue(tracker.isDirty(section))
        assertTrue(tracker.isPlayerCaused(section))

        tracker.change(BlockPosition(5, 70, 5), false)
        assertTrue(tracker.isPlayerCaused(section))

        tracker.clean(section)
        assertFalse(tracker.isDirty(section))
        assertFalse(tracker.isPlayerCaused(section))
    }

    fun `server write only is not player-caused`() {
        val tracker = tracker()
        tracker.change(BlockPosition(5, 70, 5), false)
        assertTrue(tracker.isDirty(SectionPosition(0, 4, 0)))
        assertFalse(tracker.isPlayerCaused(SectionPosition(0, 4, 0)))
    }

    fun `recentering dirties new slots and discards the columns they held`() {
        val tracker = tracker()
        val discarded = ArrayList<ChunkPosition>()
        tracker.recenter(ChunkPosition(1, 0)) { discarded += it }
        assertEquals(discarded.toSet(), (-2..2).map { ChunkPosition(-2, it) }.toSet())
        assertTrue(tracker.isDirty(SectionPosition(3, 4, 0)))
        assertFalse(tracker.isDirty(SectionPosition(2, 4, 0)))
        assertFalse(SectionPosition(-2, 4, 0) in tracker)
    }
}
