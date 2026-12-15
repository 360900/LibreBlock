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

package org.libreblock.gui.rendering.gui.gui.screen

import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import java.io.ByteArrayInputStream

/** Sidecar metadata vectors for spec rendering/textures rule 246 and ui/widgets statement 25. */
internal object GuiNineSliceTestCases {
    data class Invalid(val name: String, val scaling: String)
    data class Valid(val name: String, val scaling: String, val width: Int, val height: Int, val left: Int, val top: Int, val right: Int, val bottom: Int, val stretchInner: Boolean)

    private val sides = listOf("left", "top", "right", "bottom")

    private fun border(values: Map<String, String>) = values.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }

    private fun validSides(): Map<String, String> = linkedMapOf("left" to "1", "top" to "1", "right" to "1", "bottom" to "1")

    private val invalidScaling: List<Invalid> = buildList {
        fun add(name: String, scaling: String) = add(Invalid(name, scaling))
        fun nine(width: String = "200", height: String = "20", border: String = "3", extra: String = "") =
            """{"type":"nine_slice","width":$width,"height":$height,"border":$border$extra}"""

        add("scalar border 0", nine(border = "0"))
        add("scalar border 0.5", nine(border = "0.5"))
        add("scalar border -0.5", nine(border = "-0.5"))
        add("scalar border -1", nine(border = "-1"))
        add("scalar border string", nine(border = "\"3\""))
        add("scalar border boolean", nine(border = "true"))
        add("scalar border null", nine(border = "null"))
        add("missing border", nine(border = "null").replace(",\"border\":null", ""))

        add("width 0", nine(width = "0"))
        add("width -1", nine(width = "-1"))
        add("width 0.5", nine(width = "0.5"))
        add("width -0.5", nine(width = "-0.5"))
        add("width integral decimal", nine(width = "200.0"))
        add("width string", nine(width = "\"200\""))
        add("width boolean", nine(width = "true"))
        add("width missing", """{"type":"nine_slice","height":20,"border":3}""")
        add("height 0", nine(height = "0"))
        add("height -1", nine(height = "-1"))
        add("height 0.5", nine(height = "0.5"))
        add("height -0.5", nine(height = "-0.5"))
        add("height integral decimal", nine(height = "20.0"))
        add("height string", nine(height = "\"20\""))
        add("height missing", """{"type":"nine_slice","width":200,"border":3}""")

        add("object border fractional", nine(border = border(validSides().mapValues { if (it.key == "left") "0.5" else it.value })))
        add("object border negative", nine(border = border(validSides().mapValues { if (it.key == "bottom") "-1" else it.value })))
        add("object border missing side", nine(border = border(validSides().filterKeys { it != "left" })))
        add("object border extra side", nine(border = border(validSides() + ("middle" to "1"))))
        add("object border wrong type", nine(border = border(validSides() + ("right" to "\"1\""))))
        add("object border null side", nine(border = border(validSides() + ("top" to "null"))))
        add("object border not object", nine(border = "[1,1,1,1]"))
        for (side in sides) {
            add("object $side fractional", nine(border = border(validSides() + (side to "0.5"))))
            add("object $side negative fractional", nine(border = border(validSides() + (side to "-0.5"))))
            add("object $side negative", nine(border = border(validSides() + (side to "-1"))))
            add("object $side missing", nine(border = border(validSides().filterKeys { it != side })))
        }
        add("object border horizontal sum too large", nine(border = """{"left":100,"top":1,"right":100,"bottom":1}"""))
        add("object border vertical sum too large", nine(border = """{"left":1,"top":10,"right":1,"bottom":10}"""))
        add("object border horizontal overflow", nine(width = "2147483647", height = "2147483647", border = """{"left":1073741824,"top":1,"right":1073741824,"bottom":1}"""))
        add("object border vertical overflow", nine(width = "2147483647", height = "2147483647", border = """{"left":1,"top":1073741824,"right":1,"bottom":1073741824}"""))
        add("scalar border overflow", nine(width = "2147483647", height = "2147483647", border = "1073741824"))
        add("stretch_inner wrong type", nine(extra = ""","stretch_inner":"true""""))
        add("type not nine_slice", """{"type":"stretch","width":200,"height":20,"border":3}""")
    }

    val invalid: List<Invalid> = invalidScaling

    val valid: List<Valid> = listOf(
        Valid("scalar border", """{"type":"nine_slice","width":200,"height":20,"border":3}""", 200, 20, 3, 3, 3, 3, false),
        Valid("scalar border with stretch_inner", """{"type":"nine_slice","width":200,"height":20,"border":3,"stretch_inner":true}""", 200, 20, 3, 3, 3, 3, true),
        Valid("object border", """{"type":"nine_slice","width":10,"height":10,"border":{"left":0,"top":1,"right":2,"bottom":3}}""", 10, 10, 0, 1, 2, 3, false),
        Valid("object border with stretch_inner", """{"type":"nine_slice","width":10,"height":10,"border":{"left":1,"top":2,"right":3,"bottom":4},"stretch_inner":true}""", 10, 10, 1, 2, 3, 4, true),
        Valid("object zero border", """{"type":"nine_slice","width":10,"height":10,"border":{"left":0,"top":0,"right":0,"bottom":0}}""", 10, 10, 0, 0, 0, 0, false),
    )

    fun meta(scaling: String) = ByteArrayInputStream("""{"gui":{"scaling":$scaling}}""".toByteArray()).readJsonObject()
}
