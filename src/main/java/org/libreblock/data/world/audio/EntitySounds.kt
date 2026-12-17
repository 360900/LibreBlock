/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.audio

import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.animal.water.Nautilus
import org.libreblock.data.entities.entities.animal.water.ZombieNautilus
import org.libreblock.data.entities.entities.monster.Guardian
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import java.util.*
import kotlin.math.sqrt

val Entity.removed: Boolean get() = session.world.entities.getId(this) == null

/** Horizontal speed in blocks per tick, single precision. */
val Entity.horizontalSpeed: Float get() = physics.velocity.let { sqrt(it.x * it.x + it.z * it.z).toFloat() }

val Entity.speed: Float get() = physics.velocity.let { sqrt(it.x * it.x + it.y * it.y + it.z * it.z).toFloat() }

val Entity.underWater: Boolean get() = if (this is LocalPlayerEntity) physics().wasEyeInWater else physics.submersion.eye is WaterFluid

/** A sound following an entity (sound/engine 6.3). */
class EntityFollowingSound(sound: ResourceLocation, category: SoundCategories, volume: Float, pitch: Float, val entity: Entity, random: Random, private val checkSilent: Boolean = true) : TickableSoundInstance(sound, category, random, volume, pitch) {
    init {
        follow(entity.physics.position)
    }

    override fun canPlay() = !checkSilent || !entity.isSilent

    override fun tick() {
        if (entity.removed) return stop()
        follow(entity.physics.position)
    }
}

/** Rolling sound of a minecart in the level (sound/engine 6.4). */
class MinecartRollingSound(val minecart: AbstractMinecart) : TickableSoundInstance(RIDING, SoundCategories.NEUTRAL, volume = 0.0f, looping = true) {
    override val canStartSilent get() = true

    init {
        follow(minecart.physics.position)
    }

    override fun canPlay() = !minecart.isSilent

    override fun tick() {
        if (minecart.removed) return stop()
        follow(minecart.physics.position)
        volume = volume(minecart.horizontalSpeed, minecart.session.world.runsNormally, minecart.experimental, minecart.physics().onRails)
    }

    companion object {
        val RIDING = minecraft("entity.minecart.riding")

        /** Experimental minecarts are silent off rails (physics/vehicles 23). */
        fun volume(speed: Float, runsNormally: Boolean, experimental: Boolean = false, onRails: Boolean = true) = if (speed >= 0.01f && runsNormally && !(experimental && !onRails)) 0.7f * speed.coerceIn(0.0f, 0.5f) else 0.0f
    }
}

/** A sound while the local player rides a vehicle (sound/engine 6.5). */
class RidingSound(
    sound: ResourceLocation,
    val player: LocalPlayerEntity,
    val vehicle: Entity,
    val underwater: Boolean,
    val type: Type,
    private val counter: Int,
    private val currentCounter: () -> Int,
) : TickableSoundInstance(sound, SoundCategories.NEUTRAL, volume = type.minimum, looping = true, attenuation = SoundAttenuation.NONE) {
    override val canStartSilent get() = true

    init {
        vehicle.physics.position.let { setPosition(it.x, it.y, it.z) }
    }

    override fun canPlay() = !vehicle.isSilent

    override fun tick() {
        if (vehicle.removed || player.attachment.vehicle !== vehicle || currentCounter() != counter) return stop()
        if ((if (type.playerUnderwater) player else vehicle).underWater != underwater) {
            volume = type.minimum
            return
        }
        volume = type.volume(if (type.horizontal) vehicle.horizontalSpeed else vehicle.speed, vehicle !is AbstractMinecart || !vehicle.experimental || vehicle.physics().onRails)
        vehicle.physics.position.let { setPosition(it.x, it.y, it.z) }
    }

    class Type(val minimum: Float, val maximum: Float, val amplifier: Float, val horizontal: Boolean, val playerUnderwater: Boolean) {
        fun volume(speed: Float, plays: Boolean = true) = if (speed >= 0.01f && plays) amplifier * when {
            speed < 0.0f -> minimum
            speed > 1.0f -> maximum
            else -> minimum + speed * (maximum - minimum)
        } else minimum
    }

    companion object {
        val MINECART = Type(0.0f, 0.75f, 1.0f, horizontal = true, playerUnderwater = true)
        val HAPPY_GHAST = Type(0.0f, 1.0f, 5.0f, horizontal = false, playerUnderwater = false)
        val NAUTILUS = Type(0.0f, 1.0f, 5.0f, horizontal = false, playerUnderwater = false)

        /** The riding sounds started when the local player starts riding [vehicle]. */
        fun create(player: LocalPlayerEntity, vehicle: Entity, counter: Int, current: () -> Int): List<RidingSound> = when (vehicle) {
            is AbstractMinecart -> listOf(
                RidingSound(minecraft("entity.minecart.inside.underwater"), player, vehicle, true, MINECART, counter, current),
                RidingSound(minecraft("entity.minecart.inside"), player, vehicle, false, MINECART, counter, current),
            )

            is HappyGhast -> listOf(RidingSound(minecraft("entity.happy_ghast.riding"), player, vehicle, false, HAPPY_GHAST, counter, current))
            is Nautilus -> listOf(RidingSound(minecraft("entity.nautilus.riding"), player, vehicle, true, NAUTILUS, counter, current))
            is ZombieNautilus -> listOf(RidingSound(minecraft("entity.zombie_nautilus.riding"), player, vehicle, true, NAUTILUS, counter, current))
            else -> emptyList()
        }
    }
}

/** Flying or aggressive bee loop (sound/engine 6.6). */
class BeeSound(val bee: Bee, val aggressive: Boolean) : TickableSoundInstance(if (aggressive) AGGRESSIVE else FLYING, SoundCategories.NEUTRAL, volume = 0.0f, looping = true) {
    private var switched = false
    override val canStartSilent get() = true

    init {
        follow(bee.physics.position)
    }

    override fun canPlay() = !bee.isSilent

    override fun tick() {
        if (bee.isAngry(bee.session.world.time.age) != aggressive && !stopped) {
            bee.session.world.audio?.queueTicking(BeeSound(bee, !aggressive))
            switched = true
        }
        if (bee.removed || switched) return stop()
        follow(bee.physics.position)
        val speed = bee.horizontalSpeed
        pitch = pitch(speed, bee.isBaby)
        volume = volume(speed)
    }

    companion object {
        fun pitch(speed: Float, baby: Boolean): Float {
            if (speed < 0.01f) return 0.0f
            val a = if (baby) 1.1f else 0.7f
            val b = if (baby) 1.5f else 1.1f
            return a + speed.coerceIn(a, b) * (b - a)
        }

        fun volume(speed: Float) = if (speed < 0.01f) 0.0f else 1.2f * speed.coerceIn(0.0f, 0.5f)

        val FLYING = minecraft("entity.bee.loop")
        val AGGRESSIVE = minecraft("entity.bee.loop_aggressive")
    }
}

/** Guardian beam sound, started by entity event 21 (sound/engine 6.7). */
class GuardianAttackSound(val guardian: Guardian) : TickableSoundInstance(ATTACK, SoundCategories.HOSTILE, looping = true, attenuation = SoundAttenuation.NONE) {
    override fun canPlay() = !guardian.isSilent

    override fun tick() {
        if (guardian.removed) return stop()
        follow(guardian.physics.position)
        val progress = guardian.clientAttackTime.toFloat() / guardian.attackDuration
        volume = volume(progress)
        pitch = pitch(progress)
    }

    companion object {
        fun volume(progress: Float) = progress * progress

        fun pitch(progress: Float) = 0.7f + 0.5f * progress

        val ATTACK = minecraft("entity.guardian.attack")
    }
}

/** Sniffer digging, started by entity event 63 (sound/engine 6.8). */
class SnifferDiggingSound(val sniffer: Sniffer) : TickableSoundInstance(DIGGING, SoundCategories.NEUTRAL) {
    override fun canPlay() = !sniffer.isSilent

    override fun tick() {
        if (sniffer.removed || (sniffer.state != Sniffer.States.DIGGING && sniffer.state != Sniffer.States.SEARCHING)) return stop()
        follow(sniffer.physics.position)
        volume = 1.0f
        pitch = 1.0f
    }

    companion object {
        val DIGGING = minecraft("entity.sniffer.digging")
    }
}

/** Elytra wind while the local player glides (sound/engine 6.9). */
class ElytraSound(val player: LocalPlayerEntity, val owner: PlayerSounds) : TickableSoundInstance(FLYING, SoundCategories.PLAYER, volume = 0.1f, looping = true) {
    var age = 0

    override fun tick() {
        age++
        if (owner.removed || (age > 20 && !player.isFlyingWithElytra)) return stop()
        follow(player.physics.position)
        val velocity = player.physics.velocity
        volume = volume(age, (velocity.x * velocity.x + velocity.y * velocity.y + velocity.z * velocity.z).toFloat())
        pitch = pitch(volume)
    }

    companion object {
        fun volume(age: Int, squared: Float): Float {
            val volume = if (squared >= 1.0E-7f) (squared / 4.0f).coerceIn(0.0f, 1.0f) else 0.0f
            return if (age < 20) 0.0f else if (age < 40) volume * ((age - 20) / 20.0f) else volume
        }

        fun pitch(volume: Float) = if (volume > 0.8f) 1.0f + (volume - 0.8f) else 1.0f

        val FLYING = minecraft("item.elytra.flying")
    }
}
