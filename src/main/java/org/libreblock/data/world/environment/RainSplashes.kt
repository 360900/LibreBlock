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

package org.libreblock.data.world.environment

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.ParticleWeather
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.util.math.LegacyRandom
import kotlin.math.abs
import kotlin.math.floor

/** Rain splash particles and the rain sound of each client tick (rendering/sky, rules 53 and 54; the particle point of rendering/particles, rule 1). */
class RainSplashes(private val world: World) {
    var counter = 0
        private set

    fun tick(camera: Vec3d, rain: Float, radius: Int, setting: ParticleStatuses) {
        if (rain <= 0.0f) return
        val session = world.session
        val random = LegacyRandom(ParticleWeather.seed(world.time.age))
        val cameraX = floor(camera.x).toInt()
        val cameraY = floor(camera.y).toInt()
        val cameraZ = floor(camera.z).toInt()
        val diameter = 2 * radius + 1
        val renderer = world.particle
        var sound: BlockPosition? = null
        for (attempt in 0 until RainSplash.attempts(rain, radius, setting)) {
            val x = cameraX + random.nextInt(diameter) - radius
            val z = cameraZ + random.nextInt(diameter) - radius
            val height = Precipitation.height(world, x, z)
            if (height <= world.dimension.minY || abs(height - cameraY) > 10) continue
            if (Precipitation.at(world, x, height, z) != BiomePrecipitation.RAIN) continue
            val block = BlockPosition(x, height - 1, z)
            sound = block
            if (setting == ParticleStatuses.MINIMAL) break
            val dx = random.nextDouble()
            val dz = random.nextDouble()
            if (renderer != null) ParticleWeather.point(session, renderer, x, height, z, dx, dz)
        }
        sound ?: return
        val (play, counter) = RainSplash.sound(counter, random.nextInt(3))
        this.counter = counter
        if (!play) return
        val above = RainSplash.above(sound.y, cameraY, Precipitation.height(world, cameraX, cameraZ))
        val center = Vec3d(sound.x + 0.5, sound.y + 0.5, sound.z + 0.5)
        if (above) world.audio?.play(RAIN_ABOVE_SOUND, center, 0.1f, 0.5f, SoundCategories.WEATHER) else world.audio?.play(RAIN_SOUND, center, 0.2f, 1.0f, SoundCategories.WEATHER)
    }

    private companion object {
        val RAIN_SOUND = minecraft("weather.rain")
        val RAIN_ABOVE_SOUND = minecraft("weather.rain.above")
    }
}
