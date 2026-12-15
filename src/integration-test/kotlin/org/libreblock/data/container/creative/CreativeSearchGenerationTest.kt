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

package org.libreblock.data.container.creative

import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.language.lang.GameLanguage
import org.libreblock.data.language.manager.Language
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal class SearchLanguage(private val delegate: Translator = CreativeTestUtil.language, val visit: (String?) -> Unit) : Translator {
    override fun template(key: ResourceLocation?): String? {
        visit(key?.path)
        return delegate.template(key)
    }

    override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) =
        delegate.translate(key, parent, restricted, *data).also { visit(key?.path) }
}

/** Stop a real name build at its first translation, before it reaches the generated stacks. */
internal class SearchGate {
    private val first = AtomicBoolean(true)
    private val entered = CountDownLatch(1)
    private val resume = CompletableFuture<Unit>()

    fun pause() {
        if (!first.getAndSet(false)) return
        entered.countDown()
        resume.get(10, TimeUnit.SECONDS)
    }

    fun duringBuild(action: () -> Unit) {
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS), "Name build did not start")
            action()
        } finally {
            resume.complete(Unit)
        }
    }
}

internal fun PlaySession.replaceBooks(vararg descriptions: Pair<Any, Int>) {
    val registry = registries.enchantment
    registry.clear()
    val books = descriptions.mapIndexed { index, (description, levels) ->
        val name = ResourceLocation.of("lb:book_$index")
        val data = mapOf("description" to description, "max_level" to levels)
        registry.add(name, index, data, version, registries)
        name to data
    }
    registries.putSynced(minecraft("enchantment"), books)
}

/** ui/creative-inventory 31–33, 37; data/resource-packs 37. */
@Test(groups = ["creative"])
class CreativeSearchGenerationTest {
    fun `replacement cannot change decoded text or rebind numeric holders in an in-flight build`() {
        val session = CreativeTestUtil.session()
        val registries = session.registries
        val creative = session.player.items.creative
        val search = creative.search
        val painting = minecraft("painting_variant")
        val instrument = minecraft("instrument")
        val first = ResourceLocation.of("lb:first")
        val second = ResourceLocation.of("lb:second")
        fun replace(title: String, reverse: Boolean) {
            val art = mapOf("width" to 1, "height" to 1, "asset_id" to "lb:art", "title" to title)
            registries.motif.clear()
            registries.motif.add(first, 0, art, session.version, registries)
            registries.putSynced(painting, listOf(first to art))
            val horns = listOf(first to mapOf("description" to "Sedgepipe"), second to mapOf("description" to "Loampipe"))
            val ordered = if (reverse) horns.reversed() else horns
            val instruments = registries.syncedRegistry(instrument)!!
            instruments.clear()
            for ((id, entry) in ordered.withIndex()) instruments.add(entry.first, id, entry.second, session.version, registries)
            registries.putSynced(instrument, ordered)
            session.replaceBooks(mapOf("text" to title, "color" to "#A") to 3)
            val song = mapOf("description" to title, "sound_event" to "lb:echo", "length_in_seconds" to 2.0f, "comparator_output" to 1)
            registries.jukeboxSong.clear()
            registries.jukeboxSong.add(minecraft("cat"), 0, song, session.version, registries)
            registries.putSynced(minecraft("jukebox_song"), listOf(minecraft("cat") to song))
        }
        fun verify(title: String, other: String, holder: Int) {
            assertEquals((search.search("sedgepipe").single().components[instrument] as Codecs.IdOr<*>).id, holder)
            assertEquals(search.search(title).map { it.id }, listOf("painting", "music_disc_cat", "enchanted_book", "enchanted_book", "enchanted_book"))
            assertTrue(search.search(other).isEmpty())
            assertEquals(search.search("$title ii").size, 2)
        }

        replace("Mirelight", false)
        val gate = SearchGate()
        session.language = SearchLanguage { gate.pause() }
        assertTrue(creative.update(false))
        gate.duringBuild { replace("Cloudpine", true) }
        verify("Mirelight", "Cloudpine", 0)
        assertTrue(creative.update(false))
        verify("Cloudpine", "Mirelight", 1)
    }

    fun `an independent search follows repeated assignments and snapshots a reused entry list`() {
        val session = CreativeTestUtil.session()
        val search = CreativeSearch()
        val key = "lb.lantern"
        val stack = ItemStack(session.registries.item[minecraft("paper")]!!, components = ItemComponents(mapOf(minecraft("item_name") to mapOf("translate" to key))))
        val table = mutableMapOf(key to "Shoreglass")
        val language = GameLanguage(table)
        session.language = language
        val entries = mutableListOf(stack)
        search.rebuild(entries, session)
        assertEquals(search.search("shoreglass"), listOf(stack))
        entries[0] = session.registries.stack("stone")
        assertSame(search.search("").single(), stack)
        table[key] = "Seafrost"
        session.language = language
        assertEquals(search.search("seafrost"), listOf(stack))
        assertTrue(search.search("shoreglass").isEmpty())
        search.rebuild(entries, session)
        assertSame(search.search("").single(), entries.single())
        assertTrue(search.search("seafrost").isEmpty())
        session.tags = CreativeTestUtil.tags(mapOf(minecraft("rocks") to setOf(entries.single().item)))
        session.player.items.creative.onTags()
        assertSame(search.search("#rocks").single(), entries.single())
    }

    private fun waitingQuery(query: () -> List<ItemStack>): FutureTask<List<ItemStack>> {
        val task = FutureTask(query)
        val waiter = Thread.ofPlatform().daemon().start(task)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        while (waiter.state != Thread.State.WAITING && waiter.isAlive && System.nanoTime() < deadline) Thread.yield()
        assertEquals(waiter.state, Thread.State.WAITING)
        return task
    }

    fun `a superseded build releases its waiter and a late failure cannot replace a new session's index`() {
        val old = CreativeTestUtil.session()
        val next = CreativeTestUtil.session()
        val search = CreativeSearch()
        val gate = SearchGate()
        val finished = CountDownLatch(1)
        old.language = SearchLanguage {
            gate.pause()
            finished.countDown()
            error("obsolete translation")
        }
        val replacement = next.registries.stack("stone")
        search.rebuild(listOf(old.registries.stack("paper")), old)
        gate.duringBuild {
            val waiting = waitingQuery { search.search("stone") }
            val rebuild = FutureTask {
                search.rebuild(listOf(next.registries.stack("paper"), replacement), next)
                old.language = SearchLanguage { error("old session still subscribed") }
            }
            Thread.ofPlatform().daemon().start(rebuild)
            rebuild.get(3, TimeUnit.SECONDS)
            assertSame(waiting.get(3, TimeUnit.SECONDS).single(), replacement)
        }
        assertTrue(finished.await(3, TimeUnit.SECONDS))
        assertSame(search.search("stone").single(), replacement)
    }

    fun `a waiting name query leaves empty and tag queries and translator reentry free`() {
        val session = CreativeTestUtil.session()
        val search = session.player.items.creative.search
        val stone = session.registries.stack("stone")
        val gate = SearchGate()
        val reenter = AtomicBoolean()
        val called = AtomicBoolean()
        session.tags = CreativeTestUtil.tags(mapOf(minecraft("rocks") to setOf(stone.item)))
        session.language = SearchLanguage {
            gate.pause()
            if (reenter.get() && !called.getAndSet(true)) assertSame(search.search("").single(), stone)
        }
        search.rebuild(listOf(stone), session)
        lateinit var query: FutureTask<List<ItemStack>>
        gate.duringBuild {
            query = waitingQuery { search.search("STONE") }
            // Check progress before allowing direct re-entry, so a regression cannot strand the worker.
            val other = FutureTask {
                assertSame(search.search("").single(), stone)
                assertTrue(search.search("stone", connected = false).isEmpty())
                assertSame(search.search("#rocks").single(), stone)
            }
            Thread.ofPlatform().daemon().start(other)
            other.get(3, TimeUnit.SECONDS)
            reenter.set(true)
        }
        assertSame(query.get(5, TimeUnit.SECONDS).single(), stone)
        assertTrue(called.get())
    }

    fun `independent searches follow reloads and tags without sharing entries or ownership`() {
        val session = CreativeTestUtil.session()
        val first = CreativeSearch()
        val second = CreativeSearch()
        val key = "lb.lantern"
        val paper = session.registries.item[minecraft("paper")]!!
        val stone = session.registries.item[minecraft("stone")]!!
        val components = ItemComponents(mapOf(minecraft("item_name") to mapOf("translate" to key)))
        val a = ItemStack(paper, components = components)
        val b = ItemStack(stone, components = components)
        val table = mutableMapOf(key to "Shoreglass")
        val language = GameLanguage(table)
        session.language = language
        first.rebuild(listOf(a), session)
        second.rebuild(listOf(b), session)
        assertEquals(first.search("shoreglass"), listOf(a))
        assertEquals(second.search("shoreglass"), listOf(b))
        table[key] = "Seafrost"
        session.language = language
        assertEquals(first.search("seafrost"), listOf(a))
        assertEquals(second.search("seafrost"), listOf(b))
        assertTrue(first.search("shoreglass").isEmpty())
        assertTrue(second.search("shoreglass").isEmpty())
        session.tags = CreativeTestUtil.tags(mapOf(minecraft("rocks") to setOf(a.item)))
        session.player.items.creative.onTags()
        assertEquals(first.search("#rocks"), listOf(a))
        assertTrue(second.search("#rocks").isEmpty())
        first.rebuild(emptyList(), session)
        assertTrue(first.search("").isEmpty())
        assertSame(second.search("").single(), b)

        val old = CreativeTestUtil.session()
        val next = CreativeTestUtil.session()
        val moved = CreativeSearch()
        moved.rebuild(listOf(old.registries.stack("paper")), old)
        moved.rebuild(listOf(next.registries.stack("stone")), next)
        old.language = SearchLanguage { error("detached owner still subscribed") }
        assertEquals(moved.search("").single().id, "stone")
        assertTrue(moved.search("paper").isEmpty())
    }

    fun `mutable language content is snapshotted per generation and repeated assignments pick up changes`() {
        val session = CreativeTestUtil.session()
        val search = CreativeSearch()
        val key = "lb.livery"
        val table = mutableMapOf(key to "Shoreglass")
        val stack = ItemStack(
            session.registries.item[minecraft("paper")]!!,
            components = ItemComponents(mapOf(minecraft("item_name") to mapOf("translate" to key))),
        )
        val gate = SearchGate()
        val language = Language(arrayOf(SearchLanguage { gate.pause() }, GameLanguage(table)))
        session.language = language
        search.rebuild(listOf(stack), session)
        gate.duringBuild { table[key] = "Seafrost" }
        assertEquals(search.search("shoreglass"), listOf(stack))
        assertTrue(search.search("seafrost").isEmpty())
        session.language = language
        assertEquals(search.search("seafrost"), listOf(stack))
        assertTrue(search.search("shoreglass").isEmpty())
    }

    fun `superseded reloads coalesce to the latest generation and release waiting queries`() {
        val session = CreativeTestUtil.session()
        val search = CreativeSearch()
        val key = "lb.lantern"
        val stack = ItemStack(
            session.registries.item[minecraft("paper")]!!,
            components = ItemComponents(mapOf(minecraft("item_name") to mapOf("translate" to key))),
        )
        val table = mutableMapOf(key to "Shoreglass")
        val gate = SearchGate()
        session.language = Language(arrayOf(SearchLanguage { gate.pause() }, GameLanguage(table)))
        search.rebuild(listOf(stack), session)
        gate.duringBuild {
            val waiter = waitingQuery { search.search("shoreglass") }
            session.language = Language(arrayOf(GameLanguage(mapOf(key to "Seafrost"))))
            session.language = Language(arrayOf(GameLanguage(mapOf(key to "Mirelight"))))
            assertTrue(waiter.get(3, TimeUnit.SECONDS).isEmpty())
            assertSame(search.search("mirelight").single(), stack)
            assertTrue(search.search("seafrost").isEmpty())
        }
        assertEquals(search.search("mirelight"), listOf(stack))
        assertTrue(search.search("shoreglass").isEmpty())
        assertTrue(search.search("seafrost").isEmpty())
    }

    fun `a failed translation affects only its name build and the next reload recovers`() {
        val session = CreativeTestUtil.session()
        val search = session.player.items.creative.search
        val stone = session.registries.stack("stone")
        val error = IllegalStateException("synthetic translation failure")
        session.tags = CreativeTestUtil.tags(mapOf(minecraft("rocks") to setOf(stone.item)))
        session.language = SearchLanguage { throw error }
        search.rebuild(listOf(stone), session)
        assertSame(expectThrows(CompletionException::class.java) { search.search("stone") }.cause, error)
        assertEquals(search.search("#rocks"), listOf(stone))
        assertFalse(search.search("").isEmpty())
        session.language = CreativeTestUtil.language
        assertEquals(search.search("stone"), listOf(stone))
    }
}
