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
import kotlin.math.max

/** Crit base of spec `rendering/particles`, rules 49 to 51. */
class CritParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random, enchanted: Boolean = false, damage: Boolean = false) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {

    init {
        friction = 0.7f
        gravity = 0.5f
        this.velocityX = this.velocityX * 0.1 + velocityX * 0.4
        this.velocityY = this.velocityY * 0.1 + velocityY * 0.4
        this.velocityZ = this.velocityZ * 0.1 + velocityZ * 0.4
        val gray = random.nextFloat() * 0.3f + 0.6f
        color(gray, gray, gray)
        quadSize *= 0.75f
        lifetime = max((6.0f / (random.nextFloat() * 0.8f + 0.6f)).toInt(), 1)
        physics = false
        tick()
        if (enchanted) {
            red *= 0.3f
            green *= 0.8f
        }
        if (damage) lifetime = 20
    }

    override fun quadSize(partial: Float) = quadSize * growth(partial)

    override fun tick() {
        super.tick()
        green *= 0.96f
        blue *= 0.9f
    }
}

object CritParticles {
    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "crit" to { CritParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own).apply { pickSprite(ParticleSprites.CRITICAL_HIT, it.engine) } },
        "enchanted_hit" to { CritParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own, enchanted = true).apply { pickSprite(ParticleSprites.ENCHANTED_HIT, it.engine) } },
        "damage_indicator" to { CritParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY + 1.0, it.velocityZ, it.own, damage = true).apply { pickSprite(ParticleSprites.DAMAGE, it.engine) } },
    )
}
