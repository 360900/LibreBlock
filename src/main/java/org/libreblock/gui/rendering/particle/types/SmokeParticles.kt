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

package org.libreblock.gui.rendering.particle.types

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.gui.rendering.particle.ParticleLayers
import org.libreblock.gui.rendering.particle.ParticleProvider
import org.libreblock.gui.rendering.particle.ParticleSpawn
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.abs
import kotlin.math.max

/** Base smoke of spec `rendering/particles`, rules 57 to 66. */
open class SmokeParticle(
    session: PlaySession, x: Double, y: Double, z: Double,
    velocity: Vec3d, random: Random,
    factorX: Float, factorY: Float, factorZ: Float,
    colorRandom: Float, maxLifetime: Int, gravity: Float, physics: Boolean, scale: Float,
    val frames: ParticleSprites,
) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {

    init {
        friction = 0.96f
        speedUp = true
        velocityX = velocityX * factorX + velocity.x
        velocityY = velocityY * factorY + velocity.y
        velocityZ = velocityZ * factorZ + velocity.z
        val gray = random.nextFloat() * colorRandom
        color(gray, gray, gray)
        quadSize *= 0.75f * scale
        lifetime = max((maxLifetime / (random.nextFloat() * 0.8f + 0.2f) * scale).toInt(), 1)
        this.gravity = gravity
        this.physics = physics
        spriteFromAge(frames)
    }

    override fun quadSize(partial: Float) = quadSize * growth(partial)

    override fun tick() {
        super.tick()
        spriteFromAge(frames)
    }
}

/** `minecraft:dust_plume`, rule 63. */
class DustPlumeParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : SmokeParticle(session, x, y, z, velocity.plus(y = 0.15f.toDouble()), random, 0.7f, 0.6f, 0.7f, 0.5f, 7, 0.5f, false, 1.0f, ParticleSprites.GENERIC) {

    init {
        val shade = random.nextFloat() * 0.2f
        color(PLUME_RED - shade, PLUME_GREEN - shade, PLUME_BLUE - shade)
    }

    override fun tick() {
        gravity *= 0.88f
        friction *= 0.92f
        super.tick()
    }

    companion object {
        const val PLUME = 12235202
        val PLUME_RED = ((PLUME shr 16) and 0xFF) / 255.0f
        val PLUME_GREEN = ((PLUME shr 8) and 0xFF) / 255.0f
        val PLUME_BLUE = (PLUME and 0xFF) / 255.0f
    }
}

/** `minecraft:noxious_gas`, rule 64. */
class NoxiousGasParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : SmokeParticle(session, x, y, z, velocity, random, 0.1f, 0.1f, 0.1f, 0.3f, 5, -0.02f, true, 3.0f, ParticleSprites.NOXIOUS_GAS) {
    val fadeStart: Float
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        color(1.0f, 1.0f, 1.0f)
        lifetime = (6.0f / (random.nextFloat() * 0.5f + 0.5f) * 3.0f).toInt()
        fadeStart = lifetime / 2.0f
    }

    override fun tick() {
        super.tick()
        if (age > fadeStart) alpha = (lifetime - (age - fadeStart)) / lifetime
    }
}

object SmokeParticles {
    private val SMOKE_FACTOR = 0.1f

    private fun smoke(spawn: ParticleSpawn, scale: Float) = SmokeParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocity, spawn.own, SMOKE_FACTOR, SMOKE_FACTOR, SMOKE_FACTOR, 0.3f, 8, -0.1f, true, scale, ParticleSprites.GENERIC)

    private fun whiteAsh(spawn: ParticleSpawn): SmokeParticle {
        val engine = spawn.engine
        val x = (engine.nextFloat() * 2.0f - 1.0f) * -1.9f * (engine.nextFloat() * 2.0f - 1.0f) * 0.1f
        val y = engine.nextFloat() * -0.5f * engine.nextFloat() * 0.1f * 5.0f
        val z = (engine.nextFloat() * 2.0f - 1.0f) * -1.9f * (engine.nextFloat() * 2.0f - 1.0f) * 0.1f
        return SmokeParticle(spawn.session, spawn.x, spawn.y, spawn.z, Vec3d(x.toDouble(), y.toDouble(), z.toDouble()), spawn.own, 0.1f, -0.1f, 0.1f, 0.0f, 20, 0.0125f, false, 1.0f, ParticleSprites.GENERIC_0).apply {
            color(DustPlumeParticle.PLUME_RED, DustPlumeParticle.PLUME_GREEN, DustPlumeParticle.PLUME_BLUE)
        }
    }

    private fun geyser(spawn: ParticleSpawn, sprites: ParticleSprites): SmokeParticle {
        val water = spawn.int("water_blocks")
        val burst = spawn.float("burst_impulse_base") + 0.25f * water
        val x = spawn.x + (spawn.engine.nextFloat() - 0.5f) * 0.5f
        val y = spawn.y + 0.2 + (spawn.engine.nextFloat() - 0.5f) * 0.5f
        val z = spawn.z + (spawn.engine.nextFloat() - 0.5f) * 0.5f
        return SmokeParticle(spawn.session, x, y, z, spawn.velocity, spawn.own, burst, burst, burst, 0.0f, 8, 0.0f, true, 3.0f + 0.125f * water, sprites).apply {
            friction = 0.725f
            velocityY = abs(velocityY)
            color(1.0f, 1.0f, 1.0f)
            lifetime = (25.0f * (0.8f + 0.2f * spawn.session.world.random.nextFloat())).toInt()
        }
    }

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "smoke" to { smoke(it, 1.0f) },
        "large_smoke" to { smoke(it, 2.5f) },
        "white_smoke" to { smoke(it, 1.0f).apply { color(0.7294118f, 0.69411767f, 0.7607843f) } },
        "ash" to { SmokeParticle(it.session, it.x, it.y, it.z, Vec3d.EMPTY, it.own, 0.1f, -0.1f, 0.1f, 0.5f, 20, 0.1f, false, 1.0f, ParticleSprites.GENERIC_0) },
        "white_ash" to { whiteAsh(it) },
        "dust_plume" to { DustPlumeParticle(it.session, it.x, it.y, it.z, it.velocity, it.own) },
        "noxious_gas" to { NoxiousGasParticle(it.session, it.x, it.y, it.z, it.velocity, it.own) },
        "geyser_base" to { geyser(it, ParticleSprites.GEYSER_BASE) },
        "geyser_poof" to { geyser(it, ParticleSprites.GEYSER_POOF) },
    )
}
