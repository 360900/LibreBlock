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

package org.libreblock.gui.rendering.chunk.entities

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.annotations.Test
import java.lang.ref.WeakReference

@Test(groups = ["block_entity_rendering"])
class BlockEntityRenderSystemTest {

    private fun context() = EntityRendererTestUtil.createContext()

    fun `a context keeps its system until it is unloaded`() {
        val context = context()
        val system = BlockEntityRenderSystem.of(context)
        assertSame(BlockEntityRenderSystem.of(context), system)

        BlockEntityRenderSystem.unload(context)
        assertNotSame(BlockEntityRenderSystem.of(context), system)
        BlockEntityRenderSystem.unload(context)
    }

    private fun dropped(): Pair<WeakReference<RenderContext>, WeakReference<BlockEntityRenderSystem>> {
        val context = context()
        val system = BlockEntityRenderSystem.of(context).apply { load() }
        return Pair(WeakReference(context), WeakReference(system))
    }

    /** The system refers to its context, so a static cache keyed by the context kept every context and its system alive. */
    fun `a dropped context is collected with its system`() {
        val (context, system) = dropped()
        for (attempt in 0 until 50) {
            if (context.get() == null && system.get() == null) break
            System.gc()
            Thread.sleep(20)
        }
        assertNull(context.get())
        assertNull(system.get())
    }
}
