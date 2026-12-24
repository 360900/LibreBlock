/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.entities.entities.projectile

import org.libreblock.data.entities.entities.EntityDistanceGates
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.bubbles
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.sqrt

abstract class AbstractHurtingProjectile(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Projectile(session, entityType, data, position, rotation) {
    /** Acceleration power, set by the projectile power packet (entity/client-entities 41). */
    var power = 0.1
    protected open val liquidInertia: Float get() = 0.8f
    protected open val airInertia: Float get() = 0.95f
    protected open val trail: ResourceLocation? get() = SMOKE
    protected open val trailData: ParticleData? get() = null

    /** Whether each tick ignites it for 1 second (rendering/entity-light-shadows A6a case 2). */
    protected open val burns: Boolean get() = true

    /** Hurting projectile client tick (entity/client-entities 41). */
    override fun tick() {
        val physics = physics
        val velocity = physics.velocity
        val current = Vec3d(velocity.x, velocity.y, velocity.z)
        val inertia = if (inWater) {
            bubbles(physics.position, current)
            liquidInertia
        } else {
            airInertia
        }
        val length = sqrt(current.length2())
        val accelerated = if (length == 0.0) current else current + current / length * power
        setVelocity(accelerated * inertia.toDouble())
        val motion = Vec3d(velocity.x, velocity.y, velocity.z)
        val hit = hitTest(motion)
        ProjectileMotion.ruleB(motion, physics.oldRotation, 0.2f)?.let { physics.forceSetRotation(it) }
        physics.forceTeleport(hit?.position ?: (physics.position + motion))
        physics.checkBlockCollisions()
        physics.tickFluids()
        baseTickFire()
        if (burns) ignite(IGNITION)
        handleHit(hit)
        trail?.let { particle(it, physics.position.plus(y = 0.5), data = trailData) }
    }

    override fun canHit(entity: Entity) = !entity.noPhysics && super.canHit(entity)

    /** Render distance rule (entity/mob-client-ticks 13). */
    override fun rendersAt(distance2: Double, viewScale: Double) = EntityDistanceGates.projectile(distance2, averageEdge)

    companion object {
        val SMOKE = minecraft("smoke")
        const val IGNITION = 20
    }
}
