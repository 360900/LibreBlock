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

package org.libreblock.gui.rendering.post

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.stream.InputStreamUtil.readAsString
import org.libreblock.assets.AssetsManager
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.skeletal.shader.LightmapSkeletalShader
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.post.OpenGlPostBackend
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.ByteBuffer

/**
 * Runs post effects of a frame: entity outline, the post effect list and the menu blur.
 */
class PostEffectManager(private val context: RenderContext) {
    private val backend = (context.system as? OpenGlRenderSystem)?.let { OpenGlPostBackend(it) }
    val effects = backend?.let { PostEffects(it, ::read) { Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Resource pack recovery triggered by a broken post effect" } } }
    private var assets: AssetsManager? = null
    private var camera = Vec3d.EMPTY
    private var outline: PostRenderTarget? = null
    private var composite: PostProgram? = null
    private var sky: PostRenderTarget? = null

    private fun read(path: ResourceLocation) = context.environment.assets.getOrNull(path)?.readAsString()

    fun init() {
        context.input.bindings.register(libreblock("toggle_spectator_shader_effects"), KeyBinding(KeyActions.RELEASE to setOf(KeyCodes.KEY_F4))) {
            context.session?.camera?.effect?.toggle()
        }
    }

    private fun reload() {
        val assets = context.environment.assets
        if (this.assets === assets) return
        this.assets = assets
        effects?.reload()
        outline?.delete()
        outline = null
        composite?.delete()
        composite = null
        sky?.delete()
        sky = null
    }

    fun globals(world: Boolean): ByteBuffer {
        val session = context.session
        var gameTime = 0.0f
        if (world && session != null) {
            camera = context.camera.view.view.eyePosition
            val partial = session.world.environment.partial
            gameTime = PostGlobals.gameTime(session.world.time.age, partial)
        }
        return PostGlobals.pack(camera, GLINT_STRENGTH, gameTime, context.window.size, context.environment.profiles.gui.menuBackgroundBlur, context.environment.profiles.rendering.textures.filtering == TextureFiltering.RGSS)
    }

    /**
     * Steps 4 and 5 of a world frame: composites the processed entity outline and runs the applied post effects on the world framebuffer.
     */
    fun drawWorld(framebuffer: Framebuffer) {
        val effects = effects ?: return
        val backend = backend!!
        reload()
        val session = context.session ?: return
        val main = backend.main(framebuffer)
        val globals = globals(true)
        try {
            outline(backend, effects, main, globals)
        } catch (error: Throwable) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Entity outline failed: $error" }
        } finally {
            backend.restore()
        }
        try {
            effects.apply(PostEffects.requested(session.player.postEffects, session.camera.effect.requested), main.size)
            effects.run(main, globals)
        } finally {
            backend.restore()
        }
    }

    fun clear() {
        effects?.clear()
    }

    private fun composite(backend: OpenGlPostBackend) = composite ?: backend.compile(PostEffects.COMPOSITE).also { composite = it }

    /**
     * Puts the sky, drawn into the default framebuffer, below the world so that the world framebuffer holds the whole scene.
     */
    fun underlaySky(framebuffer: Framebuffer) {
        val backend = backend ?: return
        reload()
        val main = backend.main(framebuffer)
        var sky = sky
        if (sky == null || sky.size != main.size) {
            sky?.delete()
            sky = backend.createTarget(main.size, false)
            this.sky = sky
        }
        try {
            backend.copy(null, sky, context.window.size)
            backend.draw(composite(backend), sky, listOf(PostSampler("In", main, false, false)), BLIT, PostBlend.OVER)
            backend.copy(sky, main, main.size)
        } finally {
            backend.restore()
        }
    }

    /**
     * Copies what was drawn into the default framebuffer (sky or title background) into [framebuffer].
     */
    fun copyScreen(framebuffer: Framebuffer) {
        val backend = backend ?: return
        try {
            backend.copy(null, backend.main(framebuffer), context.window.size)
        } finally {
            backend.restore()
        }
    }

    /**
     * Screen effects drawn into the world framebuffer keep its alpha.
     */
    fun screenEffects(draw: () -> Unit) {
        backend?.alpha(false)
        try {
            draw()
        } finally {
            backend?.alpha(true)
        }
    }

    private fun outline(backend: OpenGlPostBackend, effects: PostEffects, main: PostRenderTarget, globals: ByteBuffer) {
        val outlines = context.renderer[EntitiesRenderer]?.drawer?.outlines() ?: return
        if (outlines.isEmpty()) return
        var target = outline
        if (target == null || target.size != main.size) {
            target?.delete()
            target = backend.createTarget(main.size, false)
            outline = target
        }
        backend.clear(target, FloatArray(4))
        backend.bind(target)
        context.system.reset(depthTest = false, blending = false, faceCulling = false)
        val shader = context.skeletal.outlineShader
        shader.use()
        for ((outline, color) in outlines) {
            shader.color = RGBColor(color)
            shader.texture = outline.texture?.texture?.shaderId ?: LightmapSkeletalShader.NO_TEXTURE
            outline.texture?.let { shader.textureScale = it.scale }
            outline.instance.draw(shader)
        }

        effects.special(PostEffects.ENTITY_OUTLINE, PostEffects.OUTLINE_TARGETS)?.run(mapOf(PostEffectDefinition.MAIN to main, PostEffectDefinition.ENTITY_OUTLINE to target), main.size, globals)
        backend.draw(composite(backend), main, listOf(PostSampler("In", target, false, false)), BLIT, PostBlend.OUTLINE)
    }

    /**
     * Menu background blur of the main target; at most once per frame.
     */
    fun blur(framebuffer: Framebuffer) {
        val effects = effects ?: return
        val backend = backend!!
        reload()
        val chain = effects.special(PostEffects.BLUR, PostEffects.MAIN_ONLY) ?: return
        val main = backend.main(framebuffer)
        try {
            chain.run(mapOf(PostEffectDefinition.MAIN to main), main.size, globals(context.session != null))
        } finally {
            backend.restore()
        }
    }

    companion object {
        const val GLINT_STRENGTH = 0.75f
        private val BLIT = mapOf("BlitConfig" to UniformValue.pack(PostEffects.COMPOSITE.uniforms["BlitConfig"]!!))
    }
}
