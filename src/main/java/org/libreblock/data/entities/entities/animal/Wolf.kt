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
import org.libreblock.data.entities.EntityEffects.inRain
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.registries.resolveSoundVariant
import org.libreblock.data.registries.registries.resolveVariant
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.variants.WolfVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.min

class Wolf(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : TamableAnimal(session, entityType, data, position, rotation) {
    override val leashOffset: Vec3d get() = leashOffset(0.6f * eyeHeight, 0.4f * dimensions.x)

    var shaking = false
        private set
    var wet = false
    var shake = 0.0f
    var oldShake = 0.0f
    var interested = 0.0f
        private set
    var oldInterested = 0.0f
        private set

    override fun onTamedChange(tamed: Boolean) {
        attributes.getOrCreate(MinecraftAttributes.MAX_HEALTH).base = if (tamed) 40.0 else 8.0
    }

    private fun resetShake(shaking: Boolean) {
        this.shaking = shaking
        shake = 0.0f
        oldShake = 0.0f
    }

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            8 -> resetShake(true)
            56 -> resetShake(false)
            else -> return super.handleEvent(id)
        }
        return true
    }

    override fun die() {
        wet = false
        resetShake(false)
        super.die()
    }

    /** Wolf client tick (entity/mob-client-ticks 19). */
    override fun tick() {
        super.tick()
        if (!isAlive) return
        oldInterested = interested
        interested += ((if (isBegging) 1.0f else 0.0f) - interested) * 0.4f
        if (inWater || inRain) {
            wet = true
            return
        }
        if (!shaking) return
        if (shake == 0.0f) repeat(2) { random.nextFloat() }
        oldShake = shake
        shake += 0.05f
        if (oldShake >= 2.0f) {
            wet = false
            resetShake(false)
        }
        if (shake <= 0.4f) return
        val position = physics.position
        val y = position.y.toFloat() + 0.8
        val width = dimensions.x
        val velocity = physics.velocity.unsafe
        repeat((VanillaMath.sin((shake - 0.4f) * VanillaMath.PI) * 7.0f).toInt()) {
            val x = (random.nextFloat() * 2.0f - 1.0f) * width * 0.5f
            val z = (random.nextFloat() * 2.0f - 1.0f) * width * 0.5f
            particle(SPLASH, Vec3d(position.x + x, y, position.z + z), velocity)
        }
    }

    fun headRoll(partial: Float) = EntityAngles.lerp(partial, oldInterested, interested) * 0.15f * VanillaMath.PI

    fun wetShade(partial: Float) = if (wet) min(0.75f + EntityAngles.lerp(partial, oldShake, shake) / 2.0f * 0.25f, 1.0f) else 1.0f

    /** Tail angle in radians. */
    val tailAngle: Float
        get() {
            if (isAngry) return 1.5393804f
            if (!isTamed) return VanillaMath.PI / 5.0f
            val max = attributes[MinecraftAttributes.MAX_HEALTH].toFloat()
            return (0.55f - (max - health.toFloat()) / max * 0.4f) * VanillaMath.PI
        }

    val isAngry: Boolean get() = angerEnd > 0 && angerEnd - session.world.time.age > 0

    @get:SynchronizedEntityData
    val isBegging: Boolean
        get() = data.getBoolean(IS_BEGGING_DATA, false)

    @get:SynchronizedEntityData
    val collarColor: RGBColor
        get() = DyeColors.VALUES.getOrNull(data.get(COLLAR_COLOR_DATA, 14))?.rgb ?: DyeColors.WHITE.rgb

    /** The collar dye id. */
    var collar: Int
        get() = data.get(COLLAR_COLOR_DATA, 14)
        set(value) {
            data[COLLAR_COLOR_DATA] = value
        }

    @get:SynchronizedEntityData
    val angerTime: Int
        get() = data.get(ANGER_TIME_DATA, -1)

    /** The synced variant (data/synced-registries 5.7); the pale variant while it is unknown. */
    @get:SynchronizedEntityData
    val variant: WolfVariant?
        get() = session.registries.wolfVariants.resolveVariant(data.get<Any?>(VARIANT_DATA, null), minecraft("pale"))

    @get:SynchronizedEntityData
    val soundVariant: ResourceLocation?
        get() = session.registries.resolveSoundVariant(SOUND_VARIANT, data.get<Any?>(SOUND_VARIANT_DATA, null))

    /** Game time at which the anger ends, -1 when not angry. */
    private val angerEnd: Long get() = (data.get<Any?>(ANGER_TIME_DATA, -1L) as? Number)?.toLong() ?: -1L

    @get:SynchronizedEntityData
    override val health: Double
        get() = super.health

    companion object : EntityFactory<Wolf> {
        override val identifier = minecraft("wolf")
        private val IS_BEGGING_DATA = EntityDataField("WOLF_IS_BEGGING")
        private val COLLAR_COLOR_DATA = EntityDataField("WOLF_COLLAR_COLOR")
        private val ANGER_TIME_DATA = EntityDataField("WOLF_ANGER_TIME")
        private val VARIANT_DATA = EntityDataField("WOLF_VARIANT")
        private val SOUND_VARIANT_DATA = EntityDataField("WOLF_SOUND_VARIANT")
        private val SOUND_VARIANT = minecraft("wolf_sound_variant")
        private val SPLASH = minecraft("splash")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Wolf {
            return Wolf(session, entityType, data, position, rotation)
        }
    }
}
