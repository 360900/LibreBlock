/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.kutil.url.URLUtil.toURL
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.entities.entities.player.properties.textures.SkinPlayerTexture
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinMetadata
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.renderer.sign.SignTextRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.renderer.display.TextDisplayRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIMeshElement
import org.libreblock.gui.rendering.gui.hud.HUDManager
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.hotbar.HotbarElement
import org.libreblock.gui.rendering.gui.hud.elements.hotbar.SpectatorHotbar
import org.libreblock.gui.rendering.gui.hud.elements.tab.TabListElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.skin.ExpiringCache
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.input.interaction.spectator.SpectatorMenu
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.startInit
import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.data.world.map.MapRecord
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import org.libreblock.gui.rendering.map.MapDecorationsAtlas
import org.libreblock.gui.rendering.map.MapMeshes
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import java.util.concurrent.TimeUnit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.ref.Reference
import java.lang.ref.WeakReference
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** Meshes hold the number of a skin's layer: as long as one is drawn, the layer is not given to the skin of somebody else, and afterwards it is. */
@Test(groups = ["textures"])
class DrawnSkinTest {
    private val image = DrawnSkinTest::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readBytes()

    private inner class Skins(context: RenderContext) {
        private var time = 0L
        private val textures = DummyTextureManager(context, initialSize = LAYERS)
        val manager = SkinManager(textures) { time }
        private var others = 1000

        init {
            context::textures.forceSet(textures)
            context.font = GuiRenderTestUtil.font()
            textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
            manager::default.forceSet(DefaultSkinProvider(textures.dynamic))
            textures::skins.forceSet(manager)
        }

        fun properties(id: Int): PlayerProperties {
            val texture = SkinPlayerTexture("https://127.0.0.1/player$id".toURL(), metadata = SkinMetadata(SkinModel.SLIM)).apply { this::data.forceSet(image) }
            return PlayerProperties(PlayerTextures(skin = texture, secure = true))
        }

        operator fun get(id: Int): DynamicTexture = manager.getSkin(uuid(id), properties(id), async = false)!!.texture

        fun age(duration: Duration) {
            time += duration.inWholeNanoseconds
        }

        fun collect() {
            for (attempt in 0 until 10) {
                System.gc()
                Thread.sleep(10)
            }
        }

        /** Nobody asks for the skins before any more, and others take the layers that are free. */
        fun expire() {
            time += 6.minutes.inWholeNanoseconds
            this[others++]
            collect()
            val shown = List(LAYERS / 2) { this[others++] }
            assertTrue(shown.all { it.state == DynamicTextureState.LOADED })
            assertEquals(textures.dynamic.capacity, LAYERS, "the layers were used again")
        }

        /** Asserts that the layer in [buffer] stays that of [skin] while it is drawn. */
        fun assertDrawn(skin: WeakReference<DynamicTexture>, buffer: VertexBuffer, offset: Int) {
            val id = skin.get()!!.shaderId
            assertTrue(id in (buffer as DummyVertexBuffer).textures(offset))
            repeat(2) { expire() }
            assertNotNull(skin.get(), "the drawn skin")
            assertEquals(skin.get()!!.shaderId, id)
            Reference.reachabilityFence(buffer)
        }

        fun assertFreed(skin: WeakReference<DynamicTexture>) {
            for (attempt in 0 until 20) {
                expire()
                if (skin.get() == null) return
            }
            assertNull(skin.get())
        }
    }

    private fun uuid(id: Int) = UUID(1L, id.toLong())

    private val sprite = ObjectComponent.PlayerSprite("Pebble", null, null, null, false)
    private val head = BaseComponent(TextComponent("a"), ObjectComponent(sprite, sprite.fallback))

    /** The skin of the head is known only until [forget]. */
    private inner class Head(skins: Skins) {
        private var glyph: ObjectCodePointRenderer? = ObjectCodePointRenderer(listOf(ObjectCodePointRenderer.Layer(skins[1], Vec2f(0.125f, 0.125f), Vec2f(0.25f, 0.25f))))
        val skin = WeakReference(skins[1])
        val font = GuiRenderTestUtil.font().apply { objects = { glyph ?: ObjectCodePointRenderer(emptyList()) } }

        fun forget() {
            glyph = null
        }
    }

    fun `a head in a text display keeps its skin`() {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val skins = Skins(context)
        val head = Head(skins)
        context.font = head.font
        val display = (entities.create(TextDisplayEntity) as TextDisplayRenderer).text
        display.updateVisibility(EntityVisibilityLevels.VISIBLE)
        display.transform = MMat4f()
        display.set(this.head, 100, 0, 0x66000000, 255)
        val system = context.system as DummyRenderSystem
        var drawn: DummyVertexBuffer? = null
        system.onDraw = { drawn = it as DummyVertexBuffer }
        try {
            display.update(Duration.ZERO)
            display.prepare()
            display.draw()
            head.forget()
            skins.assertDrawn(head.skin, drawn!!, DISPLAY_TEXTURE)
        } finally {
            system.onDraw = null
            drawn = null
            display.unload()
            entities.queue.work()
        }
        skins.assertFreed(head.skin)
    }

    /** It is laid out before the skin is there, and nothing else about it changes. */
    fun `a head in a text display gets its skin once that is loaded`() {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val skins = Skins(context)
        val loading = CompletableFuture<PlayerSkin?>()
        @Suppress("UNCHECKED_CAST")
        val lookups = SkinManager::class.java.getDeclaredField("rendered").apply { isAccessible = true }.get(skins.manager) as ExpiringCache<ResolvableProfile, CompletableFuture<PlayerSkin?>>
        lookups.getOrPut(sprite.profile()) { loading }
        context.font = GuiRenderTestUtil.font().apply { objects = ObjectCodePointRenderer.Provider(context)::get }
        val display = (entities.create(TextDisplayEntity) as TextDisplayRenderer).text
        display.updateVisibility(EntityVisibilityLevels.VISIBLE)
        display.transform = MMat4f()
        display.set(head, 100, 0, 0x66000000, 255)
        val system = context.system as DummyRenderSystem
        var drawn: DummyVertexBuffer? = null
        system.onDraw = { drawn = it as DummyVertexBuffer }
        fun frame(): Set<Int> {
            display.update(Duration.ZERO)
            display.prepare()
            display.draw()
            return drawn!!.textures(DISPLAY_TEXTURE)
        }
        try {
            val skin = skins[1]
            assertFalse(skin.shaderId in frame())
            loading.complete(PlayerSkin(skin, null, null, SkinModel.SLIM, true))
            assertTrue(skin.shaderId in frame())
            val complete = drawn
            frame()
            assertSame(drawn, complete)
        } finally {
            system.onDraw = null
            display.unload()
            entities.queue.work()
        }
    }

    fun `a head on a sign keeps its skin`() {
        val context = EntityRendererTestUtil.createContext()
        val skins = Skins(context)
        val head = Head(skins)
        context.font = head.font
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager(context))
        val session = context.requireSession()
        session.player.startInit()
        val sign = SignBlockEntity(session, BlockPosition.EMPTY, session.registries.block[minecraft("oak_sign")]!!.states.default)
        sign.front.text[0] = this.head
        sign.front.filtered[0] = this.head
        val renderer = SignTextRenderer(sign, context)
        val system = context.system as DummyRenderSystem
        var drawn: DummyVertexBuffer? = null
        system.onDraw = { drawn = it as DummyVertexBuffer }
        try {
            BlockEntityRenderSystem.of(context).load()
            renderer.draw()
            head.forget()
            skins.assertDrawn(head.skin, drawn!!, SIGN_TEXTURE)
        } finally {
            system.onDraw = null
            drawn = null
            renderer.unload()
            BlockEntityRenderSystem.unload(context)
        }
        skins.assertFreed(head.skin)
    }

    /** Such as the chat, a book or a tooltip: a text inside of others, each with a cache of its own */
    fun `a head in a text of the GUI keeps its skin`() {
        val gui = GuiRenderTestUtil.create(createSession())
        val skins = Skins(gui.context)
        val head = Head(skins)
        gui.context.font = head.font
        val text = TextElement(gui, this.head)
        val mesh = GUIMeshElement(object : Element(gui) {
            override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = text.render(offset, consumer, options)
            override fun forceSilentApply() = Unit
        })
        mesh.prepareAsync()
        head.forget()
        skins.assertDrawn(head.skin, mesh.mesh!!.buffer, GUI_TEXTURE)

        text.text = "b"
        mesh.element.cacheUpToDate = false
        mesh.prepareAsync()
        gui.context.queue.work()
        skins.assertFreed(head.skin)
        mesh.unload()
    }

    private fun PlaySession.join(skins: Skins, id: Int, name: String) {
        tabList.uuid[uuid(id)] = PlayerAdditional(name, properties = skins.properties(id))
    }

    fun `the player list keeps the faces it shows and no others`() {
        val session = createSession()
        session.onlineMode = true
        val gui = GuiRenderTestUtil.create(session)
        val skins = Skins(gui.context)
        session.join(skins, 1, "Pebble")
        session.join(skins, 2, "Juniper")
        val pebble = WeakReference(skins[1])
        val juniper = WeakReference(skins[2])
        val list = TabListElement(gui)
        list.postInit()
        val mesh = GUIMeshElement(list)
        fun frame(): VertexBuffer {
            list.drawAsync()
            mesh.prepareAsync()
            gui.context.queue.work()
            return mesh.mesh!!.buffer
        }
        frame()
        assertTrue(listOf(pebble, juniper).all { it.get()!!.shaderId in (mesh.mesh!!.buffer as DummyVertexBuffer).textures(GUI_TEXTURE) })

        session.tabList.uuid.remove(uuid(1))
        skins.assertDrawn(juniper, frame(), GUI_TEXTURE)
        skins.assertFreed(pebble)
        assertNotNull(juniper.get())

        // what the binding of the HUD does
        gui.context.input.bindings.onKey(KeyCodes.KEY_TAB, true, null, now())
        gui.context.input.bindings.onKey(KeyCodes.KEY_TAB, false, null, now())
        mesh.enabled = false
        assertNull(mesh.mesh)
        gui.context.queue.work()
        skins.assertFreed(juniper)

        mesh.enabled = true
        skins.collect()
        val skin = skins[2]
        assertEquals(skin.state, DynamicTextureState.LOADED)
        assertTrue(skin.shaderId in (frame() as DummyVertexBuffer).textures(GUI_TEXTURE))
        mesh.unload()
    }

    private fun category(vararg players: Pair<Int, PlayerAdditional>) = SpectatorMenu.Category(players.map { (id, player) -> SpectatorMenu.PlayerEntry(uuid(id), player) }, SpectatorMenu.TELEPORT_PROMPT)

    private fun SpectatorHotbar.frame(gui: GUIRenderer) = GuiMeshCache(gui.context, gui.halfSize).also { draw(HudCanvas(gui, Vec2f.EMPTY, it, null)) }

    fun `the spectator menu keeps no faces of players it does not show`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        val skins = Skins(gui.context)
        val menu = session.camera.interactions.spectatorMenu
        menu.menu = SpectatorMenu()
        menu.clock = { 0L }
        fun open(id: Int, name: String) {
            menu.menu.close()
            menu.menu.hotbarKey(0, 0L, { category(id to PlayerAdditional(name, properties = skins.properties(id))) }) { }
        }
        val hotbar = SpectatorHotbar(gui)
        open(1, "Pebble")
        val pebble = WeakReference(skins[1])
        assertFalse(hotbar.frame(gui).data.isEmpty)
        open(2, "Juniper")
        val juniper = WeakReference(skins[2])
        hotbar.frame(gui)
        skins.assertFreed(pebble)
        assertNotNull(juniper.get())

        menu.menu.close()
        hotbar.frame(gui)
        skins.assertFreed(juniper)
        Reference.reachabilityFence(hotbar)
    }

    /** F1 while the spectator menu and the player list are open: both stay on, but nothing draws them. */
    fun `a hidden HUD keeps no faces`() {
        val session = createSession()
        session.onlineMode = true
        session.world.loaded = true
        val gui = GuiRenderTestUtil.create(session)
        val skins = Skins(gui.context)
        val hud = HUDManager(gui)
        gui::hud.forceSet(hud)
        hud.register(HotbarElement)
        hud.register(TabListElement)
        session.join(skins, 1, "Pebble")
        val menu = session.camera.interactions.spectatorMenu
        menu.menu = SpectatorMenu()
        menu.clock = { 0L }
        menu.menu.hotbarKey(0, 0L, { category(2 to PlayerAdditional("Juniper", properties = skins.properties(2))) }) { }
        session.player.localGamemode = Gamemodes.SPECTATOR
        val tab = hud[TabListElement]!!
        tab.enabled = true
        val hotbar = hud[HotbarElement]!!
        val pebble = WeakReference(skins[1])
        val juniper = WeakReference(skins[2])
        fun frame() {
            hud.drawAsync(levelLoading = false)
            gui.context.queue.work()
        }
        try {
            frame()
            assertTrue(pebble.get()!!.shaderId in (tab.mesh!!.buffer as DummyVertexBuffer).textures(GUI_TEXTURE))
            assertTrue(juniper.get()!!.shaderId in (hotbar.mesh!!.buffer as DummyVertexBuffer).textures(GUI_TEXTURE))

            hud.enabled = false
            frame()
            assertNull(tab.mesh)
            assertNull(hotbar.mesh)
            skins.assertFreed(pebble)
            skins.assertFreed(juniper)

            hud.enabled = true
            val shown = listOf(skins[1], skins[2])
            frame()
            assertTrue(shown[0].shaderId in (tab.mesh!!.buffer as DummyVertexBuffer).textures(GUI_TEXTURE))
            assertTrue(shown[1].shaderId in (hotbar.mesh!!.buffer as DummyVertexBuffer).textures(GUI_TEXTURE))
        } finally {
            hud.unload()
            gui.context.queue.work()
        }
    }

    /** Counts the listeners of a skin that stays, as the default ones do, after each of 100 openings. */
    private fun assertListeners(skin: DynamicTexture, open: () -> Unit, close: () -> Unit) {
        val before = skin.listeners
        for (opening in 1..100) {
            open()
            assertTrue(skin.listeners > before, "listening while it shows")
            close()
            assertEquals(skin.listeners, before, "after opening $opening")
        }
    }

    fun `opening the player list adds no listeners to a shared skin`() {
        val session = createSession()
        session.onlineMode = true
        val gui = GuiRenderTestUtil.create(session)
        val skins = Skins(gui.context)
        for (id in 1..3) session.tabList.uuid[uuid(id)] = PlayerAdditional("Player$id", properties = skins.properties(1))
        val list = TabListElement(gui)
        val mesh = GUIMeshElement(list)
        fun frame() {
            mesh.enabled = true
            list.drawAsync()
            mesh.prepareAsync()
            gui.context.queue.work()
        }
        val skin = skins[1]
        assertListeners(skin, ::frame) { mesh.enabled = false }

        // one player leaves, the others stay
        frame()
        val three = skin.listeners
        session.tabList.uuid.remove(uuid(3))
        frame()
        assertEquals(skin.listeners, three / 3 * 2)

        mesh.unload() // a disconnect while it is open
        assertEquals(skin.listeners, 0)
    }

    fun `opening the spectator menu adds no listeners to a shared skin`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        val skins = Skins(gui.context)
        val menu = session.camera.interactions.spectatorMenu
        menu.menu = SpectatorMenu()
        menu.clock = { 0L }
        val hotbar = SpectatorHotbar(gui)
        assertListeners(skins[1], {
            menu.menu.hotbarKey(0, 0L, { category(1 to PlayerAdditional("Pebble", properties = skins.properties(1)), 2 to PlayerAdditional("Juniper", properties = skins.properties(1))) }) { }
            hotbar.frame(gui)
        }) {
            menu.menu.close()
            hotbar.frame(gui)
        }
    }

    /** Such as the icons of a list of servers, which nobody unregisters */
    fun `a texture does not keep the images of closed screens`() {
        val gui = GuiRenderTestUtil.create(createSession())
        val skin = Skins(gui.context)[1]
        val shown = DynamicImageElement(gui, skin)
        repeat(100) { DynamicImageElement(gui, skin) }
        for (attempt in 0 until 50) {
            if (skin.listeners == 1) break
            System.gc()
            Thread.sleep(10)
        }
        assertEquals(skin.listeners, 1)
        shown.cacheUpToDate = true
        skin.state = DynamicTextureState.ERROR
        assertFalse(shown.cacheUpToDate)
    }

    fun `only the rows of the player list that are shown load a skin`() {
        val session = createSession()
        session.onlineMode = true
        val gui = GuiRenderTestUtil.create(session)
        val skins = Skins(gui.context)
        for (id in 1..100) session.join(skins, id, "Player%03d".format(id))
        val list = TabListElement(gui)
        val mesh = GUIMeshElement(list)
        list.drawAsync()
        mesh.prepareAsync()
        @Suppress("UNCHECKED_CAST")
        val loaded = SkinManager::class.java.getDeclaredField("loaded").apply { isAccessible = true }.get(skins.manager) as Map<SkinManager.SkinTextureType, ExpiringCache<*, *>>
        assertEquals(loaded[SkinManager.SkinTextureType.SKINS]!!.size, 80)
        mesh.unload()
    }

    fun `a head in the label of a map keeps its skin`() {
        val context = GuiRenderTestUtil.create(createSession()).context
        val skins = Skins(context)
        val head = Head(skins)
        context.font = head.font
        val atlas = MapDecorationsAtlas(context)
        atlas.sprite(MapPinTypes.BANNER_RED).renderData = DummyTextureRenderData
        val record = MapRecord(1, 0, false, decorations = listOf(MapPin(MapPinTypes.BANNER_RED, 0, 0, 0, this.head)))
        var time = 0L
        val meshes = MapMeshes(context, atlas) { time }
        val texture = DummyTexture()
        fun draw() = meshes.get(1, record, texture, frameOnly = true, handBackground = false).mesh
        var mesh: Mesh? = draw()
        head.forget()
        skins.assertDrawn(head.skin, mesh!!.buffer, MAP_TEXTURE)

        time += 4.minutes.inWholeNanoseconds
        meshes.expire()
        assertSame(draw(), mesh)
        time += 4.minutes.inWholeNanoseconds
        meshes.expire()
        assertEquals(mesh.state, MeshStates.LOADED)
        time += 1.minutes.inWholeNanoseconds
        meshes.expire() // not drawn for five minutes
        assertEquals(mesh.state, MeshStates.UNLOADED)
        mesh = null
        skins.assertFreed(head.skin)
    }

    fun `unused map meshes go in several calls`() {
        val context = GuiRenderTestUtil.create(createSession()).context
        Skins(context)
        val atlas = MapDecorationsAtlas(context)
        var time = 0L
        val meshes = MapMeshes(context, atlas) { time }
        val record = MapRecord(1, 0, false)
        val texture = DummyTexture()
        val drawn = (0 until 150).map { meshes.get(it, record, texture, frameOnly = true, handBackground = false).mesh }
        time += 5.minutes.inWholeNanoseconds
        val last = meshes.get(150, record, texture, frameOnly = true, handBackground = false).mesh
        for (left in listOf(86, 22, 0, 0)) {
            meshes.expire()
            assertEquals(drawn.count { it.state == MeshStates.LOADED }, left)
            assertEquals(last.state, MeshStates.LOADED)
        }
        meshes.unload()
    }

    /** The heads were the last ones: no other lookup ever comes. */
    fun `skins go without another request`() {
        val context = GuiRenderTestUtil.create(createSession()).context
        val skins = Skins(context)
        val known = (1..20).map { WeakReference(skins[it]) }
        val profile = sprite.profile()
        skins.manager.lookup(profile, null).get(10, TimeUnit.SECONDS)
        skins.age(4.minutes)
        ExpiringCache.expireAll()
        skins.collect()
        assertTrue(known.all { it.get() != null })

        skins.age(2.minutes)
        ExpiringCache.expireAll()
        for (attempt in 0 until 20) if (known.any { it.get() != null }) skins.collect()
        assertEquals(known.count { it.get() != null }, 0)
    }

    private companion object {
        /** Everybody who is told about the changes of the texture */
        val DynamicTexture.listeners: Int
            get() = listOf("callbacks", "owned").sumOf { name ->
                val listeners = DynamicTexture::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this)
                if (listeners is Map<*, *>) listeners.size else (listeners as Collection<*>).size
            }

        const val LAYERS = 32

        /** The texture of a vertex, after its position and UV, which is one number for signs */
        const val DISPLAY_TEXTURE = 5
        const val SIGN_TEXTURE = 4
        const val GUI_TEXTURE = 4
        const val MAP_TEXTURE = 5

        fun DummyVertexBuffer.textures(offset: Int) = (offset until data.size step struct.floats).mapTo(HashSet()) { data[it].toRawBits() }
    }
}
