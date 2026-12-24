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

package org.libreblock.config.profile

import com.fasterxml.jackson.databind.InjectableValues
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.assets.minecraft.index.IndexAssetsType
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.json.Jackson
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap

/** What a profile file edited by hand changes in the profile the client uses. */
class ProfileReloadTest {
    private val zoom = libreblock("zoom")

    private fun <P : Profile> read(profile: P, json: String) {
        val injectable = InjectableValues.Std().addValue(profile.javaClass, profile).addValue(ProfileStorage::class.java, null)
        Jackson.MAPPER.readerFor(profile.javaClass).withValueToUpdate(profile).with(injectable).readValue<P>(Jackson.MAPPER.readTree(json))
    }

    @Test
    fun `a changed key replaces the old one and is announced`() {
        val profile = ControlsProfile()
        profile.bindings[zoom] = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_C))
        val added = mutableListOf<ResourceLocation>()
        profile::bindings.observeMap(this) { for ((name, _) in it.adds) added += name }

        read(profile, """{"bindings":{"libreblock:zoom":{"action":{"change":["mouse_button_4"]}}}}""")

        assertEquals(mapOf(KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_4)), profile.bindings[zoom]!!.action)
        assertEquals(listOf(zoom), added)
    }

    @Test
    fun `a binding is written and read back`() {
        val profile = ControlsProfile()
        profile.bindings[zoom] = KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4), KeyActions.PRESS to linkedSetOf(KeyCodes.KEY_Z, KeyCodes.KEY_A), ignoreConsumer = true)
        val copy = ControlsProfile()
        read(copy, Jackson.MAPPER.writeValueAsString(profile))
        val binding = copy.bindings[zoom]!!
        assertEquals(profile.bindings[zoom]!!.action, binding.action)
        assertEquals(listOf(KeyCodes.KEY_Z, KeyCodes.KEY_A), binding.action[KeyActions.PRESS]!!.toList())
        assertEquals(true, binding.ignoreConsumer)
    }

    @Test
    fun `a set in the file replaces the default one`() {
        val profile = ResourcesProfile()
        read(profile, """{"assets":{"index_assets_types":["sounds"]}}""")
        assertEquals(setOf(IndexAssetsType.SOUNDS), profile.assets.indexAssetsTypes.toSet())
    }

    @Test
    fun `the selected account may stand before its entry`() {
        val profile = AccountProfile()
        read(profile, """{"selected":"Guest","entries":{"Guest":{"type":"libreblock:offline_account","username":"Guest"}}}""")
        assertEquals("Guest", profile.selected?.username)
    }

    @Test
    fun `another selected account may stand before its entry in a reload`() {
        val profile = AccountProfile()
        read(profile, """{"entries":{"Guest":{"type":"libreblock:offline_account","username":"Guest"}},"selected":"Guest"}""")
        assertEquals("Guest", profile.selected?.username)
        read(profile, """{"selected":"Bob","entries":{"Guest":{"type":"libreblock:offline_account","username":"Guest"},"Bob":{"type":"libreblock:offline_account","username":"Bob"}}}""")
        assertEquals("Bob", profile.selected?.username)
    }
}
