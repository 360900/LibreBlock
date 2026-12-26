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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.particle.*
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** `minecraft:firework`, spec `rendering/particles` rule 98. */
class FireworkSparkParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random) : BillboardParticle(session, x, y, z, null, random) {
    var trail = false
    var twinkle = false
    var fade: Int? = null
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        gravity = 0.1f
        friction = 0.91f
        setVelocity(velocityX, velocityY, velocityZ)
        quadSize *= 0.75f
        lifetime = 48 + random.nextInt(12)
        sprites = session.world.particle?.definitions?.require(FireworkParticles.FIREWORK)
    }

    override fun light(partial: Float) = ParticleLight.FULL_BRIGHT

    override fun visible() = !twinkle || age < lifetime / 3 || ((age + lifetime) / 3) % 2 == 0

    override fun tick() {
        super.tick()
        if (removed) return
        spriteFromAge()
        val half = lifetime / 2
        if (age > half) {
            alpha = 1.0f - (age - half).toFloat() / lifetime
            fade?.let {
                red += (((it shr 16) and 0xFF) / 255.0f - red) * 0.2f
                green += (((it shr 8) and 0xFF) / 255.0f - green) * 0.2f
                blue += ((it and 0xFF) / 255.0f - blue) * 0.2f
            }
        }
        if (!trail || age >= half || (age + lifetime) % 2 != 0) return
        val child = FireworkSparkParticle(session, x, y, z, 0.0, 0.0, 0.0, ParticleRandom())
        child.alpha = 0.99f
        child.color(red, green, blue)
        child.age = child.lifetime / 2
        child.twinkle = twinkle
        session.world.particle?.add(child)
    }
}

/** A firework explosion of rule 99; [colors] and [fades] are RGB integers. */
class FireworkExplosion(val shape: Shapes, val colors: IntArray, val fades: IntArray, val trail: Boolean, val twinkle: Boolean) {
    enum class Shapes { SMALL_BALL, LARGE_BALL, STAR, CREEPER, BURST }
}

/** The no-render firework starter of rule 99. */
class FireworkStarterParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random, val explosions: List<FireworkExplosion>, val sound: Boolean) : Particle(session, x, y, z, null, random) {
    override val group get() = ParticleGroups.NO_RENDER
    private val twinkles = explosions.any { it.twinkle }
    var life = 0

    init {
        setVelocity(velocityX, velocityY, velocityZ)
        lifetime = explosions.size * 2 - 1 + if (twinkles) 15 else 0
    }

    private fun far() = ParticleWorld.camera(session)?.let { Vec3dUtil.distance2(it, position) >= 256.0 } ?: false

    override fun tick() {
        if (life == 0 && sound) {
            val large = explosions.size >= 3 || explosions.any { it.shape == FireworkExplosion.Shapes.LARGE_BALL }
            val id = (if (large) "entity.firework_rocket.large_blast" else "entity.firework_rocket.blast") + if (far()) "_far" else ""
            ParticleWorld.play(session, minecraft(id), position, SoundCategories.AMBIENT, 20.0f, 0.95f + random.nextFloat() * 0.1f, true)
        }
        if (life % 2 == 0 && life / 2 < explosions.size) {
            val explosion = explosions[life / 2]
            val colors = if (explosion.colors.isEmpty()) DEFAULT_COLORS else explosion.colors
            when (explosion.shape) {
                FireworkExplosion.Shapes.SMALL_BALL -> ball(explosion, colors, 0.25, 2)
                FireworkExplosion.Shapes.LARGE_BALL -> ball(explosion, colors, 0.5, 4)
                FireworkExplosion.Shapes.STAR -> shape(explosion, colors, 0.5, STAR, 0.34)
                FireworkExplosion.Shapes.CREEPER -> shape(explosion, colors, 0.5, CREEPER, 0.034)
                FireworkExplosion.Shapes.BURST -> burst(explosion, colors)
            }
            session.world.particle?.let { it.add(FlashParticle(session, x, y, z, ParticleRandom()).apply { pickSprite(it.definitions.require(FireworkParticles.FLASH), it.random); color(colors[0]) }) }
        }
        life++
        if (life > lifetime) {
            if (twinkles && sound) ParticleWorld.play(session, minecraft("entity.firework_rocket.twinkle" + if (far()) "_far" else ""), position, SoundCategories.AMBIENT, 20.0f, 0.9f + random.nextFloat() * 0.15f, true)
            remove()
        }
    }

    private fun spark(explosion: FireworkExplosion, colors: IntArray, velocityX: Double, velocityY: Double, velocityZ: Double) {
        val spark = FireworkSparkParticle(session, x, y, z, velocityX, velocityY, velocityZ, ParticleRandom())
        spark.alpha = 0.99f
        spark.trail = explosion.trail
        spark.twinkle = explosion.twinkle
        spark.color(colors[random.nextInt(colors.size)])
        if (explosion.fades.isNotEmpty()) spark.fade = explosion.fades[random.nextInt(explosion.fades.size)]
        session.world.particle?.add(spark)
    }

    private fun ball(explosion: FireworkExplosion, colors: IntArray, speed: Double, steps: Int) {
        for (stepY in -steps..steps) for (stepX in -steps..steps) {
            var stepZ = -steps
            while (stepZ <= steps) {
                val componentX = stepX + (random.nextDouble() - random.nextDouble()) * 0.5
                val componentY = stepY + (random.nextDouble() - random.nextDouble()) * 0.5
                val componentZ = stepZ + (random.nextDouble() - random.nextDouble()) * 0.5
                val length = sqrt(componentX * componentX + componentY * componentY + componentZ * componentZ) / speed + random.nextGaussian() * 0.05
                spark(explosion, colors, componentX / length, componentY / length, componentZ / length)
                if (stepY != -steps && stepY != steps && stepX != -steps && stepX != steps) stepZ += steps * 2 - 1
                stepZ++
            }
        }
    }

    private fun shape(explosion: FireworkExplosion, colors: IntArray, speed: Double, points: Array<DoubleArray>, factor: Double) {
        spark(explosion, colors, points[0][0] * speed, points[0][1] * speed, 0.0)
        val base = random.nextFloat() * PI.toFloat()
        for (k in 0 until 3) {
            val angle = base + k * PI * factor
            for (index in 0 until points.size - 1) {
                val from = points[index]
                val to = points[index + 1]
                for (step in 1..4) {
                    val t = step * 0.25
                    val lerpedX = from[0] + (to[0] - from[0]) * t
                    val lerpedY = from[1] + (to[1] - from[1]) * t
                    for (sign in intArrayOf(-1, 1)) {
                        spark(explosion, colors, lerpedX * speed * cos(angle) * sign, lerpedY * speed, lerpedX * speed * sin(angle) * sign)
                    }
                }
            }
        }
    }

    private fun burst(explosion: FireworkExplosion, colors: IntArray) {
        val baseX = random.nextGaussian() * 0.05
        val baseZ = random.nextGaussian() * 0.05
        for (i in 0 until 70) {
            val velocityX = velocityX * 0.5 + random.nextGaussian() * 0.15 + baseX
            val velocityZ = velocityZ * 0.5 + random.nextGaussian() * 0.15 + baseZ
            val velocityY = velocityY * 0.5 + random.nextDouble() * 0.5
            spark(explosion, colors, velocityX, velocityY, velocityZ)
        }
    }

    companion object {
        val DEFAULT_COLORS = intArrayOf(0x1E1B1B)
        val CREEPER = arrayOf(
            doubleArrayOf(0.0, 0.2), doubleArrayOf(0.2, 0.2), doubleArrayOf(0.2, 0.6), doubleArrayOf(0.6, 0.6), doubleArrayOf(0.6, 0.2), doubleArrayOf(0.2, 0.2),
            doubleArrayOf(0.2, 0.0), doubleArrayOf(0.4, 0.0), doubleArrayOf(0.4, -0.6), doubleArrayOf(0.2, -0.6), doubleArrayOf(0.2, -0.4), doubleArrayOf(0.0, -0.4),
        )
        val STAR = arrayOf(
            doubleArrayOf(0.0, 1.0), doubleArrayOf(0.3455, 0.309), doubleArrayOf(0.9511, 0.309),
            doubleArrayOf(0.3795918367346939, -0.12653061224489795), doubleArrayOf(0.6122448979591837, -0.8040816326530612), doubleArrayOf(0.0, -0.35918367346938773),
        )
    }
}

object FireworkParticles {
    val POOF = minecraft("poof")
    internal val FIREWORK = minecraft("firework")
    internal val FLASH = minecraft("flash")

    /** A firework explosion at a point: a starter placed directly into the engine, or poofs through the insertion routine for an empty list. */
    fun explode(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, explosions: List<FireworkExplosion>, sound: Boolean) {
        val renderer = session.world.particle ?: return
        if (explosions.isNotEmpty()) {
            renderer.add(FireworkStarterParticle(session, x, y, z, velocityX, velocityY, velocityZ, ParticleRandom(), explosions, sound))
            return
        }
        val type = session.registries.particleType[POOF] ?: return
        val random = session.world.random
        var index = 0
        while (index < random.nextInt(3) + 2) {
            renderer.insert(session, type, Vec3d(x, y, z), MVec3d(random.nextGaussian() * 0.05, 0.005, random.nextGaussian() * 0.05))
            index++
        }
    }

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "firework" to { FireworkSparkParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own).apply { alpha = 0.99f } },
    )
}
