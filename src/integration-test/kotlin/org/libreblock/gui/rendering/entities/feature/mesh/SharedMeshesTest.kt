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

package org.libreblock.gui.rendering.entities.feature.mesh

import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.annotations.Test

@Test(groups = ["entity_renderer", "rendering"])
class SharedMeshesTest {

    fun `one upload for all holders, freed with the last`() {
        val entities = EntityRendererTestUtil.create()
        val system = entities.context.system as DummyRenderSystem
        var uploads = 0
        system.onUpload = { uploads++ }
        val built = ArrayList<Mesh>()
        fun get() = entities.meshes.get("key") { SharedMeshes.Model(Mesh(DummyVertexBuffer(system, PositionOnlyMeshStruct)).also { built += it }) }.mesh!!
        val holders = List(3) { get() }
        assertEquals(built.size, 1)
        assertNotSame(holders[0], holders[1])
        holders.forEach { it.load() }
        assertEquals(uploads, 1)
        holders[0].dispose()
        holders[1].dispose()
        entities.queue.work()
        assertEquals(built.single().state, MeshStates.LOADED)
        holders[2].draw()
        holders[2].dispose()
        entities.queue.work()
        assertEquals(built.single().state, MeshStates.UNLOADED)
        assertEquals(entities.meshes.size, 0)
    }

    fun `a holder that never uploaded frees nothing others draw`() {
        val entities = EntityRendererTestUtil.create()
        val system = entities.context.system as DummyRenderSystem
        fun get() = entities.meshes.get("key") { SharedMeshes.Model(Mesh(DummyVertexBuffer(system, PositionOnlyMeshStruct))) }.mesh!!
        val drawn = get().apply { load() }
        get().drop()
        entities.queue.work()
        drawn.draw()
        entities.meshes.forget()
        assertNotSame(get().buffer, drawn.buffer)
        drawn.dispose()
        entities.queue.work()
        assertEquals(entities.meshes.size, 1)
    }
}
