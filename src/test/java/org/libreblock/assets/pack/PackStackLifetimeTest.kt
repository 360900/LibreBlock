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
import kotlin.concurrent.thread

/** Lifetime of the resources opened for a pack stack: replace, unload, readers and concurrent reloads. */
@Timeout(15, unit = TimeUnit.SECONDS)
class PackStackLifetimeTest {
    private val metadata = PackMetadata("test", FormatRange(PackFormat.GAME, PackFormat.GAME))
    private val vanillaPack = PackSources.vanilla { throw IllegalStateException("the vanilla pack uses the base manager") }
    private val stone = ResourceLocation("minecraft", "lifetime.txt")

    /** Blocks [pass] until [open]. */
    private class Gate {
        private val reached = CountDownLatch(1)
        private val opened = CountDownLatch(1)
        fun pass() {
            reached.countDown()
            check(opened.await(5, TimeUnit.SECONDS)) { "gate never opened" }
        }
        fun awaitReached() = assertTrue(reached.await(5, TimeUnit.SECONDS))
        fun open() = opened.countDown()
    }

    private class Worker(action: () -> Unit) {
        @Volatile
        private var failure: Throwable? = null
        private val thread = thread(isDaemon = true) {
            try {
                action()
            } catch (error: Throwable) {
                failure = error
            }
        }

        fun join() {
            thread.join(5_000)
            assertFalse(thread.isAlive)
            failure?.let { throw it }
        }
    }

    private class MemoryBase(initiallyLoaded: Boolean = true) : AssetsManager {
        @Volatile
        override var loaded = initiallyLoaded
        var loads = 0
        var unloads = 0
        var readsAfterUnload = 0
        var onLoad: (() -> Unit)? = null
        var onRead: (() -> Unit)? = null

        override val namespaces = setOf("minecraft")
        override fun load(latch: AbstractLatch?) {
            loads++
            onLoad?.invoke()
            loaded = true
        }

        override fun unload() {
            unloads++
            loaded = false
        }

        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? {
            if (path.path != "lifetime.txt") return null
            onRead?.invoke()
            if (!loaded) readsAfterUnload++
            return ByteArrayInputStream("base".toByteArray())
        }
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path.path == "lifetime.txt") this else null
        override fun list(directory: String) = emptyList<ResourceLocation>()
    }

    private class Tracked(private val value: String, var closeFailure: Throwable? = null) : PackResources {
        override val name = value
        override val namespaces = setOf("minecraft")
        var onRead: (() -> Unit)? = null
        var closes = 0
        var usesAfterClose = 0

        override fun root(file: String): ByteArray? = null

        override fun read(namespace: String, path: String): ByteArray? {
            onRead?.invoke()
            if (closes > 0) usesAfterClose++
            return if (path == "lifetime.txt") value.toByteArray() else null
        }

        override fun list(namespace: String, directory: String) = listOf("lifetime.txt")

        override fun close() {
            closes++
            closeFailure?.let { throw it }
        }
    }

    private fun pack(id: String, opener: () -> PackResources) =
        Pack(id, id, PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata, opener)

    private fun pack(resources: Tracked) = pack(resources.name) { resources }

    private fun manager(base: MemoryBase, vararg packs: Pack) = PackStackAssetsManager(base, listOf(vanillaPack, *packs)).apply { load() }

    private fun PackStackAssetsManager.read() = getOrNull(stone)?.use { it.readBytes().decodeToString() }

    private fun PackStackAssetsManager.assertUnloaded() {
        assertFalse(loaded)
        assertTrue(useStack { it.packs.isEmpty() })
    }

    @Test
    fun `replace closes only the previous resources once`() {
        val first = Tracked("first")
        val second = Tracked("second")
        val manager = manager(MemoryBase(), pack(first))
        assertEquals("first", manager.read())
        manager.reload(listOf(vanillaPack, pack(second)))
        assertEquals(1, first.closes)
        assertEquals(0, second.closes)
        assertEquals("second", manager.read())

        manager.unload()
        manager.unload()
        assertEquals(1, first.closes)
        assertEquals(1, second.closes)
        manager.assertUnloaded()
    }

    @Test
    fun `throwing closes still publish the replacement and dispose every old resource once`() {
        val firstFailure = IllegalStateException("first close")
        val secondFailure = IllegalArgumentException("second close")
        val first = Tracked("first", firstFailure)
        val second = Tracked("second", secondFailure)
        val replacement = Tracked("new")
        val manager = manager(MemoryBase(), pack(first), pack(second))

        val thrown = assertThrows(IllegalStateException::class.java) { manager.reload(listOf(vanillaPack, pack(replacement))) }
        assertSame(firstFailure, thrown)
        assertEquals(listOf(secondFailure), thrown.suppressed.toList())
        assertEquals(1, first.closes)
        assertEquals(1, second.closes)
        assertEquals("new", manager.read())

        replacement.closeFailure = firstFailure
        assertSame(firstFailure, assertThrows(IllegalStateException::class.java) { manager.unload() })
        assertEquals(1, replacement.closes)
        manager.assertUnloaded()
    }

    @Test
    fun `load after unload reopens the current selection`() {
        val base = MemoryBase()
        val opened = mutableListOf<Tracked>()
        val manager = manager(base, pack("reopenable") { Tracked("value-${opened.size + 1}").also { opened += it } })
        assertEquals("value-1", manager.read())
        manager.unload()
        assertEquals(1, opened.single().closes)
        assertEquals(1, base.unloads)
        manager.assertUnloaded()

        manager.load()
        assertEquals(1, base.loads)
        assertEquals("value-2", manager.read())
        assertEquals(0, opened[1].closes)
        manager.unload()
        assertEquals(1, opened[1].closes)
        assertEquals(2, base.unloads)
    }

    @Test
    fun `a failed open disposes partial resources and keeps the primary error and previous stack`() {
        val old = Tracked("old")
        val closeFailure = IllegalStateException("close failed")
        val partial = Tracked("partial", closeFailure)
        val failure = IOException("broken opener")
        val manager = manager(MemoryBase(), pack(old))

        val thrown = assertThrows(IOException::class.java) { manager.reload(listOf(vanillaPack, pack(partial), pack("broken") { throw failure })) }
        assertSame(failure, thrown)
        assertEquals(listOf(closeFailure), thrown.suppressed.toList())
        assertEquals(1, partial.closes)
        assertEquals(0, old.closes)
        assertEquals("old", manager.read())
        assertEquals(listOf("old"), manager.packs.drop(1).map { it.id })
    }

    @Test
    fun `an interrupted open disposes opened resources and does not publish`() {
        val old = Tracked("old")
        val first = Tracked("first")
        val interrupted = Tracked("interrupted")
        val manager = manager(MemoryBase(), pack(old))
        val worker = Worker {
            try {
                assertThrows(InterruptedException::class.java) {
                    manager.reload(listOf(vanillaPack, pack(first), pack("interrupted") { Thread.currentThread().interrupt(); interrupted }))
                }
            } finally {
                Thread.interrupted()
            }
        }
        worker.join()
        assertEquals(1, first.closes)
        assertEquals(1, interrupted.closes)
        assertEquals(0, old.closes)
        assertEquals("old", manager.read())
    }

    @Test
    fun `parent teardown unloads the stack and a late reload does not reopen it`() {
        val old = Tracked("old")
        val manager = PackStackAssetsManager(MemoryBase(), listOf(vanillaPack, pack(old)))
        val session = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
        session += manager
        session.load()
        assertTrue(manager.loaded)

        session.unload()
        assertEquals(1, old.closes)
        manager.reload(listOf(vanillaPack, pack("late") { error("opened after unload") }))
        manager.assertUnloaded()
    }

    @Test
    fun `a reload superseded during its open never publishes and disposes once`() {
        val old = Tracked("old")
        val first = Tracked("first", IllegalStateException("discard close failed"))
        val older = Tracked("older")
        val newer = Tracked("newer")
        val gate = Gate()
        val manager = manager(MemoryBase(), pack(old))
        val worker = Worker { manager.reload(listOf(vanillaPack, pack(first), pack("older") { gate.pass(); older })) }
        try {
            gate.awaitReached()
            manager.reload(listOf(vanillaPack, pack(newer)))
            assertEquals(1, old.closes)
            assertEquals("newer", manager.read())
        } finally {
            gate.open()
        }
        worker.join()
        assertEquals(1, first.closes)
        assertEquals(1, older.closes)
        assertEquals(0, newer.closes)
        assertEquals("newer", manager.read())
        assertEquals(listOf("newer"), manager.packs.drop(1).map { it.id })
    }

    @Test
    fun `unload during an open does not wait for it and the open never publishes`() {
        val old = Tracked("old")
        val replacement = Tracked("new")
        val gate = Gate()
        val manager = manager(MemoryBase(), pack(old))
        val worker = Worker { manager.reload(listOf(vanillaPack, pack("new") { gate.pass(); replacement })) }
        try {
            gate.awaitReached()
            manager.unload()
            assertEquals(1, old.closes)
            manager.assertUnloaded()
        } finally {
            gate.open()
        }
        worker.join()
        assertEquals(1, replacement.closes)
        manager.assertUnloaded()
        assertEquals(listOf("old"), manager.packs.drop(1).map { it.id })
    }

    @Test
    fun `a reader keeps its layers open across a reload until done`() {
        val gate = Gate()
        val old = Tracked("old").apply { onRead = gate::pass }
        val newer = Tracked("new")
        val manager = manager(MemoryBase(), pack(old))
        var value: String? = null
        val reader = Worker { value = TextureAssetAccess.getTopBytes(manager, stone)?.decodeToString() }
        try {
            gate.awaitReached()
            manager.reload(listOf(vanillaPack, pack(newer)))
            assertEquals(0, old.closes)
            assertEquals("new", manager.read())
        } finally {
            gate.open()
        }
        reader.join()
        assertEquals("old", value)
        assertEquals(1, old.closes)
        assertEquals(0, old.usesAfterClose)
    }

    @Test
    fun `a reader keeps its stack open across unload until done`() {
        val gate = Gate()
        val resource = Tracked("value").apply { onRead = gate::pass }
        val manager = manager(MemoryBase(), pack(resource))
        var value: String? = null
        val reader = Worker { value = manager.read() }
        try {
            gate.awaitReached()
            manager.unload()
            manager.assertUnloaded()
            assertEquals(0, resource.closes)
        } finally {
            gate.open()
        }
        reader.join()
        assertEquals("value", value)
        assertEquals(1, resource.closes)
        assertEquals(0, resource.usesAfterClose)
    }

    @Test
    fun `base unload waits for an in-flight base read`() {
        val gate = Gate()
        val base = MemoryBase().apply { onRead = gate::pass }
        val manager = manager(base)
        var value: String? = null
        val reader = Worker { value = manager.read() }
        try {
            gate.awaitReached()
            manager.unload()
            manager.assertUnloaded()
            assertEquals(0, base.unloads)
        } finally {
            gate.open()
        }
        reader.join()
        assertEquals("base", value)
        assertEquals(1, base.unloads)
        assertEquals(0, base.readsAfterUnload)
    }

    @Test
    fun `unload during a base load does not wait and leaves the base unloaded`() {
        val gate = Gate()
        val base = MemoryBase(initiallyLoaded = false).apply { onLoad = gate::pass }
        val resource = Tracked("value")
        var opens = 0
        val manager = PackStackAssetsManager(base, listOf(vanillaPack, pack("pack") { opens++; resource }))
        val loader = Worker { manager.load() }
        try {
            gate.awaitReached()
            manager.unload()
            manager.assertUnloaded()
        } finally {
            gate.open()
        }
        loader.join()
        assertEquals(1, base.unloads)
        assertFalse(base.loaded)
        assertEquals(0, opens)
        manager.unload()
        assertEquals(1, base.unloads)

        base.onLoad = null
        manager.load()
        assertEquals("value", manager.read())
        manager.unload()
        assertEquals(2, base.unloads)
    }
}
