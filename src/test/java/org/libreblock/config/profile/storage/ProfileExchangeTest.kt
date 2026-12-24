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


package org.libreblock.config.profile.storage

import com.fasterxml.jackson.databind.JsonNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.delegate.AbstractProfileDelegate
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.eros.server.entries.ErosServer
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.singleplayer.SingleplayerProfile
import org.libreblock.util.json.Jackson
import java.io.File
import java.lang.reflect.Modifier
import java.net.URI

class ProfileExchangeTest {

    private class Storage(override val name: String) : ProfileStorage {
        var changes = 0
        override val url: URI? get() = null
        override fun invalidate() {
            changes++
        }
    }

    private fun json(profile: Profile): JsonNode = Jackson.MAPPER.valueToTree(profile)

    /** Changes every boolean value of [value] and returns how many there were. */
    @Suppress("UNCHECKED_CAST")
    private fun flip(value: Any): Int {
        var count = 0
        for (field in value.javaClass.declaredFields) {
            if (Modifier.isStatic(field.modifiers) || field.type.isPrimitive || !field.type.name.startsWith("org.libreblock.config.profile.")) continue
            field.isAccessible = true
            when (val child = field[value] ?: continue) {
                is Profile, is ProfileStorage -> Unit
                is AbstractProfileDelegate<*> -> (child.get() as? Boolean)?.let { (child as AbstractProfileDelegate<Boolean>).set(!it); count++ }
                else -> count += flip(child)
            }
        }
        return count
    }

    @Test
    fun `every value of every profile type changes places`() {
        for (type in ProfileManagers.map { it.type as ProfileType<*> }) {
            val a = type.create(null)
            val b = type.create(null)
            if (type == SingleplayerProfile) continue // a list of worlds
            assertTrue(flip(b) > 0, "$type")
            val first = json(a)
            val second = json(b)
            assertNotEquals(first, second, "$type")
            ProfileExchange.exchange(a, b)
            assertEquals(second, json(a), "$type")
            assertEquals(first, json(b), "$type")
        }
    }

    @Test
    fun `accounts and the selected one change places`() {
        val (guest, bob) = listOf("Guest", "Bob").map { OfflineAccount(it, null) }
        val a = AccountProfile().apply { entries[guest.id] = guest; selected = guest }
        val b = AccountProfile().apply { entries[bob.id] = bob; selected = bob }
        ProfileExchange.exchange(a, b)
        assertSame(bob, a.selected)
        assertSame(guest, b.selected)
        assertEquals(setOf(bob.id), a.entries.keys.toSet())
        assertEquals(setOf(guest.id), b.entries.keys.toSet())
    }

    @Test
    fun `a server saves the profile it moved to`() {
        val (first, second) = listOf("a", "b").map { Storage(it) }
        val a = ErosProfile(first)
        val b = ErosProfile(second)
        val server = ErosServer(b, "localhost")
        b.server.entries += server
        ProfileExchange.exchange(a, b)
        assertSame(server, a.server.entries.single())
        first.changes = 0
        second.changes = 0
        server.queryVersion = false
        assertEquals(listOf(1, 0), listOf(first.changes, second.changes))
    }

    @Test
    fun `what another thread changes during an update is saved`() {
        val previous = ProfileOptions.saving
        ProfileOptions.saving = false
        try {
            val storage = FileStorage("test", ProfileManagers.first { it is StorageProfileManager<*> } as StorageProfileManager<*>, File("test.json"))
            storage.updating = true
            storage.invalidate()
            assertFalse(storage.invalid)
            Thread { storage.invalidate() }.apply { start(); join() }
            assertTrue(storage.invalid)
        } finally {
            ProfileOptions.saving = previous
        }
    }
}
