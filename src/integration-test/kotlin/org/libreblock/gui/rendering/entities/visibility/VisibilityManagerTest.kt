/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.visibility

import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.registries.blocks.state.TestBlockStates
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["entities", "rendering"])
class VisibilityManagerTest {

    /** ui/debug-overlay 8.3: entities are culled by the frustum and the chunk fade-in, not by the terrain around them */
    fun `entity walled in by solid blocks is visible`() {
        val renderer = EntityRendererTestUtil.create()
        val manager = RendererManager::class.java.allocate()
        RendererManager::class.java.getFieldOrNull("renderers")!!.field[manager] = LinkedHashMap<Any, Any>()
        renderer.context::renderer.forceSet(manager)
        val pig = renderer.create(Pig)
        val world = renderer.session.world
        for (x in -3..5) for (y in -3..5) for (z in -3..5) {
            if (x in 0..2 && y in 0..2 && z in 0..2) continue
            world[BlockPosition(x, y, z)] = TestBlockStates.OPAQUE1
        }

        assertEquals(VisibilityManager(renderer).getVisibilityLevel(pig), EntityVisibilityLevels.VISIBLE)
    }

    fun `a ridden entity is exempt from the profile render distance`() {
        val renderer = EntityRendererTestUtil.create()
        val manager = RendererManager::class.java.allocate()
        RendererManager::class.java.getFieldOrNull("renderers")!!.field[manager] = LinkedHashMap<Any, Any>()
        renderer.context::renderer.forceSet(manager)
        val pig = renderer.create(Pig)
        val visibility = VisibilityManager(renderer)
        VisibilityManager::class.java.getDeclaredField("renderDistance").apply { isAccessible = true }.setDouble(visibility, 1.0)
        assertEquals(visibility.getVisibilityLevel(pig), EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE)
        renderer.session.player.attachment.vehicle = pig.entity
        assertEquals(visibility.getVisibilityLevel(pig), EntityVisibilityLevels.VISIBLE)
    }

    fun `only a compiled and faded in section shows entities inside the build height`() {
        assertFalse(VisibilityManager.sectionGate(outsideBuildHeight = false, compiled = false, fade = 1.0f))
        assertFalse(VisibilityManager.sectionGate(outsideBuildHeight = false, compiled = true, fade = 0.29f))
        assertTrue(VisibilityManager.sectionGate(outsideBuildHeight = false, compiled = true, fade = 0.3f))
        assertTrue(VisibilityManager.sectionGate(outsideBuildHeight = true, compiled = false, fade = 0.0f))
    }
}
