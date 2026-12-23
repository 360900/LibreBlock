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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.particle.data.SculkChargeParticleData
import org.libreblock.data.registries.particle.data.ShriekParticleData
import org.libreblock.data.registries.particle.data.VibrationParticleData
import org.libreblock.data.registries.particle.data.vibration.BlockSource
import org.libreblock.data.registries.particle.data.vibration.EntitySource
import org.libreblock.data.registries.particle.data.vibration.VibrationSource
import org.libreblock.gui.rendering.particle.*
import org.libreblock.gui.rendering.particle.mesh.ParticleConsumer
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** `minecraft:sculk_charge` and `minecraft:sculk_charge_pop`, spec `rendering/particles` rules 100 and 101. */
class SculkChargeParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, val frames: ParticleSprites, scale: Float) : BillboardParticle(session, x, y, z, velocity, random) {
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        friction = 0.96f
        quadSize *= scale
        scale(scale)
        physics = false
        spriteFromAge(frames)
    }

    override fun light(partial: Float) = ParticleLight.block15(super.light(partial))

    override fun tick() {
        super.tick()
        spriteFromAge(frames)
    }
}

/** `minecraft:shriek`, rule 102. */
class ShriekParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, var delay: Int) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        quadSize = 0.85f
        lifetime = 30
        gravity = 0.0f
        setVelocity(0.0, 0.1, 0.0)
    }

    override fun light(partial: Float) = ParticleLight.block15(super.light(partial))

    override fun drawAlpha(partial: Float) = 1.0f - ((age + partial) / 30.0f).coerceIn(0.0f, 1.0f)

    override fun quadSize(partial: Float) = 0.85f * ((age + partial) / 30.0f * 0.75f).coerceIn(0.0f, 1.0f)

    override fun visible() = delay <= 0

    override fun tick() {
        if (delay > 0) {
            delay--
            return
        }
        super.tick()
    }

    override fun render(consumer: ParticleConsumer, partial: Float) {
        if (!visible()) return
        val size = quadSize(partial)
        val light = light(partial)
        val x = interpolatedX(partial)
        val y = interpolatedY(partial)
        val z = interpolatedZ(partial)
        val c = cos(TILT)
        val s = sin(TILT)
        consumer.quad(this, partial, x, y, z, size, 0.0f, 0.0f, 0.0f, c * size, -s * size, light)
        consumer.quad(this, partial, x, y, z, -size, 0.0f, 0.0f, 0.0f, c * size, -s * size, light)
    }

    private companion object {
        const val TILT = 1.0472f
    }
}

/** `minecraft:trial_spawner_detection` and its ominous form, rules 103 and 104. */
class TrialDetectionParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, val frames: ParticleSprites) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {
    override val yawOnly get() = true

    init {
        velocityX = velocityX * 0.0 + velocity.x
        velocityY = velocityY * 0.9 + velocity.y
        velocityZ = velocityZ * 0.0 + velocity.z
        friction = 0.96f
        gravity = -0.1f
        speedUp = true
        quadSize *= 0.75f * 1.5f
        lifetime = maxOf((8.0f / (random.nextFloat() * 0.5f + 0.5f) * 1.5f).toInt(), 1)
        spriteFromAge(frames)
    }

    override fun light(partial: Float) = ParticleLight.block15(super.light(partial))

    override fun quadSize(partial: Float) = quadSize * growth(partial)

    override fun tick() {
        super.tick()
        spriteFromAge(frames)
    }
}

/** The flying particle of rule 108: `minecraft:enchant`, `minecraft:nautilus` and `minecraft:vault_connection`. */
class FlyingParticle(
    session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random,
    val glowing: Boolean = false, val startAlpha: Float = 1.0f, val endAlpha: Float = 1.0f, val startAge: Float = 0.0f, val endAge: Float = 1.0f,
) : BillboardParticle(session, x, y, z, null, random) {
    val startX = x
    val startY = y
    val startZ = z
    override val layer get() = if (startAlpha == 1.0f && endAlpha == 1.0f) ParticleLayers.OPAQUE else ParticleLayers.TRANSLUCENT

    init {
        setVelocity(velocityX, velocityY, velocityZ)
        setPosition(x + velocityX, y + velocityY, z + velocityZ)
        savePrevious()
        quadSize = 0.1f * (random.nextFloat() * 0.5f + 0.2f)
        val brightness = random.nextFloat() * 0.6f + 0.4f
        color(0.9f * brightness, 0.9f * brightness, brightness)
        physics = false
        lifetime = (random.nextFloat() * 10.0f).toInt() + 30
    }

    override fun drawAlpha(partial: Float): Float {
        if (startAlpha == endAlpha) return startAlpha
        val t = ((age + partial) / lifetime - startAge) / (endAge - startAge)
        return startAlpha + (endAlpha - startAlpha) * t.coerceIn(0.0f, 1.0f)
    }

    override fun light(partial: Float): Int {
        if (glowing) return ParticleLight.block15(super.light(partial))
        val a = age.toFloat() / lifetime
        return ParticleLight.smooth(super.light(partial), (a * a) * (a * a))
    }

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        val a = age.toFloat() / lifetime
        val p = 1.0f - a
        val q = 1.0f - p
        setPosition(startX + velocityX * p, startY + velocityY * p - (q * q) * (q * q) * 1.2f, startZ + velocityZ * p)
    }
}

/** `minecraft:vibration`, rule 106. */
class VibrationParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, val target: VibrationSource, arrival: Int) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {
    var yaw = 0.0f
    var pitch = 0.0f
    var previousYaw = 0.0f
    var previousPitch = 0.0f
    override val layer get() = ParticleLayers.TRANSLUCENT
    private var entity: Entity? = null

    init {
        quadSize = 0.3f
        lifetime = arrival
        resolve()?.let { aim(it) }
        previousYaw = yaw
        previousPitch = pitch
    }

    /** The target position; an entity is looked up until it is found, then kept. */
    fun resolve(): Vec3d? = when (target) {
        is BlockSource -> Vec3d(target.position.x + 0.5, target.position.y + 0.5, target.position.z + 0.5)
        is EntitySource -> (entity ?: session.world.entities[target.entityId]?.also { entity = it })?.physics?.position?.let { Vec3d(it.x, it.y + target.yOffset, it.z) }
        else -> null
    }

    private fun aim(target: Vec3d) {
        val dx = x - target.x
        val dy = y - target.y
        val dz = z - target.z
        yaw = atan2(dx, dz).toFloat()
        pitch = atan2(dy, sqrt(dx * dx + dz * dz)).toFloat()
    }

    override fun light(partial: Float) = ParticleLight.block15(super.light(partial))

    override fun tick() {
        savePrevious()
        previousYaw = yaw
        previousPitch = pitch
        if (!ageOrRemove()) return
        val target = resolve() ?: return remove()
        val factor = 1.0 / (lifetime - age)
        setPosition(x + (target.x - x) * factor, y + (target.y - y) * factor, z + (target.z - z) * factor)
        aim(target)
    }

    override fun render(consumer: ParticleConsumer, partial: Float) {
        val size = quadSize(partial)
        val light = light(partial)
        val sway = 2.0f * ParticleMath.sin((age + partial - 2.0f * PI.toFloat()) * 0.05f)
        val yaw = previousYaw + (yaw - previousYaw) * partial
        val pitch = previousPitch + (pitch - previousPitch) * partial + PI.toFloat() / 2.0f
        quad(consumer, partial, size, light, sway, -pitch, yaw)
        quad(consumer, partial, size, light, sway, pitch, yaw - PI.toFloat())
    }

    private fun quad(consumer: ParticleConsumer, partial: Float, size: Float, light: Int, sway: Float, pitch: Float, yaw: Float) {
        val right = rotate(Vec3f(1.0f, 0.0f, 0.0f), sway, pitch, yaw)
        val up = rotate(Vec3f(0.0f, 1.0f, 0.0f), sway, pitch, yaw)
        consumer.quad(this, partial, interpolatedX(partial), interpolatedY(partial), interpolatedZ(partial), right.x * size, right.y * size, right.z * size, up.x * size, up.y * size, up.z * size, light)
    }

    companion object {
        fun rotateY(v: Vec3f, angle: Float) = Vec3f(v.x * cos(angle) + v.z * sin(angle), v.y, -v.x * sin(angle) + v.z * cos(angle))
        fun rotateX(v: Vec3f, angle: Float) = Vec3f(v.x, v.y * cos(angle) - v.z * sin(angle), v.y * sin(angle) + v.z * cos(angle))
        fun rotate(v: Vec3f, sway: Float, pitch: Float, yaw: Float) = rotateY(rotateX(rotateY(v, sway), pitch), yaw)
    }
}

/** `minecraft:ominous_spawning`, rule 109. */
class OminousSpawningParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random) : BillboardParticle(session, x, y, z, null, random) {
    val startX = x
    val startY = y
    val startZ = z

    init {
        setPosition(x + velocityX, y + velocityY, z + velocityZ)
        savePrevious()
        setVelocity(velocityX, velocityY, velocityZ)
        quadSize = 0.1f * (random.nextFloat() * 0.5f + 0.2f)
        physics = false
        lifetime = (random.nextFloat() * 5.0f).toInt() + 25
    }

    override fun light(partial: Float) = ParticleLight.block15(super.light(partial))

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        val t = age.toFloat() / lifetime
        setPosition(startX + velocityX * (1.0f - t), startY + velocityY * (1.0f - t), startZ + velocityZ * (1.0f - t))
        alpha = channel(START ushr 24, END ushr 24, t)
        red = channel(START shr 16, END shr 16, t)
        green = channel(START shr 8, END shr 8, t)
        blue = channel(START, END, t)
    }

    private companion object {
        const val START = -12210434
        const val END = -1

        fun channel(start: Int, end: Int, t: Float): Float {
            val from = start and 0xFF
            return (from + kotlin.math.floor(t * ((end and 0xFF) - from)).toInt()) / 255.0f
        }
    }
}

object SculkParticles {

    private fun charge(spawn: ParticleSpawn, sprites: ParticleSprites, scale: Float, lifetime: Int, bound: Int) = SculkChargeParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocity, spawn.own, sprites, scale).apply {
        setVelocity(spawn.velocityX, spawn.velocityY, spawn.velocityZ)
        (spawn.data as? SculkChargeParticleData)?.let { roll = it.roll; previousRoll = it.roll }
        this.lifetime = lifetime + spawn.engine.nextInt(bound)
        alpha = 1.0f
    }

    private fun ominous(spawn: ParticleSpawn): OminousSpawningParticle {
        val scale = 3.0f + spawn.session.world.random.nextFloat() * 2.0f
        return OminousSpawningParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocityX, spawn.velocityY, spawn.velocityZ, spawn.own).apply {
            pickSprite(ParticleSprites.OMINOUS_SPAWNING, spawn.engine)
            quadSize *= scale
            scale(scale)
        }
    }

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "sculk_charge" to { charge(it, ParticleSprites.SCULK_CHARGE, 1.5f, 8, 12) },
        "sculk_charge_pop" to { charge(it, ParticleSprites.SCULK_CHARGE_POP, 1.0f, 6, 4) },
        "shriek" to { ShriekParticle(it.session, it.x, it.y, it.z, it.own, (it.data as? ShriekParticleData)?.delay ?: 0).apply { pickSprite(ParticleSprites.SHRIEK, it.engine) } },
        "trial_spawner_detection" to { TrialDetectionParticle(it.session, it.x, it.y, it.z, it.velocity, it.own, ParticleSprites.TRIAL_DETECTION) },
        "trial_spawner_detection_ominous" to { TrialDetectionParticle(it.session, it.x, it.y, it.z, it.velocity, it.own, ParticleSprites.TRIAL_DETECTION_OMINOUS) },
        "vault_connection" to { FlyingParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own, true, 0.0f, 0.6f, 0.25f, 1.0f).apply { quadSize *= 1.5f; scale(1.5f); pickSprite(ParticleSprites.VAULT_CONNECTION, it.engine) } },
        "enchant" to { FlyingParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own).apply { pickSprite(ParticleSprites.ENCHANT, it.engine) } },
        "nautilus" to { FlyingParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own).apply { pickSprite(ParticleSprites.NAUTILUS, it.engine) } },
        "vibration" to { (it.data as? VibrationParticleData)?.let { data -> VibrationParticle(it.session, it.x, it.y, it.z, it.own, data.source, data.arrival).apply { pickSprite(ParticleSprites.VIBRATION, it.engine) } } },
        "ominous_spawning" to { ominous(it) },
    )
}
