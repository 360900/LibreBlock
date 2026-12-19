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

package org.libreblock.gui.rendering.entities.renderer.display

import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityDataLayout
import org.libreblock.data.entities.entities.display.BlockDisplayEntity
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.annotations.Test
import kotlin.time.Duration
import kotlin.time.TimeSource

@Test(groups = ["entities", "rendering"])
class DisplayStateSnapshotTest {
    fun `billboard and brightness change at the next client tick`() {
        val render = EntityRendererTestUtil.create()
        EntityDataLayout.load(render.session.registries)
        val renderer = render.create(BlockDisplayEntity) as BlockDisplayRenderer
        val entity = renderer.entity
        (render.context.camera.view.view as FirstPersonView).rotation = EntityRotation(30.0f, 0.0f)
        val time = TimeSource.Monotonic.markNow()
        entity.data[16] = 0x00F000F0
        entity.forceTick()
        renderer.update(time, Duration.ZERO)
        assertEquals(renderer.light, LightLevel(15, 15))
        val before = renderer.content[0, 0]

        entity.data[15] = 1.toByte()
        entity.data[16] = 0
        renderer.update(time, Duration.ZERO)
        assertEquals(before, renderer.content[0, 0])
        assertEquals(renderer.light, LightLevel(15, 15))

        entity.forceTick()
        renderer.update(time, Duration.ZERO)
        assertEquals(renderer.light, LightLevel(0, 0))
        assertNotEquals(before, renderer.content[0, 0])
    }
}
