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

package org.libreblock.gui.rendering.sky.weather

import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.gui.rendering.RenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** Rain with no precipitating column in range (unloaded chunks, biomes without precipitation such as the end) draws nothing and uploads no mesh. */
@Test(groups = ["rendering_weather"], dependsOnGroups = ["rendering"])
class WeatherRendererIT {
    private val mesh = WeatherRenderer::class.java.getDeclaredField("mesh").apply { isAccessible = true }

    fun `rain without precipitation columns uploads no mesh`() {
        val session = createSession()
        session.world.weather = WorldWeather().withRain(1.0f)
        val renderer = WeatherRenderer(session, RenderTestUtil.context).apply { init(SimpleLatch(0)) }
        repeat(2) {
            renderer.prepareDrawAsync()
            renderer.postPrepareDraw()
            assertNull(mesh[renderer])
        }
    }
}
