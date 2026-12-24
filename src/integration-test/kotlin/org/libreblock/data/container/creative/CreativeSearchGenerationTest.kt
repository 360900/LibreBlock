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
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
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

private fun PlaySession.paper(key: String) = ItemStack(registries.item[minecraft("paper")]!!, components = ItemComponents(mapOf(minecraft("item_name") to mapOf("translate" to key))))

private fun <T> background(action: () -> T) = FutureTask(action).also { Thread.ofPlatform().daemon().start(it) }

/** ui/creative-inventory 31–33, 37; data/resource-packs 37. */
@Test(groups = ["creative"])
class CreativeSearchGenerationTest {
    fun `a tab rebuild indexes replaced decoded text and numeric holders`() {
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
        assertTrue(creative.update(false))
        verify("Mirelight", "Cloudpine", 0)
        replace("Cloudpine", true)
        assertTrue(creative.update(false))
        verify("Cloudpine", "Mirelight", 1)
    }

    fun `the search follows repeated assignments and copies a reused entry list`() {
        val session = CreativeTestUtil.session()
        val search = session.player.items.creative.search
        val key = "lb.lantern"
        val stack = session.paper(key)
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

    fun `queries during a build read the last index and translator reentry is free`() {
        val session = CreativeTestUtil.session()
        val search = session.player.items.creative.search
        val paper = session.registries.stack("paper")
        val stone = session.registries.stack("stone")
        session.tags = CreativeTestUtil.tags(mapOf(minecraft("rocks") to setOf(stone.item)))
        val gate = SearchGate()
        val armed = AtomicBoolean()
        val called = AtomicBoolean()
        session.language = SearchLanguage {
            if (!armed.get()) return@SearchLanguage
            gate.pause()
            if (!called.getAndSet(true)) assertSame(search.search("").single(), paper)
        }
        search.rebuild(listOf(paper), session)
        armed.set(true)
        val build = background { search.rebuild(listOf(stone), session) }
        gate.duringBuild {
            assertSame(search.search("paper").single(), paper)
            assertSame(search.search("").single(), paper)
            assertTrue(search.search("paper", connected = false).isEmpty())
            assertTrue(search.search("#rocks").isEmpty())
        }
        build.get(5, TimeUnit.SECONDS)
        assertTrue(called.get())
        assertSame(search.search("stone").single(), stone)
        assertSame(search.search("#rocks").single(), stone)
        assertTrue(search.search("paper").isEmpty())
    }

    fun `a tab rebuild does not wait for the index but a search does`() {
        val session = CreativeTestUtil.session()
        val creative = session.player.items.creative
        val gate = SearchGate()
        session.language = SearchLanguage { gate.pause() }
        val update = background { creative.update(false) }
        lateinit var search: FutureTask<List<ItemStack>>
        gate.duringBuild {
            assertTrue(update.get(5, TimeUnit.SECONDS))
            search = background { creative.search.search("stone") }
            expectThrows(TimeoutException::class.java) { search.get(200, TimeUnit.MILLISECONDS) }
        }
        assertTrue(search.get(10, TimeUnit.SECONDS).any { it.id == "stone" })
    }

    fun `a rebuild queued behind a reload publishes last`() {
        val session = CreativeTestUtil.session()
        val search = session.player.items.creative.search
        val key = "lb.lantern"
        val stack = session.paper(key)
        val stone = session.registries.stack("stone")
        session.language = GameLanguage(mapOf(key to "Shoreglass"))
        search.rebuild(listOf(stack), session)
        val gate = SearchGate()
        val reload = background { session.language = Language(arrayOf(SearchLanguage { gate.pause() }, GameLanguage(mapOf(key to "Seafrost")))) }
        lateinit var rebuild: FutureTask<Unit>
        gate.duringBuild {
            assertSame(search.search("shoreglass").single(), stack)
            rebuild = background { search.rebuild(listOf(stack, stone), session) }
        }
        reload.get(5, TimeUnit.SECONDS)
        rebuild.get(5, TimeUnit.SECONDS)
        assertEquals(search.search(""), listOf(stack, stone))
        assertEquals(search.search("seafrost"), listOf(stack))
        assertTrue(search.search("shoreglass").isEmpty())
    }

    fun `a session's reloads and tags reach only its own search`() {
        val old = CreativeTestUtil.session()
        val next = CreativeTestUtil.session()
        val key = "lb.lantern"
        val table = mutableMapOf(key to "Shoreglass")
        val language = GameLanguage(table)
        val a = old.paper(key)
        val b = next.paper(key)
        old.language = language
        next.language = language
        old.player.items.creative.search.rebuild(listOf(a), old)
        next.player.items.creative.search.rebuild(listOf(b), next)
        table[key] = "Seafrost"
        old.language = language
        assertEquals(old.player.items.creative.search.search("seafrost"), listOf(a))
        assertEquals(next.player.items.creative.search.search("shoreglass"), listOf(b))
        old.tags = CreativeTestUtil.tags(mapOf(minecraft("rocks") to setOf(a.item)))
        old.player.items.creative.onTags()
        assertEquals(old.player.items.creative.search.search("#rocks"), listOf(a))
        assertTrue(next.player.items.creative.search.search("#rocks").isEmpty())
        old.language = GameLanguage(mapOf(key to "Mirelight"))
        assertEquals(old.player.items.creative.search.search("mirelight"), listOf(a))
        assertEquals(next.player.items.creative.search.search("shoreglass"), listOf(b))
    }

    fun `a failed translation keeps the last index and the next reload recovers`() {
        val session = CreativeTestUtil.session()
        val search = session.player.items.creative.search
        val stone = session.registries.stack("stone")
        val error = IllegalStateException("synthetic translation failure")
        session.tags = CreativeTestUtil.tags(mapOf(minecraft("rocks") to setOf(stone.item)))
        session.language = SearchLanguage { throw error }
        assertSame(expectThrows(IllegalStateException::class.java) { search.rebuild(listOf(stone), session) }, error)
        assertTrue(search.search("").isEmpty())
        session.player.items.creative.onTags()
        assertTrue(search.search("#rocks").isEmpty())
        session.language = CreativeTestUtil.language
        assertEquals(search.search("stone"), listOf(stone))
        assertEquals(search.search("#rocks"), listOf(stone))
    }
}
