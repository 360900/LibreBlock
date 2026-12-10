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
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.blocks.types.entity.BlockWithEntity
import org.libreblock.config.profile.profiles.gui.hud.HudC
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.CustomHUDElement
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil

class CrosshairHUDElement(guiRenderer: GUIRenderer) : CustomHUDElement(guiRenderer) {
    private val profile = guiRenderer.environment.profiles.gui
    private val crosshairProfile = profile.hud.crosshair
    private val data = FloatListUtil.direct(42 * 4, false)
    private val index = IntListUtil.direct(42 * 4, false)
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

        context.system.reset(blending = true, sourceRGB = BlendingFunctions.ONE_MINUS_DESTINATION_COLOR, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_COLOR)
        guiRenderer.shader.use()
        mesh.draw()
    }

    private fun state(): State? {
        val session = context.requireSession()
        val player = session.player
        if (context.camera.view.view !is FirstPersonView) return null
        val target = session.camera.target.target
        if (player.gamemode == Gamemodes.SPECTATOR && target !is EntityTarget && (target !is BlockTarget || target.state.block !is BlockWithEntity<*>)) return null
        if (profile.hud.attackIndicator != HudC.AttackIndicators.CROSSHAIR) return State(Indicator.NONE, 0)
        val strength = 1.0f
        val entity = (target as? EntityTarget)?.entity as? LivingEntity
        val delay = 20.0 / player.attributes[MinecraftAttributes.ATTACK_SPEED]
        return when {
            entity != null && strength >= 1.0f && delay > 5.0 && entity.health > 0.0 -> State(Indicator.FULL, 0)
            strength < 1.0f -> State(Indicator.PROGRESS, HudSpec.crosshairAttackProgress(strength))
            else -> State(Indicator.NONE, 0)
        }
    }

    override fun apply() {
        mesh?.unload()
        this.mesh = null
        this.reapply = false
        val state = state ?: return

        val builder = GuiMeshBuilder(context, guiRenderer.halfSize, this.data, this.index)
        val canvas = HudCanvas(guiRenderer, Vec2f.EMPTY, builder, null)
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
        builder.fixIndex()
        this.mesh = builder.bake().apply { load() }
    }

    override fun unload() {
        data.free()
        index.free()
    }

    private enum class Indicator { NONE, FULL, PROGRESS }
    private data class State(val indicator: Indicator, val progress: Int)


    companion object : HUDBuilder<CrosshairHUDElement> {
        const val CROSSHAIR_SIZE = 15
        override val identifier = libreblock("crosshair")

        override fun build(guiRenderer: GUIRenderer): CrosshairHUDElement {
            return CrosshairHUDElement(guiRenderer)
        }
    }
}
