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

package org.libreblock.assets.pack

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Lifetime of the resources opened for a pack stack: replace, unload and concurrent reloads. */
@Timeout(15, unit = TimeUnit.SECONDS)
class PackStackLifetimeTest {
    private val metadata = PackMetadata("test", FormatRange(PackFormat.GAME, PackFormat.GAME))
    private val vanillaPack = PackSources.vanilla { throw IllegalStateException("the vanilla pack uses the base manager") }
    private val stone = ResourceLocation("minecraft", "lifetime.txt")

    private class MemoryBase(initiallyLoaded: Boolean = true) : AssetsManager {
        @Volatile
        override var loaded = initiallyLoaded
        val loads = AtomicInteger()
        val unloads = AtomicInteger()
        val readsAfterUnload = AtomicInteger()
        @Volatile
        var onLoad: (() -> Unit)? = null
        @Volatile
        var onRead: (() -> Unit)? = null
        private val files = ConcurrentFiles(mapOf(stoneKey to "base".toByteArray()))

        override val namespaces = setOf("minecraft")
        override fun load(latch: AbstractLatch?) {
            loads.incrementAndGet()
            onLoad?.invoke()
            loaded = true
        }

        override fun unload() {
            unloads.incrementAndGet()
            loaded = false
        }

        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? {
            val bytes = files.get(path) ?: return null
            onRead?.invoke()
            if (!loaded) readsAfterUnload.incrementAndGet()
            return ByteArrayInputStream(bytes)
        }
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (files.contain(path)) this else null
        override fun list(directory: String) = files.keys().filter { it.path.startsWith("$directory/") }.map { it }

        private class ConcurrentFiles(private val initial: Map<String, ByteArray>) {
            private val values = java.util.concurrent.ConcurrentHashMap(initial)
            fun get(path: ResourceLocation) = values[path.toString()]
            fun contain(path: ResourceLocation) = values.containsKey(path.toString())
            fun keys() = values.keys.map { ResourceLocation(it.substringBefore(':'), it.substringAfter(':')) }
        }

        companion object {
            private val stoneKey = "minecraft:lifetime.txt"
        }
    }

    private class TrackedResources(
        private val files: Map<String, ByteArray>,
        var closeFailure: Throwable? = null,
        var onRead: (() -> Unit)? = null,
    ) : PackResources {
        override val name = "tracked"
        override val namespaces = setOf("minecraft")
        val opens = AtomicInteger(1)
        val reads = AtomicInteger()
        val closes = AtomicInteger()
        val readsAfterClose = AtomicInteger()
        val listsAfterClose = AtomicInteger()
        var onList: (() -> Unit)? = null
        @Volatile
        var closed = false

        override fun root(file: String): ByteArray? = null

        override fun read(namespace: String, path: String): ByteArray? {
            reads.incrementAndGet()
            onRead?.invoke()
            if (closed) readsAfterClose.incrementAndGet()
            return files[path]
        }

        override fun list(namespace: String, directory: String): List<String> {
            onList?.invoke()
            if (closed) listsAfterClose.incrementAndGet()
            return files.keys.filter { directory.isEmpty() || it.startsWith("$directory/") }
        }

        override fun close() {
            closes.incrementAndGet()
            closed = true
            closeFailure?.let { throw it }
        }
    }

    private fun pack(id: String, opener: () -> PackResources) =
        Pack(id, id, PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata, opener)

    private fun Thread.joinWithin(millis: Long = 5_000) {
        join(millis)
        assertFalse(isAlive, "thread $name did not finish in $millis ms")
    }

    private fun startThread(name: String, failure: AtomicReference<Throwable?>? = null, action: () -> Unit) =
        Thread({
            try {
                action()
            } catch (error: Throwable) {
                if (failure != null) failure.set(error) else throw error
            }
        }, name).apply {
            isDaemon = true
            start()
        }

    private fun manager(base: MemoryBase, vararg packs: Pack) = PackStackAssetsManager(base, listOf(vanillaPack, *packs))

    @Test
    fun `late reload after a passed loaded check does not open or publish`() {
        val base = MemoryBase()
        val oldResource = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray()))
        val lateResource = TrackedResources(mapOf("lifetime.txt" to "late".toByteArray()))
        val opened = AtomicInteger()
        val latePack = pack("late") {
            opened.incrementAndGet()
            lateResource
        }
        val manager = manager(base, pack("old") { oldResource })
        manager.load()
        val checked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>()
        val reloader = startThread("late-reload", failure) {
            val loaded = manager.loaded
            checked.countDown()
            resume.await(5, TimeUnit.SECONDS)
            if (loaded) manager.reload(listOf(vanillaPack, latePack))
        }
        try {
            assertTrue(checked.await(5, TimeUnit.SECONDS))
            manager.unload()
            assertEquals(1, oldResource.closes.get())
            assertFalse(manager.loaded)
            assertTrue(manager.useStack { it.packs.isEmpty() })
            resume.countDown()
            reloader.joinWithin()
        } finally {
            resume.countDown()
            reloader.join(1_000)
        }
        assertNull(failure.get())
        assertEquals(0, opened.get())
        assertEquals(0, lateResource.closes.get())
        assertTrue(manager.useStack { it.packs.isEmpty() })
        assertFalse(manager.loaded)
        assertEquals(listOf("old"), manager.packs.filter { it.id != PackSources.VANILLA }.map { it.id })
    }

    @Test
    fun `parent teardown unloads the stack and a late reload does not reopen it`() {
        val base = MemoryBase()
        val oldResource = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray()))
        val lateResource = TrackedResources(mapOf("lifetime.txt" to "late".toByteArray()))
        val opened = AtomicInteger()
        val manager = manager(base, pack("old") { oldResource })
        val session = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
        session += manager
        session.load()
        assertTrue(session.loaded)
        assertTrue(manager.loaded)

        session.unload()
        assertEquals(1, oldResource.closes.get())
        assertFalse(manager.loaded)
        assertTrue(manager.useStack { it.packs.isEmpty() })

        manager.reload(listOf(vanillaPack, pack("late") {
            opened.incrementAndGet()
            lateResource
        }))
        assertEquals(0, opened.get())
        assertEquals(0, lateResource.closes.get())
        assertTrue(manager.useStack { it.packs.isEmpty() })
        assertFalse(manager.loaded)
    }

    @Test
    fun `unload during a gated open cancels the reload without waiting and disposes once`() {
        val base = MemoryBase()
        val oldResource = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray()))
        val replacement = TrackedResources(mapOf("lifetime.txt" to "new".toByteArray()))
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val replacementPack = pack("new") {
            started.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
            replacement
        }
        val manager = manager(base, pack("old") { oldResource })
        manager.load()
        val reloadFailure = AtomicReference<Throwable?>()
        val unloaded = CountDownLatch(1)
        val unloadFailure = AtomicReference<Throwable?>()
        val reloader = startThread("gated-reload", reloadFailure) { manager.reload(listOf(vanillaPack, replacementPack)) }
        var unloader: Thread? = null
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            unloader = startThread("unload", unloadFailure) {
                try {
                    manager.unload()
                } finally {
                    unloaded.countDown()
                }
            }
            assertTrue(unloaded.await(2, TimeUnit.SECONDS), "unload waited for the gated opener")
            assertEquals(1, oldResource.closes.get())
            assertFalse(manager.loaded)
            assertTrue(manager.useStack { it.packs.isEmpty() })
            release.countDown()
            reloader.joinWithin()
        } finally {
            release.countDown()
            reloader.join(1_000)
            unloader?.join(1_000)
        }
        assertNull(unloadFailure.get())
        assertNull(reloadFailure.get())
        assertEquals(1, replacement.closes.get())
        assertTrue(manager.useStack { it.packs.isEmpty() })
        assertFalse(manager.loaded)
        assertEquals(listOf("old"), manager.packs.filter { it.id != PackSources.VANILLA }.map { it.id })
    }

    @Test
    fun `ordinary replace closes only the previous resources once`() {
        val base = MemoryBase()
        val first = TrackedResources(mapOf("lifetime.txt" to "first".toByteArray()))
        val second = TrackedResources(mapOf("lifetime.txt" to "second".toByteArray()))
        val manager = manager(base, pack("first") { first })
        manager.load()
        assertEquals("first", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })
        manager.reload(listOf(vanillaPack, pack("second") { second }))
        assertEquals(1, first.closes.get())
        assertEquals(0, second.closes.get())
        assertTrue(manager.loaded)
        assertEquals("second", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })

        manager.unload()
        assertEquals(1, first.closes.get())
        assertEquals(1, second.closes.get())
        assertTrue(manager.useStack { it.packs.isEmpty() })
        assertFalse(manager.loaded)
        manager.unload()
        assertEquals(1, first.closes.get())
        assertEquals(1, second.closes.get())
    }

    @Test
    fun `load after unload reopens the current selection`() {
        val base = MemoryBase()
        val opened = AtomicInteger()
        val resources = mutableListOf<TrackedResources>()
        val reopenable = pack("reopenable") {
            TrackedResources(mapOf("lifetime.txt" to "value-${opened.incrementAndGet()}".toByteArray())).also { resources += it }
        }
        val manager = manager(base, reopenable)
        manager.load()
        assertEquals(1, opened.get())
        assertEquals("value-1", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })
        manager.unload()
        assertEquals(1, resources.single().closes.get())
        assertFalse(manager.loaded)
        assertEquals(1, base.unloads.get())

        manager.load()
        assertEquals(2, opened.get())
        assertEquals(1, base.loads.get())
        assertTrue(manager.loaded)
        assertEquals("value-2", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })
        assertEquals(1, resources[0].closes.get())
        assertEquals(0, resources[1].closes.get())
        manager.unload()
        assertEquals(1, resources[1].closes.get())
        assertEquals(2, base.unloads.get())
    }

    @Test
    fun `a failed open disposes partial resources and keeps the previous stack`() {
        val base = MemoryBase()
        val old = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray()))
        val partial = TrackedResources(mapOf("lifetime.txt" to "partial".toByteArray()))
        val failure = IOException("broken opener")
        val manager = manager(base, pack("old") { old })
        manager.load()

        val thrown = assertThrows(IOException::class.java) {
            manager.reload(listOf(vanillaPack, pack("partial") { partial }, pack("broken") { throw failure }))
        }
        assertSame(failure, thrown)
        assertEquals(1, partial.closes.get())
        assertEquals(0, old.closes.get())
        assertTrue(manager.loaded)
        assertEquals("old", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })
        assertEquals(listOf("old"), manager.packs.filter { it.id != PackSources.VANILLA }.map { it.id })

        manager.unload()
        assertEquals(1, old.closes.get())
    }

    @Test
    fun `a failed open keeps the primary error when disposing a resource also throws`() {
        val base = MemoryBase()
        val old = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray()))
        val closeFailure = IllegalStateException("close failed")
        val partial = TrackedResources(mapOf("lifetime.txt" to "partial".toByteArray()), closeFailure = closeFailure)
        val failure = IOException("broken opener")
        val manager = manager(base, pack("old") { old })
        manager.load()

        val thrown = assertThrows(IOException::class.java) {
            manager.reload(listOf(vanillaPack, pack("partial") { partial }, pack("broken") { throw failure }))
        }
        assertSame(failure, thrown)
        assertEquals(listOf(closeFailure), thrown.suppressed.toList())
        assertEquals(1, partial.closes.get())
        assertEquals(0, old.closes.get())
        assertTrue(manager.loaded)
        manager.unload()
        assertEquals(1, old.closes.get())
    }

    @Test
    fun `an interrupted open disposes opened resources and does not publish`() {
        val base = MemoryBase()
        val old = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray()))
        val first = TrackedResources(mapOf("lifetime.txt" to "first".toByteArray()))
        val interrupted = TrackedResources(mapOf("lifetime.txt" to "interrupted".toByteArray()))
        val manager = manager(base, pack("old") { old })
        manager.load()
        val interruption = AtomicReference<Throwable?>()
        val worker = startThread("interrupted-open") {
            try {
                manager.reload(listOf(
                    vanillaPack,
                    pack("first") { first },
                    pack("interrupted") {
                        Thread.currentThread().interrupt()
                        interrupted
                    },
                ))
            } catch (error: Throwable) {
                interruption.set(error)
            } finally {
                Thread.interrupted()
            }
        }
        worker.joinWithin()
        assertTrue(interruption.get() is InterruptedException)
        assertEquals(1, first.closes.get())
        assertEquals(1, interrupted.closes.get())
        assertEquals(0, old.closes.get())
        assertTrue(manager.loaded)
        assertEquals("old", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })
        manager.unload()
        assertEquals(1, old.closes.get())
    }

    @Test
    fun `a pre-interrupted reload does not call any opener`() {
        val base = MemoryBase()
        val old = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray()))
        val opened = AtomicInteger()
        val newResource = TrackedResources(mapOf("lifetime.txt" to "new".toByteArray()))
        val manager = manager(base, pack("old") { old })
        manager.load()
        val interruption = AtomicReference<Throwable?>()
        val worker = startThread("pre-interrupted-open") {
            Thread.currentThread().interrupt()
            try {
                manager.reload(listOf(vanillaPack, pack("new") {
                    opened.incrementAndGet()
                    newResource
                }))
            } catch (error: Throwable) {
                interruption.set(error)
            }
        }
        worker.joinWithin()
        assertTrue(interruption.get() is InterruptedException)
        assertEquals(0, opened.get())
        assertEquals(0, newResource.closes.get())
        assertEquals(0, old.closes.get())
        assertTrue(manager.loaded)
        manager.unload()
        assertEquals(1, old.closes.get())
    }

    @Test
    fun `throwing closes during unload dispose every resource once and clear the stack`() {
        val base = MemoryBase()
        val firstFailure = IllegalStateException("first close")
        val secondFailure = IllegalArgumentException("second close")
        val first = TrackedResources(mapOf("lifetime.txt" to "first".toByteArray()), closeFailure = firstFailure)
        val second = TrackedResources(mapOf("lifetime.txt" to "second".toByteArray()), closeFailure = secondFailure)
        val manager = manager(base, pack("first") { first }, pack("second") { second })
        manager.load()

        val thrown = assertThrows(IllegalStateException::class.java) { manager.unload() }
        assertSame(firstFailure, thrown)
        assertEquals(listOf(secondFailure), thrown.suppressed.toList())
        assertEquals(1, first.closes.get())
        assertEquals(1, second.closes.get())
        assertFalse(manager.loaded)
        assertTrue(manager.useStack { it.packs.isEmpty() })
        manager.unload()
        assertEquals(1, first.closes.get())
        assertEquals(1, second.closes.get())
    }

    @Test
    fun `throwing closes during replace still publish new and dispose all old once`() {
        val base = MemoryBase()
        val firstFailure = IllegalStateException("first close")
        val secondFailure = IllegalArgumentException("second close")
        val first = TrackedResources(mapOf("lifetime.txt" to "first".toByteArray()), closeFailure = firstFailure)
        val second = TrackedResources(mapOf("lifetime.txt" to "second".toByteArray()), closeFailure = secondFailure)
        val replacement = TrackedResources(mapOf("lifetime.txt" to "new".toByteArray()))
        val manager = manager(base, pack("first") { first }, pack("second") { second })
        manager.load()

        val thrown = assertThrows(IllegalStateException::class.java) {
            manager.reload(listOf(vanillaPack, pack("new") { replacement }))
        }
        assertSame(firstFailure, thrown)
        assertEquals(listOf(secondFailure), thrown.suppressed.toList())
        assertEquals(1, first.closes.get())
        assertEquals(1, second.closes.get())
        assertEquals(0, replacement.closes.get())
        assertTrue(manager.loaded)
        assertEquals("new", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })
        manager.unload()
        assertEquals(1, replacement.closes.get())
    }

    @Test
    fun `unload defers closing until an in-flight read finishes`() {
        val base = MemoryBase()
        val reading = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val resource = TrackedResources(mapOf("lifetime.txt" to "value".toByteArray())).apply {
            onRead = {
                reading.countDown()
                assertTrue(resume.await(5, TimeUnit.SECONDS))
            }
        }
        val manager = manager(base, pack("old") { resource })
        manager.load()
        val value = AtomicReference<String?>()
        val failure = AtomicReference<Throwable?>()
        val reader = startThread("reader", failure) {
            value.set(manager.getOrNull(stone)?.use { it.readBytes().decodeToString() })
        }
        val unloaded = CountDownLatch(1)
        val unloadFailure = AtomicReference<Throwable?>()
        var unloader: Thread? = null
        try {
            assertTrue(reading.await(5, TimeUnit.SECONDS))
            unloader = startThread("unload", unloadFailure) {
                try {
                    manager.unload()
                } finally {
                    unloaded.countDown()
                }
            }
            assertTrue(unloaded.await(2, TimeUnit.SECONDS), "unload waited for an in-flight read")
            assertFalse(manager.loaded)
            assertTrue(manager.useStack { it.packs.isEmpty() })
            assertEquals(0, resource.closes.get())
            resume.countDown()
            reader.joinWithin()
            unloader.joinWithin()
        } finally {
            resume.countDown()
            reader.join(1_000)
            unloader?.join(1_000)
        }
        assertNull(failure.get())
        assertNull(unloadFailure.get())
        assertEquals("value", value.get())
        assertEquals(1, resource.closes.get())
        assertEquals(0, resource.readsAfterClose.get())
    }

    @Test
    fun `a newer reload cancels a gated older reload and disposes its opened resource once`() {
        val base = MemoryBase()
        val old = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray()))
        val older = TrackedResources(mapOf("lifetime.txt" to "older".toByteArray()))
        val newer = TrackedResources(mapOf("lifetime.txt" to "newer".toByteArray()))
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val olderPack = pack("older") {
            started.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
            older
        }
        val newerPack = pack("newer") { newer }
        val manager = manager(base, pack("old") { old })
        manager.load()
        val failure = AtomicReference<Throwable?>()
        val olderReloader = startThread("older-reload", failure) { manager.reload(listOf(vanillaPack, olderPack)) }
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            manager.reload(listOf(vanillaPack, newerPack))
            assertEquals(1, old.closes.get())
            assertEquals(0, older.closes.get())
            assertEquals(0, newer.closes.get())
            assertEquals("newer", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })
            release.countDown()
            olderReloader.joinWithin()
        } finally {
            release.countDown()
            olderReloader.join(1_000)
        }
        assertNull(failure.get())
        assertEquals(1, old.closes.get())
        assertEquals(1, older.closes.get())
        assertEquals(0, newer.closes.get())
        assertEquals("newer", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })
        assertEquals(listOf("newer"), manager.packs.filter { it.id != PackSources.VANILLA }.map { it.id })
        manager.unload()
        assertEquals(1, newer.closes.get())
    }

    @Test
    fun `a stale reload closes every opened resource once even when a close throws`() {
        val base = MemoryBase()
        val old = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray()))
        val closeFailure = IllegalStateException("discard close failed")
        val first = TrackedResources(mapOf("lifetime.txt" to "first".toByteArray()))
        val second = TrackedResources(mapOf("lifetime.txt" to "second".toByteArray()), closeFailure = closeFailure)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val manager = manager(base, pack("old") { old })
        manager.load()
        val failure = AtomicReference<Throwable?>()
        val reloader = startThread("stale-reload", failure) {
            manager.reload(listOf(
                vanillaPack,
                pack("first") { first },
                pack("second") {
                    started.countDown()
                    assertTrue(release.await(5, TimeUnit.SECONDS))
                    second
                },
            ))
        }
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            manager.unload()
            assertEquals(1, old.closes.get())
            release.countDown()
            reloader.joinWithin()
        } finally {
            release.countDown()
            reloader.join(1_000)
        }
        assertNull(failure.get())
        assertEquals(1, first.closes.get())
        assertEquals(1, second.closes.get())
        assertTrue(manager.useStack { it.packs.isEmpty() })
        assertFalse(manager.loaded)
    }

    @Test
    fun `unload during a gated base load leaves the base unloaded`() {
        val base = MemoryBase(initiallyLoaded = false)
        val loading = CountDownLatch(1)
        val resume = CountDownLatch(1)
        base.onLoad = {
            loading.countDown()
            assertTrue(resume.await(5, TimeUnit.SECONDS))
        }
        val resource = TrackedResources(mapOf("lifetime.txt" to "value".toByteArray()))
        val opened = AtomicInteger()
        val manager = manager(base, pack("pack") {
            opened.incrementAndGet()
            resource
        })
        val loaderFailure = AtomicReference<Throwable?>()
        val loader = startThread("base-load", loaderFailure) { manager.load() }
        val unloadFailure = AtomicReference<Throwable?>()
        var unloader: Thread? = null
        try {
            assertTrue(loading.await(5, TimeUnit.SECONDS))
            val unloaded = CountDownLatch(1)
            unloader = startThread("base-unload", unloadFailure) {
                try {
                    manager.unload()
                } finally {
                    unloaded.countDown()
                }
            }
            assertTrue(unloaded.await(2, TimeUnit.SECONDS), "unload waited for a gated base load")
            assertFalse(manager.loaded)
            assertTrue(manager.useStack { it.packs.isEmpty() })
            resume.countDown()
            loader.joinWithin()
            unloader.joinWithin()
        } finally {
            resume.countDown()
            loader.join(1_000)
            unloader?.join(1_000)
        }
        assertNull(loaderFailure.get())
        assertNull(unloadFailure.get())
        assertEquals(1, base.unloads.get())
        assertFalse(base.loaded)
        assertFalse(manager.loaded)
        assertTrue(manager.useStack { it.packs.isEmpty() })
        assertEquals(0, opened.get())
        assertEquals(0, resource.closes.get())

        manager.unload()
        assertEquals(1, base.unloads.get())
        base.onLoad = null
        manager.load()
        assertTrue(manager.loaded)
        assertEquals(1, opened.get())
        assertEquals("value", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })
        manager.unload()
        assertEquals(2, base.unloads.get())
        assertFalse(base.loaded)
    }

    @Test
    fun `unload defers base unload until an in-flight vanilla read finishes`() {
        val base = MemoryBase()
        val reading = CountDownLatch(1)
        val resume = CountDownLatch(1)
        base.onRead = {
            reading.countDown()
            assertTrue(resume.await(5, TimeUnit.SECONDS))
        }
        val manager = manager(base)
        manager.load()
        val value = AtomicReference<String?>()
        val failure = AtomicReference<Throwable?>()
        val reader = startThread("vanilla-reader", failure) {
            value.set(manager.getOrNull(stone)?.use { it.readBytes().decodeToString() })
        }
        val unloadFailure = AtomicReference<Throwable?>()
        val unloaded = CountDownLatch(1)
        var unloader: Thread? = null
        try {
            assertTrue(reading.await(5, TimeUnit.SECONDS))
            unloader = startThread("vanilla-unload", unloadFailure) {
                try {
                    manager.unload()
                } finally {
                    unloaded.countDown()
                }
            }
            assertTrue(unloaded.await(2, TimeUnit.SECONDS), "unload waited for an in-flight base read")
            assertFalse(manager.loaded)
            assertTrue(manager.useStack { it.packs.isEmpty() })
            assertEquals(0, base.unloads.get())
            assertTrue(base.loaded)
            resume.countDown()
            reader.joinWithin()
            unloader.joinWithin()
        } finally {
            resume.countDown()
            reader.join(1_000)
            unloader?.join(1_000)
        }
        assertNull(failure.get())
        assertNull(unloadFailure.get())
        assertEquals("base", value.get())
        assertEquals(1, base.unloads.get())
        assertFalse(base.loaded)
        assertEquals(0, base.readsAfterUnload.get())
    }

    @Test
    fun `reload during a scoped layers read keeps the old layers open until done`() {
        val base = MemoryBase()
        val reading = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val old = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray())).apply {
            onRead = {
                reading.countDown()
                assertTrue(resume.await(5, TimeUnit.SECONDS))
            }
        }
        val newer = TrackedResources(mapOf("lifetime.txt" to "new".toByteArray()))
        val manager = manager(base, pack("old") { old })
        manager.load()
        val value = AtomicReference<String?>()
        val failure = AtomicReference<Throwable?>()
        val reader = startThread("layers-reader", failure) {
            value.set(TextureAssetAccess.getTopBytes(manager, stone)?.decodeToString())
        }
        try {
            assertTrue(reading.await(5, TimeUnit.SECONDS))
            manager.reload(listOf(vanillaPack, pack("new") { newer }))
            assertEquals(0, old.closes.get())
            assertFalse(old.closed)
            resume.countDown()
            reader.joinWithin()
        } finally {
            resume.countDown()
            reader.join(1_000)
        }
        assertNull(failure.get())
        assertEquals("old", value.get())
        assertEquals(1, old.closes.get())
        assertEquals(0, old.readsAfterClose.get())
        assertEquals(0, newer.closes.get())
        assertEquals("new", manager.getOrNull(stone)!!.use { it.readBytes().decodeToString() })
        manager.unload()
        assertEquals(1, newer.closes.get())
    }

    @Test
    fun `unload during a scoped layers iteration keeps the old layers open until done`() {
        val base = MemoryBase()
        val listing = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val old = TrackedResources(mapOf("lifetime.txt" to "old".toByteArray())).apply {
            onList = {
                listing.countDown()
                assertTrue(resume.await(5, TimeUnit.SECONDS))
            }
        }
        val manager = manager(base, pack("old") { old })
        manager.load()
        val value = AtomicReference<List<ResourceLocation>?>()
        val failure = AtomicReference<Throwable?>()
        val reader = startThread("layers-lister", failure) {
            value.set(TextureAssetAccess.listTop(manager, "life", ".txt"))
        }
        val unloadFailure = AtomicReference<Throwable?>()
        val unloaded = CountDownLatch(1)
        var unloader: Thread? = null
        try {
            assertTrue(listing.await(5, TimeUnit.SECONDS))
            unloader = startThread("layers-unload", unloadFailure) {
                try {
                    manager.unload()
                } finally {
                    unloaded.countDown()
                }
            }
            assertTrue(unloaded.await(2, TimeUnit.SECONDS), "unload waited for an in-flight layer listing")
            assertFalse(manager.loaded)
            assertTrue(manager.useStack { it.packs.isEmpty() })
            assertEquals(0, old.closes.get())
            resume.countDown()
            reader.joinWithin()
            unloader.joinWithin()
        } finally {
            resume.countDown()
            reader.join(1_000)
            unloader?.join(1_000)
        }
        assertNull(failure.get())
        assertNull(unloadFailure.get())
        assertEquals(listOf(stone), value.get())
        assertEquals(1, old.closes.get())
        assertEquals(0, old.listsAfterClose.get())
    }
}
