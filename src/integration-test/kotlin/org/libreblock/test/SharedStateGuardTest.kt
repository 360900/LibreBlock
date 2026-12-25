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

package org.libreblock.test

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderTestUtil
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.models.block.state.render.property.FullBlockPropertyRenderer
import org.libreblock.gui.rendering.models.item.ItemRender
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.reflect.Proxy

@Test(groups = ["rendering"])
class SharedStateGuardTest {

    fun `the next class sees none of the models, the clock or the tick state a client left`() {
        val item = CreativeTestUtil.vanilla.item[minecraft("stick")]!!
        val block = CreativeTestUtil.vanilla.block[minecraft("sand")]!!
        val before = Triple(item.model, block.model, block.states.default.model)
        item.model = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ItemRender::class.java)) { _, _, _ -> null } as ItemRender
        block.model = FullBlockPropertyRenderer
        block.states.default.model = FullBlockPropertyRenderer
        TickTimer.GAME.paused = true
        TickTimer.GAME.frozen = true
        MonotonicClock.freeze()
        SharedStateGuard.reset()
        assertSame(item.model, before.first)
        assertSame(block.model, before.second)
        assertSame(block.states.default.model, before.third)
        assertFalse(TickTimer.GAME.paused)
        assertFalse(TickTimer.GAME.frozen)
        val nanos = MonotonicClock.nanos
        Thread.sleep(2)
        assertNotEquals(MonotonicClock.nanos, nanos)
    }

    fun `the next class does not share a render loop, which would take the errors of its client`() {
        val rendering = RenderTestUtil.rendering
        assertSame(RenderTestUtil.rendering, rendering)
        assertTrue(rendering.runOnRenderThread { })
        SharedStateGuard.reset()
        assertFalse(rendering.runOnRenderThread { })
        assertEquals(rendering.context.state, RenderingStates.STOPPED)
    }
}
