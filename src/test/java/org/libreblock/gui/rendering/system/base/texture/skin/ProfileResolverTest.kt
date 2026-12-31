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

package org.libreblock.gui.rendering.system.base.texture.skin

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.ClientOptions
import org.libreblock.data.accounts.types.microsoft.MicrosoftAccount
import org.libreblock.data.accounts.types.microsoft.MicrosoftTokens
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.entities.entities.player.tab.TabList
import org.libreblock.util.account.minecraft.MinecraftTokens
import org.libreblock.util.json.Jackson
import java.io.File
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** other/gaps-6 test vectors, Part 3. */
class ProfileResolverTest {
    @TempDir
    lateinit var dir: File

    private val foo = UUID.fromString("00000000-0000-0000-0000-00000000f00f")
    private var time = ZonedDateTime.of(2026, 12, 12, 10, 0, 0, 0, ZoneOffset.ofHours(1))
    private var nanos = 0L
    private val repository = mutableListOf<String>()
    private val service = mutableListOf<UUID>()
    private var found: Pair<UUID, String>? = null
    private val profiles = HashMap<UUID, PlayerProperties>()

    private val file get() = File(dir, NameStore.FILE)

    private fun resolver(store: NameStore? = NameStore(file) { time }) = ProfileResolver(
        store,
        repository = { repository += it; found },
        service = { service += it; profiles[it] },
        clock = { nanos },
        pool = { it() },
    )

    private fun name(name: String) = ResolvableProfile(null, name, emptyList(), dynamic = true)

    @Test
    fun `player names`() {
        assertTrue(ResolvableProfile.validName(""))
        assertTrue(ResolvableProfile.validName("Alex_1"))
        assertFalse(ResolvableProfile.validName("Steve Two"))
        assertFalse(ResolvableProfile.validName("a".repeat(17)))
        assertFalse(ResolvableProfile.validName("§aSteve"))
    }

    @Test
    fun `the player list wins`() {
        val players = TabList()
        val alex = UUID.randomUUID()
        players.uuid[alex] = PlayerAdditional("Alex_1")
        val resolver = resolver()
        assertEquals(alex, resolver.resolve(name("alex_1"), players).join()!!.id)
        assertEquals(alex, resolver.resolve(ResolvableProfile(alex, null, emptyList(), dynamic = true), players).join()!!.id)
        assertTrue(repository.isEmpty() && service.isEmpty())
    }

    /** Lookups come from the render thread and the workers while packets change the list. */
    @Test
    fun `the player list is only read under its lock and the services are asked without it`() {
        val players = TabList()
        val locked = ArrayList<Boolean>()
        val alex = UUID.randomUUID()
        players::uuid.forceSet(object : HashMap<UUID, PlayerAdditional>() {
            override val entries get() = super.entries.also { locked += Thread.holdsLock(players) }
            override fun get(key: UUID) = super.get(key).also { locked += Thread.holdsLock(players) }
        })
        players.uuid[alex] = PlayerAdditional("Alex_1")
        val asked = ArrayList<Boolean>()
        val resolver = ProfileResolver(
            NameStore(file) { time },
            repository = { asked += Thread.holdsLock(players); Pair(foo, "Foo") },
            service = { asked += Thread.holdsLock(players); null },
            clock = { nanos },
            pool = { it() },
        )
        assertEquals(alex, resolver.resolve(name("alex_1"), players).join()!!.id)
        assertEquals(alex, resolver.resolve(ResolvableProfile(alex, null, emptyList(), dynamic = true), players).join()!!.id)
        assertNull(resolver.resolve(name("Foo"), players).join())
        assertEquals(listOf(true, true, true), locked)
        assertEquals(listOf(false, false), asked)
    }

    @Test
    fun `invalid names have no result`() {
        assertNull(resolver().resolve(name("Steve Two"), TabList()).join())
        assertTrue(repository.isEmpty() && service.isEmpty())
        assertEquals(ResolvableProfile.offline("Steve Two"), name("Steve Two").id)
    }

    @Test
    fun `found names resolve through the session service`() {
        found = Pair(foo, "Foo")
        profiles[foo] = PlayerProperties()
        assertEquals(foo, resolver().resolve(name("Foo"), TabList()).join()!!.id)
        assertEquals(listOf("foo"), repository)
        assertEquals(listOf(foo), service)
        val saved = Jackson.MAPPER.readValue(file, List::class.java).single() as Map<*, *>
        assertEquals(mapOf("name" to "Foo", "uuid" to foo.toString(), "expiresOn" to "2027-01-12 10:00:00 +0100"), saved)
    }

    @Test
    fun `unknown names fall back to the partial profile`() {
        val resolver = resolver()
        assertNull(resolver.resolve(name("Foo"), TabList()).join())
        val offline = ResolvableProfile.offline("foo")
        assertEquals(listOf(offline), service)
        val entry = NameStore(file) { time }.saved().single()
        assertEquals(offline to "foo", entry.id to entry.name)
        assertEquals(ResolvableProfile.offline("Foo"), name("Foo").id)

        nanos += 9 * 60_000_000_000L
        assertNull(resolver.resolve(name("Foo"), TabList()).join())
        assertEquals(listOf(offline), service)
        assertEquals(listOf("foo"), repository)

        assertNull(resolver.resolve(name("FOO"), TabList()).join())
        assertEquals(listOf("foo"), repository)
    }

    @Test
    fun `without an account service only the player list is asked`() {
        val players = TabList()
        val alex = UUID.randomUUID()
        players.uuid[alex] = PlayerAdditional("Alex_1")
        val resolver = resolver(null)
        assertEquals(alex, resolver.resolve(name("alex_1"), players).join()!!.id)
        assertNull(resolver.resolve(name("Foo"), players).join())
        assertNull(resolver.resolve(ResolvableProfile(foo, null, emptyList(), dynamic = true), players).join())
        assertTrue(repository.isEmpty() && service.isEmpty())
        assertFalse(file.exists())
    }

    @Test
    fun `only signed-in online accounts use the account services`() {
        assertFalse(ProfileResolver.online(OfflineAccount("Foo", null)))
        val online = MicrosoftAccount(UUID.randomUUID(), null, "Foo", MicrosoftTokens("token", "refresh", Instant.DISTANT_FUTURE), MinecraftTokens("token", Instant.DISTANT_FUTURE), null)
        assertTrue(ProfileResolver.online(online))
        ClientOptions.offlineDeveloperMode = true
        try {
            assertFalse(ProfileResolver.online(online))
        } finally {
            ClientOptions.offlineDeveloperMode = false
        }
    }

    @Test
    fun `no reply from the repository stores nothing`() {
        val resolver = ProfileResolver(NameStore(file) { time }, repository = { repository += it; throw IllegalStateException() }, service = { service += it; null }, clock = { nanos }, pool = { it() })
        assertNull(resolver.resolve(name("Foo"), TabList()).join())
        assertEquals(listOf("foo"), repository)
        assertTrue(service.isEmpty())
        assertFalse(file.exists())
    }

    @Test
    fun `name lookups skip the player list by id`() {
        val store = NameStore(file) { time }
        store.put("foo", foo, "Foo")
        val players = TabList()
        players.uuid[foo] = PlayerAdditional("Bar")
        profiles[foo] = PlayerProperties()
        assertEquals(foo, resolver(store).resolve(name("Foo"), players).join()!!.id)
        assertEquals(listOf(foo), service)
    }

    @Test
    fun `expired entries are asked again`() {
        val store = NameStore(file) { time }
        store.put("foo", foo, "Foo")
        time = time.plusMonths(1).plusSeconds(1)
        assertEquals(ResolvableProfile.offline("foo"), resolver(store).idOf("Foo"))
        assertEquals(listOf("foo"), repository)
    }

    @Test
    fun `the store forgets the names used longest ago`() {
        val store = NameStore(null) { time }
        repeat(NameStore.MAX) { store.put("p$it", UUID(0L, it.toLong()), "p$it") }
        assertNotNull(store["p0"])
        store.put("new", UUID(1L, 0L), "new")
        assertNotNull(store["p0"])
        assertNotNull(store["new"])
        assertNull(store["p1"])
    }

    @Test
    fun `the store keeps the most recent entries first`() {
        val store = NameStore(file) { time }
        repeat(NameStore.MAX + 5) { store.put("p$it", UUID(0L, it.toLong()), "p$it") }
        store["p0"]
        val saved = Jackson.MAPPER.readValue(file, List::class.java)
        assertEquals(NameStore.MAX, saved.size)
        assertEquals("p${NameStore.MAX + 4}", (saved.first() as Map<*, *>)["name"])
        val reloaded = NameStore(file) { time }
        assertEquals("p${NameStore.MAX + 4}", reloaded.saved().first().name)
        assertNull(reloaded["p1"])
    }

    @Test
    fun `a file with more names than the limit is trimmed when it is read`() {
        val names = List(NameStore.MAX + 5) { mapOf("name" to "p$it", "uuid" to UUID(0L, it.toLong()).toString(), "expiresOn" to "2027-01-12 10:00:00 +0100") }
        Jackson.MAPPER.writeValue(file, names)
        val store = NameStore(file) { time }
        assertEquals(NameStore.MAX, Jackson.MAPPER.readValue(file, List::class.java).size)
        assertNotNull(store["p0"])
        assertNull(store["p${NameStore.MAX}"])
        store.put("new", UUID(1L, 0L), "new")
        assertNotNull(store["p${NameStore.MAX - 2}"])
        assertNull(store["p${NameStore.MAX - 1}"])
    }

    @Test
    fun `the name store is replaced in one step`() {
        val store = NameStore(file) { time }
        store.put("foo", foo, "Foo")
        val earlier = java.nio.file.Files.createLink(File(dir, "earlier").toPath(), file.toPath()) // sees every write into the old file
        val before = earlier.toFile().readText()
        store.put("bar", foo, "Bar")
        assertEquals(before, earlier.toFile().readText())
        assertEquals(2, NameStore(file) { time }.saved().size)
    }
}
