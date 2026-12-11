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

import org.libreblock.gui.rendering.particle.*
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.PI

/** `minecraft:dragon_breath`, spec `rendering/particles` rule 94. */
class DragonBreathParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random) : BillboardParticle(session, x, y, z, null, random) {
    var hitGround = false

    init {
        friction = 0.96f
        setVelocity(velocityX, velocityY, velocityZ)
        red = 0.7176471f + random.nextFloat() * (0.8745098f - 0.7176471f)
        green = 0.0f
        blue = 0.8235294f + random.nextFloat() * (0.9764706f - 0.8235294f)
        quadSize *= 0.75f
        lifetime = (20.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt()
        physics = false
        spriteFromAge(ParticleSprites.DRAGON_BREATH)
    }

    override fun quadSize(partial: Float) = quadSize * growth(partial)

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        spriteFromAge(ParticleSprites.DRAGON_BREATH)
        if (onGround) {
            velocityY = 0.0
            hitGround = true
        }
        if (hitGround) velocityY += 0.002
        move(velocityX, velocityY, velocityZ)
        if (y == previousY) {
            velocityX *= 1.1
            velocityZ *= 1.1
        }
        velocityX *= friction
        velocityZ *= friction
        if (hitGround) velocityY *= friction
    }
}

/** `minecraft:portal` and `minecraft:reverse_portal`, rules 95 and 96. */
open class PortalParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random) : BillboardParticle(session, x, y, z, null, random) {
    val startX = x
    val startY = y
    val startZ = z

    init {
        setVelocity(velocityX, velocityY, velocityZ)
        quadSize = 0.1f * (random.nextFloat() * 0.2f + 0.5f)
        val brightness = random.nextFloat() * 0.6f + 0.4f
        color(brightness * 0.9f, brightness * 0.3f, brightness)
        lifetime = (random.nextFloat() * 10.0f).toInt() + 40
    }

    override fun light(partial: Float): Int {
        val a = age.toFloat() / lifetime
        return ParticleLight.smooth(super.light(partial), a * a * a * a)
    }

    override fun quadSize(partial: Float): Float {
        val a = 1.0f - (age + partial) / lifetime
        return quadSize * (1.0f - a * a)
    }

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        val a = age.toFloat() / lifetime
        val s = 1.0f - (-a + a * a * 2.0f)
        setPosition(startX + velocityX * s, startY + velocityY * s + (1.0f - a), startZ + velocityZ * s)
    }
}

class ReversePortalParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random) : PortalParticle(session, x, y, z, velocityX, velocityY, velocityZ, random) {

    init {
        quadSize *= 1.5f
        lifetime = (random.nextFloat() * 2.0f).toInt() + 60
    }

    override fun quadSize(partial: Float) = quadSize * (1.0f - (age + partial) / (lifetime * 1.5f))

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        val a = age.toFloat() / lifetime
        setPosition(x + velocityX * a, y + velocityY * a, z + velocityZ * a)
    }
}

/** `minecraft:flash`, rule 97. */
class FlashParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random) : BillboardParticle(session, x, y, z, null, random) {
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        lifetime = 4
        firstSprite(ParticleSprites.FLASH)
    }

    override fun drawAlpha(partial: Float) = 0.6f - (age + partial - 1.0f) * 0.125f

    override fun quadSize(partial: Float) = 7.1f * ParticleMath.sin((age + partial - 1.0f) * 0.25f * PI.toFloat())
}

object PortalParticles {

    private fun dragonBreath(spawn: ParticleSpawn): DragonBreathParticle {
        val power = spawn.float("power")
        val velocityY = (spawn.velocityY - Particle.SINGLE_0_1) * power + Particle.SINGLE_0_1
        return DragonBreathParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocityX * power, velocityY, spawn.velocityZ * power, spawn.own)
    }

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "dragon_breath" to { dragonBreath(it) },
        "portal" to { PortalParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own).apply { pickSprite(ParticleSprites.GENERIC_UP, it.engine) } },
        "reverse_portal" to { ReversePortalParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own).apply { pickSprite(ParticleSprites.GENERIC_UP, it.engine) } },
        "flash" to { FlashParticle(it.session, it.x, it.y, it.z, it.own).apply { pickSprite(ParticleSprites.FLASH, it.engine); color(it.int("color")); alpha = ((it.int("color") ushr 24) and 0xFF) / 255.0f } },
    )
}
