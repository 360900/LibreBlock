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
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.scoreboard.ScoreboardScore
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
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
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.CreateObjectiveS2CP.ObjectiveUnits
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.util.UUID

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
