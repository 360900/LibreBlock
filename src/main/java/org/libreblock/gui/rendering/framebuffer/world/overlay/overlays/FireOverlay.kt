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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.Overlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayManager
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayManager.Companion.OVERLAY_Z
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.pack.model.PackPlace
import org.libreblock.gui.rendering.system.base.MeshUtil.quadVertices
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.SimpleTextureMeshBuilder

class FireOverlay(
    private val context: RenderContext,
) : Overlay {
    private val config = context.environment.profiles.rendering.overlay.fire
    private val player get() = context.requireSession().player
    private val shader = context.shaders.genericTexture2dShader
    private var texture: Texture = context.textures.static.create(TEXTURE, loader = SpriteTextureLoader(TextureAtlasType.BLOCKS, SPRITE))
    private val lava = context.requireSession().registries.fluid[LavaFluid]
    override val render: Boolean
        get() {
            if (!config.enabled || !context.camera.view.view.renderOverlays || player.gamemode == Gamemodes.SPECTATOR || (context.requireSession().camera.entity as? LivingEntity)?.isSleeping == true) {
                return false
            }
            if (player.gamemode == Gamemodes.CREATIVE && !config.creative) {
                return false
            }
            if (player.physics.submersion[lava] > 0.0 && !config.lava) {
                return false
            }
            return player.showsFire
        }
    private var mesh: Mesh? = null
    private var projection: Mat4f? = null
    private var revision = -1

    private fun createMesh(projection: Mat4f): Mesh {
        val mesh = SimpleTextureMeshBuilder(context)
        for (side in floatArrayOf(1.0f, -1.0f)) {
            val corners = HudSpec.fireQuad(side).map { (x, y, z) -> (projection * Vec4f(x, y, z, 1.0f)).let { Vec3f(it.x / it.w, it.y / it.w, OVERLAY_Z) } }
            for ((index, uv) in FIRE_UV.withIndex()) mesh.addVertex(corners[index], texture, texture.transformUV(uv), TINT)
            mesh.addIndexQuad()
        }
        return mesh.bake()
    }

    override fun draw() {
        if (!texture.uploaded) {
            this.projection = null
            return
        }
        val projection = context.camera.matrix.perspective(context.camera.matrix.handFov)
        val revision = context.textures.static.revision
        if (projection != this.projection || revision != this.revision || mesh == null) {
            mesh?.unload()
            mesh = createMesh(projection).apply { load() }
            this.projection = projection
            this.revision = revision
        }
        context.system.set(OverlayManager.SETTINGS)
        val effects = context.packEffects
        if (effects?.fire(projection, PackPlace.whole(texture), TINT) == true) return
        if (effects != null && mesh != null) effects.skipScreen(mesh!!.buffer.quadVertices(), PackShaderFamilies.TEXTURE_COLOR.stride)
        shader.use()
        shader.textureUnit = ShaderTextureIds.array(texture.shaderId)
        mesh?.draw()
    }

    override fun unload() {
        mesh?.unload()
        mesh = null
    }

    companion object : OverlayFactory<FireOverlay> {
        private val SPRITE = minecraft("block/fire_1")
        private val TEXTURE = SPRITE.texture()

        val TINT = RGBAColor(255, 255, 255, HudSpec.FIRE_TINT ushr 24)
        private val FIRE_UV = arrayOf(Vec2f(1.0f, 1.0f), Vec2f(1.0f, 0.0f), Vec2f(0.0f, 0.0f), Vec2f(0.0f, 1.0f))

        override fun build(context: RenderContext): FireOverlay {
            return FireOverlay(context)
        }
    }
}
