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

package org.libreblock.commands.stack

import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.commands.nodes.NamedNode
import org.libreblock.commands.nodes.RootNode
import org.libreblock.commands.nodes.SignedNode
import org.libreblock.commands.stack.print.PrintTarget
import org.libreblock.commands.stack.print.SystemPrintTarget
import org.libreblock.data.entities.entities.Entity
import org.libreblock.protocol.network.session.play.PlaySession

class CommandStack(
    session: PlaySession? = null,
    print: PrintTarget = SystemPrintTarget,
) {
    private val stack: MutableList<CommandStackEntry> = mutableListOf()
    private var rootRedirect = -1
    val size: Int get() = stack.size
    val nodes: List<NamedNode> get() = stack.map { it.node }

    var print = print
        private set

    var executor: Entity? = null

    /** Whether nodes flagged restricted may be used. */
    var restrictedUsable = true
    lateinit var session: PlaySession

    init {
        if (session != null) {
            this.session = session
        }
    }

    inline operator fun <reified T> get(name: String): T? {
        return getAny(name).nullCast()
    }

    fun getAny(name: String): Any? {
        return stack.find { it.node.name == name }?.data
    }

    fun reset(size: Int) {
        var index = 0
        stack.removeAll { index++ >= size }
        if (rootRedirect > size) rootRedirect = -1
    }

    /** Marks a redirect back to the root node; signing stops there (spec protocol/secure-chat statement 14). */
    fun redirectToRoot() {
        if (rootRedirect < 0) rootRedirect = stack.size
    }

    fun push(node: NamedNode, data: Any?) {
        stack.add(CommandStackEntry(node, data))
    }

    /** Signable arguments as (name, value) in parse order (spec protocol/secure-chat statement 14). */
    fun signableArguments(): List<Pair<String, String>> {
        val end = if (rootRedirect < 0) stack.size else rootRedirect
        return stack.subList(0, end).filter { it.node is SignedNode && it.node.sign && it.data != null }.map { it.node.name to it.data.toString() }
    }


    /** Whether a parsed argument needs a signature; with [followRoot] off, arguments after a redirect to the root are ignored. */
    fun signed(followRoot: Boolean): Boolean {
        for (entry in stack) {
            if (entry.node is SignedNode && entry.node.sign) return true
            if (!followRoot && entry.node.redirect is RootNode) return false
        }
        return false
    }

    fun fork(): CommandStack {
        val stack = CommandStack(null, print)
        stack.restrictedUsable = restrictedUsable
        stack.stack += this.stack
        stack.rootRedirect = this.rootRedirect
        stack.executor = this.executor
        if (this::session.isInitialized) {
            stack.session = this.session
        }

        return stack
    }

    fun join(stack: CommandStack) {
        this.stack.clear()
        this.stack += stack.stack
        this.rootRedirect = stack.rootRedirect
        this.print = stack.print
        this.executor = stack.executor
        if (stack::session.isInitialized) {
            this.session = stack.session
        }
    }
}
