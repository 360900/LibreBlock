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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.particle.ParticleGroups
import org.libreblock.gui.rendering.particle.ParticleLight
import org.libreblock.gui.rendering.particle.ParticleProvider
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/** `minecraft:explosion` and `minecraft:sonic_boom`, spec `rendering/particles` rules 52 and 53. */
class ExplosionParticle(session: PlaySession, x: Double, y: Double, z: Double, size: Double, random: Random, val frames: ParticleSprites, sonic: Boolean = false) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {

    init {
        lifetime = 6 + random.nextInt(4)
        val gray = random.nextFloat() * 0.6f + 0.4f
        color(gray, gray, gray)
        quadSize = (2.0 * (1.0 - size * 0.5)).toFloat()
        if (sonic) {
            lifetime = 16
            quadSize = 1.5f
        }
        spriteFromAge(frames)
    }

    override fun light(partial: Float) = ParticleLight.FULL_BRIGHT

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        spriteFromAge(frames)
    }
}

/** `minecraft:explosion_emitter`, rule 54. */
class ExplosionEmitterParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random) : Particle(session, x, y, z, null, random) {
    override val group get() = ParticleGroups.NO_RENDER

    init {
        lifetime = 8
    }

    override fun tick() {
        for (i in 0 until 6) {
            val offsetX = (random.nextDouble() - random.nextDouble()) * 4.0
            val offsetY = (random.nextDouble() - random.nextDouble()) * 4.0
            val offsetZ = (random.nextDouble() - random.nextDouble()) * 4.0
            insert(EXPLOSION, x + offsetX, y + offsetY, z + offsetZ, age.toDouble() / lifetime)
        }
        age++
        if (age == lifetime) remove()
    }

    private companion object {
        val EXPLOSION = minecraft("explosion")
    }
}

/** `minecraft:poof` and `minecraft:spit`, rules 55 and 56. */
class PoofParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random, gravity: Float) : BillboardParticle(session, x, y, z, null, random) {

    init {
        this.velocityX = velocityX + (random.nextFloat() * 2.0f - 1.0f) * 0.05f
        this.velocityY = velocityY + (random.nextFloat() * 2.0f - 1.0f) * 0.05f
        this.velocityZ = velocityZ + (random.nextFloat() * 2.0f - 1.0f) * 0.05f
        this.gravity = gravity
        friction = 0.9f
        val gray = random.nextFloat() * 0.3f + 0.7f
        color(gray, gray, gray)
        quadSize = 0.1f * (random.nextFloat() * random.nextFloat() * 6.0f + 1.0f)
        lifetime = (16.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt() + 2
        spriteFromAge(ParticleSprites.GENERIC)
    }

    override fun tick() {
        super.tick()
        spriteFromAge(ParticleSprites.GENERIC)
    }
}

object ExplosionParticles {
    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "explosion" to { ExplosionParticle(it.session, it.x, it.y, it.z, it.velocityX, it.own, ParticleSprites.EXPLOSION) },
        "sonic_boom" to { ExplosionParticle(it.session, it.x, it.y, it.z, it.velocityX, it.own, ParticleSprites.SONIC_BOOM, sonic = true) },
        "explosion_emitter" to { ExplosionEmitterParticle(it.session, it.x, it.y, it.z, it.own) },
        "poof" to { PoofParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own, -0.1f) },
        "spit" to { PoofParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own, 0.5f) },
    )
}
