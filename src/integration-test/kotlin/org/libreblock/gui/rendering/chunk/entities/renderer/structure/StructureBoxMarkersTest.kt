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
package org.libreblock.gui.rendering.chunk.entities.renderer.structure

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.annotations.Test

@Test(groups = ["block_entity_rendering"])
class StructureBoxMarkersTest {

    @Suppress("UNCHECKED_CAST")
    private fun StructureBoxRenderer.box(): Any? {
        val meshes = MeshBlockEntityRenderer::class.java.getDeclaredField("meshes").apply { isAccessible = true }.get(this) as Map<Any, Pair<Any?, Any>>
        return meshes["box"]?.second
    }

    fun `a block changed inside a show-air box redraws its marker at once`() {
        val context = EntityRendererTestUtil.createContext(SessionTestUtil.createSession(1))
        context::thread.forceSet(Thread.currentThread())
        context::window.forceSet(DummyWindow(context))
        try {
            val session = context.requireSession()
            session.player.localGamemode = Gamemodes.SPECTATOR
            val position = BlockPosition(3, 10, 3)
            val structure = session.registries.block[minecraft("structure_block")]!!.states.default
            session.world[position] = structure
            val entity = StructureBlockEntity(session, position, structure)
            entity.load(mapOf("mode" to "SAVE", "sizeX" to 1, "sizeY" to 1, "sizeZ" to 1, "showair" to 1))
            val renderer = StructureBoxRenderer(entity, context)
            renderer.draw()
            val first = renderer.box()
            assertNotNull(first)
            renderer.draw()
            assertSame(renderer.box(), first)
            session.world[position + BlockPosition(0, 1, 0)] = session.registries.block[minecraft("barrier")]!!.states.default
            renderer.draw()
            assertNotSame(renderer.box(), first)
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }
}
