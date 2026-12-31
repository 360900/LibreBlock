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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.stream.InputStreamUtil.readAsString
import org.libreblock.assets.session.packRevision
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.skeletal.shader.LightmapSkeletalShader
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.FramebufferState
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.post.OpenGlPostBackend
import java.nio.ByteBuffer

/**
 * Runs post effects of a frame: entity outline, the post effect list and the menu blur.
 */
class PostEffectManager(private val context: RenderContext) {
    private val backend: PostBackend? = (context.system as? OpenGlRenderSystem)?.let { system ->
        OpenGlPostBackend(system, { context.packShaders.files(context.environment.assets) }) { context.packShaders.program(PackShaderFamilies.INTEGRATE_DEPTH.variants.single()) }
    }
    private val gl get() = backend as? OpenGlPostBackend
    val effects = backend?.let { PostEffects(it, ::read) { error -> PackService.run { PackService.reloads.runtimeFailure(error) } } }
    private var assets: Any? = null
    private var camera = Vec3d.EMPTY
    private var outline: PostRenderTarget? = null
    private var composite: PostProgram? = null
    private var handDepth: Framebuffer? = null
    private var onTopDepth: Framebuffer? = null

    private fun read(path: ResourceLocation) = context.environment.assets.getOrNull(path)?.readAsString()

    /** F4 toggles on press; while F4 is also the modifier of LibreBlock's own F4 combinations, it toggles on release and only when no combination ran. */
    fun init() {
        context.input.bindings.register(libreblock("toggle_spectator_shader_effects"), KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_F4))) {
            if (!context.overlayActive) context.session?.camera?.effect?.toggle()
        }
    }

    private fun update() {
        if (assets !== context.environment.assets.packRevision) reload()
    }

    fun retryFailed() = effects?.retryFailed()

    /** Drops every definition, cached effect, failure and persistent target, for a resource reload; without an environment the next draw loads them. */
    fun reload() {
        assets = context.environmentOrNull?.assets?.packRevision
        effects?.reload()
        outline?.delete()
        outline = null
        composite?.delete()
        composite = null
        gl?.reload()
        unload()
    }

    /** For a join: starts the programs with the other shaders of the world, [steps] loads them */
    fun start() {
        val effects = effects ?: return
        update()
        effects.start()
        gl?.startIntegration()
    }

    /** Compiles the menu blur while the base renderer prepares textures and fonts. */
    fun startMenuBlur() {
        val effects = effects ?: return
        if (context.environment.profiles.gui.menuBackgroundBlur < 1) return
        update()
        effects.startBlur()
    }

    /** Loads what the first menu, outline or effect in the world needs and draws it once, on targets as in play: software renderers compile for the exact textures and states of a draw */
    fun steps(): List<() -> Unit> {
        val effects = effects ?: return emptyList()
        val backend = gl!!
        return listOf<() -> Unit>(
            { update(); effects.special(PostEffects.BLUR, PostEffects.MAIN_ONLY) },
            { scratch(backend) { blur(it) } },
            { effects.special(PostEffects.ENTITY_OUTLINE, PostEffects.OUTLINE_TARGETS); composite(backend) },
            { scratch(backend) { composeOutline(backend, effects, backend.main(it), outlineTarget(backend, it.size), globals(false)) } },
            { backend.loadIntegration() },
        ).map { step -> { effects.preload(step) } }
    }

    private fun scratch(backend: OpenGlPostBackend, draw: (Framebuffer) -> Unit) {
        val target = context.system.createFramebuffer(context.window.size, 1.0f, texture = TextureModes.NEAREST)
        try {
            target.init()
            draw(target)
        } finally {
            if (target.state == FramebufferState.COMPLETE) target.delete()
            backend.restore()
        }
    }

    private val separateDepth get() = effects?.applied?.isNotEmpty() == true

    /** Prepares this frame's applied post effect list before the world pass, so depth-target decisions see it. */
    fun beginWorld() {
        val effects = effects ?: return
        val session = context.session?.takeIf { context.inWorld } ?: run {
            effects.clear()
            return
        }
        update()
        val backend = gl!!
        try {
            effects.apply(PostEffects.requested(session.player.postEffects, session.camera.effect.requested), context.framebuffer.world.framebuffer.size)
        } finally {
            backend.restore()
        }
    }

    private fun depthTarget(current: Framebuffer?, world: Framebuffer, replace: (Framebuffer?) -> Unit): Framebuffer {
        if (current != null && current.size == world.size && current.scale == world.scale && current.texture === world.texture) return current
        current?.delete()
        val target = context.system.createFramebuffer(world.size, world.scale, texture = null, depth = DepthModes.DEPTH32F, depthTexture = true, sharedColor = world)
        target.init()
        replace(target)
        return target
    }

    private fun depthPass(hand: Boolean, draw: () -> Unit) {
        val world = context.framebuffer.world.framebuffer
        context.system.depthMask = true
        if (!separateDepth) {
            context.system.framebuffer = world
            context.system.clear(IntegratedBufferTypes.DEPTH_BUFFER)
            draw()
            return
        }
        val target = if (hand) depthTarget(handDepth, world) { handDepth = it } else depthTarget(onTopDepth, world) { onTopDepth = it }
        context.system.framebuffer = target
        context.system.clear(IntegratedBufferTypes.DEPTH_BUFFER)
        draw()
        context.system.framebuffer = world
        backend?.integrateDepth(world, target)
    }

    /** Draws the first-person hand and screen effects, against the separate hand depth target when effects are applied. */
    fun drawHand(draw: () -> Unit) = depthPass(hand = true, draw)

    /** Draws always-on-top world geometry, against its own depth target when effects are applied. */
    fun drawOnTop(draw: () -> Unit) = depthPass(hand = false, draw)

    fun globals(world: Boolean): ByteBuffer {
        val session = context.session
        var gameTime = 0.0f
        if (world && context.inWorld && session != null) {
            camera = context.camera.view.view.eyePosition
            val partial = session.world.environment.partial
            gameTime = PostGlobals.gameTime(session.world.time.age, partial)
        }
        return PostGlobals.pack(camera, context.environment.profiles.rendering.glint.strength, gameTime, context.window.size, context.environment.profiles.gui.menuBackgroundBlur, context.environment.profiles.rendering.textures.filtering == TextureFiltering.RGSS)
    }

    /**
     * Steps 4 and 5 of a world frame: composites the processed entity outline and runs the applied post effects on the world framebuffer.
     */
    fun drawWorld(framebuffer: Framebuffer) {
        val effects = effects ?: return
        if (!context.inWorld) return
        val backend = gl!!
        update()
        val main = backend.main(framebuffer)
        val globals = globals(true)
        try {
            outline(backend, effects, main, globals)
        } finally {
            backend.restore()
        }
        try {
            effects.run(main, globals)
        } finally {
            backend.restore()
        }
    }

    fun clear() {
        effects?.clear()
    }

    fun unload() {
        handDepth?.delete()
        handDepth = null
        onTopDepth?.delete()
        onTopDepth = null
    }

    private fun composite(backend: OpenGlPostBackend) = composite ?: backend.compile(PostEffects.COMPOSITE).also { composite = it }

    /**
     * Screen effects drawn into the world framebuffer keep its alpha.
     */
    fun screenEffects(draw: () -> Unit) {
        gl?.alpha(false)
        try {
            draw()
        } finally {
            gl?.alpha(true)
        }
    }

    private fun outline(backend: OpenGlPostBackend, effects: PostEffects, main: PostRenderTarget, globals: ByteBuffer) {
        val entities = context.renderer[EntitiesRenderer] ?: return
        val outlines = entities.drawer.outlines()
        val meshes = entities.drawer.meshOutlines()
        if (outlines.isEmpty() && meshes.isEmpty()) return
        val target = outlineTarget(backend, main.size)
        backend.bind(target)
        context.system.reset(depthTest = false, blending = false, faceCulling = false)
        val shader = context.skeletal.outlineShader
        for ((outline, color) in outlines) {
            context.system[RenderingCapabilities.FACE_CULLING] = outline.faceCulling
            val avatar = outline.avatar
            if (avatar != null) {
                val player = entities.features.player.outline
                player.use()
                player.color = RGBColor(color)
                player.texture = avatar.skin
                player.cape = avatar.cape
                player.skinParts = avatar.mask
                outline.instance.draw(player)
                continue
            }
            shader.use()
            shader.color = RGBColor(color)
            shader.texture = outline.texture?.texture?.shaderId ?: LightmapSkeletalShader.NO_TEXTURE
            outline.texture?.let {
                shader.textureScale = it.scale
                shader.textureOffset = it.offset
            }
            outline.instance.draw(shader)
        }
        if (meshes.isNotEmpty()) {
            val block = entities.features.block.outline
            block.use()
            for ((feature, color) in meshes) {
                block.color = RGBColor(color)
                feature.drawOutline(block)
            }
        }

        composeOutline(backend, effects, main, target, globals)
    }

    /** The cleared outline target of [size] */
    private fun outlineTarget(backend: OpenGlPostBackend, size: Vec2i): PostRenderTarget {
        var target = outline
        if (target == null || target.size != size) {
            target?.delete()
            outline = null
            target = backend.createTarget(size, false)
            outline = target
        }
        backend.clear(target, FloatArray(4))
        return target
    }

    private fun composeOutline(backend: OpenGlPostBackend, effects: PostEffects, main: PostRenderTarget, target: PostRenderTarget, globals: ByteBuffer) {
        effects.special(PostEffects.ENTITY_OUTLINE, PostEffects.OUTLINE_TARGETS)?.run(mapOf(PostEffectDefinition.MAIN to main, PostEffectDefinition.ENTITY_OUTLINE to target), main.size, globals)
        backend.draw(composite(backend), main, listOf(PostSampler("In", target, false, false)), BLIT, PostBlend.OUTLINE)
    }

    /**
     * Menu background blur of the main target; at most once per frame.
     */
    fun blur(framebuffer: Framebuffer): Boolean {
        val effects = effects ?: return true
        val backend = gl!!
        update()
        val chain = effects.special(PostEffects.BLUR, PostEffects.MAIN_ONLY) ?: return false
        val main = backend.main(framebuffer)
        try {
            chain.run(mapOf(PostEffectDefinition.MAIN to main), main.size, globals(context.inWorld))
        } finally {
            backend.restore()
        }
        return true
    }

    companion object {
        private val BLIT = mapOf("BlitConfig" to UniformValue.pack(PostEffects.COMPOSITE.uniforms["BlitConfig"]!!))
    }
}
