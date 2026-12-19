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
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.gui.rendering.particle.ParticleWorld
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.floor
import kotlin.math.max

/** Water-drop base of spec `rendering/particles`, rules 33 to 35. */
open class WaterDropParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {

    init {
        velocityX *= 0.3
        velocityY = random.nextFloat() * 0.2 + 0.1
        velocityZ *= 0.3
        setSize(0.01f, 0.01f)
        gravity = 0.06f
        lifetime = (8.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt()
    }

    override fun tick() {
        savePrevious()
        if (!countDownOrRemove()) return
        velocityY -= gravity
        move(velocityX, velocityY, velocityZ)
        velocityX *= 0.98
        velocityY *= 0.98
        velocityZ *= 0.98
        if (onGround) {
            if (random.nextFloat() < 0.5f) remove()
            velocityX *= 0.7
            velocityZ *= 0.7
        }
        val position = blockPosition
        val state = ParticleWorld.state(session, position)
        val height = max(ParticleWorld.shapeTop(state, position, x - floor(x), z - floor(z)), ParticleWorld.height(ParticleWorld.fluid(state)).toDouble())
        if (height > 0.0 && y < position.y + height) remove()
    }
}

/** `minecraft:splash`, rule 35. */
class SplashParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random) : WaterDropParticle(session, x, y, z, random) {

    init {
        gravity = 0.04f
        if (velocityY == 0.0 && (velocityX != 0.0 || velocityZ != 0.0)) setVelocity(velocityX, 0.1, velocityZ)
    }
}

/** The fishing wake, rule 37. */
class WakeParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random) : WaterDropParticle(session, x, y, z, random) {

    init {
        setVelocity(velocityX, velocityY, velocityZ)
        gravity = 0.0f
        firstSprite(ParticleSprites.SPLASH)
    }

    override fun tick() {
        savePrevious()
        val life = 60 - lifetime
        if (!countDownOrRemove()) return
        velocityY -= gravity
        move(velocityX, velocityY, velocityZ)
        velocityX *= 0.98
        velocityY *= 0.98
        velocityZ *= 0.98
        val size = life * 0.001f
        setSize(size, size)
        spriteIndex = (life % 4) * (ParticleSprites.SPLASH.names.size - 1) / 4
    }
}

object WaterDropParticles {
    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "rain" to { WaterDropParticle(it.session, it.x, it.y, it.z, it.own).apply { pickSprite(ParticleSprites.SPLASH, it.engine) } },
        "splash" to { SplashParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own).apply { pickSprite(ParticleSprites.SPLASH, it.engine) } },
        "fishing" to { WakeParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own) },
    )
}
