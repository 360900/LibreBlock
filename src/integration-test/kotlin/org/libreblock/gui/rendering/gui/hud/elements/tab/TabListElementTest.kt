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


package org.libreblock.gui.rendering.gui.hud.elements.tab

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.scoreboard.ScoreboardScore
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.gui.hud.HudSprites
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkins
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.CreateObjectiveS2CP.ObjectiveUnits
import org.libreblock.protocol.packets.s2c.play.tab.TabListRemoveS2CP
import org.libreblock.protocol.packets.s2c.play.tab.TabListS2CP
import org.libreblock.protocol.packets.s2c.play.tab.TabListTextS2CP
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@Test(groups = ["gui", "hud"])
class TabListElementTest {

    private class Sizes : DummyGuiVertexConsumer() {
        val sizes = ArrayList<Vec2f>()

        override fun addChar(start: Vec2f, end: Vec2f, index: Int) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            sizes += Vec2f(endX - startX, endY - startY)
        }
    }

    private class Sizing(sizes: Sizes) : GuiVertexConsumer by sizes {
        override fun ensureSize(primitives: Int) = Unit
    }

    private fun faces(online: Boolean, hosted: Boolean = false, published: Boolean = false): Int {
        val session = createSession()
        session.onlineMode = online
        if (hosted) {
            val manager = SingleplayerManager::class.java.allocate()
            manager::published.forceSet(published)
            SingleplayerSessions.attach(session, manager)
        }
        session.tabList.uuid[UUID(0L, 1L)] = PlayerAdditional("Pebble")
        session.tabList.uuid[UUID(0L, 2L)] = PlayerAdditional("Juniper")
        val gui = GuiRenderTestUtil.create(session)
        val textures = gui.context.textures
        gui.context::queue.forceSet(Queue())
        val skins = SkinManager(textures)
        val assets = MemoryAssetsManager()
        val image = TabListElementTest::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readBytes()
        for (index in 0 until DefaultSkins.SIZE) assets.push(DefaultSkins.texture(index), image)
        session.assets += assets
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic).apply { initialize() })
        textures::skins.forceSet(skins)
        val sizes = Sizes()
        TabListElement(gui).forceRender(Vec2f.EMPTY, Sizing(sizes), null)
        return sizes.sizes.count { it == Vec2f(8.0f, 8.0f) }
    }

    /** Faces are drawn only when the play login reports online mode, whatever the transport. */
    fun `heads follow the online mode of the play login`() {
        assertEquals(faces(true), 4)
        assertEquals(faces(false), 0)
    }

    /** The player's own world is hosted in online mode even when its server process reports offline for an offline account. */
    fun `own world shows faces`() {
        assertEquals(faces(online = false, hosted = true), 4)
        assertEquals(faces(online = true, hosted = true), 4)
    }

    /** The player's own world opened to LAN still shows faces. */
    fun `own lan world shows faces`() {
        assertEquals(faces(online = false, hosted = true, published = true), 4)
        assertEquals(faces(online = true, hosted = true, published = true), 4)
    }

    fun `the list is drawn again only when something in it changed`() {
        val session = createSession()
        val player = PlayerAdditional("Pebble")
        session.tabList.uuid[UUID(0L, 1L)] = player
        val element = TabListElement(GuiRenderTestUtil.create(session))
        fun drawn(): Boolean {
            element.cacheUpToDate = true
            element.drawAsync()
            return !element.cacheUpToDate
        }
        assertEquals(drawn(), true)
        assertEquals(drawn(), false)
        player.ping = 700
        assertEquals(drawn(), true)
        assertEquals(drawn(), false)
        session.tabList.uuid[UUID(0L, 2L)] = PlayerAdditional("Juniper")
        assertEquals(drawn(), true)
        session.tabList.header = TextComponent("hi")
        assertEquals(drawn(), true)
        assertEquals(drawn(), false)
    }

    /** The background of the rows: 8 high, as wide as the slot. */
    private fun TabListElement.rows() = RecordingGuiConsumer().also { forceRender(Vec2f.EMPTY, it, null) }.quads.filter { it.end.y - it.start.y == 8.0f && it.end.x - it.start.x > 10.0f }

    private fun packet(session: PlaySession, actions: Int, vararg entries: Pair<UUID, String>): TabListS2CP {
        val body = "%02x ${varInt(entries.size)} ".format(actions) + entries.joinToString(" ") { (uuid, data) -> "%016x%016x $data".format(uuid.mostSignificantBits, uuid.leastSignificantBits) }
        return PlayPacketTestUtil.read(session, body, ::TabListS2CP)
    }

    private fun join(name: String) = varInt(name.length) + name.toByteArray().joinToString("") { "%02x".format(it) } + " 00 01"

    /** The network thread handles packets between the check for changes and the drawing of the same frame. */
    fun `a change while the list is open shows with the next frame`() {
        val session = createSession()
        val element = TabListElement(GuiRenderTestUtil.create(session, Vec2f(960, 540)))
        fun frame(): Boolean {
            element.cacheUpToDate = true
            element.drawAsync()
            return !element.cacheUpToDate
        }
        fun uuid(id: Int) = UUID(0L, id.toLong())
        packet(session, 0x09, uuid(1) to join("Pebble"), uuid(2) to join("Juniper")).handle(session)
        assertTrue(frame())
        packet(session, 0x09, uuid(3) to join("MuchLongerPebble")).handle(session)
        val before = element.rows()
        assertEquals(before.size, 2)

        assertTrue(frame())
        val joined = element.rows()
        assertEquals(joined.size, 3)
        assertTrue(joined[0].end.x - joined[0].start.x > before[0].end.x - before[0].start.x)

        PlayPacketTestUtil.read(session, "02 " + listOf(1, 3).joinToString(" ") { "%032x".format(it) }, ::TabListRemoveS2CP).handle(session)
        assertEquals(element.rows().size, 3)
        assertTrue(frame())
        assertEquals(element.rows().size, 1)
        assertFalse(frame())
    }

    /** Each packet lists one half of the players and takes the other half off: any frame shows exactly one of them. */
    fun `packets of another thread neither break nor tear the list`() {
        val session = createSession()
        val players = 40
        fun uuid(id: Int) = UUID(0L, id.toLong())
        val order = (0 until players).toList()
        fun listed(half: Int) = packet(session, 0x48, *order.map { uuid(it) to (if (it % 2 == half) "01 " else "00 ") + varInt(it * (half + 1) % 7) }.toTypedArray())
        val swaps = listOf(listed(1), listed(0))
        packet(session, 0x09, *order.map { uuid(it) to join("Player%02d".format(it)) }.toTypedArray()).handle(session)
        swaps[1].handle(session)
        // unlisted ones come and go
        val others = (100 until 200).toList()
        val add = packet(session, 0x01, *others.map { uuid(it) to join("Other$it").removeSuffix(" 01") }.toTypedArray())
        val remove = PlayPacketTestUtil.read(session, varInt(others.size) + " " + others.joinToString(" ") { "%032x".format(it) }, ::TabListRemoveS2CP)

        val element = TabListElement(GuiRenderTestUtil.create(session, Vec2f(960, 540)))
        val running = AtomicBoolean(true)
        val network = CompletableFuture.runAsync({
            while (running.get()) for (packet in listOf(add, swaps[0], remove, swaps[1])) packet.handle(session)
        }) { Thread(it, "Packets").start() }
        try {
            repeat(3000) {
                element.drawAsync()
                assertEquals(element.rows().size, players / 2)
            }
        } finally {
            running.set(false)
            network.get(30, TimeUnit.SECONDS)
        }
    }

    private fun texts(session: PlaySession, header: String, footer: String) = PlayPacketTestUtil.read(session, "${text(header)} ${text(footer)}", ::TabListTextS2CP)

    private fun TabListElement.frame(): Boolean {
        cacheUpToDate = true
        drawAsync()
        return !cacheUpToDate
    }

    private fun TabListElement.chars() = RecordingGuiConsumer().also { forceRender(Vec2f.EMPTY, it, null) }.chars.map { it.toString() }

    /** Otherwise the frame would show what the check has not seen, and the next one had nothing to compare it with. */
    fun `what changes between the check and the drawing shows with the next frame`() {
        val session = createSession()
        val team = Team("stones")
        session.scoreboard.teams[team.name] = team
        session.scoreboard.join(team, "Pebble")
        session.tabList.uuid[UUID(0L, 1L)] = PlayerAdditional("Pebble", scoreboard = session.scoreboard)
        fun decorate(prefix: String, suffix: String, color: RGBColor) = team.update(TextComponent("stones"), TextComponent(prefix), TextComponent(suffix), color, true, false, NameTagVisibilities.ALWAYS, TeamCollisionRules.ALWAYS)
        val red = RGBColor(0xFF, 0x00, 0x00)
        val blue = RGBColor(0x00, 0x00, 0xFF)
        decorate("[", "]", red)
        texts(session, "a", "b").handle(session)
        val element = TabListElement(GuiRenderTestUtil.create(session, Vec2f(960, 540)))
        assertTrue(element.frame())

        val changes = mapOf(
            "prefix" to { decorate("[[[", "]", red) },
            "suffix" to { decorate("[[[", "]]]", red) },
            "color" to { decorate("[[[", "]]]", blue) },
            "header" to { texts(session, "aaa", "b").handle(session) },
            "footer" to { texts(session, "aaa", "bbb").handle(session) },
        )
        for ((name, change) in changes) {
            assertFalse(element.frame(), name)
            val checked = element.chars()
            assertTrue(checked.isNotEmpty(), name)
            change()
            assertEquals(element.chars(), checked, name)
            assertTrue(element.frame(), name)
            assertNotEquals(element.chars(), checked, name)
        }
    }

    fun `header and footer always come from one packet`() {
        val session = createSession()
        val list = session.tabList
        list.uuid[UUID(0L, 1L)] = PlayerAdditional("Pebble")
        val element = TabListElement(GuiRenderTestUtil.create(session, Vec2f(960, 540)))
        val packets = listOf(texts(session, "aaaa", "bbbb"), texts(session, "a", "b"))
        val seen = ArrayList<List<Any>>()
        list::header.observe(this) { seen += listOf(it.message, list.footer.message, Thread.holdsLock(list)) }
        list::footer.observe(this) { seen += listOf(list.header.message, it.message, Thread.holdsLock(list)) }
        val drawn = packets.map {
            it.handle(session)
            element.drawAsync()
            element.chars().size
        }
        assertEquals(seen, listOf(listOf("aaaa", "bbbb", false), listOf("aaaa", "bbbb", false), listOf("a", "b", false), listOf("a", "b", false)))
        assertNotEquals(drawn[0], drawn[1])

        val running = AtomicBoolean(true)
        val network = CompletableFuture.runAsync({
            while (running.get()) for (packet in packets) packet.handle(session)
        }) { Thread(it, "Packets").start() }
        try {
            repeat(3000) {
                element.drawAsync()
                assertTrue(element.chars().size in drawn)
            }
        } finally {
            running.set(false)
            network.get(30, TimeUnit.SECONDS)
        }
    }

    fun `negative heart scores place containers starting at the rounded up half score`() {
        val session = createSession()
        val player = PlayerAdditional("Pebble", displayName = TextComponent("ff"))
        session.tabList.uuid[UUID(0L, 1L)] = player
        val objective = ScoreboardObjective("health", unit = ObjectiveUnits.HEARTS)
        session.scoreboard.positions[ScoreboardPositions.TAB_LIST] = objective
        session.assets += MemoryAssetsManager().apply {
            push(minecraft("textures/gui/sprites/hud/heart/container.png"), png(9, 9, 0xFFFFFFFF.toInt()))
        }
        val gui = GuiRenderTestUtil.create(session, Vec2f(960, 540))
        HudSprites.register(gui.atlas)
        gui.atlas.load()

        fun containers(score: Int?): List<Vec2f> {
            if (score != null) objective.scores[player.name] = ScoreboardScore(null, score)
            val recording = RecordingGuiConsumer()
            TabListElement(gui).forceRender(Vec2f.EMPTY, recording, null)
            return recording.quads.filter { it.end - it.start == Vec2f(9, 9) }.map { it.start }
        }

        assertEquals(containers(null), emptyList<Vec2f>())
        assertEquals(containers(-1), emptyList<Vec2f>())
        assertEquals(containers(-2), List(11) { Vec2f(424 + 8 * it, 10) })
        assertEquals(containers(-10), List(15) { Vec2f(392 + 8 * it, 10) })
    }

    fun `heart state survives slow frames and is cleared when the list is hidden`() {
        val session = createSession()
        val player = PlayerAdditional("Pebble", displayName = TextComponent("ff"))
        session.tabList.uuid[UUID(0L, 1L)] = player
        val objective = ScoreboardObjective("health", unit = ObjectiveUnits.HEARTS)
        session.scoreboard.positions[ScoreboardPositions.TAB_LIST] = objective
        session.assets += MemoryAssetsManager().apply {
            push(minecraft("textures/gui/sprites/hud/heart/container.png"), png(9, 9, 0xFFFFFFFF.toInt()))
        }
        val gui = GuiRenderTestUtil.create(session, Vec2f(960, 540))
        HudSprites.register(gui.atlas)
        gui.atlas.load()
        val element = TabListElement(gui)
        element.postInit()

        fun hearts() = RecordingGuiConsumer().also { element.forceRender(Vec2f.EMPTY, it, null) }.quads.count { it.end - it.start == Vec2f(9, 9) }
        fun score(score: Int) {
            objective.scores[player.name] = ScoreboardScore(null, score)
        }
        /** Drops the score from 20 to 14 and waits for the first blink, which adds the 10 displayed hearts. */
        fun blink() {
            score(20)
            assertEquals(hearts(), 20)
            score(14)
            assertEquals(hearts(), 17)
            repeat(3) { element.tick() }
            Thread.sleep(150)
            assertEquals(hearts(), 27)
        }

        blink()
        gui.context.input.bindings.onKey(KeyCodes.KEY_TAB, true, null, now())
        assertEquals(hearts(), 17)

        gui.context.input.bindings.onKey(KeyCodes.KEY_TAB, false, null, now())
        blink()
        gui.hudHidden = true
        element.tick()
        gui.hudHidden = false
        assertEquals(hearts(), 17)
    }
}
