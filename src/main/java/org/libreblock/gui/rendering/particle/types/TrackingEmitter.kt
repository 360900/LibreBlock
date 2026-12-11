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
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.particle.ParticleRandom
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/** The tracking emitter of spec `rendering/particles` rule 148, used for crit, enchanted hit and totem. */
class TrackingEmitter(session: PlaySession, val entity: Entity, val type: ResourceLocation, lifetime: Int = 3, random: Random = ParticleRandom()) :
    Particle(session, entity.physics.position.x, entity.physics.position.y + entity.dimensions.y * 0.5, entity.physics.position.z, entity.physics.velocity.let { Vec3d(it.x, it.y, it.z) }, random) {
    var life = 0

    init {
        this.lifetime = lifetime
        burst()
        life = 1
    }

    fun burst() {
        val position = entity.physics.position
        val width = entity.dimensions.x
        val height = entity.dimensions.y
        for (i in 0 until 16) {
            val x = random.nextFloat() * 2.0f - 1.0f
            val y = random.nextFloat() * 2.0f - 1.0f
            val z = random.nextFloat() * 2.0f - 1.0f
            if (x * x + y * y + z * z > 1.0f) continue
            insert(type, position.x + width * x / 4.0f, position.y + height * (0.5f + y / 4.0f), position.z + width * z / 4.0f, x.toDouble(), y + 0.2, z.toDouble())
        }
    }

    override fun tick() {
        burst()
        if (++life >= lifetime) remove()
    }

    companion object {
        const val TOTEM_LIFETIME = 30
    }
}
