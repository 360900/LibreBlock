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

package org.libreblock.gui.rendering.gui.hud

import org.libreblock.assets.AssetsManager
import org.libreblock.assets.session.packRevision
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.base.texture.skin.ExpiringCache
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration

/**
 * Waypoint styles from `assets/<namespace>/waypoint_style/<path>.json` (world/waypoints statement 12). A file that fails parsing or validation
 * gives the missing style; without a file the built-in styles apply.
 */
class WaypointStyles(private val assets: AssetsManager) {
    /** The styles read so far; [revision] is weak, as it is a whole pack stack that a reload replaces */
    private class Loaded(revision: Any) {
        val revision = WeakReference(revision)
        val styles: MutableMap<ResourceLocation, HudSpec.Style> = ConcurrentHashMap()

        /** Those without a file: a server can name as many as it likes */
        val absent = ExpiringCache<ResourceLocation, HudSpec.Style>(Duration.INFINITE, MAX_ABSENT)
    }

    @Volatile
    private var loaded = Loaded(assets.packRevision)

    /** Started over after the packs changed */
    private fun loaded(): Loaded {
        val revision = assets.packRevision
        loaded.let { if (it.revision.get() === revision) return it }
        return Loaded(revision).also { loaded = it }
    }

    operator fun get(id: ResourceLocation): HudSpec.Style {
        val loaded = loaded()
        (loaded.styles[id] ?: loaded.absent[id])?.let { return it }
        val style = load(id) ?: return loaded.absent.getOrPut(id) { HudSpec.style(id.toString()) }
        return loaded.styles.getOrPut(id) { style }
    }

    /** The style in the file of [id], null without one */
    private fun load(id: ResourceLocation): HudSpec.Style? {
        val stream = assets.getOrNull(ResourceLocation(id.namespace, "waypoint_style/${id.path}.json")) ?: return null
        val style = runCatching { HudSpec.parseStyle(stream.readJsonObject()) ?: throw IllegalArgumentException("Invalid values") }
        style.exceptionOrNull()?.let { error -> Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not load waypoint style $id: $error" } }
        return style.getOrDefault(HudSpec.MISSING_STYLE)
    }

    private companion object {
        const val MAX_ABSENT = 256
    }
}
