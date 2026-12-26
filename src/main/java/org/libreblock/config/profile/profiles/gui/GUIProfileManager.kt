/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.profiles.gui

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.config.profile.storage.CarriedSettings
import org.libreblock.config.profile.storage.StorageProfileManager

object GUIProfileManager : StorageProfileManager<GUIProfile>() {
    override val type get() = GUIProfile
    override val latestVersion get() = 1

    override fun upgrade(data: ObjectNode): Boolean {
        val release = upgradeRelease(data)
        return upgradeHud(data) || release
    }

    /** The first release had a scale of 2, the block information on, and one switch for opening links, which did not ask. */
    private fun upgradeRelease(data: ObjectNode): Boolean {
        val chat = data["chat"]?.nullCast<ObjectNode>() ?: return false
        if (!chat.has("text_filtering") || chat.has("unfocused_height")) return false
        if (data["scale"]?.asDouble() == 2.0) data.remove("scale")
        data["hud"]?.get("wawla")?.nullCast<ObjectNode>()?.let { if (it["enabled"]?.asBoolean() == true) it.remove("enabled") }
        if (data["confirmation"]?.get("open_url")?.asBoolean() == false) chat.put("prompt_links", false)
        return true
    }

    /** The frame limit and the pause without focus were part of the hud; the old limit was none. */
    private fun upgradeHud(data: ObjectNode): Boolean {
        val hud = data["hud"]?.nullCast<ObjectNode>() ?: return false
        val limit = hud.remove("framerate_limit")
        val pause = hud.remove("pause_on_lost_focus")
        limit?.takeIf { it.isNumber }?.asInt()?.let { if (it != 260) CarriedSettings.option(data, "maxFps", "${it.coerceIn(10, 260)}") }
        if (pause?.isBoolean == true && !pause.booleanValue()) CarriedSettings.option(data, "pauseOnLostFocus", "false")
        return limit != null || pause != null
    }
}
