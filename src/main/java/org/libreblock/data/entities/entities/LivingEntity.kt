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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.bit.BitByte.isBitMask
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.container.equipment.EntityEquipment
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.properties.StatusEffectProperty
import org.libreblock.data.entities.entities.swing.Swing
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.entities.event.events.damage.DamageEvent
import org.libreblock.data.entities.event.events.damage.DamageListener
import org.libreblock.data.registries.effects.attributes.EntityAttributes
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.mining.MiningEffect
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.types.render.texture.simple.spell.AmbientEntityEffectParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.spell.EntityEffectParticle
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.min

abstract class LivingEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation), DamageListener {
    private val entityEffectParticle = session.registries.particleType[EntityEffectParticle]
    private val ambientEntityEffectParticle = session.registries.particleType[AmbientEntityEffectParticle]

    open val equipment = EntityEquipment(this)
    val effects = StatusEffectProperty()
    val attributes = EntityAttributes(entityType.attributes)

    protected open val sizeScale: Float
        get() {
            val scale = attributes[MinecraftAttributes.SCALE].toFloat()
            return when (type.identifier) {
                SHULKER -> min(scale, 3.0f)
                HAPPY_GHAST -> min(scale, 1.0f)
                ENDER_DRAGON -> 1.0f
                else -> scale
            }
        }

    protected open val isBabyForSize: Boolean get() = false

    override val dimensions: Vec2f
        get() {
            if (pose == Poses.SLEEPING) return SLEEPING_SIZE
            val baby = type.babySize
            var size = if (isBabyForSize && baby != null) Vec2f(baby.width, baby.height) else Vec2f(type.width, type.height)
            if (isBabyForSize && baby == null) size *= 0.5f
            return size * sizeScale
        }

    override val eyeHeight: Float
        get() {
            if (pose == Poses.SLEEPING) return SLEEPING_SIZE.y
            val baby = type.babySize
            if (isBabyForSize && baby != null) return baby.eyeHeight * sizeScale
            if (isBabyForSize) return type.eyeHeight * 0.5f * sizeScale
            return super.eyeHeight
        }

    override val canRaycast: Boolean get() = super.canRaycast && health > 0.0
    override val name: ChatComponent? get() = super.name

    private var flags by data(LIVING_FLAGS_DATA, 0x00) { it.toInt() }
    private fun getLivingEntityFlag(bitMask: Int): Boolean {
        return flags.isBitMask(bitMask)
    }

    @get:SynchronizedEntityData
    open val pose: Poses? by data(POSE_DATA, Poses.STANDING)

    @get:SynchronizedEntityData
    open val usingHand: Hands?
        get() {
            if (!getLivingEntityFlag(0x01)) return null // not using item

            return if (getLivingEntityFlag(0x02)) Hands.OFF else Hands.MAIN
        }

    @get:SynchronizedEntityData // aka using riptide
    val isRiptideAttacking: Boolean
        get() = getLivingEntityFlag(0x04)

    private val _health: Float? by data(HEALTH_DATA, null)

    @get:SynchronizedEntityData
    open val health: Double
        get() = _health?.toDouble() ?: attributes[MinecraftAttributes.MAX_HEALTH]

    @get:SynchronizedEntityData
    val effectColor: RGBColor?
        get() = data.get<Int?>(EFFECT_COLOR_DATA, null)?.rgb()

    @get:SynchronizedEntityData
    val effectAmbient: Boolean
        get() = data.getBoolean(EFFECT_AMBIENT_DATA, false)

    @get:SynchronizedEntityData
    val arrowCount: Int by data(ARROW_COUNT_DATA, 0)

    @get:SynchronizedEntityData
    val absorptionHearts: Int by data(ABSORPTION_HEARTS_DATA, 0)

    @get:SynchronizedEntityData
    val bedPosition: BlockPosition? by data(BED_POSITION_DATA, null)

    open val isSleeping: Boolean
        get() = bedPosition != null


    override val hitboxColor: RGBAColor?
        get() = when {
            isInvisible -> ChatColors.GREEN
            else -> super.hitboxColor
        }

    override fun createPhysics(): LivingEntityPhysics<*> = LivingEntityPhysics(this)

    val swing = Swing()

    var hurtTime = 0
        private set
    var hurtDirection = 0.0f
        private set
    var deathTime = 0
        private set

    var lastKineticHit = -1000

    override fun tick() {
        super.tick()
        effects.tick()
        if (hurtTime > 0) hurtTime--
        if (health <= 0.0) deathTime++
        swing.tick()
    }

    /** Spec rendering/camera rules 48 and 49. */
    fun startSwing(hand: Hands, type: SwingTypes, duration: Int): Boolean {
        val haste = listOfNotNull(effects[MiningEffect.Haste]?.amplifier, effects[OtherEffect.ConduitPower]?.amplifier).maxOrNull()
        return swing.start(hand, type, duration, Swing.adjust(duration, haste, effects[MiningEffect.MiningFatigue]?.amplifier))
    }

    fun hurt() {
        hurtTime = HURT_DURATION
    }

    fun animateHurt(yaw: Float) {
        hurtDirection = yaw
        hurtTime = HURT_DURATION
    }

    val activelyRiding: Boolean get() = false

    override fun physics(): LivingEntityPhysics<*> = super.physics().unsafeCast()

    override fun onDamage(type: DamageEvent) {
        hurtTime = HURT_DURATION
        this.renderer?.nullCast<DamageListener>()?.onDamage(type)
    }

    companion object {
        const val HURT_DURATION = 10
        private val SLEEPING_SIZE = Vec2f(0.2f, 0.2f)
        private val SHULKER = org.libreblock.data.registries.identified.Namespaces.minecraft("shulker")
        private val HAPPY_GHAST = org.libreblock.data.registries.identified.Namespaces.minecraft("happy_ghast")
        private val ENDER_DRAGON = org.libreblock.data.registries.identified.Namespaces.minecraft("ender_dragon")
        val LIVING_FLAGS_DATA = EntityDataField("LIVING_ENTITY_FLAGS")
        private val HEALTH_DATA = EntityDataField("LIVING_ENTITY_HEALTH")
        private val EFFECT_COLOR_DATA = EntityDataField("LIVING_ENTITY_EFFECT_COLOR")
        private val EFFECT_AMBIENT_DATA = EntityDataField("LIVING_ENTITY_EFFECT_AMBIENCE")
        private val ARROW_COUNT_DATA = EntityDataField("LIVING_ENTITY_ARROW_COUNT")
        private val ABSORPTION_HEARTS_DATA = EntityDataField("LIVING_ENTITY_ABSORPTION_HEARTS")
        private val BED_POSITION_DATA = EntityDataField("LIVING_ENTITY_BED_POSITION")
    }
}
