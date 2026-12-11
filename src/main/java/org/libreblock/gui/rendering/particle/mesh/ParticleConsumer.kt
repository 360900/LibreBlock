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

package org.libreblock.gui.rendering.particle.mesh

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.particle.ParticleLayers
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/** Collects billboard quads of one frame into the opaque and translucent layers, rules 140 to 142. */
open class ParticleConsumer(
    val opaque: ParticleMeshBuilder?,
    val translucent: ParticleMeshBuilder?,
    val offset: Vec3d,
    val right: Vec3f,
    val up: Vec3f,
    val yawRight: Vec3f,
    val yawUp: Vec3f,
    private val textures: (ParticleSprites, Int) -> Texture?,
) {

    fun texture(particle: BillboardParticle): Texture? = particle.texture ?: particle.sprites?.let { textures(it, particle.spriteIndex) }

    open fun quad(particle: BillboardParticle, partial: Float, x: Double, y: Double, z: Double, rightX: Float, rightY: Float, rightZ: Float, upX: Float, upY: Float, upZ: Float, light: Int, texture: Texture? = texture(particle)) {
        if (texture == null) return
        val translucent = when (particle.layer) {
            ParticleLayers.OPAQUE -> false
            ParticleLayers.TRANSLUCENT -> true
            ParticleLayers.BY_SPRITE -> texture.transparency == TextureTransparencies.TRANSLUCENT
        }
        val mesh = (if (translucent) this.translucent else this.opaque) ?: return
        mesh.addVertex(
            (x - offset.x).toFloat(), (y - offset.y).toFloat(), (z - offset.z).toFloat(),
            rightX, rightY, rightZ, upX, upY, upZ,
            texture.transformUV(particle.u0, particle.v0), texture.transformUV(particle.u1, particle.v1),
            texture, particle.drawColor(partial), light,
        )
    }
}
