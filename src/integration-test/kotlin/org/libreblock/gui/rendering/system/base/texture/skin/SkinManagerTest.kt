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
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.stream.InputStreamUtil.readAll
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import de.bixilon.kutil.url.URLUtil.toURL
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTexture
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.entities.entities.player.properties.textures.SkinPlayerTexture
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinMetadata
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBAColor.Companion.rgba
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.ProfileSkins
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkins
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
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.reflect.full.companionObject
import kotlin.time.Duration.Companion.minutes

@Test(groups = ["rendering", "textures"]) // TODO: flip skin correctly
class SkinManagerTest {
    val skin = SkinManager::class.java.allocate()
    val readSkin = SkinManager::class.java.getDeclaredMethod("readSkin", ByteArray::class.java).apply { setUnsafeAccessible() }
    val isReallyWide = SkinManager::class.companionObject!!.java.getDeclaredMethod("isReallyWide", TextureBuffer::class.java).apply { setUnsafeAccessible() }
    private val playerProfile = PlayerEntity::class.java.getDeclaredField("profile").apply { setUnsafeAccessible() }


    private fun ByteArray.readSkin(): TextureBuffer {
        return readSkin.invoke(skin, this) as TextureBuffer
    }

    fun `automatically detect and fix legacy skin`() {
        val old = SkinManager::class.java.getResourceAsStream("/skins/cf1c6e60de960d052521889ef26b2838d14c026302e56009aae0057a95ed3257.png")!!.readAll().readSkin()
        val expected = SkinManager::class.java.getResourceAsStream("/skins/cf1c6e60de960d052521889ef26b2838d14c026302e56009aae0057a95ed3257_fixed.png")!!.readTexture()

        assertEquals(old.size, Vec2i(64, 64)) // fixed size
        assertEquals(expected.size, Vec2i(64, 64))

        old.data.rewind()
        expected.data.rewind()

        // TextureUtil.dump(File("/home/moritz/test.png"), old.size, old.buffer, true, false)
        assertEquals(old.data, expected.data)
    }

    fun `check if skin is really wide on a slim skin`() {
        val slim = SkinManager::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readAll().readSkin()
        assertFalse(isReallyWide.invoke(SkinManager, slim) as Boolean)
    }

    fun `check if skin is really wide on a wide skin`() {
        val wide = SkinManager::class.java.getResourceAsStream("/skins/71b5284b19b6abe4a2fa55bbdb59329d339e0e2e0220b4b4e3fa5153cd0e1f9d.png")!!.readAll().readSkin()
        assertEquals(wide.size, Vec2i(64, 64))
        assertEquals(wide.getRGBA(9, 0), RGBAColor(0xEC, 0xEF, 0xF4)) // hair
        assertEquals(wide.getRGBA(20, 20), RGBAColor(0x6B, 0x3F, 0xA6)) // top
        assertEquals(wide.getRGBA(20, 31), RGBAColor(0xF2, 0xC2, 0x30)) // hem
        assertEquals(wide.getRGBA(50, 16), RGBAColor(0x8A, 0x5A, 0x44)) // left arm, wide column
        assertEquals(wide.getRGBA(42, 48), RGBAColor(0x8A, 0x5A, 0x44)) // right arm, wide column
        assertTrue(isReallyWide.invoke(SkinManager, wide) as Boolean)
    }

    fun `profiles cache reuses lookups without the default override`() {
        val previous = SkinManager.DEFAULT_OVERRIDE
        SkinManager.DEFAULT_OVERRIDE = false
        try {
            val context = RenderContext::class.java.allocate()
            context::system.forceSet(DummyRenderSystem(context))
            val textures = DummyTextureManager(context)
            val skins = SkinManager(textures)
            skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
            val uuid = UUID(1L, 2L)
            val first = skins.lookup(uuid, null)
            val second = skins.lookup(uuid, null)
            assertSame(first, second)
            assertTrue(first.isDone)
        } finally {
            SkinManager.DEFAULT_OVERRIDE = previous
        }
    }

    fun `profiles cache keys on the textures signature`() {
        val previous = SkinManager.DEFAULT_OVERRIDE
        SkinManager.DEFAULT_OVERRIDE = false
        try {
            val context = RenderContext::class.java.allocate()
            context::system.forceSet(DummyRenderSystem(context))
            val textures = DummyTextureManager(context)
            val skins = SkinManager(textures)
            skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
            val data = SkinManager::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readAll()
            val body = SkinPlayerTexture("https://127.0.0.1/signed".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) }
            val uuid = UUID(1L, 2L)
            val unsigned = skins.lookup(uuid, PlayerTextures(skin = body, secure = false, packed = "packed"), async = false)
            val signed = skins.lookup(uuid, PlayerTextures(skin = body, secure = true, packed = "packed", signature = "signature"), async = false)
            assertNotSame(unsigned, signed)
            assertEquals(unsigned.join()?.secure, false)
            assertEquals(signed.join()?.secure, true)
        } finally {
            SkinManager.DEFAULT_OVERRIDE = previous
        }
    }

    fun `static profile textures unpack off the calling thread`() {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        val textures = DummyTextureManager(context)
        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
        var unpacked: Thread? = null
        val property = object : kotlin.collections.AbstractMap<String, Any?>() {
            override val entries get() = mapOf<String, Any?>("name" to PlayerProperties.TEXTURE_PROPERTIES, "value" to "e30=").entries
            override fun get(key: String): Any? {
                if (key == "value") unpacked = Thread.currentThread()
                return super.get(key)
            }
        }
        skins.lookup(ResolvableProfile(UUID(0L, 9L), "Tester", listOf(property)), null).get(10, TimeUnit.SECONDS)
        assertNotNull(unpacked)
        assertNotSame(unpacked, Thread.currentThread())
    }

    fun `render cache holds dynamic fallback results`() {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        val textures = DummyTextureManager(context)
        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
        SkinManager::class.java.getDeclaredField("resolver").apply { isAccessible = true }.set(skins, ProfileResolver(null))
        val profile = ResolvableProfile(null, "Tester", emptyList(), dynamic = true)
        val first = skins.lookup(profile, null)
        first.join()
        val second = skins.lookup(profile, null)
        assertSame(first, second)
    }

    /** Queries while a dynamic profile resolves share its one lookup */
    fun `render cache holds pending dynamic lookups`() {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        val textures = DummyTextureManager(context)
        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
        val queued = ArrayList<() -> Unit>()
        var fetches = 0
        SkinManager::class.java.getDeclaredField("resolver").apply { isAccessible = true }.set(skins, ProfileResolver(NameStore(null), service = { fetches++; null }, pool = { queued += it }))
        val profile = ResolvableProfile(UUID(0L, 7L), null, emptyList(), dynamic = true)
        val first = skins.lookup(profile, null)
        assertFalse(first.isDone)
        assertSame(skins.lookup(profile, null), first)
        for (task in queued) task()
        assertEquals(fetches, 1)
        first.join()
        assertSame(skins.lookup(profile, null), first)
    }

    fun `load dynamic texture correctly`() {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        val textures = DummyTextureManager(context)

        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
        val player = RemotePlayerEntity::class.java.allocate()
        player::session.forceSet(createSession())
        player.session.world.entities.add(null, UUID(1L, 2L), player)
        playerProfile.set(player, PlayerAdditional("name_him"))

        val data = SkinManager::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readAll()

        val properties = PlayerProperties(PlayerTextures(skin = SkinPlayerTexture("https://127.0.0.1/abcdef".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) }))

        val skin = skins.getSkin(player, properties, async = false)
        assertEquals(skin?.model, SkinModel.SLIM)
        assertEquals(skin?.texture?.state, DynamicTextureState.LOADED)
        val buffer = skin?.texture?.data?.buffer!!
        assertEquals(buffer.getRGBA(9, 0), 0x1E1E1E_FF.rgba())
        assertEquals(buffer.getRGBA(10, 12), 0x3B7D3B_FF.rgba())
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
            skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
            val uuid = UUID(3L, 4L)
            val player = RemotePlayerEntity::class.java.allocate()
            player::session.forceSet(createSession())
            player.session.world.entities.add(null, uuid, player)
            val data = SkinManager::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readAll()
            val properties = PlayerProperties(PlayerTextures(skin = SkinPlayerTexture("https://127.0.0.1/entry".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) }))
            val custom = skins.getSkin(uuid, properties, async = false)!!.texture
            playerProfile.set(player, PlayerAdditional("name_him", properties = properties))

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
            skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
            val data = SkinManager::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readAll()
            fun properties(path: String): PlayerProperties {
                val skin = SkinPlayerTexture("https://127.0.0.1/$path".toURL(), metadata = SkinMetadata(SkinModel.SLIM))
                skin::data.forceSet(data)
                return PlayerProperties(PlayerTextures(skin = skin, secure = false))
            }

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
            skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
            val data = SkinManager::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readAll()
            fun properties(path: String): PlayerProperties {
                val skin = SkinPlayerTexture("https://127.0.0.1/$path".toURL(), metadata = SkinMetadata(SkinModel.SLIM))
                skin::data.forceSet(data)
                return PlayerProperties(PlayerTextures(skin = skin, secure = false))
            }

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
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
        val data = SkinManager::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readAll()
        fun texture(path: String) = PlayerTexture("https://127.0.0.1/$path".toURL()).apply { this::data.forceSet(data) }
        val properties = PlayerProperties(PlayerTextures(
            skin = SkinPlayerTexture("https://127.0.0.1/skin".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) },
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

    /** Every player of a long session once had a layer of the texture array until the client left */
    fun `skins nobody asks for any more give their layers back`() {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        val textures = DummyTextureManager(context, initialSize = 64)
        var time = 0L
        val skins = SkinManager(textures) { time }
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
        val data = SkinManager::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readAll()
        fun skin(id: Int): DynamicTexture {
            val texture = SkinPlayerTexture("https://127.0.0.1/player$id".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) }
            return skins.getSkin(UUID(1L, id.toLong()), PlayerProperties(PlayerTextures(skin = texture, secure = true)), async = false)!!.texture
        }

        val drawn = skin(0)
        val left = (1..32).map { WeakReference(skin(it)) }
        time += 6.minutes.inWholeNanoseconds
        assertSame(skin(0), drawn) // still drawn, so it is the same layer

        for (attempt in 0 until 20) {
            System.gc()
            if (left.all { it.get() == null }) break
            Thread.sleep(50)
        }
        assertEquals(left.count { it.get() != null }, 0)
        for (id in 33 until 90) assertEquals(skin(id).state, DynamicTextureState.LOADED)
        assertEquals(textures.dynamic.capacity, 64)
    }

    private class Reloadable {
        val assets = MemoryAssetsManager()
        val context = RenderContext::class.java.allocate().apply {
            this::system.forceSet(DummyRenderSystem(this))
            environment = RenderEnvironment(createProfiles(), SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this += assets }, null)
        }
        val textures = DummyTextureManager(context, initialSize = 32)
        val skins = SkinManager(textures)

        init {
            context::textures.forceSet(textures)
            for (index in 0 until DefaultSkins.SIZE) image(DefaultSkins.texture(index), RED)
            skins::default.forceSet(DefaultSkinProvider(textures.dynamic).apply { initialize() })
        }

        fun image(path: ResourceLocation, rgb: Int) {
            val image = BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB).apply { setRGB(8, 0, rgb) }
            assets.push(path, ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray())
        }
    }

    private fun DynamicTexture.await() = apply {
        val done = CountDownLatch(1)
        addListener { done.countDown(); true }
        if (state == DynamicTextureState.LOADING) assertTrue(done.await(10, TimeUnit.SECONDS))
        assertEquals(state, DynamicTextureState.LOADED)
    }

    private val DynamicTexture.probe get() = data!!.buffer.getRGBA(8, 0).rgb

    fun `default skins are read again on a reload`() {
        val fixture = Reloadable()
        val skin = fixture.skins.default[0]!!.texture
        val filtered = fixture.skins.default[1]!!.texture
        assertEquals(skin.probe, RED)
        fixture.image(DefaultSkins.texture(0), BLUE)
        fixture.assets.remove(DefaultSkins.texture(1))
        fixture.textures.dynamic.reload()
        assertSame(fixture.skins.default[0]!!.texture, skin)
        assertEquals(skin.probe, BLUE)
        assertEquals(filtered.probe, MISSING)
        assertEquals(filtered.state, DynamicTextureState.LOADED)
    }

    fun `downloaded skins survive a reload`() {
        val fixture = Reloadable()
        val data = SkinManager::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readAll()
        val properties = PlayerProperties(PlayerTextures(skin = SkinPlayerTexture("https://127.0.0.1/kept".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) }))
        val skin = fixture.skins.getSkin(UUID(1L, 2L), properties, async = false)!!.texture
        val image = skin.data
        fixture.textures.dynamic.reload()
        assertSame(skin.data, image)
        assertEquals(skin.state, DynamicTextureState.LOADED)
    }

    /** The [SkinManager] and the skin of [uuid] that waits for a second layer, and its texture */
    private fun waitingSkin(context: RenderContext, uuid: UUID): Triple<SkinManager, CompletableFuture<PlayerSkin?>, WeakReference<DynamicTexture>> {
        val textures = DummyTextureManager(context)
        textures.dynamic.pushOrUpdate("first", RGBA8Buffer(Vec2i(64, 64))).let { first = it }
        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic))
        val data = SkinManager::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readAll()
        val body = SkinPlayerTexture("https://127.0.0.1/waiting".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(data) }
        val future = skins.lookup(uuid, PlayerTextures(skin = body), async = false)
        return Triple(skins, future, WeakReference(textures.dynamic[SkinManager.SkinTextureType.SKINS.identifier(body.digest)]!!))
    }

    private var first: DynamicTexture? = null

    private fun collectGarbage() {
        val canary = WeakReference(Any())
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (canary.get() != null && System.nanoTime() < end) { System.gc(); Thread.sleep(10) }
        assertNull(canary.get())
    }

    private fun waiting(check: (RenderContext) -> Unit) {
        val previous = SkinManager.DEFAULT_OVERRIDE
        SkinManager.DEFAULT_OVERRIDE = false
        try {
            val context = RenderContext::class.java.allocate()
            context::system.forceSet(DummyRenderSystem(context))
            context::queue.forceSet(Queue())
            context::thread.forceSet(Thread.currentThread())
            check(context)
        } finally {
            SkinManager.DEFAULT_OVERRIDE = previous
            first = null
        }
    }

    fun `a skin that waits for a layer survives a garbage collection`() = waiting { context ->
        val (skins, future) = waitingSkin(context, UUID(1L, 2L))
        assertFalse(future.isDone)
        collectGarbage()
        context.queue.work()
        assertTrue(future.isDone)
        assertEquals(future.join()!!.texture.state, DynamicTextureState.LOADED)
        assertNotNull(skins)
    }

    fun `a waiting skin that nobody wants any more is collected`() = waiting { context ->
        val texture = waitingSkin(context, UUID(1L, 2L)).third
        collectGarbage()
        assertNull(texture.get())
        context.queue.work()
    }

    fun `profile patch textures are missing or read again on a reload`() {
        val fixture = Reloadable()
        val body = fixture.skins.getDefault(ResolvableProfile(UUID(0L, 0L), null, emptyList(), ResolvableProfile.SkinPatch(body = minecraft("entity/patch"))))!!.texture.await()
        val head = ProfileSkins.resolve(fixture.context, mapOf("texture" to "minecraft:entity/head"))!!.await()
        assertEquals(body.probe, MISSING)
        assertEquals(head.probe, MISSING)
        fixture.image(minecraft("textures/entity/patch.png"), BLUE)
        fixture.image(minecraft("textures/entity/head.png"), BLUE)
        fixture.textures.dynamic.reload()
        assertEquals(body.probe, BLUE)
        assertEquals(head.probe, BLUE)
    }

    private companion object {
        const val RED = 0xFF0000
        const val BLUE = 0x0000FF
        const val MISSING = 0xF800F8
    }
}
