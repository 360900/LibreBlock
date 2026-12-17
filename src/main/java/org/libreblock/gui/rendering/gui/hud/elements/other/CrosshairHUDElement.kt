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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.config.profile.profiles.gui.hud.HudC
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.identified.Namespaces.libreblock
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
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class CrosshairHUDElement(guiRenderer: GUIRenderer) : CustomHUDElement(guiRenderer), ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val profile = guiRenderer.environment.profiles.gui
    private val crosshairProfile = profile.hud.crosshair
    private val data = FloatListUtil.direct(64 * 4, false)
    private val index = IntListUtil.direct(64 * 4, false)
    private var mesh: Mesh? = null
    private var reapply = true
    private var state: State? = null

    override fun postInit() {
        crosshairProfile::color.observe(this) { reapply = true }
    }

    override fun draw() {
        val state = state()
        if (state != this.state || reapply || guiRenderer.resolutionUpdate) {
            this.state = state
            apply()
        }
        val mesh = mesh ?: return

        if (state?.crosshair3d == true) {
            guiRenderer.setup()
            mesh.draw()
        } else {
            context.framebuffer.overWorld = ::drawInverted
        }
    }

    /** The inverting blend of ui/hud statement 2b needs the scene as destination, which the transparent gui layer is not. */
    private fun drawInverted() {
        val mesh = mesh ?: return
        invertBlending(context.system)
        guiRenderer.shader.use()
        mesh.draw()
    }

    private fun state(): State? {
        val session = context.requireSession()
        val player = session.player
        if (context.camera.view.view !is FirstPersonView) return null
        val crosshair3d = context.debug.isEnabled(DebugEntries.CROSSHAIR_3D)
        val rotation = session.camera.entity.physics.rotation
        val yaw = if (crosshair3d) rotation.yaw else 0.0f
        val pitch = if (crosshair3d) rotation.pitch else 0.0f
        val target = session.camera.target.target
        if (!crosshair3d && player.gamemode == Gamemodes.SPECTATOR && target !is EntityTarget && (target !is BlockTarget || !BlockOutlineRenderer.spectatorInteractable(session.world.getBlockEntity(target.blockPosition), target.state))) return null
        if (profile.hud.attackIndicator != HudC.AttackIndicators.CROSSHAIR) return State(Indicator.NONE, 0, crosshair3d, yaw, pitch)
        val strength = player.attackStrength(0.0f)
        val entity = (target as? EntityTarget)?.entity as? LivingEntity
        val inRange = target is EntityTarget && session.camera.interactions.attack.inRange(target)
        val indicator = HudSpec.crosshairAttackIndicator(strength, player.attackDelay, entity != null, entity != null && entity.health > 0.0, inRange)
        return State(indicator, if (indicator == Indicator.PROGRESS) HudSpec.crosshairAttackProgress(strength) else 0, crosshair3d, yaw, pitch)
    }

    override fun apply() {
        mesh?.unload()
        this.mesh = null
        this.reapply = false
        val state = state ?: return

        val builder = GuiMeshBuilder(context, guiRenderer.halfSize, this.data, this.index)
        val canvas = HudCanvas(guiRenderer, Vec2f.EMPTY, builder, null)
        if (state.crosshair3d) {
            draw3dCrosshair(canvas, canvas.width / 2.0f, canvas.height / 2.0f, state.yaw, state.pitch)
        } else {
            val color = crosshairProfile.color.rgba().argb
            canvas.sprite("hud/crosshair", HudSpec.crosshairX(canvas.width), HudSpec.crosshairY(canvas.height), CROSSHAIR_SIZE, CROSSHAIR_SIZE, color)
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
        }
        builder.fixIndex()
        this.mesh = builder.bake().apply { load() }
    }

    private fun draw3dCrosshair(canvas: HudCanvas, cx: Float, cy: Float, yaw: Float, pitch: Float) {
        val axes = projectAxes(yaw, pitch, AXIS_LENGTH)
        for (axis in axes) drawLine(canvas, cx, cy, cx + axis.dx, cy + axis.dy, 4.0f, 0xFF000000.toInt())
        for (axis in axes) drawLine(canvas, cx, cy, cx + axis.dx, cy + axis.dy, 2.0f, axis.color)
    }

    private fun drawLine(canvas: HudCanvas, x0: Float, y0: Float, x1: Float, y1: Float, width: Float, color: Int) {
        val dx = x1 - x0
        val dy = y1 - y0
        val length = hypot(dx, dy)
        val half = width / 2.0f
        if (length < 0.001f) {
            canvas.fill(x0 - half, y0 - half, x0 + half, y0 + half, color)
            return
        }
        val nx = -dy / length * half
        val ny = dx / length * half
        canvas.quad(x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny, color)
    }

    override fun unload() {
        mesh?.unload()
        mesh = null
        data.free()
        index.free()
    }

    data class ProjectedAxis(val dx: Float, val dy: Float, val depth: Float, val color: Int)

    private data class State(val indicator: Indicator, val progress: Int, val crosshair3d: Boolean, val yaw: Float, val pitch: Float)


    companion object : HUDBuilder<CrosshairHUDElement> {
        const val CROSSHAIR_SIZE = 15
        private const val AXIS_LENGTH = 10.0f
        const val COLOR_X = 0xFFFF0000.toInt()
        const val COLOR_Y = 0xFF00FF00.toInt()
        const val COLOR_Z = 0xFF7F7FFF.toInt()
        override val identifier = libreblock("crosshair")

        /** Sets the inverting blend: the colour inverts the scene behind it, the alpha is the crosshair's own. */
        fun invertBlending(system: RenderSystem) {
            system.reset(depthTest = false, blending = true, sourceRGB = BlendingFunctions.ONE_MINUS_DESTINATION_COLOR, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_COLOR, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ZERO)
        }

        /** Projects world +X, +Y, +Z axes into screen-space offsets sorted back-to-front (Behavior 8.1). */
        fun projectAxes(yawDegrees: Float, pitchDegrees: Float, length: Float): List<ProjectedAxis> {
            val yaw = Math.toRadians(yawDegrees.toDouble())
            val pitch = Math.toRadians(pitchDegrees.toDouble())
            val sy = sin(yaw)
            val cy = cos(yaw)
            val sp = sin(pitch)
            val cp = cos(pitch)
            val fx = -sy * cp
            val fy = -sp
            val fz = cy * cp
            val rx = -cy
            val rz = -sy
            val ux = -sy * sp
            val uy = cp
            val uz = cy * sp
            fun project(vx: Double, vy: Double, vz: Double, color: Int): ProjectedAxis {
                val right = vx * rx + vz * rz
                val up = vx * ux + vy * uy + vz * uz
                val depth = vx * fx + vy * fy + vz * fz
                return ProjectedAxis((right * length).toFloat(), (-up * length).toFloat(), depth.toFloat(), color)
            }
            return listOf(
                project(1.0, 0.0, 0.0, COLOR_X),
                project(0.0, 1.0, 0.0, COLOR_Y),
                project(0.0, 0.0, 1.0, COLOR_Z),
            ).sortedByDescending { it.depth }
        }

        override fun build(guiRenderer: GUIRenderer): CrosshairHUDElement {
            return CrosshairHUDElement(guiRenderer)
        }
    }
}
