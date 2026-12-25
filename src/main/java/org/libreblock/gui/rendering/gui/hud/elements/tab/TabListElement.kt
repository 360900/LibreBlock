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

package org.libreblock.gui.rendering.gui.hud.elements.tab

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.rendering.entities.easteregg.EntityEasterEggs
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.DrawnState
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.Initializable
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.CreateObjectiveS2CP
import java.util.UUID

/** The player list (spec ui/hud statements 52 to 57). */
class TabListElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable, Initializable {
    private val session = context.requireSession()
    private val heads: MutableMap<UUID, Pair<DynamicImageElement, DynamicImageElement>> = HashMap()
    private val hearts: MutableMap<UUID, HudSpec.TabHearts> = HashMap()
    private var tick = 0L

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    private val drawn = DrawnState()

    override fun drawAsync() {
        val drawn = drawn.begin()
        val objective = session.scoreboard.positions[ScoreboardPositions.TAB_LIST]
        drawn.add(online)
        drawn.text(session.tabList.header)
        drawn.text(session.tabList.footer)
        drawn.add(cellColor())
        drawn.add(objective)
        drawn.add(objective?.unit)
        drawn.format(objective?.format)
        if (objective?.unit == CreateObjectiveS2CP.ObjectiveUnits.HEARTS) drawn.add(tick) // hearts blink
        for ((uuid, player) in session.tabList.uuid) {
            drawn.add(player.listed)
            if (!player.listed) continue
            drawn.add(player)
            drawn.add(player.name)
            drawn.text(player.displayName)
            drawn.add(player.ping)
            drawn.add(player.gamemode)
            drawn.add(player.listPriority)
            drawn.add(player.hat)
            val formatting = player.team?.formatting
            drawn.add(player.team?.name)
            drawn.text(formatting?.prefix)
            drawn.text(formatting?.suffix)
            drawn.add(formatting?.color?.rgb ?: -1)
            if (online) {
                val texture = context.textures.skins.getSkin(uuid, player.properties)?.texture
                drawn.add(texture)
                drawn.add(texture?.state)
                drawn.add(flipped(uuid, player))
            }
            val score = objective?.scores?.get(player.name) ?: continue
            drawn.add(score.value)
            drawn.format(score.format)
        }
        if (drawn.changed()) cacheUpToDate = false
    }

    override fun postInit() {
        context.input.bindings.register(ENABLE_KEY_BINDING_NAME, ENABLE_KEY_BINDING) {
            hearts.clear()
            if (it) narrate()
        }
    }

    private fun narrate() {
        val names = session.tabList.uuid.values.joinToString(", ") { it.name }
        context.narrator.say(NarratorChannels.SYSTEM_NOW, session.language.forceTranslate(NARRATION, names).plain)
    }

    override fun tick() {
        tick++
        if (guiRenderer.hudHidden) hearts.clear()
    }

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    /**
     * Online mode as the play login reports it. A world hosted inside the game always runs in online mode, published or not,
     * but LibreBlock's hosted world follows the account, so it reports offline for an offline account; count it as online.
     */
    private val online get() = session.onlineMode || SingleplayerSessions.manager(session) != null

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val players = session.tabList.uuid.entries.filter { it.value.listed }
            .map { Pair(it, it.value.team?.name ?: "") } // read once: a team change while sorting would break the order
            .sortedWith(compareByDescending<Pair<Map.Entry<UUID, PlayerAdditional>, String>> { it.first.value.listPriority }
                .thenBy { it.first.value.gamemode == Gamemodes.SPECTATOR }
                .thenBy { it.second }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.value.name })
            .take(MAX_ENTRIES)
            .map { it.first }
        hearts.keys.retainAll(players.map { it.key }.toSet())
        val objective = session.scoreboard.positions[ScoreboardPositions.TAB_LIST]
        if (HudSpec.tabListHidden(SingleplayerSessions.manager(session) != null, players.size, objective != null)) return hearts.clear()
        val heartsObjective = objective?.unit == CreateObjectiveS2CP.ObjectiveUnits.HEARTS
        val names = players.map { it.value.tabDisplayName }
        val maxName = names.maxOfOrNull { canvas.width(it) } ?: 0
        val space = canvas.width(TextComponent(" "))
        val scoreTexts = players.map { player -> objective?.scores?.get(player.value.name)?.let { HudSpec.scoreText(it.value, it.format, objective.format, HudSpec.TAB_LIST_FORMAT) } }
        val scoreWidth = when {
            objective == null -> 0
            heartsObjective -> 90
            else -> scoreTexts.maxOfOrNull { text -> text?.let { canvas.width(it) }?.takeIf { it > 0 }?.plus(space) ?: 0 } ?: 0
        }
        val (columns, rows) = HudSpec.tabColumns(players.size)
        val head = if (online) 9 else 0
        val slot = HudSpec.tabSlotWidth(columns, head, maxName.toFloat(), scoreWidth.toFloat(), canvas.width).toInt()
        val left = canvas.width / 2 - (slot * columns + (columns - 1) * 5) / 2
        var top = 10

        val split = canvas.width - 50
        val header = lines(session.tabList.header, split)
        val footer = lines(session.tabList.footer, split)
        val maxWidth = (header + footer).maxOfOrNull { canvas.width(it) }?.let { maxOf(it, slot * columns + (columns - 1) * 5) } ?: (slot * columns + (columns - 1) * 5)
        val half = maxWidth / 2
        val centre = canvas.width / 2
        if (header.isNotEmpty()) {
            canvas.fill(centre - half - 1, top - 1, centre + half + 1, top + header.size * 9, BACKGROUND)
            for (line in header) {
                canvas.text(line, centre - canvas.width(line) / 2, top, wrap = false)
                top += 9
            }
            top++
        }
        canvas.fill(centre - half - 1, top - 1, centre + half + 1, top + rows * 9, BACKGROUND)
        val cell = cellColor()
        for ((index, entry) in players.withIndex()) {
            val (uuid, player) = entry
            val originalX = left + index / rows * slot + index / rows * 5
            val y = top + index % rows * 9
            var x = originalX
            canvas.fill(x, y, x + slot, y + 8, cell)
            if (online) {
                val (face, hat) = heads.getOrPut(uuid) { head() }
                update(face, hat, uuid, player)
                face.render(offset + Vec2f(x, y), consumer, options)
                if (player.hat) hat.render(offset + Vec2f(x, y), consumer, options)
                x += 9
            }
            val spectator = player.gamemode == Gamemodes.SPECTATOR
            canvas.text(if (spectator) names[index].copy().italic() else names[index], x, y, if (spectator) SPECTATOR else HudCanvas.WHITE, wrap = false)
            if (objective != null && !spectator && scoreWidth > 5) {
                val areaLeft = x + maxName + 1
                val areaRight = areaLeft + scoreWidth
                if (heartsObjective) {
                    drawHearts(canvas, uuid, objective.scores[player.name]?.value ?: 0, areaLeft, areaRight, y)
                } else {
                    scoreTexts[index]?.let { canvas.text(it, areaRight - canvas.width(it), y, wrap = false) }
                }
            }
            canvas.sprite("icon/" + HudSpec.tabPingSprite(player.ping), originalX + slot - 11, y, 10, 8)
        }
        if (footer.isEmpty()) return
        top += rows * 9 + 1
        canvas.fill(centre - half - 1, top - 1, centre + half + 1, top + footer.size * 9, BACKGROUND)
        for (line in footer) {
            canvas.text(line, centre - canvas.width(line) / 2, top, wrap = false)
            top += 9
        }
    }

    private fun drawHearts(canvas: HudCanvas, uuid: UUID, score: Int, areaLeft: Int, areaRight: Int, y: Int) {
        val state = hearts.getOrPut(uuid) { HudSpec.TabHearts(score, tick) }
        state.update(score, tick)
        val displayed = state.displayed
        val full = Math.ceilDiv(maxOf(score, displayed), 2)
        if (full == 0) return
        val toDraw = maxOf(score, maxOf(displayed, 20)) / 2
        val width = HudSpec.tabHeartWidth(areaRight - areaLeft, toDraw)
        if (width <= 3) {
            val half = HudSpec.tabHalfScore(score)
            var text = session.language.forceTranslate(HP, data = arrayOf(half))
            if (canvas.width(text) > areaRight - areaLeft) text = TextComponent(half)
            canvas.text(text, (areaLeft + areaRight - canvas.width(text)) / 2, y, HudSpec.tabHeartColor(score), wrap = false)
            return
        }
        val blinking = state.blinking(tick)
        val container = if (blinking) "hud/heart/container_blinking" else "hud/heart/container"
        for (index in full until toDraw) canvas.sprite(container, areaLeft + index * width, y, 9, 9)
        for (index in 0 until full) {
            val x = areaLeft + index * width
            canvas.sprite(container, x, y, 9, 9)
            if (blinking) {
                if (index * 2 + 1 < displayed) canvas.sprite("hud/heart/full_blinking", x, y, 9, 9)
                if (index * 2 + 1 == displayed) canvas.sprite("hud/heart/half_blinking", x, y, 9, 9)
            }
            val absorbing = if (index >= 10) "absorbing_" else ""
            val suffix = if (index >= 10) "_blinking" else ""
            if (index * 2 + 1 < score) canvas.sprite("hud/heart/${absorbing}full$suffix", x, y, 9, 9)
            if (index * 2 + 1 == score) canvas.sprite("hud/heart/${absorbing}half$suffix", x, y, 9, 9)
        }
    }

    private fun head(): Pair<DynamicImageElement, DynamicImageElement> {
        val face = DynamicImageElement(guiRenderer, null, uvStart = FACE_START, uvEnd = FACE_END, size = Vec2f(8, 8))
        val hat = DynamicImageElement(guiRenderer, null, uvStart = HAT_START, uvEnd = HAT_END, size = Vec2f(8, 8))
        return Pair(face, hat)
    }

    private fun update(face: DynamicImageElement, hat: DynamicImageElement, uuid: UUID, player: PlayerAdditional) {
        val texture = context.textures.skins.getSkin(uuid, player.properties)?.texture
        if (face.texture !== texture) {
            face.texture = texture
            hat.texture = texture
        }
        val flipped = flipped(uuid, player)
        face.flip(FACE_START, FACE_END, flipped)
        hat.flip(HAT_START, HAT_END, flipped)
    }

    private fun flipped(uuid: UUID, player: PlayerAdditional) = EntityEasterEggs.isFlipName(player.name) && session.world.entities[uuid] is PlayerEntity

    private fun DynamicImageElement.flip(start: Vec2f, end: Vec2f, flipped: Boolean) {
        val uvStart = if (flipped) Vec2f(start.x, end.y) else start
        val uvEnd = if (flipped) Vec2f(end.x, start.y) else end
        if (this.uvStart != uvStart) this.uvStart = uvStart
        if (this.uvEnd != uvEnd) this.uvEnd = uvEnd
    }

    /** Header and footer lines split at GUI width minus 50 (statements 54 and 57), keeping their styles. */
    private fun lines(text: ChatComponent, width: Int): List<ChatComponent> {
        if (text.message.isEmpty()) return emptyList()
        return TextLayout.split(text, width.toFloat(), context.font).map { it.text }
    }

    private fun cellColor(): Int {
        val chat = guiRenderer.environment.profiles.gui.chat
        return if (chat.backgroundForChatOnly) CELL else HudSpec.background(false, chat.textBackgroundOpacity, 0.0f)
    }

    companion object : HUDBuilder<LayoutedGUIElement<TabListElement>> {
        private const val MAX_ENTRIES = 80
        private const val BACKGROUND = 0x80000000.toInt()
        private const val CELL = 0x20FFFFFF
        private const val SPECTATOR = 0x90FFFFFF.toInt()
        private val HP = minecraft("multiplayer.player.list.hp")
        private val NARRATION = minecraft("multiplayer.player.list.narration")
        private val FACE_START = Vec2f(8.0f / 64, 8.0f / 64)
        private val FACE_END = Vec2f(16.0f / 64, 16.0f / 64)
        private val HAT_START = Vec2f(40.0f / 64, 8.0f / 64)
        private val HAT_END = Vec2f(48.0f / 64, 16.0f / 64)
        override val identifier = libreblock("tab_list")
        override val ENABLE_KEY_BINDING_NAME = libreblock("enable_tab_list")
        override val ENABLE_KEY_BINDING: KeyBinding = KeyBinding(
            KeyActions.CHANGE to setOf(KeyCodes.KEY_TAB),
        )

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<TabListElement> {
            return LayoutedGUIElement(TabListElement(guiRenderer)).apply { enabled = false }
        }
    }
}
