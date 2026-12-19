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

package org.libreblock.gui.rendering.gui.gui.screen.social

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.language.manager.LanguageManager
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** The social interactions screen title on a hosted world. */
@Test(groups = ["gui"])
class SocialInteractionsScreenTest {

    private fun hosted(name: String, host: String) = SingleplayerManager::class.java.allocate().apply {
        this::world.forceSet(SingleplayerWorld(name = name))
        SingleplayerManager::class.java.getDeclaredField("player").apply { isAccessible = true }.set(this, host)
    }

    fun `title names the hosted server by its message of the day`() {
        val session = createSession()
        val translators = (session.language as LanguageManager).translators
        val previous = translators[Namespaces.MINECRAFT]
        translators[Namespaces.MINECRAFT] = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) = TextComponent("$key(${data.joinToString()})")
        }
        SingleplayerSessions.attach(session, hosted("New World", "Tester"))
        try {
            assertEquals(SocialInteractionsScreen.title(session).plain, "${minecraft("gui.player_interactions.title.full")}(Tester - New World)")
        } finally {
            SingleplayerSessions.detach(session)
            if (previous == null) translators -= Namespaces.MINECRAFT else translators[Namespaces.MINECRAFT] = previous
        }
    }
}
