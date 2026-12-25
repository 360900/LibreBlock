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

package org.libreblock.util.crash

import org.libreblock.util.crash.CrashReportUtil.removeTrailingNewline
import org.libreblock.util.crash.section.AbstractCrashSection
import org.libreblock.util.logging.LogSecrets

class CrashReportBuilder(
    private val title: String = "LibreBlock Crash Report",
    private val comments: List<String> = listOf(CrashReportUtil.CRASH_REPORT_COMMENTS.random()),
) {
    private val sections: MutableList<AbstractCrashSection> = mutableListOf()

    operator fun plusAssign(section: AbstractCrashSection) {
        sections += section
    }


    fun build(): String {
        val builder = StringBuilder()
        builder += "----- $title -----"
        builder.append(comments.joinToString("\n") { "// $it" })


        for (section in sections) {
            if (section.isEmpty) {
                continue
            }
            builder.appendLine()
            builder.appendLine()
            builder.append("-- ")
            builder.append(section.name)
            builder.append(" --")
            builder.appendLine()
            section.append(builder, CrashReportUtil.INTENT)
            builder.removeTrailingNewline()
        }

        return LogSecrets.hide(builder.toString())
    }

    private operator fun StringBuilder.plusAssign(string: String) {
        append(string)
        append('\n')
    }
}
