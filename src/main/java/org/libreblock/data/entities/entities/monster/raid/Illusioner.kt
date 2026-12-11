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
package org.libreblock.data.entities.entities.monster.raid

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityEffects.randomX
import org.libreblock.data.entities.EntityEffects.randomY
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.max
import kotlin.math.pow

class Illusioner(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : SpellcasterIllager(session, entityType, data, position, rotation) {


    var illusionTicks = 0
    val illusionTargets = Array(4) { Vec3d.EMPTY }
    val oldIllusions = Array(4) { Vec3d.EMPTY }

    /** Clone render offsets at [partial]. */
    fun illusionOffsets(partial: Float): Array<Vec3d> {
        if (illusionTicks <= 0) return illusionTargets
        val w = ((illusionTicks - partial) / 3.0f).toDouble().pow(0.25)
        return Array(4) { illusionTargets[it] * (1.0 - w) + oldIllusions[it] * w }
    }

    /** Illusioner client movement step (entity/mob-client-ticks 37). */
    override fun movementStep() {
        super.movementStep()
        if (!isInvisible) return
        if (illusionTicks > 0) illusionTicks--
        if (hurtTime == 1 || age % 1200 == 0) {
            illusionTicks = 3
            for (i in 0 until 4) {
                oldIllusions[i] = illusionTargets[i]
                val x = (-6 + random.nextInt(13)) * 0.5
                val y = max(0, random.nextInt(6) - 4).toDouble()
                illusionTargets[i] = Vec3d(x, y, (-6 + random.nextInt(13)) * 0.5)
            }
            repeat(16) { particle(CLOUD, Vec3d(randomX(0.5), randomY(), physics.position.z)) }
            localSound(MIRROR_MOVE, physics.position, 1.0f, 1.0f)
        } else if (hurtTime == hurtDuration - 1) {
            illusionTicks = 3
            for (i in 0 until 4) {
                oldIllusions[i] = illusionTargets[i]
                illusionTargets[i] = Vec3d.EMPTY
            }
        }
    }

    companion object : EntityFactory<Illusioner> {
        private val CLOUD = minecraft("cloud")
        private val MIRROR_MOVE = minecraft("entity.illusioner.mirror_move")
        override val identifier = minecraft("illusioner")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Illusioner {
            return Illusioner(session, entityType, data, position, rotation)
        }
    }
}
