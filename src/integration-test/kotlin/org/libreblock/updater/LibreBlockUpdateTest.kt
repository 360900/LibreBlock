/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.updater

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import de.bixilon.kutil.hash.HashUtil.sha512
import de.bixilon.kutil.url.URLUtil.toURL
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.data.text.ChatComponent
import org.libreblock.properties.LibreBlockP
import org.libreblock.properties.LibreBlockProperties
import org.libreblock.properties.general.GeneralP
import org.testng.Assert.assertFalse
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test


@Test(groups = ["updater"])
class LibreBlockUpdateTest {

    init {
        LibreBlockProperties = LibreBlockP(GeneralP("old", -10L, false, false), null)
    }

    fun `no download link`() {
        LibreBlockUpdate("dummy", "Dummy version", LibreBlockProperties.general.date + 1, true, null, null, ChatComponent.of(":)"))
    }

    fun `correct data`() {
        LibreBlockUpdate("dummy", "Dummy version", LibreBlockProperties.general.date + 1, true, null, DownloadLink("https://bixilon.de/secret-update.jar".toURL(), 123, ByteArray(1).sha512().toHex(), ""), ChatComponent.of(":)"))
    }

    fun `older signature`() {
        assertThrows { LibreBlockUpdate("dummy", "Dummy version", LibreBlockProperties.general.date, true, null, DownloadLink("https://bixilon.de/secret-update.jar".toURL(), 123, ByteArray(1).sha512().toHex(), ""), ChatComponent.of(":)")) }
    }

    fun `a dismissed update is not announced again, the next one is`() {
        fun update(id: String) = LibreBlockUpdate(id, "Version $id", LibreBlockProperties.general.date + 1, true)
        val profile = OtherProfile().updater
        assertTrue(LibreBlockUpdater.announces(update("a"), profile))
        profile.dismiss = "a"
        assertFalse(LibreBlockUpdater.announces(update("a"), profile))
        assertTrue(LibreBlockUpdater.announces(update("b"), profile))
    }
}
