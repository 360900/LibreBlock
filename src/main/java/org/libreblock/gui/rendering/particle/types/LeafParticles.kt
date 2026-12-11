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

import org.libreblock.gui.rendering.particle.ParticleProvider
import org.libreblock.gui.rendering.particle.ParticleSpawn
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Falling leaves of spec `rendering/particles`, rules 78 to 82. */
class LeafParticle(
    session: PlaySession, x: Double, y: Double, z: Double, random: Random,
    fallAcceleration: Float, val sideAcceleration: Float, val swirl: Boolean, val flowAway: Boolean, scale: Float, startVelocity: Float,
) : BillboardParticle(session, x, y, z, null, random) {
    var rotationSpeed: Float
    val spinAcceleration: Float
    val flowX: Double
    val flowZ: Double
    val swirlPeriod: Double

    init {
        lifetime = 300
        friction = 1.0f
        rotationSpeed = Math.toRadians(if (random.nextBoolean()) -30.0 else 30.0).toFloat()
        spinAcceleration = Math.toRadians(if (random.nextBoolean()) -5.0 else 5.0).toFloat()
        gravity = fallAcceleration * 1.2f * 0.0025f
        val size = scale * (if (random.nextBoolean()) 0.05f else 0.075f)
        quadSize = size
        setSize(size, size)
        velocityY = -startVelocity.toDouble()
        val q = random.nextFloat()
        flowX = cos(Math.toRadians(q * 60.0)) * sideAcceleration
        flowZ = sin(Math.toRadians(q * 60.0)) * sideAcceleration
        swirlPeriod = Math.toRadians(1000.0 + q * 3000.0)
    }

    override fun tick() {
        savePrevious()
        if (!countDownOrRemove()) return
        val relative = min((300 - lifetime) / 300.0f, 1.0f).toDouble()
        var offsetX = 0.0
        var offsetZ = 0.0
        if (flowAway) {
            offsetX += flowX * relative.pow(1.25)
            offsetZ += flowZ * relative.pow(1.25)
        }
        if (swirl) {
            offsetX += relative * cos(relative * swirlPeriod) * sideAcceleration
            offsetZ += relative * sin(relative * swirlPeriod) * sideAcceleration
        }
        velocityX += offsetX * 0.0025
        velocityZ += offsetZ * 0.0025
        velocityY -= gravity
        rotationSpeed += spinAcceleration / 20.0f
        previousRoll = roll
        roll += rotationSpeed / 20.0f
        move(velocityX, velocityY, velocityZ)
        if (onGround || (lifetime < 299 && (velocityX == 0.0 || velocityZ == 0.0))) {
            remove()
            return
        }
        velocityX *= friction
        velocityY *= friction
        velocityZ *= friction
        age++
    }
}

object LeafParticles {

    private fun cherry(spawn: ParticleSpawn) = LeafParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.own, 0.25f, 2.0f, false, true, 1.0f, 0.0f).apply { pickSprite(ParticleSprites.CHERRY, spawn.engine) }

    private fun swirling(spawn: ParticleSpawn, sprites: ParticleSprites) = LeafParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.own, 0.07f, 10.0f, true, false, 2.0f, 0.021f).apply { pickSprite(sprites, spawn.engine) }

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "cherry_leaves" to { cherry(it) },
        "pale_oak_leaves" to { swirling(it, ParticleSprites.PALE_OAK) },
        "red_poplar_leaves" to { swirling(it, ParticleSprites.RED_POPLAR) },
        "orange_poplar_leaves" to { swirling(it, ParticleSprites.ORANGE_POPLAR) },
        "yellow_poplar_leaves" to { swirling(it, ParticleSprites.YELLOW_POPLAR) },
        "tinted_leaves" to { swirling(it, ParticleSprites.LEAF).apply { color(it.int("color")) } },
    )
}
