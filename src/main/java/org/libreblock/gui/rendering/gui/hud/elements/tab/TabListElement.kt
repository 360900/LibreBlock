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
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.rendering.entities.easteregg.EntityEasterEggs
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.TextureHolder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.elements.PlayerFaces
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.DrawnState
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.Initializable
import java.util.UUID

/** The player list (spec ui/hud statements 52 to 57). */
class TabListElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable, Initializable, TextureHolder {
    private val session = context.requireSession()
    private val faces = PlayerFaces(guiRenderer, Vec2f(8, 8))
    private val hearts: MutableMap<UUID, HudSpec.TabHearts> = HashMap()
    private var tick = 0L

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    private val drawn = DrawnState()

    /** The list as this frame shows it, for [drawAsync] and the drawing that follows it on another thread */
    @Volatile
    private var snapshot: TabListSnapshot? = null

    override fun drawAsync() {
        val snapshot = TabListSnapshot.of(session).also { this.snapshot = it }
        val drawn = drawn.begin()
        val rows = snapshot.rows
        drawn.add(rows != null)
        val objective = snapshot.objective
        drawn.add(online)
        drawn.text(snapshot.header)
        drawn.text(snapshot.footer)
        drawn.add(cellColor())
        drawn.add(objective?.source)
        drawn.add(objective?.unit)
        drawn.format(objective?.format)
        if (objective?.hearts == true) drawn.add(tick) // hearts blink
        for (row in rows ?: emptyList()) {
            val player = row.entry
            drawn.add(player.source)
            drawn.add(player.name)
            drawn.text(player.displayName)
            drawn.add(player.ping)
            drawn.add(player.spectator)
            drawn.add(player.hat)
            val formatting = player.team?.formatting
            drawn.add(player.teamName)
            drawn.text(formatting?.prefix)
            drawn.text(formatting?.suffix)
            drawn.add(formatting?.color?.rgb ?: -1)
            if (online) {
                val texture = context.textures.skins.getSkin(player.uuid, player.properties)?.texture
                drawn.add(texture)
                drawn.add(texture?.state)
                drawn.add(flipped(player))
            }
            val score = row.score ?: continue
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

    override fun releaseTextures() {
        faces.clear()
        drawn.clear()
        snapshot = null
    }

    private fun narrate() {
        val names = session.tabList.exclusive { session.tabList.uuid.values.joinToString(", ") { it.name } }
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
        val snapshot = snapshot ?: TabListSnapshot.of(session)
        val players = snapshot.rows
        val shown = players?.mapTo(HashSet()) { it.entry.uuid } ?: emptySet()
        hearts.keys.retainAll(shown)
        faces.retain(shown)
        if (players == null) return
        val objective = snapshot.objective
        val names = players.map { it.entry.tabName }
        val maxName = names.maxOfOrNull { canvas.width(it) } ?: 0
        val space = canvas.width(TextComponent(" "))
        val scoreTexts = players.map { row -> row.score?.let { HudSpec.scoreText(it.value, it.format, objective?.format, HudSpec.TAB_LIST_FORMAT) } }
        val scoreWidth = when {
            objective == null -> 0
            objective.hearts -> 90
            else -> scoreTexts.maxOfOrNull { text -> text?.let { canvas.width(it) }?.takeIf { it > 0 }?.plus(space) ?: 0 } ?: 0
        }
        val (columns, rows) = HudSpec.tabColumns(players.size)
        val head = if (online) 9 else 0
        val slot = HudSpec.tabSlotWidth(columns, head, maxName.toFloat(), scoreWidth.toFloat(), canvas.width).toInt()
        val left = canvas.width / 2 - (slot * columns + (columns - 1) * 5) / 2
        var top = 10

        val split = canvas.width - 50
        val header = lines(snapshot.header, split)
        val footer = lines(snapshot.footer, split)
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
        for ((index, row) in players.withIndex()) {
            val player = row.entry
            val originalX = left + index / rows * slot + index / rows * 5
            val y = top + index % rows * 9
            var x = originalX
            canvas.fill(x, y, x + slot, y + 8, cell)
            if (online) {
                val avatar = faces[player.uuid, player.properties].apply { flip(flipped(player)) }
                avatar.face.render(offset + Vec2f(x, y), consumer, options)
                if (player.hat) avatar.hat.render(offset + Vec2f(x, y), consumer, options)
                x += 9
            }
            val spectator = player.spectator
            canvas.text(if (spectator) names[index].copy().italic() else names[index], x, y, if (spectator) SPECTATOR else HudCanvas.WHITE, wrap = false)
            if (objective != null && !spectator && scoreWidth > 5) {
                val areaLeft = x + maxName + 1
                val areaRight = areaLeft + scoreWidth
                if (objective.hearts) {
                    drawHearts(canvas, player.uuid, row.score?.value ?: 0, areaLeft, areaRight, y)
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

    private fun flipped(player: TabListSnapshot.Entry) = EntityEasterEggs.isFlipName(player.name) && session.world.entities[player.uuid] is PlayerEntity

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
        private const val BACKGROUND = 0x80000000.toInt()
        private const val CELL = 0x20FFFFFF
        private const val SPECTATOR = 0x90FFFFFF.toInt()
        private val HP = minecraft("multiplayer.player.list.hp")
        private val NARRATION = minecraft("multiplayer.player.list.narration")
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
