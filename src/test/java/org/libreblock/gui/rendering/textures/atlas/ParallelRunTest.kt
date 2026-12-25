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

package org.libreblock.gui.rendering.textures.atlas

import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ParallelRunTest {

    @Test
    fun `actions run side by side`() {
        val both = CountDownLatch(2)
        val meet = { both.countDown(); assertTrue(both.await(10, TimeUnit.SECONDS)) }
        ParallelLoad.run(meet, meet)
    }

    @Test
    fun `an error is thrown as it is, once everything ended`() {
        val failure = IllegalStateException("broken")
        val ended = CountDownLatch(1)
        val thrown = assertFailsWith<IllegalStateException> { ParallelLoad.run({ throw failure }, { Thread.sleep(50); ended.countDown() }) }
        assertSame(failure, thrown)
        assertEquals(0, ended.count)
        assertSame(failure, assertFailsWith<IllegalStateException> { ParallelLoad.run({}, { throw failure }) })
    }
}
