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
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkins
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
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
        val image = TabListElementTest::class.java.getResourceAsStream("/skins/5065405b55a729be5a442832b895d4352b3fdcc61c8c57f4b8abad64344194d3.png")!!.readBytes()
        for (index in 0 until DefaultSkins.SIZE) assets.push(DefaultSkins.texture(index), image)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic, assets).apply { initialize() })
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
}
