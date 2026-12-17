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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** The clock item's daytime and moon phase sources read the sun angle and moon phase environment attributes. */
@Test(groups = ["rendering"])
class ClockItemLevelTest {

    private fun level(dimension: ResourceLocation, total: Long): ClientItemLevel {
        val session = SessionTestUtil.createSession()
        session.world::dimension.forceSet(DataObserver(DimensionProperties(environment = DimensionEnvironment.SHIPPED[dimension]!!)))
        session.clocks[minecraft("overworld")].set(total, 0.0f, 1.0f)
        return ClientItemLevel(session.world)
    }

    fun `sources follow the synced overworld clock`() {
        val level = level(DimensionEnvironment.OVERWORLD, 18000L)
        assertEquals(level.sunAngle(Vec3d.EMPTY), 180.0f)
        assertEquals(level.moonPhase(Vec3d.EMPTY), 0)
        val wrapped = level(DimensionEnvironment.OVERWORLD, -1L)
        assertEquals(wrapped.moonPhase(Vec3d.EMPTY), 7)
    }

    fun `dimensions without the timelines read the attribute defaults`() {
        val level = level(DimensionEnvironment.NETHER, 18000L)
        assertEquals(level.sunAngle(Vec3d.EMPTY), 0.0f)
        assertEquals(level.moonPhase(Vec3d.EMPTY), 0)
    }
}
