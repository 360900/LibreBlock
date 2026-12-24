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

package org.libreblock.gui.rendering.gui.gui.screen.title.account

import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.client.account.MicrosoftAccountFlow
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.util.account.microsoft.DeviceCodeLogin
import org.libreblock.util.account.microsoft.code.MicrosoftDeviceCode
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.net.URI
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@Test(groups = ["rendering"])
class MicrosoftAccountScreenTest {

    fun `a screen on top keeps the code, closing the sign-in ends it`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            val flows = mutableListOf<MicrosoftAccountFlow>()
            val codes = mutableListOf<(MicrosoftDeviceCode) -> Unit>()
            val check = FutureTask {
                val screen = MicrosoftAccountScreen(renderer) { profile ->
                    MicrosoftAccountFlow(profile, obtainDeviceCode = { code, error, success -> codes += code; DeviceCodeLogin(code, error, success) }).also { flows += it }
                }
                gui.push(screen)
                codes.single()(code("FIRST"))
                screen.tick()
                gui.push(object : Menu(renderer) {})
                gui.pop()
                screen.tick()
                assertEquals(flows.size, 1)
                assertEquals(codes.size, 1)
                assertEquals(flows.single().stage, MicrosoftAccountFlow.Stage.WAITING)

                // a code that arrives while the screen is covered
                gui.pop()
                gui.push(screen)
                assertEquals(codes.size, 2)
                gui.push(object : Menu(renderer) {})
                codes.last()(code("SECOND"))
                gui.pop()
                assertEquals(codes.size, 2)
                assertEquals(flows.last().deviceCode!!.userCode, "SECOND")
            }
            client.context.queue += check
            check.get(20, TimeUnit.SECONDS)
        } finally {
            client.stop()
        }
    }

    private fun code(user: String) = MicrosoftDeviceCode("device", user, URI("https://microsoft.com/link").toURL(), 900, 5, "message")
}
