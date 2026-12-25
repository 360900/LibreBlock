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

package org.libreblock.gui.rendering.textures.atlas

import org.junit.jupiter.api.Test
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.session.packRevision
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EarlyAtlasesTest {
    private val settings = EarlyAtlases.Settings(4, TextureFiltering.NONE, 1, 1024)

    private fun assets() = SessionAssetsManager(AssetsManagerProperties(PackProperties(1)))

    @Test
    fun `atlases fit only the packs and settings they were built with`() {
        val assets = assets()
        val atlases = EarlyAtlases(settings, assets.packRevision, TextureAtlasRegistry(emptyMap()))
        assertTrue(atlases.fits(settings.copy(), assets))
        assertFalse(atlases.fits(settings, assets()))
        assertFalse(atlases.fits(settings.copy(mipmaps = 0), assets))
        assertFalse(atlases.fits(settings.copy(filtering = TextureFiltering.RGSS), assets))
        assertFalse(atlases.fits(settings.copy(maxSide = 512), assets))
    }
}
