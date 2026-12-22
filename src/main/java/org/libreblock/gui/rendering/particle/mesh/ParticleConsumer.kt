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
import org.libreblock.gui.rendering.particle.ParticleMeshLayer
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType

/** Collects billboard quads into the six atlas and transparency layers. */
open class ParticleConsumer(
    val meshes: Map<ParticleMeshLayer, ParticleMeshBuilder?>,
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
        val layer = particle.layer
        val translucent = when (layer) {
            ParticleLayers.OPAQUE -> false
            ParticleLayers.TRANSLUCENT -> true
            ParticleLayers.BY_SPRITE -> texture.transparency == TextureTransparencies.TRANSLUCENT
        }
        val mesh = when (if (layer == ParticleLayers.BY_SPRITE) texture.atlas ?: TextureAtlasType.PARTICLES else TextureAtlasType.PARTICLES) {
            TextureAtlasType.BLOCKS -> if (translucent) ParticleMeshLayer.TERRAIN_TRANSLUCENT else ParticleMeshLayer.TERRAIN_OPAQUE
            TextureAtlasType.ITEMS -> if (translucent) ParticleMeshLayer.ITEMS_TRANSLUCENT else ParticleMeshLayer.ITEMS_OPAQUE
            else -> if (translucent) ParticleMeshLayer.PARTICLES_TRANSLUCENT else ParticleMeshLayer.PARTICLES_OPAQUE
        }.let { meshes[it] } ?: return
        val px = (x - offset.x).toFloat()
        val py = (y - offset.y).toFloat()
        val pz = (z - offset.z).toFloat()
        val color = particle.drawColor(partial)
        val u0 = particle.u0
        val u1 = particle.u1
        val v0 = particle.v0
        val v1 = particle.v1
        mesh.addVertex(px + rightX - upX, py + rightY - upY, pz + rightZ - upZ, texture.transformUV(u1, v1), texture, color, light)
        mesh.addVertex(px + rightX + upX, py + rightY + upY, pz + rightZ + upZ, texture.transformUV(u1, v0), texture, color, light)
        mesh.addVertex(px - rightX + upX, py - rightY + upY, pz - rightZ + upZ, texture.transformUV(u0, v0), texture, color, light)
        mesh.addVertex(px - rightX - upX, py - rightY - upY, pz - rightZ - upZ, texture.transformUV(u0, v1), texture, color, light)
        mesh.addIndexQuad(front = false, reverse = true)
    }
}
