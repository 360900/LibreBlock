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

package org.libreblock.data.language

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.identified.Namespaces.libreblock

class IntegratedLanguageTest {

    @Test
    fun `english text resolves without a session`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        IntegratedLanguage.load("en_us")

        assertEquals("Play Multiplayer", IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("multiplayer.title")).message)
        assertEquals("Version: 1.20.1", IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("server_edit.version"), "1.20.1").message)
        assertEquals("Default", IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("server_profiles.default")).message)
    }
}
