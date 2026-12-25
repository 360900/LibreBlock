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

package org.libreblock.gui.rendering

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil.sleep
import org.libreblock.assets.AssetsLoader
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import kotlin.time.Duration.Companion.milliseconds


object RenderTestUtil {
    private var running: Rendering? = null

    /** A running client with a session, shared by the tests of a class; the first one that needs it starts it. */
    val rendering: Rendering @Synchronized get() = running ?: start().also { running = it }
    val context: RenderContext get() = rendering.context

    private fun start(): Rendering {
        val session = createSession(5)
        val latch = SimpleLatch(1)
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load(latch)
        session::error.forceSet(DataObserver(null))
        val rendering = Rendering(RenderEnvironment.from(session))
        rendering.start(latch, audio = false)
        latch.dec()
        while (latch.count > 0) {
            sleep(10.milliseconds)
            session.error?.let { throw it }
        }
        rendering.attachSession(session)
        return rendering
    }

    /** After each class: its loop would take the errors that the client of another class forwards to its own. */
    @Synchronized
    fun end() {
        running?.stop()
        running = null
    }

    fun setRenderingCurrent(context: RenderContext?) {
        val outer = Rendering::class.java
        try {
            outer.getDeclaredField("current").apply { isAccessible = true }.set(null, context)
            return
        } catch (_: NoSuchFieldException) {
        }
        val companion = outer.getDeclaredField("companion").apply { isAccessible = true }.get(null)
        companion.javaClass.getDeclaredField("current").apply { isAccessible = true }.set(companion, context)
    }

    fun Renderer.frame() {
        this.prePrepareDraw()
        if (this is AsyncRenderer) {
            this.prepareDrawAsync()
        }
        this.postPrepareDraw()
        this.postFrameDraw()
        // TODO: render normal
    }
}
