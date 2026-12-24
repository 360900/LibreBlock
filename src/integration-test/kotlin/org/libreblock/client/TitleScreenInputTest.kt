/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.pack.PackDetector
import org.libreblock.assets.pack.PackOptions
import org.libreblock.assets.pack.PackRepository
import org.libreblock.assets.pack.PackResources
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer.RenderedQuad
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerWarningScreen
import org.libreblock.gui.rendering.gui.widgets.GuiSpriteScaling
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import javax.imageio.ImageIO
import kotlin.io.path.div
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["rendering"])
class TitleScreenInputTest {

    fun `a single window mouse move reaches a title button`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(1920, 1080)
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            awaitFrames(context, 2)

            val title = screen<TitleScreen>(guiRenderer)
            assertNotNull(title)
            val multiplayer = title!!.buttons[1]
            val position = buttonPosition(title, multiplayer)

            // exactly what GlfwWindow fires on the first pointer move over the button
            fire(context) { context.events.fire(MouseMoveEvent(context, position = windowPosition(guiRenderer, position), delta = Vec2f.EMPTY)) }
            awaitFrames(context, 1)
            assertTrue(multiplayer.hovered)

            fire(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE))
            }
            awaitFrames(context, 2)
            assertNotNull(screen<MultiplayerWarningScreen>(guiRenderer))

            fire(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE))
            }
            awaitFrames(context, 2)
            assertNotNull(screen<TitleScreen>(guiRenderer))
        } finally {
            client.stop()
        }
    }

    fun `loading overlay clears title hover`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(1920, 1080)
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            awaitFrames(context, 2)
            val title = screen<TitleScreen>(guiRenderer)!!
            val multiplayer = title.buttons[1]
            fire(context) { context.events.fire(MouseMoveEvent(context, position = windowPosition(guiRenderer, buttonPosition(title, multiplayer)), delta = Vec2f.EMPTY)) }
            awaitFrames(context, 1)
            assertTrue(multiplayer.hovered)
            fire(context) { guiRenderer.showReload(false, { false }) }
            awaitFrames(context, 2)
            assertFalse(multiplayer.hovered)
        } finally {
            client.stop()
        }
    }

    fun `mouse input survives an environment switch`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        var replacement: RenderEnvironment? = null
        try {
            client.context.window.size = Vec2i(1920, 1080)
            client.start(audio = false, assets = false)
            val context = client.context
            val events = context.events
            val guiRenderer = context.renderer[GUIRenderer]!!
            val window = context.window as DummyWindow

            replacement = ClientAssets.createIntegrated(client.profiles)
            client.applyEnvironment(replacement)
            assertSame(context.events, events)
            awaitFrames(context, 2)

            val title = screen<TitleScreen>(guiRenderer)
            assertNotNull(title)
            val multiplayer = title!!.buttons[1]
            val position = buttonPosition(title, multiplayer)

            window.fire(MouseMoveEvent(context, position = windowPosition(guiRenderer, position), delta = Vec2f.EMPTY))
            awaitFrames(context, 1)
            assertTrue(multiplayer.hovered)

            window.fire(KeyInputEvent(context, KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS))
            window.fire(KeyInputEvent(context, KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE))
            awaitFrames(context, 2)
            assertNotNull(screen<MultiplayerWarningScreen>(guiRenderer))
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    fun `key input survives an environment switch`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        var replacement: RenderEnvironment? = null
        try {
            client.context.window.size = Vec2i(1920, 1080)
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val window = context.window as DummyWindow

            replacement = ClientAssets.createIntegrated(client.profiles)
            client.applyEnvironment(replacement)
            awaitFrames(context, 2)

            fire(context) { MultiplayerScreen.open(guiRenderer) }
            awaitFrames(context, 2)
            assertNotNull(screen<MultiplayerScreen>(guiRenderer))

            window.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS))
            window.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE))
            awaitFrames(context, 2)
            assertNotNull(screen<TitleScreen>(guiRenderer))
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    fun `corrupt button at startup leaves one usable title and reloads when repaired`() = withButtonPack { client, gui, replacement, button ->
        val context = client.context
        assertNull(gui.atlas[ButtonElement.ATLAS]?.get("normal"))
        assertNotNull(gui.atlas[TitleButtonElement.ATLAS]?.get("normal"))
        client.applyEnvironment(replacement)
        awaitFrames(context, 2)
        assertSame(context.environment, replacement)
        assertEquals(client.state, ClientStates.TITLE)
        assertEquals(gui.gui.elementOrder.size, 1)
        val title = screen<TitleScreen>(gui)!!
        assertButtonSprites(gui)

        // The screen and container aliases also read the sidecar when drawing.
        val consumer = DummyComponentConsumer()
        val canvas = ScreenCanvas(gui, Vec2f.EMPTY, consumer, null)
        canvas.sprite("widget/button", 10, 10, 150, 20)
        ContainerSprites.Canvas(canvas.hud).sprite("widget/button", 10, 10, 150, 20)
        val stretched = RenderedQuad(Vec2f(10, 10), Vec2f(160, 30))
        consumer.assert(stretched, stretched)

        click(gui, title, title.multiplayer)
        assertNotNull(screen<MultiplayerWarningScreen>(gui))
        assertEquals(gui.gui.elementOrder.size, 2)
        press(context, KeyCodes.KEY_ESCAPE)
        assertSame(screen<TitleScreen>(gui), title)
        assertEquals(gui.gui.elementOrder.size, 1)

        writeButton(button, 0xFF24538B.toInt())
        fire(context) { gui.reloadAtlas() }
        awaitFrames(context, 2)
        val normal = gui.atlas[ButtonElement.ATLAS]!!["normal"]!!
        assertEquals(normal.texture.size, Vec2i(200, 20))
        assertEquals(normal.texture.data.collect()[0].getRGBA(8, 0), RGBAColor(0x24, 0x53, 0x8B))
        assertEquals(normal.scaling, GuiSpriteScaling.NineSlice(200, 20, 3, 3, 3, 3))
        consumer.quads.clear()
        canvas.sprite("widget/button", 10, 10, 150, 20)
        consumer.assert(
            RenderedQuad(Vec2f(10, 10), Vec2f(13, 30)),
            RenderedQuad(Vec2f(13, 10), Vec2f(157, 30)),
            RenderedQuad(Vec2f(157, 10), Vec2f(160, 30)),
        )
        assertSame(screen<TitleScreen>(gui), title)
    }

    fun `removed or changed button sidecar scaling is cleared on atlas reload`() = withButtonPack(validButton = true) { client, gui, replacement, button ->
        val context = client.context
        client.applyEnvironment(replacement)
        awaitFrames(context, 2)
        val meta = button.resolveSibling("${button.fileName}.mcmeta")
        val consumer = DummyComponentConsumer()
        val canvas = ScreenCanvas(gui, Vec2f.EMPTY, consumer, null)

        fun drawScreen(): List<RenderedQuad> {
            consumer.quads.clear()
            canvas.sprite("widget/button", 10, 10, 150, 20)
            return consumer.quads.toList()
        }

        fun drawContainer(): List<RenderedQuad> {
            consumer.quads.clear()
            ContainerSprites.Canvas(canvas.hud).sprite("widget/button", 10, 10, 150, 20)
            return consumer.quads.toList()
        }

        fun assertNineSlice() {
            assertEquals(
                drawScreen(),
                listOf(
                    RenderedQuad(Vec2f(10, 10), Vec2f(13, 30)),
                    RenderedQuad(Vec2f(13, 10), Vec2f(157, 30)),
                    RenderedQuad(Vec2f(157, 10), Vec2f(160, 30)),
                ),
            )
            assertEquals(drawContainer(), drawScreen())
        }

        fun assertStretched() {
            val stretched = RenderedQuad(Vec2f(10, 10), Vec2f(160, 30))
            assertEquals(drawScreen(), listOf(stretched))
            assertEquals(drawContainer(), listOf(stretched))
        }

        assertNineSlice()

        Files.delete(meta)
        fire(context) { gui.reloadAtlas() }
        awaitFrames(context, 2)
        assertStretched()

        Files.writeString(meta, """{"gui":{"scaling":{"type":"tile","width":16,"height":18}}}""")
        fire(context) { gui.reloadAtlas() }
        awaitFrames(context, 2)
        val tile = drawScreen()
        assertEquals(tile.size, 20)
        assertEquals(
            tile.take(4),
            listOf(
                RenderedQuad(Vec2f(10, 10), Vec2f(26, 28)),
                RenderedQuad(Vec2f(10, 28), Vec2f(26, 30)),
                RenderedQuad(Vec2f(26, 10), Vec2f(42, 28)),
                RenderedQuad(Vec2f(26, 28), Vec2f(42, 30)),
            ),
        )
        assertEquals(tile.takeLast(2), listOf(RenderedQuad(Vec2f(154, 10), Vec2f(160, 28)), RenderedQuad(Vec2f(154, 28), Vec2f(160, 30))))
        assertEquals(drawContainer(), tile)
        consumer.quads.clear()
        ContainerSprites.Canvas(canvas.hud).sprite("widget/button", 16, 16, 0, 0, 10, 10, 40, 20)
        assertEquals(consumer.quads.toList(), listOf(RenderedQuad(Vec2f(10, 10), Vec2f(26, 26))))

        Files.writeString(meta, """{"gui":{"scaling":{"type":"nine_slice","width":200,"border":3}}}""")
        fire(context) { gui.reloadAtlas() }
        awaitFrames(context, 2)
        assertStretched()

        Files.writeString(meta, """{"gui":{"scaling":{"type":"nine_slice","width":200,"height":20,"border":3}}}""")
        fire(context) { gui.reloadAtlas() }
        awaitFrames(context, 2)
        assertNineSlice()
    }

    fun `invalid nine slice sidecar metadata stretches in screen and container paths rule 246`() = withButtonPack(validButton = true) { client, gui, replacement, button ->
        val context = client.context
        client.applyEnvironment(replacement)
        awaitFrames(context, 2)
        val meta = button.resolveSibling("${button.fileName}.mcmeta")
        val consumer = DummyComponentConsumer()
        val canvas = ScreenCanvas(gui, Vec2f.EMPTY, consumer, null)

        fun drawScreen(): List<RenderedQuad> {
            consumer.quads.clear()
            canvas.sprite("widget/button", 10, 10, 150, 20)
            return consumer.quads.toList()
        }

        fun drawContainer(): List<RenderedQuad> {
            consumer.quads.clear()
            ContainerSprites.Canvas(canvas.hud).sprite("widget/button", 10, 10, 150, 20)
            return consumer.quads.toList()
        }

        fun assertStretched(name: String) {
            val stretched = RenderedQuad(Vec2f(10, 10), Vec2f(160, 30))
            assertEquals(drawScreen(), listOf(stretched), name)
            assertEquals(drawContainer(), listOf(stretched), name)
        }

        fun assertNineSlice(name: String) {
            assertEquals(drawScreen().size, 3, name)
            assertEquals(drawContainer(), drawScreen(), name)
        }

        val invalid = listOf(
            "scalar 0" to """{"type":"nine_slice","width":200,"height":20,"border":0}""",
            "scalar 0.5" to """{"type":"nine_slice","width":200,"height":20,"border":0.5}""",
            "scalar -0.5" to """{"type":"nine_slice","width":200,"height":20,"border":-0.5}""",
            "object fractional" to """{"type":"nine_slice","width":200,"height":20,"border":{"left":0.5,"top":3,"right":3,"bottom":3}}""",
            "object negative" to """{"type":"nine_slice","width":200,"height":20,"border":{"left":3,"top":3,"right":-1,"bottom":3}}""",
            "width 0" to """{"type":"nine_slice","width":0,"height":20,"border":3}""",
            "width 0.5" to """{"type":"nine_slice","width":0.5,"height":20,"border":3}""",
            "height -0.5" to """{"type":"nine_slice","width":200,"height":-0.5,"border":3}""",
            "height string" to """{"type":"nine_slice","width":200,"height":"20","border":3}""",
            "missing border" to """{"type":"nine_slice","width":200,"height":20}""",
            "missing side" to """{"type":"nine_slice","width":200,"height":20,"border":{"left":3,"top":3,"right":3}}""",
            "wrong typed side" to """{"type":"nine_slice","width":200,"height":20,"border":{"left":3,"top":3,"right":"3","bottom":3}}""",
        )
        for ((name, scaling) in invalid) {
            Files.writeString(meta, """{"gui":{"scaling":$scaling}}""")
            fire(context) { gui.reloadAtlas() }
            awaitFrames(context, 2)
            val normal = gui.atlas[ButtonElement.ATLAS]!!["normal"]!!
            assertEquals(normal.scaling, GuiSpriteScaling.Stretch, name)
            assertEquals(ScreenSprites[gui, "widget/button"]!!.scaling, GuiSpriteScaling.Stretch, name)
            assertEquals(ContainerSprites[gui, "widget/button"]!!.scaling, GuiSpriteScaling.Stretch, name)
            assertStretched(name)
        }

        val validScalar = """{"type":"nine_slice","width":200,"height":20,"border":3}"""
        Files.writeString(meta, """{"gui":{"scaling":$validScalar}}""")
        fire(context) { gui.reloadAtlas() }
        awaitFrames(context, 2)
        assertEquals(gui.atlas[ButtonElement.ATLAS]!!["normal"]!!.scaling, GuiSpriteScaling.NineSlice(200, 20, 3, 3, 3, 3), "valid scalar")
        assertEquals(ScreenSprites[gui, "widget/button"]!!.scaling, GuiSpriteScaling.NineSlice(200, 20, 3, 3, 3, 3), "valid scalar")
        assertEquals(ContainerSprites[gui, "widget/button"]!!.scaling, GuiSpriteScaling.NineSlice(200, 20, 3, 3, 3, 3), "valid scalar")
        assertNineSlice("valid scalar")

        val validObject = """{"type":"nine_slice","width":200,"height":20,"border":{"left":2,"top":3,"right":4,"bottom":2,"middle":3}}"""
        Files.writeString(meta, """{"gui":{"scaling":$validObject}}""")
        fire(context) { gui.reloadAtlas() }
        awaitFrames(context, 2)
        assertEquals(gui.atlas[ButtonElement.ATLAS]!!["normal"]!!.scaling, GuiSpriteScaling.NineSlice(200, 20, 2, 3, 4, 2), "valid object")
        assertEquals(ScreenSprites[gui, "widget/button"]!!.scaling, GuiSpriteScaling.NineSlice(200, 20, 2, 3, 4, 2), "valid object")
        assertEquals(ContainerSprites[gui, "widget/button"]!!.scaling, GuiSpriteScaling.NineSlice(200, 20, 2, 3, 4, 2), "valid object")
        assertNineSlice("valid object")
    }

    fun `corrupt button during a connection keeps the connecting screen and cancel works`() = withButtonPack { client, gui, replacement, _ ->
        val session = createSession().apply { state = PlaySessionStates.LOADING }
        client.connect(session, starter = {})
        awaitFrames(client.context, 2)
        val connecting = screen<ConnectScreen>(gui)!!
        val stack = gui.gui.elementOrder.toList()
        client.applyEnvironment(replacement)
        awaitFrames(client.context, 2)
        assertSame(client.context.environment, replacement)
        assertEquals(client.state, ClientStates.CONNECTING)
        assertSame(client.session, session)
        assertEquals(gui.gui.elementOrder.toList(), stack)
        assertSame(screen<ConnectScreen>(gui), connecting)
        assertButtonSprites(gui)

        click(gui, connecting, connecting.widgets.filterIsInstance<ButtonElement>().single())
        assertNull(client.session)
        assertEquals(client.state, ClientStates.TITLE)
        assertEquals(gui.gui.elementOrder.size, 1)
        assertNotNull(screen<TitleScreen>(gui))
    }

    fun `an environment switch reads its language off the render thread`() {
        val readers = Collections.synchronizedSet(HashSet<Thread>())
        withButtonPack(validButton = true, open = { resources ->
            object : PackResources by resources {
                override fun readAll(namespace: String, path: String): List<ByteArray> {
                    if (path == "lang/en_us.json") readers += Thread.currentThread()
                    return resources.readAll(namespace, path)
                }

                override fun read(namespace: String, path: String): ByteArray? {
                    if (path == "lang/en_us.json") readers += Thread.currentThread()
                    return resources.read(namespace, path)
                }
            }
        }) { client, _, replacement, _ ->
            readers.clear()
            client.applyEnvironment(replacement)
            awaitFrames(client.context, 2)
            assertSame(client.context.environment, replacement)
            assertTrue(readers.isNotEmpty())
            assertFalse(client.context.thread in readers)
        }
    }

    private fun withButtonPack(validButton: Boolean = false, open: (PackResources) -> PackResources = { it }, test: (Client, GUIRenderer, RenderEnvironment, Path) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val options = profiles.resources.assets.apply {
            disableJarAssets = true
            disableIndexAssets = true
            defaultResourcePack = false
            defaultSounds = false
            selectedPacks += "file/probe"
        }
        val client = Client(profiles)
        val folder = Files.createTempDirectory("libreblock-button")
        try {
            val root = folder / "probe"
            val widgets = Files.createDirectories(root / "assets/minecraft/textures/gui/sprites/widget")
            Files.writeString(root / "pack.mcmeta", """{"pack":{"description":"Probe","min_format":104,"max_format":104}}""")
            if (validButton) {
                writeButton(widgets / "button.png", 0xFF24538B.toInt())
            } else {
                Files.writeString(widgets / "button.png", "not a png")
            }
            Files.writeString(widgets / "button.png.mcmeta", """{"gui":{"scaling":{"type":"nine_slice","width":200,"height":20,"border":3}}}""")
            writeButton(widgets / "button_highlighted.png", 0xFF007871.toInt())
            writeButton(widgets / "button_disabled.png", 0xFF665537.toInt())
            val detector = PackDetector(SymlinkAllowList.NONE)
            val base = PackSources.vanilla { error("Opened by the assets manager") }
            val repository = PackRepository(listOf(PackSources.builtIn(base, emptyList(), detector), PackSources.folder(folder, detector)))
            repository.refresh()
            val probe = repository["file/probe"]!!
            val opener = probe.opener
            probe::opener.forceSet { open(opener()) }
            PackOptions(options.selectedPacks, options.incompatiblePacks).apply(repository)

            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            awaitFrames(client.context, 2)
            val assets = AssetsLoader.create(profiles.resources, AssetsVersionProperties.latest!!, packs = repository.selected)
            assets.load()
            test(client, client.context.renderer[GUIRenderer]!!, client.environment.copy(assets = assets), widgets / "button.png")
            assertEquals(assets.packs!!.packs.map { it.id }, listOf("vanilla", "file/probe"))
            assertEquals(options.selectedPacks.toList(), listOf("file/probe"))
        } finally {
            client.stop()
            folder.toFile().deleteRecursively()
        }
    }

    private fun writeButton(file: Path, color: Int) {
        val image = BufferedImage(200, 20, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until image.width) for (y in 0 until image.height) image.setRGB(x, y, color)
        ImageIO.write(image, "png", file.toFile())
    }

    private fun assertButtonSprites(gui: GUIRenderer) {
        val atlas = gui.atlas[ButtonElement.ATLAS]!!
        for (sprite in listOf(atlas["normal"]!!, ScreenSprites[gui, "widget/button"]!!)) {
            assertTrue(sprite.texture.uploaded)
            assertEquals(sprite.scaling, GuiSpriteScaling.Stretch)
            assertEquals(sprite.texture.size, Vec2i(16, 16))
            assertEquals(sprite.texture.data.collect()[0].getRGBA(8, 0), RGBAColor(0xF8, 0, 0xF8))
        }
        assertEquals(atlas["hovered"]!!.texture.data.collect()[0].getRGBA(8, 0), RGBAColor(0, 0x78, 0x71))
        assertEquals(atlas["disabled"]!!.texture.data.collect()[0].getRGBA(8, 0), RGBAColor(0x66, 0x55, 0x37))
    }

    private fun click(gui: GUIRenderer, screen: SpecScreen, button: AbstractButtonElement) {
        val context = gui.context
        val position = screen.position(button)!! + button.size / 2.0f
        (context.window as DummyWindow).fire(MouseMoveEvent(context, position = windowPosition(gui, position), delta = Vec2f.EMPTY))
        awaitFrames(context, 1)
        assertTrue(button.hovered)
        press(context, KeyCodes.MOUSE_BUTTON_LEFT)
    }

    private fun press(context: RenderContext, key: KeyCodes) {
        val window = context.window as DummyWindow
        window.fire(KeyInputEvent(context, key, KeyChangeTypes.PRESS))
        window.fire(KeyInputEvent(context, key, KeyChangeTypes.RELEASE))
        awaitFrames(context, 2)
    }

    private fun buttonPosition(title: TitleScreen, button: TitleButtonElement): Vec2f {
        val x = title.size.x / 2.0f
        var y = 0.0f
        while (y < title.size.y) {
            val position = Vec2f(x, y)
            if (title.getAt(position)?.first === button) return position + Vec2f(0.0f, button.size.y / 2.0f)
            y += 1.0f
        }
        throw IllegalStateException("Button is not laid out")
    }

    private fun windowPosition(guiRenderer: GUIRenderer, local: Vec2f): Vec2f {
        val size = Vec2f(guiRenderer.context.window.size)
        return Vec2f(local.x * size.x / guiRenderer.scaledSize.x, local.y * size.y / guiRenderer.scaledSize.y)
    }

    private fun fire(context: RenderContext, action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private inline fun <reified T> screen(guiRenderer: GUIRenderer): T? {
        return (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }
}
