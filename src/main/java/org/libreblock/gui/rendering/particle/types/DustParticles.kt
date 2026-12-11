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
import org.libreblock.data.registries.particle.data.DustParticleData
import org.libreblock.gui.rendering.particle.*
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.max

/** The dust base of spec `rendering/particles` rule 135. */
class DustParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, scale: Float) : BillboardParticle(session, x, y, z, velocity, random) {
    var from: FloatArray? = null
    var to: FloatArray? = null

    init {
        friction = 0.96f
        speedUp = true
        setVelocity(velocityX * 0.1, velocityY * 0.1, velocityZ * 0.1)
        quadSize *= 0.75f * scale
        lifetime = max(((8.0 / (random.nextDouble() * 0.8 + 0.2)).toInt() * scale).toInt(), 1)
        firstSprite(ParticleSprites.GENERIC)
    }

    fun color(color: Int, brightness: Float) = FloatArray(3) { (random.nextFloat() * 0.2f + 0.8f) * (((color shr (16 - it * 8)) and 0xFF) / 255.0f) * brightness }

    override fun quadSize(partial: Float) = quadSize * growth(partial)

    override fun drawColor(partial: Float): Int {
        val from = from
        val to = to
        if (from != null && to != null) {
            val t = (age + partial) / (lifetime + 1.0f)
            red = from[0] + (to[0] - from[0]) * t
            green = from[1] + (to[1] - from[1]) * t
            blue = from[2] + (to[2] - from[2]) * t
        }
        return super.drawColor(partial)
    }

    override fun tick() {
        super.tick()
        spriteFromAge(ParticleSprites.GENERIC)
    }

    companion object {
        fun scale(scale: Float) = scale.coerceIn(0.01f, 4.0f)
    }
}

/** `minecraft:soul` and `minecraft:sculk_soul`, rule 136. */
class SoulParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, val frames: ParticleSprites, val glowing: Boolean) : RisingParticle(session, x, y, z, velocity, random) {
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        quadSize *= 1.5f
        scale(1.5f)
        firstSprite(frames)
        alpha = 1.0f
    }

    override fun light(partial: Float) = if (glowing) ParticleLight.block15(super.light(partial)) else super.light(partial)

    override fun tick() {
        super.tick()
        spriteFromAge(frames)
    }
}

object DustParticles {

    private fun dust(spawn: ParticleSpawn): DustParticle {
        val data = spawn.data as? DustParticleData
        val particle = DustParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocity, spawn.own, DustParticle.scale(data?.scale ?: 1.0f))
        val brightness = particle.random.nextFloat() * 0.4f + 0.6f
        val color = data?.color?.let { (it.red shl 16) or (it.green shl 8) or it.blue } ?: 0xFFFFFF
        particle.color(color, brightness).let { particle.color(it[0], it[1], it[2]) }
        return particle
    }

    private fun transition(spawn: ParticleSpawn): DustParticle {
        val particle = DustParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocity, spawn.own, DustParticle.scale(spawn.float("scale")))
        val brightness = particle.random.nextFloat() * 0.4f + 0.6f
        particle.from = particle.color(spawn.int("from_color"), brightness)
        particle.to = particle.color(spawn.int("to_color"), brightness)
        return particle
    }

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "dust" to { dust(it) },
        "dust_color_transition" to { transition(it) },
        "soul" to { SoulParticle(it.session, it.x, it.y, it.z, it.velocity, it.own, ParticleSprites.SOUL, false) },
        "sculk_soul" to { SoulParticle(it.session, it.x, it.y, it.z, it.velocity, it.own, ParticleSprites.SCULK_SOUL, true) },
    )
}
