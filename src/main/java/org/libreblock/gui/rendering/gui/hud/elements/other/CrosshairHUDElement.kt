/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.other

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.camera.target.targets.GenericTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.config.profile.profiles.gui.hud.HudC
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.World
import org.libreblock.gui.rendering.camera.arm.HandFog
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.CustomHUDElement
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.AttackIndicator as Indicator
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.shader.generic.LineShader
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.ScreenLineMeshBuilder
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil

class CrosshairHUDElement(guiRenderer: GUIRenderer) : CustomHUDElement(guiRenderer), ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val profile = guiRenderer.environment.profiles.gui
    private val crosshairProfile = profile.hud.crosshair
    private val data = FloatListUtil.direct(64 * 4, false)
    private val index = IntListUtil.direct(64 * 4, false)
    private var mesh: Mesh? = null
    private var axes: Mesh? = null
    private val lines = context.system.shader.create(libreblock("generic/line"), ::LineShader)
    private var reapply = true
    private var state: State? = null

    override fun postInit() {
        crosshairProfile::color.observe(this) { reapply = true }
        lines.load()
    }

    override fun draw() {
        val state = state()
        if (state != this.state || reapply || guiRenderer.resolutionUpdate) {
            this.state = state
            apply()
        }
        if (state?.crosshair3d == true) draw3d()
        if (mesh == null) return
        context.framebuffer.overWorld = ::drawInverted
    }

    /** The 3D debug crosshair in its own HUD depth pass: depth cleared, the HUD perspective, no fog; then the gui target is bound again. */
    private fun draw3d() {
        val axes = axes ?: axesMesh().also { this.axes = it }
        val gui = context.system.framebuffer
        val size = Vec2f(context.window.size)
        context.framebuffer.post.drawHand {
            lines.use()
            lines.viewMatrix = view(HandFog.rotation(context.camera.matrix.viewMatrix), guiRenderer.guiScale)
            lines.projectionMatrix = context.camera.matrix.perspective(context.camera.matrix.handFov, size)
            lines.screenSize = size
            lines.clip = false
            lines.disableFog()
            for (pass in PASSES) {
                context.system.set(pass.settings)
                lines.color = pass.color
                lines.lineWidth = pass.width
                axes.draw()
            }
        }
        context.system.framebuffer = gui
        guiRenderer.setup()
    }

    private fun axesMesh(): Mesh {
        val builder = ScreenLineMeshBuilder(context)
        for ((axis, color) in AXES) builder.addLine(Vec3f.EMPTY, axis * AXIS_SIZE, 1.0f, color)
        return builder.bake().apply { load() }
    }

    /** The inverting blend of ui/hud needs the scene as destination, which the transparent gui layer is not. */
    private fun drawInverted() {
        val mesh = mesh ?: return
        if (crosshairProfile.complementaryColor) invertBlending(context.system) else plainBlending(context.system)
        guiRenderer.shader.use()
        mesh.draw()
    }

    private fun state(): State? {
        val session = context.requireSession()
        val player = session.player
        if (context.camera.view.view !is FirstPersonView) return null
        val crosshair3d = context.debug.isEnabled(DebugEntries.CROSSHAIR_3D)
        val target = session.camera.target.target
        if (!crosshair3d && player.gamemode == Gamemodes.SPECTATOR && !spectatorVisible(session.world, target)) return null
        if (profile.hud.attackIndicator != HudC.AttackIndicators.CROSSHAIR) return State(Indicator.NONE, 0, crosshair3d)
        val strength = player.attackStrength(0.0f)
        val entity = (target as? EntityTarget)?.entity as? LivingEntity
        val inRange = target is EntityTarget && session.camera.interactions.attack.inRange(target)
        val indicator = HudSpec.crosshairAttackIndicator(strength, player.attackDelay, entity != null, entity != null && entity.health > 0.0, inRange)
        return State(indicator, if (indicator == Indicator.PROGRESS) HudSpec.crosshairAttackProgress(strength) else 0, crosshair3d)
    }

    override fun apply() {
        mesh?.unload()
        this.mesh = null
        this.reapply = false
        val state = state ?: return
        if (state.crosshair3d && state.indicator == Indicator.NONE) return

        val builder = GuiMeshBuilder(context, guiRenderer.halfSize, this.data, this.index)
        val canvas = HudCanvas(guiRenderer, Vec2f.EMPTY, builder, null)
        val color = crosshairProfile.color.rgba().argb
        if (!state.crosshair3d) canvas.sprite("hud/crosshair", HudSpec.crosshairX(canvas.width), HudSpec.crosshairY(canvas.height), CROSSHAIR_SIZE, CROSSHAIR_SIZE, color)
        val x = HudSpec.crosshairAttackX(canvas.width)
        val y = HudSpec.crosshairAttackY(canvas.height)
        when (state.indicator) {
            Indicator.FULL -> canvas.sprite("hud/crosshair_attack_indicator_full", x, y, 16, 16)
            Indicator.PROGRESS -> {
                canvas.sprite("hud/crosshair_attack_indicator_background", x, y, 16, 4)
                canvas.sprite("hud/crosshair_attack_indicator_progress", 16, 4, 0, 0, x, y, state.progress, 4)
            }

            Indicator.NONE -> Unit
        }
        builder.fixIndex()
        this.mesh = builder.bake().apply { load() }
    }

    override fun unload() {
        mesh?.unload()
        mesh = null
        axes?.unload()
        axes = null
        if (lines.native.loaded) lines.unload() else context.system.shader.forget(lines.native) // the join ended before [postInit]
        data.free()
        index.free()
    }

    private data class State(val indicator: Indicator, val progress: Int, val crosshair3d: Boolean)

    /** One pass of the 3D crosshair: [width] in framebuffer pixels whatever the gui scale, [color] times the axis colours. */
    data class Pass(val width: Float, val color: RGBAColor, val settings: RenderSettings)


    companion object : HUDBuilder<CrosshairHUDElement> {
        const val CROSSHAIR_SIZE = 15

        const val AXIS_DISTANCE = 1.0f
        const val AXIS_SIZE = 2.5f
        const val COLOR_X = 0xFFFF0000.toInt()
        const val COLOR_Y = 0xFF00FF00.toInt()
        const val COLOR_Z = 0xFF7F7FFF.toInt()
        override val identifier = libreblock("crosshair")

        private val AXES = listOf(Vec3f(1.0f, 0.0f, 0.0f) to argb(COLOR_X), Vec3f(0.0f, 1.0f, 0.0f) to argb(COLOR_Y), Vec3f(0.0f, 0.0f, 1.0f) to argb(COLOR_Z))

        /** Solid black lines 4 pixels wide, then the axis colours 2 pixels wide with depth bias (1, 1); both depth tested and written in the HUD depth. */
        val PASSES = listOf(
            Pass(4.0f, ChatColors.BLACK, RenderSettings(faceCulling = false)),
            Pass(2.0f, ChatColors.WHITE, RenderSettings(faceCulling = false, polygonOffset = true, polygonOffsetFactor = 1.0f, polygonOffsetUnit = 1.0f)),
        )

        private fun argb(color: Int) = RGBAColor((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF, color ushr 24)

        /** Whether a spectator sees the crosshair on [target]. */
        fun spectatorVisible(world: World, target: GenericTarget?) = when (target) {
            is EntityTarget -> target.entity.providesMenu
            is BlockTarget -> BlockOutlineRenderer.spectatorInteractable(world.getBlockEntity(target.blockPosition), target.state)
            else -> false
        }

        /** The view rotation already includes the X/Z flip from world axes to camera space. */
        fun view(rotation: Mat4f, guiScale: Int): Mat4f = MMat4f().apply {
            translateAssign(Vec3f(0.0f, 0.0f, -AXIS_DISTANCE))
            scaleAssign(0.01f * guiScale)
        }.unsafe * rotation

        /** Sets the inverting blend: the colour inverts the scene behind it, the alpha is the crosshair's own. */
        fun invertBlending(system: RenderSystem) {
            system.reset(depthTest = false, blending = true, sourceRGB = BlendingFunctions.ONE_MINUS_DESTINATION_COLOR, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_COLOR, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ZERO)
        }

        /** The crosshair in its own colour. */
        fun plainBlending(system: RenderSystem) {
            system.reset(depthTest = false, blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ZERO)
        }

        override fun build(guiRenderer: GUIRenderer): CrosshairHUDElement {
            return CrosshairHUDElement(guiRenderer)
        }
    }
}
