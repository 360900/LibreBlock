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

package org.libreblock.gui.rendering.post

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.stubOverlay
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering_post"], dependsOnGroups = ["rendering"])
class PostEffectManagerIT {

    /** The spectator effect key is not read while an overlay is open. */
    fun `the spectator effect key does nothing under the loading overlay`() {
        val input = InputTestUtil.create()
        val context = input.context
        context::input.forceSet(input)
        val session = createSession()
        context.session = session
        PostEffectManager(context).init()
        val effect = session.camera.effect
        effect.choose(minecraft("creeper"))

        input.stubOverlay(true)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        assertTrue(effect.active)

        input.stubOverlay(false)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        assertFalse(effect.active)
    }
}
