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

package org.libreblock.test

import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.ExtensionContext
import org.libreblock.assets.IntegratedAssets

class OfflineExtension : BeforeAllCallback {
    override fun beforeAll(context: ExtensionContext) {
        separate
        OfflineNetwork.install()
        // the client loads them first thing; the lazy tables fail for good when they are read before
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
    }

    private companion object {
        /** Once per JVM, before its first test */
        val separate by lazy { TestWorker.separate() }
    }
}
