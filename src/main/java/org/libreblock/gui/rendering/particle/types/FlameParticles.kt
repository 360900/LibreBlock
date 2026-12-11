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
import org.libreblock.gui.rendering.particle.ParticleLight
import org.libreblock.gui.rendering.particle.ParticleProvider
import org.libreblock.gui.rendering.particle.ParticleSpawn
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/** The rising base of spec `rendering/particles` rule 146. */
abstract class RisingParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : BillboardParticle(session, x, y, z, velocity, random) {

    init {
        friction = 0.96f
        setVelocity(velocityX * 0.01 + velocity.x, velocityY * 0.01 + velocity.y, velocityZ * 0.01 + velocity.z)
        this.x += (random.nextFloat() - random.nextFloat()) * 0.05f
        this.y += (random.nextFloat() - random.nextFloat()) * 0.05f
        this.z += (random.nextFloat() - random.nextFloat()) * 0.05f
        lifetime = (8.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt() + 4
        gravity = 0.0f
    }
}

/** `minecraft:flame`, `minecraft:copper_fire_flame`, `minecraft:soul_fire_flame` and `minecraft:small_flame`, rule 146. */
class FlameParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : RisingParticle(session, x, y, z, velocity, random) {

    override fun move(x: Double, y: Double, z: Double) = moveBox(x, y, z)

    override fun light(partial: Float) = ParticleLight.smooth(super.light(partial), (age + partial) / lifetime)

    override fun quadSize(partial: Float): Float {
        val a = (age + partial) / lifetime
        return quadSize * (1.0f - a * a * 0.5f)
    }
}

/** `minecraft:pause_mob_growth` and `minecraft:reset_mob_growth`, rule 147. */
class MobGrowthParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, reset: Boolean) : BillboardParticle(session, x, y, z, velocity, random) {

    init {
        setVelocity(velocity.x, velocity.y, velocity.z)
        gravity = 0.0f
        velocityY += if (reset) 0.03 else -0.03
        quadSize *= random.nextFloat() * 0.6f + 0.5f
        lifetime = 8
    }
}

object FlameParticles {

    private fun flame(spawn: ParticleSpawn, sprites: ParticleSprites) = FlameParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocity, spawn.own).apply { pickSprite(sprites, spawn.engine) }

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "flame" to { flame(it, ParticleSprites.FLAME) },
        "copper_fire_flame" to { flame(it, ParticleSprites.COPPER_FIRE_FLAME) },
        "soul_fire_flame" to { flame(it, ParticleSprites.SOUL_FIRE_FLAME) },
        "small_flame" to { flame(it, ParticleSprites.FLAME).apply { quadSize *= 0.5f; scale(0.5f) } },
        "pause_mob_growth" to { MobGrowthParticle(it.session, it.x, it.y, it.z, it.velocity, it.own, false).apply { pickSprite(ParticleSprites.GLINT, it.engine) } },
        "reset_mob_growth" to { MobGrowthParticle(it.session, it.x, it.y, it.z, it.velocity, it.own, true).apply { pickSprite(ParticleSprites.GLINT, it.engine) } },
    )
}
