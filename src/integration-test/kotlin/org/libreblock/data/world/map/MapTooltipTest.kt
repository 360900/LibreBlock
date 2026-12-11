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

package org.libreblock.data.world.map

import org.libreblock.data.container.stack.ItemComponents.MapPostProcessing
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["map"])
class MapTooltipTest {
    private val english = mapOf(
        MapTooltip.UNKNOWN to "Unknown Map",
        MapTooltip.ID to "ID #%s",
        MapTooltip.LOCKED to "Locked",
        MapTooltip.SCALE to "Scaling at 1:%s",
        MapTooltip.LEVEL to "(Level %s/%s)",
    )

    private fun text(record: MapRecord?, customName: Boolean = false, post: MapPostProcessing? = null, advanced: Boolean = true) =
        MapTooltip.lines(3, record, customName, post, advanced).map { english[it.key]!!.format(*it.args.toTypedArray()) }

    private fun record(scale: Int, locked: Boolean = false) = MapRecord(3, scale.toByte(), locked)

    fun `locked record with id line`() {
        assertEquals(text(record(1, locked = true)), listOf("ID #3", "Locked", "Scaling at 1:2", "(Level 1/4)"))
        assertEquals(text(record(1, locked = true), advanced = false), listOf("ID #3", "Locked"))
    }

    fun `scale post processing caps at level 4`() {
        assertEquals(text(record(3), post = MapPostProcessing.SCALE), listOf("Scaling at 1:16", "(Level 4/4)"))
        assertEquals(text(record(4), post = MapPostProcessing.SCALE), listOf("Scaling at 1:16", "(Level 4/4)"))
    }

    fun `negative scales wrap the shift`() {
        assertEquals(text(record(-1)).drop(1), listOf("Scaling at 1:-2147483648", "(Level -1/4)"))
        assertEquals(text(record(-1), post = MapPostProcessing.SCALE), listOf("Scaling at 1:1", "(Level 0/4)"))
        assertEquals(text(record(-27)).drop(1), listOf("Scaling at 1:32", "(Level -27/4)"))
        assertEquals(text(record(-128)).drop(1), listOf("Scaling at 1:1", "(Level -128/4)"))
    }

    fun `lock post processing and custom name`() {
        assertEquals(text(record(0), post = MapPostProcessing.LOCK, advanced = false), listOf("Locked"))
        assertEquals(text(record(0), customName = true, advanced = false), emptyList<String>())
    }

    fun `unknown map`() {
        assertEquals(text(null), listOf("Unknown Map"))
    }
}
