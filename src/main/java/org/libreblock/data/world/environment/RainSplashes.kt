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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.fluid.FluidHolder
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.CampfireBlock
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.util.math.LegacyRandom
import kotlin.math.abs
import kotlin.math.floor

/** Rain splash particles and the rain sound of each client tick (rendering/sky, rules 53 and 54). */
class RainSplashes(private val world: World) {
    var counter = 0
        private set

    fun tick(camera: Vec3d, rain: Float, radius: Int, setting: ParticleStatuses) {
        if (rain <= 0.0f) return
        val session = world.session
        val random = LegacyRandom(world.time.age * 312987231L)
        val cameraX = floor(camera.x).toInt()
        val cameraY = floor(camera.y).toInt()
        val cameraZ = floor(camera.z).toInt()
        val diameter = 2 * radius + 1
        val rainType = LevelEventHandler.type(session, RAIN)
        val smokeType = LevelEventHandler.type(session, SMOKE)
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
            val state = world[block]
            val dx = random.nextDouble()
            val dz = random.nextDouble()
            val type = (if (state != null && smokes(state)) smokeType else rainType) ?: continue
            val position = Vec3d(block.x + dx, block.y + top(state, dx, dz), block.z + dz)
            LevelEventHandler.insert(session, type, position, MVec3d())
        }
        sound ?: return
        val (play, counter) = RainSplash.sound(counter, random.nextInt(3))
        this.counter = counter
        if (!play) return
        val above = RainSplash.above(sound.y, cameraY, Precipitation.height(world, cameraX, cameraZ))
        val center = Vec3d(sound.x + 0.5, sound.y + 0.5, sound.z + 0.5)
        if (above) world.audio?.play(RAIN_ABOVE_SOUND, center, 0.1f, 0.5f, SoundCategories.WEATHER) else world.audio?.play(RAIN_SOUND, center, 0.2f, 1.0f, SoundCategories.WEATHER)
    }

    private fun smokes(state: BlockState): Boolean {
        val identifier = state.block.identifier
        if (identifier == MinecraftBlocks.LAVA || identifier == MinecraftBlocks.MAGMA_BLOCK) return true
        return state.block is CampfireBlock && state.getOrNull(BlockProperties.LIT) == true
    }

    private fun top(state: BlockState?, x: Double, z: Double): Double {
        if (state == null) return 0.0
        val shape = (state.block as? CollidableBlock)?.getCollisionShape(state)
        val collision = shape?.raycast(Vec3d(x, 2.0, z), Vec3d(0.0, -1.0, 0.0))?.let { 2.0 - it.distance } ?: 0.0
        val fluid = (state.block as? FluidHolder)?.fluid?.getHeight(state)?.toDouble() ?: 0.0
        return maxOf(collision, fluid)
    }

    private companion object {
        val RAIN = minecraft("rain")
        val SMOKE = minecraft("smoke")
        val RAIN_SOUND = minecraft("weather.rain")
        val RAIN_ABOVE_SOUND = minecraft("weather.rain.above")
    }
}
