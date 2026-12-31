/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.gui.rendering

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.profiler.stack.StackedProfiler
import de.bixilon.kutil.profiler.stack.StackedSegment
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ObjectComponent
import org.libreblock.gui.rendering.RenderLoader.loadBase
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.HUDElement
import org.libreblock.gui.rendering.gui.hud.HUDManager
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.hud.elements.other.CrosshairHUDElement
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.RenderUtil.unload
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.skin.ExpiringCache
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.textures.TextureTestUtil.Pack
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.atlas.EarlyAtlases
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.atlas.TextureMemory
import org.libreblock.modding.event.events.PlayerDeathEvent
import org.libreblock.modding.event.events.SystemToastEvent
import org.libreblock.modding.event.listener.EventListener
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** ui/screens 28, data/resource-packs 35–37, 54: a disconnect may interrupt a join at any asset read. */
@Test(groups = ["rendering"])
class SessionAssetLifetimeTest {
    private val marker = libreblock("lifetime")

    private class Child : AssetsManager by MemoryAssetsManager() {
        val lists = AtomicInteger()
        val unloads = AtomicInteger()
        var firstList: (String) -> Unit = {}
        var unloading: () -> Unit = {}

        override fun list(directory: String): Collection<ResourceLocation> {
            if (lists.incrementAndGet() == 1) firstList(directory)
            return emptyList()
        }

        override fun unload() {
            unloads.incrementAndGet()
            unloading()
        }
    }

    /** A private dummy context, independent of the active client and Rendering.current. */
    private fun withSession(test: (Rendering, PlaySession, Child) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val base = ClientAssets.createIntegrated(createProfiles())
        base.assets += MemoryAssetsManager().apply { push(marker, byteArrayOf(42)) }
        val rendering = Rendering(base)
        val context = rendering.context
        val session = createSession()
        val child = Child()
        session.assets += child
        session.assets += AssetsLoader.createIntegrated(session.profiles.resources, session.version).also { it.load() }
        try {
            Rendering.runInContext(context) {
                val latch = SimpleLatch(1)
                context.loadBase(latch)
                latch.dec()
                latch.await(30.seconds)
                try {
                    test(rendering, session, child)
                    assertNull(context.preparing)
                    assertNull(context.session)
                    assertSame(context.environment, base)
                    assertSame(context.models.block.assets, base.assets)
                    assertEquals(base.assets[marker].use { it.read() }, 42)
                    assertEquals(child.unloads.get(), 1)
                    assertFalse(session.assets.loaded)
                    session.releaseAssets()
                    assertEquals(child.unloads.get(), 1)
                } finally {
                    rendering.detachSession()
                    session.releaseAssets()
                    context.unload()
                }
            }
        } finally {
            context.system.destroy()
            context.window.destroy()
            base.assets.unload()
        }
    }

    /** The error that kept the window from starting is the one the startup report gets. */
    fun `a failed window start keeps its error`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val base = ClientAssets.createIntegrated(createProfiles())
        val rendering = Rendering(base)
        rendering.context::renderer.forceSet(null)
        try {
            rendering.start(SimpleLatch(1), audio = false)
            assertTrue(runCatching { rendering.awaitStarted() }.exceptionOrNull() is NullPointerException)
        } finally {
            rendering.stop()
            base.assets.unload()
        }
    }

    /** A private dummy context with its own running render loop. */
    private fun withRunningSession(test: (Rendering, PlaySession, Child) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val base = ClientAssets.createIntegrated(createProfiles())
        base.assets += MemoryAssetsManager().apply { push(marker, byteArrayOf(42)) }
        val rendering = Rendering(base)
        val context = rendering.context
        val session = createSession()
        val child = Child()
        session.assets += child
        session.assets += AssetsLoader.createIntegrated(session.profiles.resources, session.version).also { it.load() }
        var started = false
        try {
            rendering.start(SimpleLatch(1), audio = false)
            started = true
            rendering.awaitStarted()
            test(rendering, session, child)
        } finally {
            if (started) rendering.stop()
            session.releaseAssets()
            base.assets.unload()
            if (!started) {
                context.system.destroy()
                context.window.destroy()
            }
        }
    }

    private fun awaitWaiting(thread: Thread) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (thread.state != Thread.State.WAITING && thread.state != Thread.State.TIMED_WAITING) {
            assertTrue(System.nanoTime() < deadline, "Timed out waiting for the detach call to queue")
            Thread.sleep(1)
        }
    }

    private fun awaitFailure(future: CompletableFuture<*>, what: String): Throwable = try {
        future.get(10, TimeUnit.SECONDS)
        throw AssertionError("$what did not fail")
    } catch (error: ExecutionException) {
        error.cause ?: error
    } catch (error: TimeoutException) {
        throw AssertionError("Timed out: $what", error)
    } catch (error: InterruptedException) {
        Thread.currentThread().interrupt()
        throw AssertionError("Interrupted: $what", error)
    }

    private fun CountDownLatch.awaitBarrier() = assertTrue(await(10, TimeUnit.SECONDS), "Timed out at asset barrier")

    private fun <T> CompletableFuture<T>.awaitBarrier(what: String, seconds: Long = 10): T = try {
        get(seconds, TimeUnit.SECONDS)
    } catch (error: TimeoutException) {
        throw AssertionError("Timed out: $what", error)
    } catch (error: ExecutionException) {
        val cause = error.cause
        if (cause is AssertionError) throw cause
        throw AssertionError("$what failed", cause ?: error)
    } catch (error: InterruptedException) {
        Thread.currentThread().interrupt()
        throw AssertionError("Interrupted: $what", error)
    }

    private fun release(session: PlaySession) {
        CompletableFuture.runAsync(session::releaseAssets).awaitBarrier("Disconnect could not release its assets")
    }

    fun `release wins before the first read even while a child is still unloading`() = withSession { rendering, session, child ->
        val unloading = CountDownLatch(1)
        val finish = CountDownLatch(1)
        child.unloading = { unloading.countDown(); finish.awaitBarrier() }
        child.firstList = { throw AssertionError("Read $it after release") }
        // not in the common pool: with two processors its only worker would be kept from the tasks below
        val released = CompletableFuture.runAsync(session::releaseAssets) { Thread(it, "Asset release").start() }
        try {
            unloading.awaitBarrier()
            // Neither attach nor a repeated release may wait for the child's unload.
            CompletableFuture.runAsync { assertFalse(rendering.attachSession(session)) }.awaitBarrier("attach while the child was unloading")
            CompletableFuture.runAsync(session::releaseAssets).awaitBarrier("second release while the child was unloading")
        } finally {
            finish.countDown()
        }
        released.awaitBarrier("release")
        assertFalse(rendering.attachSession(session))
        assertEquals(child.lists.get(), 0)
        assertNull(rendering.context.session)
        assertNull(rendering.context.preparing)
    }

    fun `release in the first read is deferred through attach until detach`() = withSession { rendering, session, child ->
        child.firstList = { directory ->
            assertEquals(directory, "font")
            release(session)
            assertEquals(child.unloads.get(), 0, "unloaded during the first read")
        }
        rendering.attachSession(session)
        assertSame(rendering.context.session, session)
        assertEquals(child.unloads.get(), 0, "unloaded before detach")
        release(session)
        assertEquals(child.unloads.get(), 0, "unloaded by a repeated release")
        rendering.detachSession()
    }

    fun `disconnect in the first font read keeps assets alive through cancellation`() = withSession { rendering, session, child ->
        child.firstList = { directory ->
            assertEquals(directory, "font")
            release(session)
            assertEquals(child.unloads.get(), 0, "unloaded during the first read")
        }
        rendering.attachSession(session) {
            assertEquals(child.unloads.get(), 0, "unloaded before rollback")
            true
        }
        assertTrue(child.lists.get() > 0)
    }

    fun `failure in the first read leaves no claim`() = withSession { rendering, session, child ->
        val failure = AssertionError("font read failed")
        child.firstList = { throw failure }
        assertSame(runCatching { rendering.attachSession(session) }.exceptionOrNull(), failure)
        release(session)
    }

    /** A synchronous registration in commitPlay, independent of when the session starts drawing. */
    private fun PlaySession.duringCommit(event: Class<*> = PlayerDeathEvent::class.java, action: () -> Unit) {
        this::events.forceSet(object : EventMaster() {
            override fun <T : EventListener> register(invoker: T): T {
                if (invoker.eventType == event) action()
                return super.register(invoker)
            }
        })
    }

    fun `one claim spans publication even when the two context reads both see null`() = withSession { rendering, session, child ->
        val context = rendering.context
        val sampled = CountDownLatch(1)
        val committing = CountDownLatch(1)
        val released = CountDownLatch(1)
        val attached = CountDownLatch(1)
        var observer: CompletableFuture<Void>? = null
        session.duringCommit {
            committing.countDown()
            released.awaitBarrier()
            assertEquals(child.unloads.get(), 0, "unloaded in commit")
        }
        try {
            rendering.attachSession(session) {
                if (observer == null) {
                    observer = CompletableFuture.runAsync {
                        assertSame(context.preparing, session)
                        assertNull(context.session)
                        sampled.countDown()
                        committing.awaitBarrier()
                        session.releaseAssets()
                        released.countDown()
                        attached.awaitBarrier()
                        assertNull(context.preparing)
                        assertSame(context.session, session)
                    }
                    sampled.awaitBarrier()
                }
                false
            }
        } finally {
            attached.countDown()
        }
        observer!!.awaitBarrier("observing release during commit")
        assertEquals(child.unloads.get(), 0)
        assertTrue(session.assets.loaded)
        rendering.detachSession()
    }

    fun `a throwing commit returns the claim after rollback`() = withSession { rendering, session, child ->
        val failure = IllegalStateException("commit failed")
        session.duringCommit {
            release(session)
            assertEquals(child.unloads.get(), 0)
            throw failure
        }
        child.unloading = { assertSame(rendering.context.environment, rendering.environment) }
        assertSame(runCatching { rendering.attachSession(session) }.exceptionOrNull(), failure)
        assertTrue(failure.suppressed.isEmpty())
    }

    fun `throwing preparation rolls back before unloading`() = withSession { rendering, session, child ->
        val failure = IllegalStateException("broken preparation")
        child.unloading = { assertSame(rendering.context.environment, rendering.environment) }
        val error = runCatching {
            rendering.attachSession(session) {
                release(session)
                assertEquals(child.unloads.get(), 0)
                throw failure
            }
        }.exceptionOrNull()
        assertSame(error, failure)
        assertTrue(failure.suppressed.isEmpty())
    }

    fun `detaching before release permits reattachment and release after detach disposes once`() = withSession { rendering, session, child ->
        repeat(2) {
            rendering.attachSession(session)
            assertSame(rendering.context.session, session)
            rendering.detachSession()
            assertEquals(child.unloads.get(), 0)
        }
        release(session)
    }

    fun `release after commit defers disposal until detach`() = withSession { rendering, session, child ->
        rendering.attachSession(session)
        release(session)
        release(session)
        assertEquals(child.unloads.get(), 0)
        assertTrue(session.assets.loaded)
        rendering.detachSession()
    }

    fun `a join leaves out a menu sprite that still waits for its upload`() = withSession { rendering, session, _ ->
        val context = rendering.context
        val static = context.textures.static
        val files = mapOf("block/stone" to png(16, 16, -1), "block/dirt" to png(16, 32, -1, 0xFF00FF00.toInt())).mapKeys { minecraft("textures/${it.key}.png") } +
            (minecraft("textures/block/dirt.png.mcmeta") to """{"animation":{}}""".toByteArray())
        val atlases = EarlyAtlases.build(EarlyAtlases.Settings(0, TextureFiltering.NONE, 2, 2048), Pack(files), TextureMemory())
        context.textures.early = { CompletableFuture.completedFuture(atlases) }
        fun menu() = (static.uploaded()).filter { (it.loader as? SpriteTextureLoader)?.bound != null }
        fun glyph(id: String) = context.font.getObject(ObjectComponent.AtlasSprite(TextureAtlasType.BLOCKS.atlasId, minecraft(id))) as ObjectCodePointRenderer

        glyph("block/stone")
        context.queue.work()
        assertFalse(glyph("block/stone").pending)
        assertEquals(menu().size, 1)
        val waiting = glyph("block/dirt")
        assertTrue(waiting.pending)
        val animations = static.animator.size

        assertTrue(rendering.attachSession(session, prepared = { assertEquals(menu().size, 1) }))
        assertSame(context.session, session)
        assertTrue(waiting.pending, "uploaded by the join")
        context.queue.work()
        assertEquals(menu().size, 0)
        assertTrue(waiting.pending)
        assertTrue(static.animator.size <= animations)
        rendering.detachSession()
        release(session)
    }

    fun `a join that changes the texture levels drops a menu sprite before reloading the arrays`() = withRunningSession { rendering, session, _ ->
        val context = rendering.context
        val static = context.textures.static
        val files = mapOf(minecraft("textures/block/stone.png") to png(16, 16, -1))
        val atlases = EarlyAtlases.build(EarlyAtlases.Settings(0, TextureFiltering.NONE, 2, 2048), Pack(files), TextureMemory())
        context.textures.early = { CompletableFuture.completedFuture(atlases) }
        fun menu() = static.uploaded().filter { (it.loader as? SpriteTextureLoader)?.bound != null }
        fun glyph() = context.font.getObject(ObjectComponent.AtlasSprite(TextureAtlasType.BLOCKS.atlasId, minecraft("block/stone"))) as ObjectCodePointRenderer

        for (attempt in 0 until 1000) if (glyph().pending) Thread.sleep(10) else break
        assertFalse(glyph().pending)
        val texture = menu().single()
        val data = texture.data

        assertTrue(rendering.attachSession(session))
        assertTrue(static.mipmaps > 0, "the join did not change the texture levels")
        assertSame(texture.data, data, "the join reloaded the menu sprite it drops")
        rendering.detachSession()
        release(session)
    }

    fun `failed registration releases only the rejected claim`() = withSession { rendering, session, child ->
        rendering.attachSession(session)
        val other = createSession()
        val rejected = Child()
        other.assets += rejected
        assertTrue(runCatching { rendering.attachSession(other) }.exceptionOrNull() is IllegalStateException)
        release(other)
        assertEquals(rejected.unloads.get(), 1)
        release(session)
        assertSame(rendering.context.session, session)
        assertEquals(child.unloads.get(), 0)
        rendering.detachSession()
    }

    /** A commit hook can block after publication; the detach queued meanwhile runs before the failed attach is undone. */
    fun `failed commit unloads preparation shaders when detach runs first`() = withRunningSession { rendering, session, _ ->
        val context = rendering.context
        rendering.attachSession(session)
        rendering.detachSession()
        val baseShaders = context.system.shader.toSet()
        val baseNatives = baseShaders.associateWith { it.native as DummyNativeShader }
        val baseLoaded = baseNatives.mapValues { it.value.loaded }
        val baseUnloads = baseNatives.mapValues { it.value.unloads }

        val failure = IllegalStateException("commit failed")
        var playShaders = emptySet<Shader>()
        var detach: Thread? = null
        val detachError = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        session.duringCommit(SystemToastEvent::class.java) {
            assertSame(context.session, session)
            assertNull(context.preparing)
            playShaders = context.system.shader.toSet() - baseShaders
            val thread = Thread({
                try {
                    rendering.detachSession()
                } catch (error: Throwable) {
                    detachError.set(error)
                    throw error
                }
            }, "detach-during-commit")
            detach = thread
            thread.start()
            awaitWaiting(thread)
            throw failure
        }
        val attach = CompletableFuture.runAsync { rendering.attachSession(session) }
        assertSame(awaitFailure(attach, "attach"), failure)
        val thread = detach!!
        thread.join(10_000)
        assertFalse(thread.isAlive, "Concurrent detach did not finish")
        assertNull(context.preparing, "preparing; detach error=${detachError.get()}")
        assertNull(context.session, "session; detach error=${detachError.get()}")
        assertEquals(context.system.shader.toSet(), baseShaders)
        for ((shader, native) in baseNatives) {
            assertEquals(native.loaded, baseLoaded[shader], "Loaded state of $shader")
            assertEquals(native.unloads, baseUnloads[shader], "Unload count of $shader")
        }
        assertTrue(playShaders.isNotEmpty())
        for (shader in playShaders) {
            val native = shader.native as DummyNativeShader
            assertFalse(native.loaded, "$shader stayed loaded")
            assertEquals(native.unloads, 1, "Unload count of $shader")
        }
    }

    /** The frame of the commit is the longest one of a join: it only puts together what was made ahead of it. */
    fun `the GUI atlas and the HUD elements are made before the commit`() = withRunningSession { rendering, session, _ ->
        val gui = rendering.context.renderer[GUIRenderer]!!
        var assets: AssetsManager? = null
        var chat: HUDElement? = null
        assertTrue(rendering.attachSession(session, prepared = {
            assertNull(rendering.context.session)
            assertNull(gui.hud)
            assets = gui.atlas.assets
            chat = gui.nextHud?.built?.get(ChatElement)
        }))
        assertSame(assets, session.assets)
        assertNotNull(chat)
        assertSame(gui.hud!![ChatElement], chat)
        assertNull(gui.nextHud)
        rendering.detachSession()
    }

    fun `a join that ends before its commit keeps no HUD`() = withRunningSession { rendering, session, _ ->
        val gui = rendering.context.renderer[GUIRenderer]!!
        var ready = false
        assertFalse(rendering.attachSession(session, prepared = { ready = gui.nextHud != null }, cancelled = { ready }))
        assertTrue(ready)
        assertNull(gui.nextHud)
        assertNull(gui.hud)
        assertSame(gui.atlas.assets, rendering.environment.assets)
    }

    /** The GUI textures read from it, by the threads that read them */
    private class GuiProbe : MemoryAssetsManager() {
        val threads: MutableSet<Thread> = ConcurrentHashMap.newKeySet()

        private fun read(path: String) {
            if (path.startsWith("textures/gui")) threads += Thread.currentThread()
        }

        override fun listAssets(prefix: String, suffix: String): LinkedHashSet<ResourceLocation> {
            read(prefix)
            return super.listAssets(prefix, suffix)
        }

        override fun getOrNull(path: ResourceLocation): InputStream? {
            read(path.path)
            return super.getOrNull(path)
        }

        override fun getAssetsManager(path: ResourceLocation): AssetsManager? {
            read(path.path)
            return super.getAssetsManager(path)
        }
    }

    /** The join changed the GUI atlas already: the one of the menus is built on the thread of the join, not in a frame */
    fun `a join that ends after its GUI atlas builds the one of the menus off the render thread`() = withRunningSession { rendering, session, _ ->
        val gui = rendering.context.renderer[GUIRenderer]!!
        val probe = GuiProbe()
        rendering.environment.assets += probe

        fun cancelled(at: String, prepared: () -> Unit = {}, cancelled: () -> Boolean) {
            var ended = false
            assertFalse(rendering.attachSession(session, prepared = prepared, cancelled = {
                val now = cancelled()
                if (now && !ended) {
                    ended = true
                    probe.threads.clear()
                }
                now
            }), at)
            assertTrue(ended, at)
            assertTrue(probe.threads.isNotEmpty(), at)
            assertFalse(rendering.context.thread in probe.threads, at)
            assertSame(gui.atlas.assets, rendering.environment.assets, at)
        }
        cancelled("while it prepares", cancelled = { gui.atlas.assets === session.assets })
        var ready = false
        cancelled("at the commit", prepared = { ready = true }, cancelled = { ready })
    }

    /** Some elements follow options from the start */
    fun `an interrupted join unloads the HUD elements it made`() = withRunningSession { rendering, session, _ ->
        val gui = rendering.context.renderer[GUIRenderer]!!
        var ready = false
        var hud: HUDManager? = null
        var lines: DummyNativeShader? = null
        assertFalse(rendering.attachSession(session, prepared = {
            gui.dropNext()
            Thread.currentThread().interrupt()
            assertThrows(InterruptedException::class.java) { gui.preparePlay() }
            assertFalse(Thread.interrupted())
            hud = gui.nextHud
            assertEquals(hud?.built?.size, HUDManager.DEFAULT_ELEMENTS.size)
            // its shader is loaded with the commit only, and the system does not unload one that is not
            lines = hud!!.built[CrosshairHUDElement]!!.let { it.javaClass.getDeclaredField("lines").apply { isAccessible = true }.get(it) as Shader }.native as DummyNativeShader
            lines::loaded.forceSet(false)
            ready = true
        }, cancelled = { ready }))
        assertTrue(hud!!.built.isEmpty())
        assertEquals(lines!!.unloads, 0)
        assertNull(gui.nextHud)
    }

    /** The workers are done before the join waits for them, or not yet */
    fun `waiting for the HUD elements ends with the interruption and after the workers`() = withRunningSession { rendering, _, _ ->
        val hud = HUDManager(rendering.context.renderer[GUIRenderer]!!)
        Thread.currentThread().interrupt()
        assertThrows(InterruptedException::class.java) { hud.await(SimpleLatch(0)) }
        assertFalse(Thread.interrupted())

        val latch = SimpleLatch(1)
        val worker = Thread { Thread.sleep(50); latch.dec() }
        Thread.currentThread().interrupt()
        worker.start()
        assertThrows(InterruptedException::class.java) { hud.await(latch) }
        assertEquals(latch.count, 0)
        assertFalse(Thread.interrupted())
        hud.await(SimpleLatch(0))
    }

    /** Nobody draws a head any more, so nothing asks these caches. */
    fun `the render loop lets expired cache entries go`() = withRunningSession { _, _, _ ->
        val cache = ExpiringCache<String, Int>(1.milliseconds)
        cache.getOrPut("skin") { 1 }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (cache.size > 0) {
            assertTrue(System.nanoTime() < deadline, "The entry is still there")
            Thread.sleep(20)
        }
    }

    fun `the frame profile names the steps of a join`() = withSession { rendering, session, _ ->
        val context = rendering.context
        val profiler = StackedProfiler()
        context.profiler = profiler
        try {
            rendering.attachSession(session)
        } finally {
            context.profiler = null
        }
        val names = HashSet<String>()
        fun visit(segment: StackedSegment) {
            names += segment.name
            segment.children.forEach(::visit)
        }
        visit(profiler.finish())
        assertTrue(names.containsAll(setOf("GUI atlas", "HUD init", "screens", "commit")), "$names")
        rendering.detachSession()
        session.releaseAssets()
    }

    /** A font of its own, recording the threads that list the font definitions */
    private class FontProbe(private val files: MemoryAssetsManager = MemoryAssetsManager()) : AssetsManager by files {
        val threads: MutableSet<Thread> = ConcurrentHashMap.newKeySet()

        init {
            files.push(libreblock("font/probe.json"), """{"providers":[{"type":"space","advances":{"x":4}}]}""")
        }

        override fun list(directory: String): Collection<ResourceLocation> {
            if (directory == "font") threads += Thread.currentThread()
            return files.list(directory)
        }
    }

    /** Leaving a session builds the fonts of the menus on the leaving thread; the render thread only uploads them. */
    fun `detach builds the menu fonts off the render thread`() = withRunningSession { rendering, session, _ ->
        val context = rendering.context
        val probe = FontProbe()
        rendering.environment.assets += probe
        assertTrue(rendering.attachSession(session))
        val revision = context.fontRevision
        probe.threads.clear()

        rendering.detachSession()
        val reloaded = CountDownLatch(1)
        rendering.runOnRenderThread { context.queue += { reloaded.countDown() } }
        assertTrue(reloaded.await(30, TimeUnit.SECONDS), "the queued font reload did not run")

        assertEquals(context.fontRevision, revision + 1, "the menu fonts were not reloaded")
        assertEquals(probe.threads, setOf(Thread.currentThread()), "the fonts were not built only on the leaving thread")
        assertTrue(context.font.resolve(libreblock("probe")) !== context.font.missing, "the built fonts are not the current ones")
    }

    fun `shutdown tail runs when session asset unload throws`() = withRunningSession { rendering, session, child ->
        val context = rendering.context
        val failure = IllegalStateException("asset unload failed")
        child.unloading = { throw failure }
        rendering.attachSession(session)
        assertSame(context.session, session)
        assertSame(Rendering.current, context)
        session.releaseAssets()
        assertEquals(child.unloads.get(), 0)

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val uncaught = CompletableFuture<Throwable>()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            if (thread.name.startsWith("Rendering#")) uncaught.complete(error) else previous?.uncaughtException(thread, error)
        }
        try {
            rendering.stop()
            assertNull(rendering.loop)
            assertNull(Rendering.current)
            assertEquals(child.unloads.get(), 1)
            session.releaseAssets()
            session.onDetached()
            assertEquals(child.unloads.get(), 1, "Repeated disposal")
            assertSame(uncaught.awaitBarrier("Shutdown error"), failure)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
    }
}
