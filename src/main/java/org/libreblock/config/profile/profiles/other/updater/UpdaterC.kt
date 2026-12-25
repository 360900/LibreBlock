/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.profiles.other.updater

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.types.NullableStringDelegate
import org.libreblock.config.profile.delegate.types.StringDelegate
import org.libreblock.config.profile.profiles.other.OtherProfile

class UpdaterC(profile: OtherProfile) {

    /**
     * The user did not decide whether to check for updates
     */
    var ask by BooleanDelegate(profile, true)

    /**
     * Check  for updates
     */
    var check by BooleanDelegate(profile, false)

    /**
     * Check for and install new singleplayer runtime releases
     */
    var runtimes by BooleanDelegate(profile, false)

    /**
     * Update channel
     * If set to `auto`, it will download the update from the same branch as the running version
     */
    var channel by StringDelegate(profile, "auto")

    /**
     * URL to check for updates
     * Possible variables:
     * - VERSION: current version string
     * - CHANNEL: target channel
     * - COMMIT: optional: the current commit
     * - OS: Operating system (windows, linux, mac, ...)
     * - ARCH: architecture of the current build (x86, x64, arm64)
     */
    var url by StringDelegate(profile, "")

    /**
     * Id of the update that the check at startup does not announce, set by `update dismiss`
     */
    var dismiss by NullableStringDelegate(profile, null)
}
