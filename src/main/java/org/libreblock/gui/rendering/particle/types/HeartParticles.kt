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
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/** Heart family of spec `rendering/particles`, rules 25 to 27. */
class HeartParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {

    init {
        speedUp = true
        friction = 0.86f
        velocityX *= 0.01
        velocityY *= 0.01
        velocityZ *= 0.01
        velocityY += 0.1
        quadSize *= 1.5f
        lifetime = 16
        physics = false
    }

    override fun quadSize(partial: Float) = quadSize * growth(partial)
}

object HeartParticles {
    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "heart" to { HeartParticle(it.session, it.x, it.y, it.z, it.own).apply { pickSprite(ParticleSprites.HEART, it.engine) } },
        "angry_villager" to { HeartParticle(it.session, it.x, it.y + 0.5, it.z, it.own).apply { pickSprite(ParticleSprites.ANGRY, it.engine); color(1.0f, 1.0f, 1.0f) } },
    )
}
