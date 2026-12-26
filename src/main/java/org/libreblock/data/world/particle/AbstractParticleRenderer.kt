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

package org.libreblock.data.world.particle

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.gui.rendering.particle.ParticleDefinitions
import org.libreblock.gui.rendering.particle.ParticleProviders
import org.libreblock.gui.rendering.particle.ParticleRandom
import org.libreblock.gui.rendering.particle.ParticleSpawn
import org.libreblock.gui.rendering.particle.ParticleWorld
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import java.util.*

interface AbstractParticleRenderer {
    /** The engine spawn source of spec `rendering/particles`, rule 22. */
    val random: Random

    /** The main camera position for the distance rules, or null to measure from the camera entity. */
    val camera: Vec3d? get() = null

    /** The texture lists new particles take theirs from. */
    val definitions: ParticleDefinitions get() = ParticleDefinitions.DEFAULT

    /** Render-group admission of an already created particle. */
    fun add(particle: Particle)

    fun release(particle: Particle) = Unit

    /** Creates a particle of [type] through its provider and adds it directly to the engine, without the setting or distance rules. */
    fun spawn(session: PlaySession, type: ParticleType, position: Vec3d, velocity: MVec3d = MVec3d(), data: ParticleData = type.default(), configure: ((Particle) -> Unit)? = null): Particle? {
        val particle = ParticleProviders.create(ParticleSpawn(session, this, data, position.x, position.y, position.z, velocity.x, velocity.y, velocity.z, random, ParticleRandom())) ?: return null
        configure?.invoke(particle)
        add(particle)
        return particle
    }

    /**
     * The world insertion routine of rule 3: resolves the particle setting, then the limiter and camera distance, then creates the particle.
     * A null [override] is the form without an override flag, which on an always-visible request ignores the type override (rule 4).
     */
    fun insert(session: PlaySession, type: ParticleType, position: Vec3d, velocity: MVec3d = MVec3d(), data: ParticleData = type.default(), alwaysVisible: Boolean = false, override: Boolean? = null): Particle? {
        if (!admit(session, type, position, alwaysVisible, override == true, !alwaysVisible || override != null)) return null
        return spawn(session, type, position, velocity, data)
    }

    /** Inserts the type [id] through rule 3, with the option [values] when the type has a codec option. */
    fun insert(session: PlaySession, id: ResourceLocation, x: Double, y: Double, z: Double, velocityX: Double = 0.0, velocityY: Double = 0.0, velocityZ: Double = 0.0, alwaysVisible: Boolean = false, override: Boolean? = null, values: Map<String, Any?>? = null): Particle? {
        val type = session.registries.particleType[id] ?: return null
        return insert(session, type, Vec3d(x, y, z), MVec3d(velocityX, velocityY, velocityZ), if (values == null) type.default() else CodecParticleData(type, values), alwaysVisible, override)
    }

    fun insert(session: PlaySession, id: ResourceLocation, position: Vec3d, velocity: MVec3d = MVec3d(), alwaysVisible: Boolean = false, override: Boolean? = null) = insert(session, id, position.x, position.y, position.z, velocity.x, velocity.y, velocity.z, alwaysVisible, override)

    operator fun plusAssign(particle: Particle?) {
        add(particle ?: return)
    }

    fun removeAll()

    companion object {
        const val MAX_DISTANCE2 = 1024.0

        fun admit(session: PlaySession, type: ParticleType, position: Vec3d, alwaysVisible: Boolean = false, override: Boolean = false, typeOverride: Boolean = true): Boolean {
            val random = session.world.random
            var setting = session.profiles.particle.status
            if (alwaysVisible && setting == ParticleStatuses.MINIMAL && random.nextInt(10) == 0) setting = ParticleStatuses.DECREASED
            if (setting == ParticleStatuses.DECREASED && random.nextInt(3) == 0) setting = ParticleStatuses.MINIMAL
            if (override || (typeOverride && type.overrideLimiter)) return true
            if (setting == ParticleStatuses.MINIMAL) return false
            val camera = ParticleWorld.camera(session) ?: return true
            return !(Vec3dUtil.distance2(position, camera) > MAX_DISTANCE2)
        }
    }
}
