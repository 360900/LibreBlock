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

package org.libreblock.gui.rendering.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.ReportedException
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.VisibilityManager
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.annotations.Test
import java.util.UUID

/** An entity rendering error reaches the main loop through the client's crash handling. */
@Test(groups = ["entities", "rendering"])
class EntitiesRendererCrashTest {

    private class Failing(renderer: EntitiesRenderer, entity: Pig, val error: Throwable) : EntityRenderer<Pig>(renderer, entity) {
        override fun invalidate() = throw error
    }

    private fun draw(error: Throwable) {
        val renderer = EntityRendererTestUtil.create()
        val manager = RendererManager::class.java.allocate()
        RendererManager::class.java.getFieldOrNull("renderers")!!.field[manager] = LinkedHashMap<Any, Any>()
        renderer.context::renderer.forceSet(manager)
        renderer::visibility.forceSet(VisibilityManager(renderer))
        renderer::drawer.forceSet(EntityDrawer(renderer))
        renderer::pickups.forceSet(PickupAnimations(renderer))
        val factory = object : RegisteredEntityModelFactory<Pig> {
            override val identifier = Pig.identifier
            override fun create(renderer: EntitiesRenderer, entity: Pig) = Failing(renderer, entity, error)
        }
        val session = renderer.session
        val entity = Pig.build(session, EntityRendererTestUtil.PIG.copy(modelFactory = factory), EntityData(session), Vec3d(1, 1, 1), EntityRotation.EMPTY, UUID(1L, 1L))!!
        entity.startInit()
        renderer.renderers.add(entity)
        renderer.reload()
        renderer.prepareDrawAsync()
    }

    private fun crashing(test: () -> Unit) {
        ClientCrashes.enabled = true
        try {
            test()
        } finally {
            ClientCrashes.enabled = false
            ClientCrashes.clear()
        }
    }

    fun `an ordinary error is relayed as a worker crash`() = crashing {
        val error = IllegalStateException("broken model")
        draw(error)
        val thrown = runCatching { ClientCrashes.check() }.exceptionOrNull() as ReportedException
        assertEquals(thrown.report.title, "Exception on worker thread")
        assertSame(thrown.report.error.cause, error)
    }

    fun `an out of memory error reaches the main loop as it is`() = crashing {
        val error = OutOfMemoryError("entities")
        draw(error)
        assertSame(runCatching { ClientCrashes.check(tasks = false) }.exceptionOrNull(), error)
    }
}
