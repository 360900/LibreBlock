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
import org.libreblock.gui.rendering.particle.*
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max

/** `minecraft:snowflake`, spec `rendering/particles` rule 38. */
class SnowflakeParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random) : BillboardParticle(session, x, y, z, null, random) {

    init {
        gravity = 0.225f
        friction = 1.0f
        this.velocityX = velocityX + (random.nextFloat() * 2.0f - 1.0f) * 0.05f
        this.velocityY = velocityY + (random.nextFloat() * 2.0f - 1.0f) * 0.05f
        this.velocityZ = velocityZ + (random.nextFloat() * 2.0f - 1.0f) * 0.05f
        quadSize = 0.1f * (random.nextFloat() * random.nextFloat() + 1.0f)
        lifetime = (16.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt() + 2
        color(0.923f, 0.964f, 0.999f)
        spriteFromAge(ParticleSprites.GENERIC)
    }

    override fun tick() {
        super.tick()
        spriteFromAge(ParticleSprites.GENERIC)
        velocityX *= 0.95
        velocityY *= 0.9
        velocityZ *= 0.95
    }
}

/** `minecraft:note`, rule 39. */
class NoteParticle(session: PlaySession, x: Double, y: Double, z: Double, hue: Double, random: Random) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {

    init {
        velocityX *= 0.01
        velocityY *= 0.01
        velocityZ *= 0.01
        velocityY += 0.2
        friction = 0.66f
        speedUp = true
        val h = hue.toFloat()
        color(channel(h), channel(h + 1.0f / 3.0f), channel(h + 2.0f / 3.0f))
        quadSize *= 1.5f
        lifetime = 6
    }

    override fun quadSize(partial: Float) = quadSize * growth(partial)

    private companion object {
        fun channel(hue: Float) = max(0.0f, ParticleMath.sin(hue * (PI.toFloat() * 2.0f)) * 0.65f + 0.35f)
    }
}

/** `minecraft:sweep_attack`, rule 40. */
class SweepParticle(session: PlaySession, x: Double, y: Double, z: Double, size: Double, random: Random) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {

    init {
        lifetime = 4
        val gray = random.nextFloat() * 0.6f + 0.4f
        color(gray, gray, gray)
        quadSize = (1.0 - size * 0.5).toFloat()
        spriteFromAge(ParticleSprites.SWEEP)
    }

    override fun light(partial: Float) = ParticleLight.FULL_BRIGHT

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        spriteFromAge(ParticleSprites.SWEEP)
    }
}

/** `minecraft:gust` and `minecraft:small_gust`, rules 41 and 42. */
class GustParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, val frames: ParticleSprites, small: Boolean) : BillboardParticle(session, x, y, z, null, random) {

    init {
        lifetime = 12 + random.nextInt(4)
        quadSize = 1.0f
        setSize(1.0f, 1.0f)
        gravity = 0.0f
        if (small) {
            quadSize *= 0.15f
            scale(0.15f)
        }
        spriteFromAge(frames)
    }

    override fun light(partial: Float) = ParticleLight.FULL_BRIGHT

    override fun tick() {
        if (!ageOrRemove()) return
        spriteFromAge(frames)
    }
}

/** `minecraft:trail`, rule 43. */
class TrailParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, val target: Vec3d, rgb: Int, duration: Int) : BillboardParticle(session, x, y, z, velocity, random) {

    init {
        red = channel(rgb shr 16, random)
        green = channel(rgb shr 8, random)
        blue = channel(rgb, random)
        quadSize = 0.26f
        lifetime = duration
    }

    override fun light(partial: Float) = ParticleLight.FULL_BRIGHT

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        val factor = 1.0 / (lifetime - age)
        setPosition(x + (target.x - x) * factor, y + (target.y - y) * factor, z + (target.z - z) * factor)
    }

    private companion object {
        fun channel(value: Int, random: Random) = ((value and 0xFF) * (0.875f + random.nextFloat() * 0.25f)).toInt().coerceIn(0, 255) / 255.0f
    }
}

/** Glow base of rule 44: `minecraft:glow`, `wax_on`, `wax_off`, `electric_spark` and `scrape`. */
class GlowParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : BillboardParticle(session, x, y, z, velocity, random) {

    init {
        friction = 0.96f
        speedUp = true
        quadSize *= 0.75f
        physics = false
        spriteFromAge(ParticleSprites.GLOW)
    }

    override fun light(partial: Float) = ParticleLight.smooth(super.light(partial), (age + partial) / lifetime)

    override fun tick() {
        super.tick()
        spriteFromAge(ParticleSprites.GLOW)
    }
}

/** `minecraft:freezing`, rule 46. */
class FreezingParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : BillboardParticle(session, x, y, z, velocity, random) {
    val rotationSpeed: Float
    var landed = false

    init {
        velocityX = (random.nextFloat() * 2.0f - 1.0f) * 0.01
        velocityY = (random.nextFloat() * 2.0f - 1.0f) * 0.0025
        velocityZ = (random.nextFloat() * 2.0f - 1.0f) * 0.01
        friction = 1.0f
        gravity = 0.125f
        quadSize *= 0.80999994f
        lifetime = max(((32.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt() * 0.9f).toInt(), 10)
        rotationSpeed = (random.nextFloat() - 0.5f) * 0.1f
        roll = rotationSpeed * 5.0f
    }

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        previousRoll = roll
        roll += (PI * rotationSpeed * 2.0 * exp(age / -8.0)).toFloat()
        if (onGround && !landed) {
            lifetime = age + 20
            landed = true
        }
        move(velocityX, velocityY, velocityZ)
        velocityY -= 0.003
        velocityY = max(velocityY, -0.14)
    }
}

object SimpleParticles {

    private fun glow(spawn: ParticleSpawn, red: Float, green: Float, blue: Float, velocityX: Double, velocityY: Double, velocityZ: Double, lifetime: Int) = GlowParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocity, spawn.own).apply {
        color(red, green, blue)
        setVelocity(velocityX, velocityY, velocityZ)
        this.lifetime = lifetime
    }

    private fun squidGlow(spawn: ParticleSpawn): GlowParticle {
        val inputX = 0.5 - spawn.engine.nextDouble()
        val inputZ = 0.5 - spawn.engine.nextDouble()
        return GlowParticle(spawn.session, spawn.x, spawn.y, spawn.z, Vec3d(inputX, spawn.velocityY, inputZ), spawn.own).apply {
            if (spawn.engine.nextBoolean()) color(0.6f, 1.0f, 0.8f) else color(0.08f, 0.4f, 0.4f)
            velocityY *= 0.2
            if (spawn.velocityX == 0.0 && spawn.velocityZ == 0.0) {
                velocityX *= 0.1
                velocityZ *= 0.1
            }
            lifetime = (8.0 / (spawn.engine.nextDouble() * 0.8 + 0.2)).toInt()
        }
    }

    private fun wax(spawn: ParticleSpawn, red: Float, green: Float, blue: Float) = glow(spawn, red, green, blue, spawn.velocityX * 0.01 / 2.0, spawn.velocityY * 0.01, spawn.velocityZ * 0.01 / 2.0, 10 + spawn.engine.nextInt(30))

    private fun scrape(spawn: ParticleSpawn): GlowParticle {
        val first = spawn.engine.nextBoolean()
        return glow(spawn, if (first) 0.29f else 0.43f, if (first) 0.58f else 0.77f, if (first) 0.51f else 0.62f, spawn.velocityX * 0.01, spawn.velocityY * 0.01, spawn.velocityZ * 0.01, 10 + spawn.engine.nextInt(30))
    }

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "snowflake" to { SnowflakeParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own) },
        "note" to { NoteParticle(it.session, it.x, it.y, it.z, it.velocityX, it.own).apply { pickSprite(ParticleSprites.NOTE, it.engine) } },
        "sweep_attack" to { SweepParticle(it.session, it.x, it.y, it.z, it.velocityX, it.own) },
        "gust" to { GustParticle(it.session, it.x, it.y, it.z, it.own, ParticleSprites.GUST, false) },
        "small_gust" to { GustParticle(it.session, it.x, it.y, it.z, it.own, ParticleSprites.SMALL_GUST, true) },
        "trail" to { TrailParticle(it.session, it.x, it.y, it.z, it.velocity, it.own, Vec3d(it.double("target_x"), it.double("target_y"), it.double("target_z")), it.int("color"), it.int("duration")).apply { pickSprite(ParticleSprites.GENERIC_0, it.engine) } },
        "electric_spark" to { glow(it, 1.0f, 0.9f, 1.0f, it.velocityX * 0.25, it.velocityY * 0.25, it.velocityZ * 0.25, 2 + it.engine.nextInt(2)) },
        "wax_on" to { wax(it, 0.91f, 0.55f, 0.08f) },
        "wax_off" to { wax(it, 1.0f, 0.9f, 1.0f) },
        "scrape" to { scrape(it) },
        "glow" to { squidGlow(it) },
        "freezing" to { FreezingParticle(it.session, it.x, it.y, it.z, it.velocity, it.own).apply { pickSprite(ParticleSprites.FREEZING, it.engine) } },
    )
}
