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

package org.libreblock.config.key

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo

/**
 * A physical input: a keyboard key by its USB HID usage id or a mouse button numbered from 1 (left, middle, right, ...)
 */
data class InputKey(val type: Types, val value: Int) {
    val name: String get() = name(type, value)

    val isUnbound get() = type == Types.KEYBOARD && value == 0

    /** Translation key shown for this key, with the platform renames applied */
    val translationKey: String
        get() {
            if (type == Types.MOUSE) return name
            return PLATFORM_RENAMES[PlatformInfo.OS]?.get(value) ?: name
        }

    enum class Types(val prefix: String) {
        KEYBOARD("key.keyboard"),
        MOUSE("key.mouse"),
        ;
    }

    companion object {
        val UNKNOWN = InputKey(Types.KEYBOARD, 0)

        private val KEYBOARD_NAMES: Map<Int, String> = HashMap<Int, String>().apply {
            fun range(start: Int, vararg names: String) = names.forEachIndexed { index, name -> this[start + index] = name }
            this[0] = "unknown"
            for (i in 0 until 26) this[4 + i] = ('a' + i).toString()
            for (i in 1..9) this[29 + i] = i.toString()
            this[39] = "0"
            range(40, "enter", "escape", "backspace", "tab", "space", "minus", "equal", "left.bracket", "right.bracket", "backslash", "world.2", "semicolon", "apostrophe", "grave.accent", "comma", "period", "slash", "caps.lock")
            for (i in 1..12) this[57 + i] = "f$i"
            range(70, "print.screen", "scroll.lock", "pause", "insert", "home", "page.up", "delete", "end", "page.down", "right", "left", "down", "up", "num.lock", "keypad.divide", "keypad.multiply", "keypad.subtract", "keypad.add", "keypad.enter")
            for (i in 1..9) this[88 + i] = "keypad.$i"
            range(98, "keypad.0", "keypad.period", "world.1", "application", "power", "keypad.equal")
            for (i in 13..24) this[91 + i] = "f$i"
            range(116, "execute", "help", "menu", "select", "stop", "again", "undo", "cut", "copy", "paste", "find", "mute", "volume.up", "volume.down")
            range(133, "keypad.comma", "keypad.equals.as400")
            for (i in 1..9) this[134 + i] = "international$i"
            for (i in 1..9) this[143 + i] = "lang$i"
            range(153, "alternate.erase", "sys.req", "cancel", "clear", "prior", "enter2", "separator", "out", "oper", "clear.again", "crsel", "exsel")
            range(176, "keypad.00", "keypad.000", "thousands.separator", "decimal.separator", "currency.unit", "currency.subunit", "keypad.left.parenthesis", "keypad.right.parenthesis", "keypad.left.brace", "keypad.right.brace", "keypad.tab", "keypad.backspace")
            for (i in 0 until 6) this[188 + i] = "keypad.${'a' + i}"
            range(194, "keypad.xor", "keypad.power", "keypad.percent", "keypad.less", "keypad.greater", "keypad.ampersand", "keypad.double.ampersand", "keypad.vertical.bar", "keypad.double.vertical.bar", "keypad.colon", "keypad.hash", "keypad.space", "keypad.at", "keypad.exclamation", "keypad.memory.store", "keypad.memory.recall", "keypad.memory.clear", "keypad.memory.add", "keypad.memory.subtract", "keypad.memory.multiply", "keypad.memory.divide", "keypad.plus.minus", "keypad.clear", "keypad.clear.entry", "keypad.binary", "keypad.octal", "keypad.decimal", "keypad.hexadecimal")
            range(224, "left.control", "left.shift", "left.alt", "left.win", "right.control", "right.shift", "right.alt", "right.win")
            range(257, "mode", "sleep", "wake", "channel.up", "channel.down", "media.play", "media.pause", "media.record", "media.fast.forward", "media.rewind", "media.next.track", "media.previous.track", "media.stop", "media.eject", "media.play.pause", "media.select")
            range(273, "ac.new", "ac.open", "ac.close", "ac.exit", "ac.save", "ac.print", "ac.properties", "ac.search", "ac.home", "ac.back", "ac.forward", "ac.stop", "ac.refresh", "ac.bookmarks", "soft.left", "soft.right", "call", "end.call")
        }
        private val MOUSE_NAMES = mapOf(1 to "left", 2 to "middle", 3 to "right")

        private val NAMES: Map<String, InputKey> = HashMap<String, InputKey>().apply {
            for (value in KEYBOARD_NAMES.keys) this[name(Types.KEYBOARD, value)] = InputKey(Types.KEYBOARD, value)
            for (value in 1..8) this[name(Types.MOUSE, value)] = InputKey(Types.MOUSE, value)
        }

        private val PLATFORM_RENAMES = mapOf(
            OSTypes.WINDOWS to mapOf(227 to "key.keyboard.left.windows", 231 to "key.keyboard.right.windows"),
            OSTypes.LINUX to mapOf(227 to "key.keyboard.left.meta", 231 to "key.keyboard.right.meta"),
            OSTypes.MAC to mapOf(227 to "key.keyboard.left.command", 231 to "key.keyboard.right.command", 226 to "key.keyboard.left.option", 230 to "key.keyboard.right.option"),
        )

        private val CODES: Map<KeyCodes, InputKey> = HashMap<KeyCodes, InputKey>().apply {
            fun key(code: KeyCodes, value: Int) = put(code, InputKey(Types.KEYBOARD, value))
            fun mouse(code: KeyCodes, value: Int) = put(code, InputKey(Types.MOUSE, value))
            for (i in 0 until 26) key(KeyCodes.valueOf("KEY_${'A' + i}"), 4 + i)
            for (i in 1..9) key(KeyCodes.valueOf("KEY_$i"), 29 + i)
            key(KeyCodes.KEY_0, 39)
            for (i in 1..12) key(KeyCodes.valueOf("KEY_F$i"), 57 + i)
            for (i in 13..24) key(KeyCodes.valueOf("KEY_F$i"), 91 + i)
            for (i in 1..9) key(KeyCodes.valueOf("KEY_KP_$i"), 88 + i)
            key(KeyCodes.KEY_KP_0, 98)
            key(KeyCodes.KEY_ENTER, 40); key(KeyCodes.KEY_ESCAPE, 41); key(KeyCodes.KEY_BACKSPACE, 42); key(KeyCodes.KEY_TAB, 43); key(KeyCodes.KEY_SPACE, 44)
            key(KeyCodes.KEY_MINUS, 45); key(KeyCodes.KEY_EQUAL, 46); key(KeyCodes.KEY_LEFT_BRACKET, 47); key(KeyCodes.KEY_RIGHT_BRACKET, 48); key(KeyCodes.KEY_BACKSLASH, 49)
            key(KeyCodes.KEY_WORLD_2, 50); key(KeyCodes.KEY_SEMICOLON, 51); key(KeyCodes.KEY_APOSTROPHE, 52); key(KeyCodes.KEY_GRAVE_ACCENT, 53); key(KeyCodes.KEY_COMMA, 54)
            key(KeyCodes.KEY_PERIOD, 55); key(KeyCodes.KEY_SLASH, 56); key(KeyCodes.KEY_CAPS_LOCK, 57)
            key(KeyCodes.KEY_PRINT_SCREEN, 70); key(KeyCodes.KEY_SCROLL_LOCK, 71); key(KeyCodes.KEY_PAUSE, 72); key(KeyCodes.KEY_INSERT, 73); key(KeyCodes.KEY_HOME, 74)
            key(KeyCodes.KEY_PAGE_UP, 75); key(KeyCodes.KEY_DELETE, 76); key(KeyCodes.KEY_END, 77); key(KeyCodes.KEY_PAGE_DOWN, 78)
            key(KeyCodes.KEY_RIGHT, 79); key(KeyCodes.KEY_LEFT, 80); key(KeyCodes.KEY_DOWN, 81); key(KeyCodes.KEY_UP, 82); key(KeyCodes.KEY_NUM_LOCK, 83)
            key(KeyCodes.KEY_KP_DIVIDE, 84); key(KeyCodes.KEY_KP_MULTIPLY, 85); key(KeyCodes.KEY_KP_SUBTRACT, 86); key(KeyCodes.KEY_KP_ADD, 87); key(KeyCodes.KEY_KP_ENTER, 88)
            key(KeyCodes.KEY_KP_DECIMAL, 99); key(KeyCodes.KEY_WORLD_1, 100); key(KeyCodes.KEY_MENU, 101); key(KeyCodes.KEY_KP_EQUAL, 103)
            key(KeyCodes.KEY_LEFT_CONTROL, 224); key(KeyCodes.KEY_LEFT_SHIFT, 225); key(KeyCodes.KEY_LEFT_ALT, 226); key(KeyCodes.KEY_LEFT_SUPER, 227)
            key(KeyCodes.KEY_RIGHT_CONTROL, 228); key(KeyCodes.KEY_RIGHT_SHIFT, 229); key(KeyCodes.KEY_RIGHT_ALT, 230); key(KeyCodes.KEY_RIGHT_SUPER, 231)
            mouse(KeyCodes.MOUSE_BUTTON_1, 1); mouse(KeyCodes.MOUSE_BUTTON_2, 3); mouse(KeyCodes.MOUSE_BUTTON_3, 2)
            for (i in 4..8) mouse(KeyCodes.valueOf("MOUSE_BUTTON_$i"), i)
            mouse(KeyCodes.MOUSE_BUTTON_LAST, 8); mouse(KeyCodes.MOUSE_BUTTON_LEFT, 1); mouse(KeyCodes.MOUSE_BUTTON_MIDDLE, 2); mouse(KeyCodes.MOUSE_BUTTON_RIGHT, 3)
        }

        private val REVERSE: Map<InputKey, KeyCodes> = HashMap<InputKey, KeyCodes>().apply {
            for ((code, key) in CODES) putIfAbsent(key, code)
            put(InputKey(Types.MOUSE, 1), KeyCodes.MOUSE_BUTTON_LEFT)
            put(InputKey(Types.MOUSE, 2), KeyCodes.MOUSE_BUTTON_MIDDLE)
            put(InputKey(Types.MOUSE, 3), KeyCodes.MOUSE_BUTTON_RIGHT)
            put(InputKey(Types.MOUSE, 8), KeyCodes.MOUSE_BUTTON_LAST)
        }

        fun of(code: KeyCodes): InputKey = CODES[code] ?: UNKNOWN

        fun InputKey.toCode(): KeyCodes? = REVERSE[this]

        /**
         * [layoutName] is the name the keyboard layout gives the key, [translate] returns null when the language has no translation
         */
        fun InputKey.displayName(layoutName: String?, translate: (String) -> String?): String {
            if (type == Types.MOUSE) return translate(name) ?: translate("key.mouse")?.replace("%1\$s", value.toString()) ?: "Button $value"
            if (value != 0 && layoutName != null && layoutName.codePointCount(0, layoutName.length) == 1) return layoutName.uppercase(java.util.Locale.ROOT)
            return translate(translationKey) ?: name
        }

        fun name(type: Types, value: Int): String {
            val suffix = when (type) {
                Types.KEYBOARD -> KEYBOARD_NAMES[value]
                Types.MOUSE -> MOUSE_NAMES[value]
            } ?: value.toString()
            return "${type.prefix}.$suffix"
        }

        /**
         * Parses a saved key name. A prefix that is followed by nothing throws [IndexOutOfBoundsException], other unknown values unbind.
         */
        fun parse(name: String): InputKey {
            NAMES[name]?.let { return it }
            val type = when {
                name.startsWith(Types.KEYBOARD.prefix) -> Types.KEYBOARD
                name.startsWith(Types.MOUSE.prefix) -> Types.MOUSE
                else -> return UNKNOWN
            }
            val start = type.prefix.length + 1
            if (start > name.length) throw IndexOutOfBoundsException("Missing key value: $name")
            return InputKey(type, name.substring(start).toIntOrNull() ?: return UNKNOWN)
        }
    }
}
