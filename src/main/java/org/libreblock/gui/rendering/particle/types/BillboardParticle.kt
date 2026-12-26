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
import org.libreblock.gui.rendering.particle.ParticleLayers
import org.libreblock.gui.rendering.particle.ParticleLight
import org.libreblock.gui.rendering.particle.ParticleRandom
import org.libreblock.gui.rendering.particle.ParticleSpawn
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.gui.rendering.particle.mesh.ParticleConsumer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** A camera-facing quad particle of spec `rendering/particles`, rules 10, 15, 16 and 140 to 143. */
abstract class BillboardParticle(
    session: PlaySession,
    x: Double, y: Double, z: Double,
    velocity: Vec3d? = null,
    random: Random = ParticleRandom(),
) : Particle(session, x, y, z, velocity, random) {
    var quadSize = 0.1f + 0.1f * random.nextFloat()
    var red = 1.0f
    var green = 1.0f
    var blue = 1.0f
    var alpha = 1.0f
    var roll = 0.0f
    var previousRoll = 0.0f

    /** The texture list of the particle's type; [ParticleProviders] sets it when the constructor is done. */
    var sprites: ParticleSprites? = null
    var spriteIndex = 0
    var texture: Texture? = null
    var u0 = 0.0f
    var u1 = 1.0f
    var v0 = 0.0f
    var v1 = 1.0f

    open val layer get() = ParticleLayers.OPAQUE
    open val yawOnly get() = false

    val sprite get() = sprites?.names?.getOrNull(spriteIndex)

    fun color(red: Float, green: Float, blue: Float) {
        this.red = red; this.green = green; this.blue = blue
    }

    fun color(rgb: Int) = color(((rgb shr 16) and 0xFF) / 255.0f, ((rgb shr 8) and 0xFF) / 255.0f, (rgb and 0xFF) / 255.0f)

    fun pickSprite(spawn: ParticleSpawn) = pickSprite(spawn.sprites, spawn.engine)

    fun pickSprite(sprites: ParticleSprites, random: Random) {
        this.sprites = sprites
        this.spriteIndex = random.nextInt(sprites.names.size)
    }

    fun spriteFromAge() {
        val sprites = sprites
        if (removed || sprites == null) return
        spriteIndex = if (lifetime <= 0) 0 else age * (sprites.names.size - 1) / lifetime
    }

    /** The quarter sub-tile of a terrain or item piece, rule 112, with the reversed horizontal span. */
    fun subTile(random: Random) {
        val u = random.nextFloat() * 3.0f
        val v = random.nextFloat() * 3.0f
        u0 = (u + 1.0f) / 4.0f
        u1 = u / 4.0f
        v0 = v / 4.0f
        v1 = (v + 1.0f) / 4.0f
    }

    open fun quadSize(partial: Float) = quadSize

    /** The growth factor clamp((age + partial) ÷ lifetime × 32, 0, 1). */
    fun growth(partial: Float) = ((age + partial) / lifetime * 32.0f).coerceIn(0.0f, 1.0f)

    open fun drawAlpha(partial: Float) = alpha

    open fun drawColor(partial: Float): Int = (byte(red) shl 24) or (byte(green) shl 16) or (byte(blue) shl 8) or byte(drawAlpha(partial))

    open fun light(partial: Float) = ParticleLight.light(this)

    open fun visible() = true

    fun interpolatedX(partial: Float) = previousX + (x - previousX) * partial
    fun interpolatedY(partial: Float) = previousY + (y - previousY) * partial
    fun interpolatedZ(partial: Float) = previousZ + (z - previousZ) * partial

    open fun render(consumer: ParticleConsumer, partial: Float) {
        if (!visible()) return
        val size = quadSize(partial)
        val right = if (yawOnly) consumer.yawRight else consumer.right
        val up = if (yawOnly) consumer.yawUp else consumer.up
        var rx = right.x; var ry = right.y; var rz = right.z
        var ux = up.x; var uy = up.y; var uz = up.z
        if (roll != 0.0f) {
            val angle = previousRoll + (roll - previousRoll) * partial
            val c = cos(angle)
            val s = sin(angle)
            rx = c * right.x + s * up.x; ry = c * right.y + s * up.y; rz = c * right.z + s * up.z
            ux = -s * right.x + c * up.x; uy = -s * right.y + c * up.y; uz = -s * right.z + c * up.z
        }
        consumer.quad(this, partial, interpolatedX(partial), interpolatedY(partial), interpolatedZ(partial), rx * size, ry * size, rz * size, ux * size, uy * size, uz * size, light(partial))
    }

    companion object {
        fun byte(channel: Float) = floor(channel * 255.0f).toInt() and 0xFF
    }
}
