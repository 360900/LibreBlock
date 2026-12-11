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
import org.libreblock.gui.rendering.particle.ParticleProvider
import org.libreblock.gui.rendering.particle.ParticleSpawn
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/** Suspended base of spec `rendering/particles`, rule 67; [fast] selects the higher-velocity seven-value form. */
class SuspendedParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, fast: Boolean) : BillboardParticle(session, x, y, z, if (fast) velocity else null, random) {
    var limited = false

    init {
        setPosition(this.x, this.y - 0.125, this.z)
        previousY = this.y
        setSize(0.01f, 0.01f)
        quadSize *= random.nextFloat() * 0.6f + (if (fast) 0.6f else 0.2f)
        lifetime = (16.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt()
        physics = false
        friction = 1.0f
        gravity = 0.0f
    }
}

/** Suspended-town base, rule 73. */
class SuspendedTownParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : BillboardParticle(session, x, y, z, velocity, random) {

    init {
        val gray = random.nextFloat() * 0.1f + 0.2f
        color(gray, gray, gray)
        setSize(0.02f, 0.02f)
        quadSize *= random.nextFloat() * 0.6f + 0.5f
        velocityX *= 0.02
        velocityY *= 0.02
        velocityZ *= 0.02
        lifetime = (20.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt()
        friction = 0.99f
        physics = false
    }

    override fun tick() {
        savePrevious()
        if (!countDownOrRemove()) return
        move(velocityX, velocityY, velocityZ)
        velocityX *= 0.99
        velocityY *= 0.99
        velocityZ *= 0.99
    }
}

object SuspendedParticles {

    private fun suspended(spawn: ParticleSpawn, velocity: Vec3d, fast: Boolean, sprites: ParticleSprites, red: Float, green: Float, blue: Float): SuspendedParticle {
        val sprite = spawn.engine.nextInt(sprites.names.size)
        return SuspendedParticle(spawn.session, spawn.x, spawn.y, spawn.z, velocity, spawn.own, fast).apply {
            this.sprites = sprites
            spriteIndex = sprite
            color(red, green, blue)
        }
    }

    private fun crimson(spawn: ParticleSpawn): SuspendedParticle {
        val x = spawn.engine.nextGaussian() * 1.0E-6
        val y = spawn.engine.nextGaussian() * 1.0E-4
        val z = spawn.engine.nextGaussian() * 1.0E-6
        return suspended(spawn, Vec3d(x, y, z), true, ParticleSprites.GENERIC_0, 0.9f, 0.4f, 0.5f)
    }

    private fun warped(spawn: ParticleSpawn): SuspendedParticle {
        val y = spawn.engine.nextFloat() * -1.9f * spawn.engine.nextFloat() * 0.1f
        return suspended(spawn, Vec3d(0.0, y.toDouble(), 0.0), true, ParticleSprites.GENERIC_0, 0.1f, 0.1f, 0.3f).apply { setSize(0.001f, 0.001f) }
    }

    private fun blossom(spawn: ParticleSpawn) = suspended(spawn, Vec3d(0.0, -0.8, 0.0), true, ParticleSprites.DRIP_FALL, 0.32f, 0.5f, 0.22f).apply {
        lifetime = 500 + spawn.engine.nextInt(501)
        gravity = 0.01f
        limited = true
    }

    private fun town(spawn: ParticleSpawn, sprites: ParticleSprites, apply: SuspendedTownParticle.() -> Unit = {}): SuspendedTownParticle {
        val sprite = spawn.engine.nextInt(sprites.names.size)
        return SuspendedTownParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocity, spawn.own).apply {
            this.sprites = sprites
            spriteIndex = sprite
            apply()
        }
    }

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "underwater" to { suspended(it, it.velocity, false, ParticleSprites.GENERIC_0, 0.4f, 0.4f, 0.7f) },
        "crimson_spore" to { crimson(it) },
        "warped_spore" to { warped(it) },
        "spore_blossom_air" to { blossom(it) },
        "happy_villager" to { town(it, ParticleSprites.GLINT) { color(1.0f, 1.0f, 1.0f) } },
        "composter" to { town(it, ParticleSprites.GLINT) { color(1.0f, 1.0f, 1.0f); lifetime = 3 + it.session.world.random.nextInt(5) } },
        "dolphin" to { town(it, ParticleSprites.GENERIC_0) { color(0.3f, 0.5f, 1.0f); alpha = 1.0f - it.engine.nextFloat() * 0.7f; lifetime /= 2 } },
        "mycelium" to { town(it, ParticleSprites.GENERIC_0) },
        "egg_crack" to { town(it, ParticleSprites.GLINT) { color(1.0f, 1.0f, 1.0f) } },
    )
}
