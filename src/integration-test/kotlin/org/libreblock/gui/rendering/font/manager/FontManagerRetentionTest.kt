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

package org.libreblock.gui.rendering.font.manager

import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.ref.WeakReference

/** The font options observers a font manager puts on the profiles do not keep it alive once its client stopped. */
@Test(groups = ["rendering"], singleThreaded = true)
class FontManagerRetentionTest {

    private fun stoppedFonts(profiles: SelectedProfiles): WeakReference<FontManager> {
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            return WeakReference(client.context.font)
        } finally {
            client.stop()
        }
    }

    fun `profiles outliving a client do not keep its fonts`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        val fonts = stoppedFonts(profiles)
        // The render thread's current context is kept until the next client replaces it.
        stoppedFonts(profiles)
        val end = System.nanoTime() + 20_000_000_000L
        while (fonts.get() != null && System.nanoTime() < end) {
            System.gc()
            Thread.sleep(50)
        }
        assertNull(fonts.get())

        // The options still reach a live manager through the observers it holds.
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val revision = client.context.fontRevision
            profiles.gui.forceUnicodeFont = !profiles.gui.forceUnicodeFont
            assertTrue(client.context.fontRevision > revision)
        } finally {
            client.stop()
        }
    }
}
