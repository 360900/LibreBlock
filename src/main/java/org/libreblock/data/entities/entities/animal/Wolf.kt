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
package org.libreblock.data.entities.entities.animal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.variants.WolfVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.protocol.network.session.play.PlaySession

class Wolf(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : TamableAnimal(session, entityType, data, position, rotation) {
    override val leashOffset: Vec3d get() = leashOffset(0.6f * eyeHeight, 0.4f * dimensions.x)

    var shaking = false
        private set
    var shakeProgress = 0.0f
        private set
    var oldShakeProgress = 0.0f
        private set

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            8 -> {
                shaking = true
                shakeProgress = 0.0f
                oldShakeProgress = 0.0f
            }

            56 -> shaking = false
            else -> return super.handleEvent(id)
        }
        return true
    }

    override fun die() {
        shaking = false
        shakeProgress = 0.0f
        oldShakeProgress = 0.0f
        super.die()
    }


    @get:SynchronizedEntityData
    val isBegging: Boolean
        get() = data.getBoolean(IS_BEGGING_DATA, false)

    @get:SynchronizedEntityData
    val collarColor: RGBColor
        get() = DyeColors.VALUES.getOrNull(data.get(COLLAR_COLOR_DATA, 14))?.rgb ?: DyeColors.WHITE.rgb

    @get:SynchronizedEntityData
    val angerTime: Int
        get() = data.get(ANGER_TIME_DATA, -1)

    /** The synced variant (data/synced-registries 5.7); the pale variant while it is unknown. */
    @get:SynchronizedEntityData
    val variant: WolfVariant?
        get() = session.registries.wolfVariants.let { it.getOrNull(data.get(VARIANT_DATA, -1)) ?: it[minecraft("pale")] }

    @get:SynchronizedEntityData
    override val health: Double
        get() = super.health

    companion object : EntityFactory<Wolf> {
        override val identifier = minecraft("wolf")
        private val IS_BEGGING_DATA = EntityDataField("WOLF_IS_BEGGING")
        private val COLLAR_COLOR_DATA = EntityDataField("WOLF_COLLAR_COLOR")
        private val ANGER_TIME_DATA = EntityDataField("WOLF_ANGER_TIME")
        private val VARIANT_DATA = EntityDataField("WOLF_VARIANT")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Wolf {
            return Wolf(session, entityType, data, position, rotation)
        }
    }
}
