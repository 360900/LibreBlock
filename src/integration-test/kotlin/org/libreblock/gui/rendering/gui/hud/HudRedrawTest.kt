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

package org.libreblock.gui.rendering.gui.hud

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.camera.target.targets.GenericTarget
import org.libreblock.data.bossbar.Bossbar
import org.libreblock.data.bossbar.BossbarColors
import org.libreblock.data.bossbar.BossbarFlags
import org.libreblock.data.bossbar.BossbarNotches
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.scoreboard.ScoreboardScore
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.KeybindContents
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.container.PlayerInventoryScreen
import org.libreblock.gui.rendering.gui.hud.elements.bossbar.BossbarLayout
import org.libreblock.gui.rendering.gui.hud.elements.effects.EffectsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugChartsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.scoreboard.ScoreboardSideElement
import org.libreblock.gui.rendering.gui.hud.elements.wawla.WawlaHUDElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RedrawProbe
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.input.interaction.breaking.BreakHandler
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.FixedFormat
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

/** HUD elements keep their drawing: each thing they show has to end it, one change at a time, and nothing else may. */
@Test(groups = ["gui", "hud"])
class HudRedrawTest {
    private fun gui(session: PlaySession): GUIRenderer = GuiRenderTestUtil.create(session).apply { context.font = GuiRenderTestUtil.font() }

    private fun probe(session: PlaySession, element: (GUIRenderer) -> Element) = RedrawProbe(element(gui(session))).apply { settle() }

    private fun keybind(session: PlaySession) = ChatComponent.of(mapOf("keybind" to "key.jump"), session.language)

    /** A text that names a key follows it although the text stays the same object. */
    private fun withKey(test: ((String) -> Unit) -> Unit) {
        val resolver = KeybindContents.resolver
        try {
            var bound = "A"
            KeybindContents.resolver = { bound }
            test { bound = it }
        } finally {
            KeybindContents.resolver = resolver
        }
    }

    fun `boss bars`() = withKey { bind ->
        val session = createSession()
        val probe = probe(session, ::BossbarLayout)
        val bars = session.bossbarManager.bossbars
        val bar = Bossbar(TextComponent("Bar"), 0.5f, BossbarColors.PINK, BossbarNotches.NO_NOTCHES, BossbarFlags(0))
        val id = UUID(0L, 1L)
        probe.redraws("a new bar") { bars[id] = bar }
        probe.redraws("its title") { bar.title = TextComponent("Other") }
        probe.redraws("the colour of its title") { bar.title = TextComponent("Other").color(ChatColors.RED) }
        probe.redraws("the style of its title") { bar.title = TextComponent("Other").color(ChatColors.RED).bold() }
        probe.redraws("a key in its title") { bar.title = keybind(session) }
        probe.redraws("that key bound anew") { bind("Space") }
        probe.redraws("its colour") { bar.color = BossbarColors.GREEN }
        probe.redraws("its notches") { bar.notches = BossbarNotches.NOTCHES_12 }
        probe.redraws("a second bar") { bars[UUID(0L, 2L)] = Bossbar(TextComponent("Second"), flags = BossbarFlags(0)) }
        probe.redraws("the first bar gone") { bars -= id }

        val moving = Bossbar(progress = 0.1f, flags = BossbarFlags(0))
        probe.redraws("a bar that moves") { bars[id] = moving }
        moving.progress = 1.0f
        assertTrue((0 until 1000).any { Thread.sleep(2L); probe.frame() }, "the progress shows")
        val end = System.nanoTime() + 60_000_000_000L
        while ((0 until 30).any { Thread.sleep(5L); probe.frame() }) assertTrue(System.nanoTime() < end, "the bar comes to rest")
        probe.redrawsForEnvironment()
    }

    fun `status effects`() {
        val session = createSession()
        val effects = session.player.effects
        val probe = probe(session, ::EffectsElement)
        val speed = StatusEffectInstance(MovementEffect.Speed, 0, 32_200.ticks)
        val jump = StatusEffectInstance(MovementEffect.JumpBoost, 0, 32_148.ticks)
        probe.redraws("an effect") { effects += speed }
        probe.redraws("another effect") { effects += jump }
        for (effect in effects.values()) effect.tick()
        assertTrue(probe.frame(), "the order changes once an effect is short enough to be ordered by its time")
        repeat(20) {
            for (effect in effects.values()) effect.tick()
            assertFalse(probe.frame(), "the time alone does not show")
        }
        probe.redraws("an effect that blinks") { effects += StatusEffectInstance(MovementEffect.JumpBoost, 0, 200.ticks) }
        probe.redraws("its next blink") { effects[MovementEffect.JumpBoost]!!.tick() }
        probe.redraws("an ambient effect") { effects += StatusEffectInstance(MovementEffect.Speed, 0, 32_000.ticks, ambient = true) }
        probe.redraws("a hidden icon") { effects += StatusEffectInstance(MovementEffect.Speed, 0, 32_000.ticks, showIcon = false) }
        probe.redraws("an effect that ends") { effects -= MovementEffect.JumpBoost }
        probe.redrawsForEnvironment()
    }

    fun `status effects make room for a container that shows them`() {
        val session = createSession()
        session.player.effects += StatusEffectInstance(MovementEffect.Speed, 0, 1000.ticks)
        val gui = gui(session)
        val probe = RedrawProbe(EffectsElement(gui)).apply { settle() }
        val screen = LayoutedGUIElement(PlayerInventoryScreen(gui, session.player.items.inventory))
        probe.redraws("the inventory") { gui.gui.elementOrder.add(0, screen) }
        probe.redraws("the inventory closed") { gui.gui.elementOrder.clear() }
    }

    fun `the scoreboard`() = withKey { bind ->
        val session = createSession()
        val board = session.scoreboard
        val chat = session.profiles.gui.chat
        val probe = probe(session, ::ScoreboardSideElement)
        val objective = ScoreboardObjective("obj")
        probe.redraws("an objective") { board.positions[ScoreboardPositions.SIDEBAR] = objective }
        probe.redraws("its title") { objective.displayName = TextComponent("Title") }
        probe.redraws("the colour of its title") { objective.displayName = TextComponent("Title").color(ChatColors.RED) }
        probe.redraws("the style of its title") { objective.displayName = TextComponent("Title").color(ChatColors.RED).italic() }
        probe.redraws("a key in its title") { objective.displayName = keybind(session) }
        probe.redraws("that key bound anew") { bind("Space") }
        val score = ScoreboardScore(null, 3)
        probe.redraws("a line") { objective.scores["Pebble"] = score }
        probe.redraws("its number") { score.value = 4 }
        probe.redraws("its text") { score.display = TextComponent("line") }
        probe.redraws("the colour of its text") { score.display = TextComponent("line").color(ChatColors.GREEN) }
        probe.redraws("a title without a key") { objective.displayName = TextComponent("Title") }
        probe.redraws("the text of a key in place of its number") { score.format = FixedFormat(keybind(session)) }
        probe.redraws("that key bound anew") { bind("Tab") }
        probe.redraws("its own number format gone") { score.format = null }
        probe.redraws("the format of all numbers") { objective.format = FixedFormat(TextComponent("n")) }
        probe.redraws("the display text gone") { score.display = null }

        val team = Team("team")
        board.teams[team.name] = team
        probe.redraws("a team with a prefix") { team.formatting = team.formatting.copy(prefix = TextComponent("+")); board.join(team, "Pebble") }
        probe.redraws("another prefix") { team.formatting = team.formatting.copy(prefix = TextComponent("++")) }
        probe.redraws("a suffix") { team.formatting = team.formatting.copy(suffix = TextComponent("-")) }
        probe.redraws("the team colour") { team.formatting = team.formatting.copy(color = ChatColors.BLUE.rgb()) }
        probe.redraws("the team left") { board.leave(team, "Pebble") }

        probe.redraws("a second line") { objective.scores["Juniper"] = ScoreboardScore(null, 9) }
        probe.redraws("the first line gone") { objective.scores -= "Pebble" }
        val (only, opacity) = chat.backgroundForChatOnly to chat.textBackgroundOpacity
        try {
            chat.backgroundForChatOnly = false
            probe.frame()
            probe.redraws("the text background") { chat.textBackgroundOpacity = if (opacity == 0.25f) 0.75f else 0.25f }
        } finally {
            chat.backgroundForChatOnly = only
            chat.textBackgroundOpacity = opacity
        }
        probe.frame()
        probe.redrawsForEnvironment()
        probe.redraws("another objective") { board.positions[ScoreboardPositions.SIDEBAR] = ScoreboardObjective("other") }
        probe.redraws("no objective") { board.positions -= ScoreboardPositions.SIDEBAR }
    }

    private fun PlaySession.look(target: GenericTarget?) = camera.target::target.forceSet(DataObserver(target))

    private fun PlaySession.block(name: String, distance: Double = 1.0) = BlockTarget(Vec3d(0.0, 0.0, 0.0), distance, Directions.UP, registries.block[minecraft(name)]!!.states.default, null, POSITION)

    fun `the look-at box at a block`() {
        val session = createSession(1)
        val profile = session.profiles.gui.hud.wawla
        val probe = probe(session, ::WawlaHUDElement)
        probe.redraws("a block") { session.look(session.block("stone")) }
        session.look(session.block("stone", 1.5))
        assertFalse(probe.frame(), "the same block from elsewhere")
        probe.redraws("another block") { session.look(session.block("dirt")) }
        try {
            probe.redraws("the identifier") { profile.identifier = true }
            probe.redraws("no blocks") { profile.block.enabled = false }
            probe.redraws("blocks again") { profile.block.enabled = true }
            probe.redraws("a block out of reach") { session.look(session.block("dirt", 100.0)) }
            probe.redraws("no limit") { profile.limitReach = false }
        } finally {
            profile.identifier = false
            profile.block.enabled = true
            profile.limitReach = true
        }
        session.look(session.block("stone"))
        probe.settle("the settings")

        val breaking = session.camera.interactions.breaking
        session.world[POSITION] = session.registries.block[minecraft("dirt")]!!.states.default
        probe.redraws("breaking it") { breaking.set("position", POSITION.raw); breaking.set("destroying", true) }
        probe.redraws("the progress") { breaking.set("progress", 0.5f) }
        probe.redraws("a better tool") { session.player.items.inventory.setItem(36 + session.player.items.hotbar, ItemStack(session.registries.item[minecraft("stone")]!!, components = FAST_TOOL)) }
        probe.redraws("breaking it no more") { breaking.set("destroying", false) }
        probe.redrawsForEnvironment()
        probe.redraws("nothing to look at") { session.look(null) }
    }

    fun `the look-at box at an entity`() {
        val session = createSession(1)
        val profile = session.profiles.gui.hud.wawla
        fun pig() = Pig.build(session, EntityRendererTestUtil.PIG, EntityData(session), Vec3d(1.0, 1.0, 1.0), EntityRotation.EMPTY, UUID(1L, 1L))!!
        val pig = pig()
        fun look() = session.look(EntityTarget(Vec3d.EMPTY, 1.0, Directions.UP, pig))
        val probe = probe(session, ::WawlaHUDElement)
        probe.redraws("an entity") { look() }
        look()
        assertFalse(probe.frame(), "the same entity in the next frame")
        probe.redraws("its health") { pig.data[LivingEntity.HEALTH_DATA] = 0.5f }
        probe.redraws("its largest health") { pig.attributes.getOrCreate(MinecraftAttributes.MAX_HEALTH).base = 40.0 }
        probe.redraws("its name") { pig.data[Entity.CUSTOM_NAME_DATA] = TextComponent("Pebble") }
        probe.redraws("the colour of its name") { pig.data[Entity.CUSTOM_NAME_DATA] = TextComponent("Pebble").color(ChatColors.RED) }
        try {
            profile.entity.hand = true
            probe.redraws("what it holds") { pig.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(session.registries.item[minecraft("stone")]!!, 2) }
            probe.redraws("no hand") { profile.entity.hand = false }
            probe.redraws("no health") { profile.entity.health = false }
            probe.redraws("no entities") { profile.entity.enabled = false }
        } finally {
            profile.entity.hand = false
            profile.entity.health = true
            profile.entity.enabled = true
        }
    }

    /** The charts have a new sample in every frame, so they are drawn again as long as they show, and once more to clear them. */
    fun `the debug charts`() {
        val session = createSession()
        val gui = gui(session)
        val debug = DebugEntryOptions()
        gui.context::debug.forceSet(debug)
        gui.context.profilerSnapshot = emptyMap()
        val charts = DebugChartsElement(gui)
        val probe = RedrawProbe(charts).apply { settle() }
        for (chart in HudSpec.Chart.entries) {
            charts.toggles.press(chart, true)
            assertFalse(probe.frame(), "$chart without the overlay")
            debug.overlayVisible = true
            repeat(3) { assertTrue(probe.frame(), "$chart shows") }
            debug.overlayVisible = false
            assertTrue(probe.frame(), "$chart is cleared")
            assertFalse(probe.frame(), "$chart is gone")
            debug.overlayVisible = true
            probe.frame()
            charts.toggles.press(chart, true)
            assertTrue(probe.frame(), "$chart turned off")
            assertFalse(probe.frame(), "$chart stays off")
            debug.overlayVisible = false
        }
    }

    private companion object {
        val POSITION = BlockPosition(1, 2, 3)
        val FAST_TOOL = ItemComponents(mapOf(InteractionComponents.TOOL to mapOf("rules" to emptyList<Any>(), "default_mining_speed" to 8.0f)))

        fun BreakHandler.set(field: String, value: Any) = BreakHandler::class.java.getDeclaredField(field).apply { isAccessible = true }.set(this, value)
    }
}
