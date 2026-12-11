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

package org.libreblock.config.options

/** Saved key names: `key.keyboard.<suffix>` by scancode value and `key.mouse.<name>` by button number. */
object KeyNames {
    const val KEYBOARD = "key.keyboard"
    const val MOUSE = "key.mouse"
    const val UNKNOWN = "$KEYBOARD.unknown"

    private val keyboard = HashMap<Int, String>()

    private fun range(start: Int, vararg names: String) = names.forEachIndexed { index, name -> keyboard[start + index] = name }

    init {
        keyboard[0] = "unknown"
        range(4, *('a'..'z').map { it.toString() }.toTypedArray())
        range(30, "1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        range(40, "enter", "escape", "backspace", "tab", "space", "minus", "equal", "left.bracket", "right.bracket", "backslash", "world.2", "semicolon", "apostrophe", "grave.accent", "comma", "period", "slash", "caps.lock")
        range(58, *(1..12).map { "f$it" }.toTypedArray())
        range(70, "print.screen", "scroll.lock", "pause", "insert", "home", "page.up", "delete", "end", "page.down", "right", "left", "down", "up", "num.lock", "keypad.divide", "keypad.multiply", "keypad.subtract", "keypad.add", "keypad.enter")
        range(89, *(1..9).map { "keypad.$it" }.toTypedArray(), "keypad.0", "keypad.period")
        range(100, "world.1", "application", "power", "keypad.equal")
        range(104, *(13..24).map { "f$it" }.toTypedArray())
        range(116, "execute", "help", "menu", "select", "stop", "again", "undo", "cut", "copy", "paste", "find", "mute", "volume.up", "volume.down")
        range(133, "keypad.comma", "keypad.equals.as400")
        range(135, *(1..9).map { "international$it" }.toTypedArray(), *(1..9).map { "lang$it" }.toTypedArray())
        range(153, "alternate.erase", "sys.req", "cancel", "clear", "prior", "enter2", "separator", "out", "oper", "clear.again", "crsel", "exsel")
        range(176, "keypad.00", "keypad.000", "thousands.separator", "decimal.separator", "currency.unit", "currency.subunit", "keypad.left.parenthesis", "keypad.right.parenthesis", "keypad.left.brace", "keypad.right.brace", "keypad.tab", "keypad.backspace")
        range(
            188, "keypad.a", "keypad.b", "keypad.c", "keypad.d", "keypad.e", "keypad.f", "keypad.xor", "keypad.power", "keypad.percent", "keypad.less", "keypad.greater", "keypad.ampersand", "keypad.double.ampersand",
            "keypad.vertical.bar", "keypad.double.vertical.bar", "keypad.colon", "keypad.hash", "keypad.space", "keypad.at", "keypad.exclamation", "keypad.memory.store", "keypad.memory.recall", "keypad.memory.clear",
            "keypad.memory.add", "keypad.memory.subtract", "keypad.memory.multiply", "keypad.memory.divide", "keypad.plus.minus", "keypad.clear", "keypad.clear.entry", "keypad.binary", "keypad.octal", "keypad.decimal", "keypad.hexadecimal",
        )
        range(224, "left.control", "left.shift", "left.alt", "left.win", "right.control", "right.shift", "right.alt", "right.win")
        range(257, "mode", "sleep", "wake", "channel.up", "channel.down", "media.play", "media.pause", "media.record", "media.fast.forward", "media.rewind", "media.next.track", "media.previous.track", "media.stop", "media.eject", "media.play.pause", "media.select")
        range(273, "ac.new", "ac.open", "ac.close", "ac.exit", "ac.save", "ac.print", "ac.properties", "ac.search", "ac.home", "ac.back", "ac.forward", "ac.stop", "ac.refresh", "ac.bookmarks", "soft.left", "soft.right", "call", "end.call")
    }

    private val names = HashMap<String, String>().apply {
        for (name in keyboard.values) this["$KEYBOARD.$name"] = "$KEYBOARD.$name"
        for (button in arrayOf(1, 2, 3, 4, 5, 6, 7, 8)) mouse(button).let { this[it] = it }
    }

    fun keyboard(value: Int) = "$KEYBOARD.${keyboard[value] ?: value}"

    fun mouse(button: Int) = "$MOUSE." + when (button) {
        1 -> "left"
        2 -> "middle"
        3 -> "right"
        else -> button.toString()
    }

    /** The saved name a bound value resolves to: exact names first, then `key.keyboard.<value>` or `key.mouse.<button>`; anything else unbinds. */
    fun resolve(text: String): String {
        names[text]?.let { return it }
        val isKeyboard = text.startsWith(KEYBOARD)
        if (!isKeyboard && !text.startsWith(MOUSE)) return UNKNOWN
        val prefix = if (isKeyboard) KEYBOARD.length else MOUSE.length
        if (text.length == prefix) throw OptionsSyntaxException("Key name $text has no value")
        val value = text.substring(prefix + 1).toIntOrNull() ?: return UNKNOWN
        return if (isKeyboard) keyboard(value) else mouse(value)
    }
}
