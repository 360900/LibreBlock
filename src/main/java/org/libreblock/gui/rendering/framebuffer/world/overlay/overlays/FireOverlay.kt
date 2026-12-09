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

package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.Overlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayManager.Companion.OVERLAY_Z
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.SimpleTextureMeshBuilder

class FireOverlay(
    private val context: RenderContext,
) : Overlay {
    private val config = context.environment.profiles.rendering.overlay.fire
    private val player = context.requireSession().player
    private val shader = context.shaders.genericTexture2dShader
    private var texture: Texture = context.textures.static.create(TEXTURE)
    private val lava = context.requireSession().registries.fluid[LavaFluid]
    override val render: Boolean
        get() {
            if (!config.enabled) {
                return false
            }
            if (player.gamemode == Gamemodes.CREATIVE && !config.creative) {
                return false
            }
            if (player.physics.submersion[lava] > 0.0 && !config.lava) {
                return false
            }
            return player.isOnFire
        }
    private val meshDelegate = lazy { createMesh() }
    private val mesh get() = meshDelegate.value

    private fun createMesh(): Mesh {
        val mesh = SimpleTextureMeshBuilder(context)

        // ToDo: Minecraft does this completely different...#
        mesh.addQuad(arrayOf(
            Vec3f(+0.0f, +0.4f, OVERLAY_Z),
            Vec3f(+0.0f, -2.4f, OVERLAY_Z),
            Vec3f(-2.0f, -2.4f, OVERLAY_Z),
            Vec3f(-2.0f, +0.4f, OVERLAY_Z),
        )) { position, uv -> mesh.addVertex(position, texture, uv, TINT) }

        mesh.addQuad(arrayOf(
            Vec3f(+2.0f, +0.4f, OVERLAY_Z),
            Vec3f(+2.0f, -2.4f, OVERLAY_Z),
            Vec3f(-0.0f, -2.4f, OVERLAY_Z),
            Vec3f(-0.0f, +0.4f, OVERLAY_Z),
        )) { position, uv -> mesh.addVertex(position, texture, uv, TINT) }

        return mesh.bake()
    }

    override fun postInit() {
        this.mesh.load()
    }


    override fun draw() {
        context.system.reset(blending = true, depthTest = false)
        shader.use()
        mesh.draw()
    }

    override fun unload() {
        if (meshDelegate.isInitialized()) {
            mesh.unload()
        }
    }


    companion object : OverlayFactory<FireOverlay> {
        private val TEXTURE = minecraft("block/fire_1").texture()

        val TINT = RGBAColor(1.0f, 1.0f, 1.0f, 0.9f)

        override fun build(context: RenderContext): FireOverlay {
            return FireOverlay(context)
        }
    }
}
