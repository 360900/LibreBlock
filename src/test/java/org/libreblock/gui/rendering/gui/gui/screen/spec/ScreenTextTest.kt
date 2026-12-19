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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.client.server.ServerPinger
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.lang.GameLanguageTest.MemoryPack
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.status.ServerStatus
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ScreenTextTest {

    private fun assets(vararg files: Pair<String, String>) = PriorityAssetsManager().apply { this += MemoryPack(mapOf(*files)) }

    @Test
    fun `without a world the game keys come from the client assets`() {
        ScreenText.invalidate()
        val assets = assets("minecraft:lang/en_us.json" to """{"options.vsync":"VSync","options.videoTitle":"Video Settings"}""")
        val language = ScreenText.client(assets, "en_us")!!
        assertEquals("VSync", language.forceTranslate(minecraft("options.vsync")).message)
        assertEquals("Video Settings", language.forceTranslate(minecraft("options.videoTitle")).message)
    }

    @Test
    fun `the client language is kept until the assets, the code or a reload change it`() {
        ScreenText.invalidate()
        val assets = assets("minecraft:lang/en_us.json" to """{"a":"A"}""")
        val first = ScreenText.client(assets, "en_us")
        assertSame(first, ScreenText.client(assets, "en_us"))
        ScreenText.invalidate()
        assertNotSame(first, ScreenText.client(assets, "en_us"))
        assertNotSame(ScreenText.client(assets, "en_us"), ScreenText.client(assets("minecraft:lang/en_us.json" to """{"a":"B"}"""), "en_us"))
    }

    @Test
    fun `a reload that can not load the language keeps the previous one`() {
        ScreenText.invalidate()
        val files = mutableMapOf("minecraft:lang/en_us.json" to """{"a":"A"}""")
        val assets = PriorityAssetsManager().apply { this += MemoryPack(files) }
        val first = ScreenText.client(assets, "en_us")!!
        val revision = ScreenText.revision
        files["minecraft:lang/en_us.json"] = """{"a":"""
        ScreenText.invalidate()
        assertEquals(revision + 1, ScreenText.revision)
        assertSame(first, ScreenText.client(assets, "en_us"))
        assertEquals("A", ScreenText.client(assets, "en_us")!!.forceTranslate(minecraft("a")).message)
        assertSame(first, ScreenText.client(assets, "xx_yy_missing"))
    }

    /** ui/multiplayer-realms 4.4 and 2.3: server list status lines follow the client language; a new entry keeps LibreBlock's name, the game's names its brand. */
    @Test
    fun `server list texts follow the client language`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        IntegratedLanguage.load("en_us")
        ScreenText.invalidate()
        val assets = assets(
            "minecraft:pack.mcmeta" to """{"language":{"de_de":{"name":"Deutsch","region":"Deutschland"}}}""",
            "minecraft:lang/en_us.json" to """{"multiplayer.status.pinging":"Pinging..."}""",
            "minecraft:lang/de_de.json" to """{"multiplayer.status.pinging":"Pingen...","multiplayer.status.player_count":"%s von %s","selectServer.defaultName":"Brand-Server"}""",
        )
        try {
            ScreenText.client(assets, "de_de")
            assertEquals("Pingen...", ServerPinger.translate("multiplayer.status.pinging").message)
            assertEquals("3 von 20", ServerPinger.playerCount(3, 20).message)
            assertEquals("LibreBlock Server", ServerPinger.defaultName())
            assertEquals("???", ServerPinger.translate("multiplayer.status.unknown").message)
        } finally {
            ScreenText.client(assets("minecraft:lang/en_us.json" to "{}"), "en_us")
        }
    }

    /** A translatable message of the day is looked up in the client language, again after a switch. */
    @Test
    fun `a translatable message of the day follows the client language`() {
        ScreenText.invalidate()
        try {
            ScreenText.client(assets("minecraft:lang/en_us.json" to """{"motd.key":"Hello %s"}"""), "en_us")
            val motd = ServerStatus(mapOf("description" to mapOf("translate" to "motd.key", "fallback" to "Fallback", "with" to listOf("there")))).motd
            assertEquals("Hello there", motd.message)
            ScreenText.client(assets("minecraft:lang/en_us.json" to """{"motd.key":"Hi %s"}"""), "en_us")
            assertEquals("Hi there", motd.message)
        } finally {
            ScreenText.invalidate()
        }
    }

    /** ui/multiplayer-realms 2.3: LibreBlock's own warning text, shown instead of the game's, is translated to German and Japanese. */
    @Test
    fun `the multiplayer warning text has LibreBlock translations`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        val key = libreblock("multiplayerWarning.message")
        try {
            IntegratedLanguage.load("de_de")
            assertTrue(IntegratedLanguage.LANGUAGE.forceTranslate(key).message.startsWith("Das Beitreten zu Servern anderer"))
            IntegratedLanguage.load("ja_jp")
            assertTrue(IntegratedLanguage.LANGUAGE.forceTranslate(key).message.startsWith("他の人が運営するサーバー"))
        } finally {
            IntegratedLanguage.load("en_us")
        }
        assertTrue(IntegratedLanguage.LANGUAGE.forceTranslate(key).message.startsWith("Joining servers run by others"))
    }
}
