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

package org.libreblock.gui.rendering.system.base.texture.skin

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.stream.InputStreamUtil.readAll
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import de.bixilon.kutil.url.URLUtil.toURL
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTexture
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.entities.entities.player.properties.textures.SkinPlayerTexture
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinMetadata
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.text.formatting.color.RGBAColor.Companion.rgba
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*
import kotlin.reflect.full.companionObject

@Test(groups = ["rendering", "textures"]) // TODO: flip skin correctly
class SkinManagerTest {
    val skin = SkinManager::class.java.allocate()
    val readSkin = SkinManager::class.java.getDeclaredMethod("readSkin", ByteArray::class.java).apply { setUnsafeAccessible() }
    val isReallyWide = SkinManager::class.companionObject!!.java.getDeclaredMethod("isReallyWide", TextureBuffer::class.java).apply { setUnsafeAccessible() }


    private fun ByteArray.readSkin(): TextureBuffer {
        return readSkin.invoke(skin, this) as TextureBuffer
    }

    @Test(enabled = false)
    fun `automatically detect and fix legacy skin`() {
        val old = SkinManager::class.java.getResourceAsStream("/skins/7af7c07d1ded61b1d3312685b32e4568ffdda762ec8d808895cc329a93d606e0.png")!!.readAll().readSkin()
        val expected = SkinManager::class.java.getResourceAsStream("/skins/7af7c07d1ded61b1d3312685b32e4568ffdda762ec8d808895cc329a93d606e0_fixed.png")!!.readTexture()

        assertEquals(old.size, Vec2i(64, 64)) // fixed size
        assertEquals(expected.size, Vec2i(64, 64))

        old.data.rewind()
        expected.data.rewind()

        // TextureUtil.dump(File("/home/moritz/test.png"), old.size, old.buffer, true, false)
        assertEquals(old.data, expected.data)
    }

    fun `check if skin is really wide on a slim skin`() {
        val slim = SkinManager::class.java.getResourceAsStream("/skins/5065405b55a729be5a442832b895d4352b3fdcc61c8c57f4b8abad64344194d3.png")!!.readAll().readSkin()
        assertFalse(isReallyWide.invoke(SkinManager, slim) as Boolean)
    }

    fun `check if skin is really wide on a wide skin`() {
        val slim = SkinManager::class.java.getResourceAsStream("/skins/180fce54ab949a1eada68bea6be02633a4c15fd0915f097a93fa6d3ca1e04623.png")!!.readAll().readSkin()
        assertTrue(isReallyWide.invoke(SkinManager, slim) as Boolean)
    }

    fun `profiles cache reuses lookups without the default override`() {
        val previous = SkinManager.DEFAULT_OVERRIDE
        SkinManager.DEFAULT_OVERRIDE = false
        try {
            val context = RenderContext::class.java.allocate()
            context::system.forceSet(DummyRenderSystem(context))
            val textures = DummyTextureManager(context)
            val skins = SkinManager(textures)
            skins::default.forceSet(DefaultSkinProvider(textures.dynamic, MemoryAssetsManager()))
            val uuid = UUID(1L, 2L)
            val first = skins.lookup(uuid, null)
            val second = skins.lookup(uuid, null)
            assertSame(first, second)
            assertTrue(first.isDone)
        } finally {
            SkinManager.DEFAULT_OVERRIDE = previous
        }
    }

    fun `render cache holds dynamic fallback results`() {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        val textures = DummyTextureManager(context)
        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic, MemoryAssetsManager()))
        SkinManager::class.java.getDeclaredField("resolver").apply { isAccessible = true }.set(skins, ProfileResolver(null))
        val profile = org.libreblock.data.entities.entities.player.properties.ResolvableProfile(null, "Tester", emptyList(), dynamic = true)
        val first = skins.lookup(profile, null)
        first.join()
        val second = skins.lookup(profile, null)
        assertSame(first, second)
    }

    fun `load dynamic texture correctly`() {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        val textures = DummyTextureManager(context)

        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic, MemoryAssetsManager()))
        val player = RemotePlayerEntity::class.java.allocate()
        player::session.forceSet(createSession())
        player.session.world.entities.add(null, UUID(1L, 2L), player)
        player::additional.forceSet(PlayerAdditional("name_him"))

        val data = SkinManager::class.java.getResourceAsStream("/skins/5065405b55a729be5a442832b895d4352b3fdcc61c8c57f4b8abad64344194d3.png")!!.readAll()

        val properties = PlayerProperties(PlayerTextures(skin = SkinPlayerTexture("https://skins.example/abcdef".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) }))

        val skin = skins.getSkin(player, properties, async = false)
        assertEquals(skin?.model, SkinModel.SLIM)
        assertEquals(skin?.texture?.state, DynamicTextureState.LOADED)
        val buffer = skin?.texture?.data?.buffer!!
        // assertEquals(buffer.getRGBA(9, 0), 0x0F00FA_FF)
        assertEquals(buffer.getRGBA(9, 0), 0x0D00FA_FF.rgba()) // TODO: wrong? should be the value above
    }

    /** A live player's skin comes from its player list entry, the UUID's default skin while that is missing */
    fun `live player skin comes from the list entry`() {
        val previous = SkinManager.DEFAULT_OVERRIDE
        SkinManager.DEFAULT_OVERRIDE = false
        try {
            val context = RenderContext::class.java.allocate()
            context::system.forceSet(DummyRenderSystem(context))
            val textures = DummyTextureManager(context)
            val skins = SkinManager(textures)
            skins::default.forceSet(DefaultSkinProvider(textures.dynamic, MemoryAssetsManager()))
            val uuid = UUID(3L, 4L)
            val player = RemotePlayerEntity::class.java.allocate()
            player::session.forceSet(createSession())
            player.session.world.entities.add(null, uuid, player)
            val data = SkinManager::class.java.getResourceAsStream("/skins/5065405b55a729be5a442832b895d4352b3fdcc61c8c57f4b8abad64344194d3.png")!!.readAll()
            val properties = PlayerProperties(PlayerTextures(skin = SkinPlayerTexture("https://skins.example/entry".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) }))
            val custom = skins.getSkin(uuid, properties, async = false)!!.texture
            player::additional.forceSet(PlayerAdditional("name_him", properties = properties))

            assertNotSame(skins.getSkin(player, async = false)?.texture, custom)
            assertNotSame(skins.lookup(player, async = false).get()?.texture, custom)
            player.session.tabList.uuid[uuid] = PlayerAdditional("name_him", properties = properties)
            assertSame(skins.getSkin(player, async = false)?.texture, custom)
            assertSame(skins.lookup(player, async = false).get()?.texture, custom)
        } finally {
            SkinManager.DEFAULT_OVERRIDE = previous
        }
    }

    /** The local player's own skin comes from the account while its list entry is missing or has no textures (local worlds, offline-mode servers), and from the entry once it has some */
    fun `local player skin comes from the account properties`() {
        val previous = SkinManager.DEFAULT_OVERRIDE
        SkinManager.DEFAULT_OVERRIDE = false
        try {
            val context = RenderContext::class.java.allocate()
            context::system.forceSet(DummyRenderSystem(context))
            val textures = DummyTextureManager(context, initialSize = 4)
            val skins = SkinManager(textures)
            skins::default.forceSet(DefaultSkinProvider(textures.dynamic, MemoryAssetsManager()))
            val data = SkinManager::class.java.getResourceAsStream("/skins/5065405b55a729be5a442832b895d4352b3fdcc61c8c57f4b8abad64344194d3.png")!!.readAll()
            fun properties(path: String) = PlayerProperties(PlayerTextures(skin = SkinPlayerTexture("https://skins.example/$path".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) }, secure = false))

            val session = createSession()
            val account = OfflineAccount("LocalTester", null)
            val own = properties("account")
            account::properties.forceSet(own)
            session::account.forceSet(account)
            SkinManager::class.java.getDeclaredField("local").apply { isAccessible = true }.set(skins, account.uuid)
            val player = session.player
            val uuid = player.uuid!!
            assertEquals(uuid, account.uuid)
            val accountSkin = skins.getSkin(uuid, own, async = false)!!.texture

            assertSame(skins.getSkin(player, async = false)?.texture, accountSkin)
            assertSame(skins.lookup(player, async = false).get()?.texture, accountSkin)

            session.tabList.uuid[uuid] = PlayerAdditional("LocalTester", properties = PlayerProperties())
            player.forgetListEntry()
            assertSame(skins.getSkin(player, async = false)?.texture, accountSkin)
            assertSame(skins.lookup(player, async = false).get()?.texture, accountSkin)

            val listed = properties("listed")
            session.tabList.uuid[uuid] = PlayerAdditional("LocalTester", properties = listed)
            player.forgetListEntry()
            val listedSkin = skins.getSkin(uuid, listed, async = false)!!.texture
            assertNotSame(listedSkin, accountSkin)
            assertSame(skins.getSkin(player, async = false)?.texture, listedSkin)
            assertSame(skins.lookup(player, async = false).get()?.texture, listedSkin)
        } finally {
            SkinManager.DEFAULT_OVERRIDE = previous
        }
    }

    private fun localSkin(online: Boolean, hosted: Boolean, check: (skins: SkinManager, session: PlaySession, accountSkin: DynamicTexture?, (String) -> PlayerProperties) -> Unit) {
        val previous = SkinManager.DEFAULT_OVERRIDE
        SkinManager.DEFAULT_OVERRIDE = false
        val session = createSession()
        try {
            val context = RenderContext::class.java.allocate()
            context::system.forceSet(DummyRenderSystem(context))
            val textures = DummyTextureManager(context, initialSize = 4)
            val skins = SkinManager(textures)
            skins::default.forceSet(DefaultSkinProvider(textures.dynamic, MemoryAssetsManager()))
            val data = SkinManager::class.java.getResourceAsStream("/skins/5065405b55a729be5a442832b895d4352b3fdcc61c8c57f4b8abad64344194d3.png")!!.readAll()
            fun properties(path: String) = PlayerProperties(PlayerTextures(skin = SkinPlayerTexture("https://skins.example/$path".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) }, secure = false))

            val account = OfflineAccount("LocalTester", null)
            val own = properties("account")
            account::properties.forceSet(own)
            session::account.forceSet(account)
            session.onlineMode = online
            if (hosted) SingleplayerSessions.attach(session, SingleplayerManager::class.java.allocate())
            SkinManager::class.java.getDeclaredField("local").apply { isAccessible = true }.set(skins, account.uuid)
            check(skins, session, skins.getSkin(account.uuid, own, async = false)!!.texture, ::properties)
        } finally {
            SingleplayerSessions.detach(session)
            SkinManager.DEFAULT_OVERRIDE = previous
        }
    }

    /** An online-mode server's list entry decides the local player's skin: without textures it is the UUID's default skin, not the account's */
    fun `local player on an online mode server shows the list entry`() = localSkin(online = true, hosted = false) { skins, session, accountSkin, properties ->
        val player = session.player
        val uuid = player.uuid!!
        val defaultSkin = skins.default[uuid]?.texture
        assertNotSame(defaultSkin, accountSkin)

        assertSame(skins.getSkin(player, async = false)?.texture, defaultSkin)
        assertSame(skins.lookup(player, async = false).get()?.texture, defaultSkin)

        session.tabList.uuid[uuid] = PlayerAdditional("LocalTester", properties = PlayerProperties())
        player.forgetListEntry()
        assertNotSame(skins.getSkin(player, async = false)?.texture, accountSkin)
        assertSame(skins.getSkin(player, async = false)?.texture, defaultSkin)
        assertSame(skins.lookup(player, async = false).get()?.texture, defaultSkin)

        val listed = properties("listed")
        session.tabList.uuid[uuid] = PlayerAdditional("LocalTester", properties = listed)
        player.forgetListEntry()
        val listedSkin = skins.getSkin(uuid, listed, async = false)!!.texture
        assertSame(skins.getSkin(player, async = false)?.texture, listedSkin)
        assertSame(skins.lookup(player, async = false).get()?.texture, listedSkin)
    }

    /** A local world keeps the account fallback even when it reports online mode */
    fun `local player on an online mode local world falls back to the account`() = localSkin(online = true, hosted = true) { skins, session, accountSkin, _ ->
        val player = session.player
        val uuid = player.uuid!!
        assertSame(skins.getSkin(player, async = false)?.texture, accountSkin)

        session.tabList.uuid[uuid] = PlayerAdditional("LocalTester", properties = PlayerProperties())
        player.forgetListEntry()
        assertSame(skins.getSkin(player, async = false)?.texture, accountSkin)
        assertSame(skins.lookup(player, async = false).get()?.texture, accountSkin)
    }

    /** An offline-mode server's entry without textures falls back to the account */
    fun `local player on an offline mode server falls back to the account`() = localSkin(online = false, hosted = false) { skins, session, accountSkin, _ ->
        val player = session.player
        val uuid = player.uuid!!
        session.tabList.uuid[uuid] = PlayerAdditional("LocalTester", properties = PlayerProperties())
        player.forgetListEntry()
        assertSame(skins.getSkin(player, async = false)?.texture, accountSkin)
        assertSame(skins.lookup(player, async = false).get()?.texture, accountSkin)
    }

    fun `downloaded avatar textures are single level nearest repeat`() {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        val textures = DummyTextureManager(context, mipmaps = 4, initialSize = 8)
        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic, MemoryAssetsManager()))
        val data = SkinManager::class.java.getResourceAsStream("/skins/5065405b55a729be5a442832b895d4352b3fdcc61c8c57f4b8abad64344194d3.png")!!.readAll()
        fun texture(path: String) = PlayerTexture("https://skins.example/$path".toURL()).apply { this::data.forceSet(data) }
        val properties = PlayerProperties(PlayerTextures(
            skin = SkinPlayerTexture("https://skins.example/skin".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) },
            cape = texture("cape"),
            elytra = texture("elytra"),
        ))
        val skin = skins.getSkin(UUID(1L, 2L), properties, async = false)!!
        for (texture in listOfNotNull(skin.texture, skin.cape, skin.elytra)) {
            assertEquals(texture.data!!.collect().size, 1)
            assertEquals(texture.sampler, TextureSampler.STANDALONE)
            assertEquals(texture.shaderId and ShaderTextureIds.HANDLE_MASK, ShaderTextureIds.SINGLE_LEVEL)
        }
    }
}
