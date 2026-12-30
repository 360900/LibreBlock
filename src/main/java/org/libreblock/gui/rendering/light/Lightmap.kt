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

package org.libreblock.gui.rendering.light

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.config.DebugOptions
import org.libreblock.gui.rendering.light.updater.DebugLightUpdater
import org.libreblock.gui.rendering.light.updater.FullbrightLightUpdater
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.light.updater.LightmapUpdater
import org.libreblock.gui.rendering.light.updater.normal.LightTexture
import org.libreblock.gui.rendering.light.updater.normal.NormalLightmapUpdater
import org.libreblock.gui.rendering.shader.pack.world.PackSky
import org.libreblock.gui.rendering.shader.types.LightShader

class Lightmap(private val light: RenderLight) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val profile = light.context.environment.profiles.rendering
    val buffer = LightmapBuffer(light.context.system)
    private var updater: LightmapUpdater = FullbrightLightUpdater
        set(value) {
            field = value
            force = true
        }
    private var force: Boolean = true
    private var pack: PackSky? = null
    private var packed: LightTexture.Inputs? = null

    private var defaultUpdater: LightmapUpdater = FullbrightLightUpdater
    private var observing = false

    fun init() {
        defaultUpdater = NormalLightmapUpdater(light.context.requireSession(), light.context)
        buffer.init()
        if (!observing) {
            profile.light::fullbright.observe(this) { setLightmapUpdater() }
            observing = true
        }
        setLightmapUpdater()
    }

    private fun setLightmapUpdater() {
        this.updater = getLightmapUpdater()
        force = true
    }

    private fun getLightmapUpdater(): LightmapUpdater {
        if (DebugOptions.LIGHT_DEBUG_MODE) {
            return DebugLightUpdater
        }
        if (profile.light.fullbright) {
            return FullbrightLightUpdater
        }
        return defaultUpdater
    }

    fun use(shader: LightShader, bufferName: String = "uLightMapBuffer") {
        buffer.use(shader, bufferName)
    }

    fun updateAsync() {
        updater.update(force, buffer)
        if (force) {
            force = false
        }
    }

    /** Replaces the light by what a resource pack makes of its inputs */
    private fun pack() {
        val sky = light.context.packSky
        if (sky !== pack) {
            force = force || packed != null // without the pack the next frame fills the buffer again
            pack = sky
            packed = null
        }
        if (sky == null) return
        val inputs = updater.inputs
        if (inputs == null) {
            sky.lightmap(null)
            packed = null
            return
        }
        if (inputs === packed) return
        val pixels = sky.lightmap(inputs) ?: return
        packed = inputs
        fun channel(index: Int) = (pixels.get(index).toInt() and 0xFF) / 255.0f
        for (sky in 0 until LightLevel.LEVELS) for (block in 0 until LightLevel.LEVELS) {
            val index = (sky * LightLevel.LEVELS + block) * 4
            buffer[sky, block] = Vec3f(channel(index), channel(index + 1), channel(index + 2))
        }
    }

    fun update() {
        pack()
        buffer.upload()
    }

    /** The session's updater holds the session, the lightmap outlives it. */
    fun unload() {
        buffer.unload()
        defaultUpdater = FullbrightLightUpdater
        updater = FullbrightLightUpdater
    }
}
