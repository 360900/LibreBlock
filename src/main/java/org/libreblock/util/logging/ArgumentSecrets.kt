/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.util.logging

import org.libreblock.terminal.arguments.CommandLineArguments
import java.lang.management.ManagementFactory

/** The secrets among the options of a program and of Java: tokens, passwords and the ids of accounts, known by the name before them. */
object ArgumentSecrets {
    private val WORDS = setOf("pass", "pwd", "session", "auth", "cookie", "cookies", "jwt", "bearer", "uuid", "xuid")

    /** Also at the end of a longer word, and in two words: `accesstoken`, `apiKey` */
    private val ENDS = listOf(
        "token", "password", "passwd", "passphrase", "secret", "credential", "authorization", "proxypass", "storepass", "keypass",
        "apikey", "accesskey", "privatekey", "clientid", "userproperty", "userproperties", "profileproperties",
    ).flatMap { listOf(it, it + "s") }

    /** At the end of a name they say that it is only about a secret: `auth.host` */
    private val ABOUT = setOf("host", "port", "server", "url", "uri", "type", "timeout", "file", "path", "provider", "enabled")

    private val WORD = Regex("""[A-Z]+(?![a-z])|[A-Z]?[a-z]+|\d+""")

    /** `name=value`, `--name value` or `"--name", "value"`, also within the value of another option, in JSON and in the query of an address */
    private val NAME = Regex("""(?<![\w.\-])(?:([\w.\-]+)\\*["']?\s*[=:]\s*|(--?[A-Za-z][\w.\-]*)\\*["']?(?:\s*,\s*|\s+))""")

    /** Up to the password of an address */
    private val ADDRESS = Regex("""://(?:[^/\s:@]*:)?(?=\S*@)""")
    private val QUOTE = Regex("""\\*["']""")
    private val SPACE = Regex("""\s""")
    private val ESCAPED = Regex("""\\(.)""", RegexOption.DOT_MATCHES_ALL)
    private val CUT = Regex("""[,;&}\])]""")

    private val java: List<String> by lazy { ManagementFactory.getRuntimeMXBean().inputArguments }

    fun secret(name: String): Boolean {
        val words = WORD.findAll(name).map { it.value.lowercase() }.toList()
        if (words.lastOrNull() in ABOUT) return false
        return words.any { it in WORDS } || (words + words.zipWithNext(String::plus)).any { word -> ENDS.any(word::endsWith) }
    }

    /** Whether the argument after this one is a secret. An option may lack its value: then the next one may still name another secret. */
    private fun follows(argument: String) =
        argument.startsWith('-') && !argument.startsWith("-D") && !argument.startsWith("-X") && '=' !in argument && secret(argument)

    private fun addresses(argument: String) = ADDRESS.findAll(argument).map { it.range.last + 1 }

    /** Where secrets begin that have their name in the same argument. */
    private fun named(argument: String) =
        NAME.findAll(argument).filter { secret(it.groupValues[1] + it.groupValues[2]) }.map { it.range.last + 1 }

    /** [arguments] as they may be shown: where a value ends depends on who reads it, so all of an argument behind the first secret is hidden. */
    fun hide(arguments: List<String>): List<String> = arguments.mapIndexed { index, argument ->
        val start = if (index > 0 && follows(arguments[index - 1])) 0 else (addresses(argument) + named(argument)).minOrNull()
        if (start == null || start == argument.length) argument else argument.substring(0, start) + LogSecrets.HIDDEN
    }

    /** From now on the secrets in [arguments] are hidden wherever they come up, in error messages for example. */
    fun register(arguments: List<String>) {
        for ((index, argument) in arguments.withIndex()) {
            if (index > 0 && follows(arguments[index - 1]) && argument.split('=', ' ').first() !in options()) register(argument, argument)
            for (start in addresses(argument)) register(argument.substring(start), argument.substring(start).split(SPACE).first().substringBeforeLast('@'))
            for (start in named(argument)) register(argument.substring(start))
        }
    }

    /** The [rest] of an argument behind the name of a secret: the program may take only its first word, or less. */
    private fun register(rest: String) {
        var text = rest
        QUOTE.matchAt(rest, 0)?.let { quote ->
            text = rest.substring(quote.range.last + 1)
            repeat((quote.value.length - 1).countOneBits()) { text = text.replace(ESCAPED) { it.groupValues[1] } } // quotes within quotes
            text = quote.value.last() + text
        }
        val word = word(text)
        register(rest, word)
        LogSecrets.addChosen(word.split(CUT).first())
    }

    private fun register(written: String, value: String) {
        LogSecrets.addChosen(written.trim('"', '\''))
        LogSecrets.addChosen(written.replace("\\", "\\\\").replace("\"", "\\\"")) // in JSON, or in a list of options
        LogSecrets.addChosen(value)
        for (part in value.split(':')) if (part.length >= LogSecrets.MIN_WORD_LENGTH) LogSecrets.addChosen(part) // `token:abc:id` of older launchers
    }

    /** The first word of [text] as the shell reads it. */
    private fun word(text: String): String {
        val word = StringBuilder()
        var quote: Char? = null
        var index = 0
        while (index < text.length) {
            val char = text[index++]
            when {
                char == '\\' && quote != '\'' && index < text.length -> {
                    if (quote != null && text[index] !in "\"\\$`") word.append(char)
                    word.append(text[index++])
                }
                char == quote -> quote = null
                quote == null && (char == '"' || char == '\'') -> quote = char
                quote == null && char.isWhitespace() -> break
                else -> word.append(char)
            }
        }
        return word.toString()
    }

    private fun options(): Set<String> = try {
        CommandLineArguments.registeredOptions().flatMapTo(HashSet()) { it.names }
    } catch (_: Throwable) { // rather hides one too many
        emptySet()
    }

    /** Those of Java itself. */
    fun registerJava() = register(java)
}
