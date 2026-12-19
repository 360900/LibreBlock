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

package org.libreblock.gui.rendering.camera.fog

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.lang.reflect.Modifier

/** Rain fog steps by the game-time delta and uses the plains fallback in unloaded chunks. */
@Test(groups = ["rendering"])
class FogManagerIT {
    fun `rain fog uses the game time delta in an unloaded chunk`() {
        val timer = TickTimer.GAME
        val fields = TickTimer::class.java.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }.onEach { it.isAccessible = true }
        val saved = fields.associateWith { it.get(timer) }
        MonotonicClock.freeze()
        try {
            timer.paused = false
            timer.frozen = false
            val now = TickTimer.millis()
            fields.single { it.name == "target" }.setFloat(timer, 1.0f)
            fields.single { it.name == "residual" }.setFloat(timer, 0.0f)
            fields.single { it.name == "last" }.setLong(timer, now - 1L)
            timer.advance(now, 1.0f)
            assertEquals(timer.delta, 1.0f)

            val session = createSession(light = true)
            session.registries.biome.add(0, Biome(minecraft("plains"), temperature = 0.8f, downfall = 0.4f, hasPrecipitation = true))
            session.world.weather = WorldWeather.SUNNY.withRain(1.0f)
            val context = EntityRendererTestUtil.createContext(session)
            context::window.forceSet(DummyWindow(context))
            val fog = context.camera.fog
            fog.draw()
            assertEquals(fog.state.start, -32.0f, 1.0e-4f)
            assertEquals(fog.state.end, 972.8f, 1.0e-4f)
        } finally {
            MonotonicClock.unfreeze()
            saved.forEach { (field, value) -> field.set(timer, value) }
        }
    }
}
