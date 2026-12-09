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

package org.libreblock.data.text.events.click

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.json.JsonObject
import org.libreblock.gui.eros.util.JavaFXUtil.file
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.OpenFileConfirmationDialog
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.util.system.SystemUtil
import javafx.scene.text.Text
import java.io.File
import java.nio.file.Path

class OpenFileClickEvent(
    val file: File,
) : ClickEvent {

    constructor(path: Path) : this(path.toFile())
    constructor(path: String) : this(File(path))

    override fun applyJavaFX(text: Text) {
        text.file(file)
    }

    override fun onClick(guiRenderer: GUIRenderer, position: Vec2f, button: MouseButtons, action: MouseActions) {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) {
            return
        }
        if (!guiRenderer.environment.profiles.gui.confirmation.openFile) {
            SystemUtil.api?.openFile(file)
            return
        }
        val dialog = OpenFileConfirmationDialog(guiRenderer, file)
        dialog.show()
    }

    override fun hashCode(): Int {
        return file.path.hashCode()
    }

    override fun equals(other: Any?): Boolean {
        if (other !is OpenFileClickEvent) return false
        return other.file.path == file.path
    }

    companion object : ClickEventFactory<OpenFileClickEvent> {
        override val name: String = "open_file"

        override fun build(json: JsonObject, restricted: Boolean): OpenFileClickEvent {
            if (restricted) throw IllegalAccessError("Using open file is restricted")
            return OpenFileClickEvent(json.data.toString())
        }
    }
}
