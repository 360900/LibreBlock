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

package org.libreblock.terminal.commands

import de.bixilon.jiibles.JiiblesUtil.table
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import org.libreblock.commands.nodes.ArgumentNode
import org.libreblock.commands.nodes.CommandNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.parser.brigadier.string.StringParser
import org.libreblock.commands.parser.libreblock.account.AccountParser
import org.libreblock.commands.parser.selector.AbstractTarget
import org.libreblock.commands.stack.CommandStack
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.util.account.microsoft.MicrosoftOAuthUtils

object AccountManageCommand : Command {
    override var node = LiteralNode("account")
        .addChild(
            LiteralNode("list", allowArguments = true, executor = {
                val filtered = it.collect()
                if (filtered.isEmpty()) throw CommandException("No account matched your filter!")

                it.print.print(table(filtered, "Id", "Type", "Username", "UUID", "State") { a -> arrayOf(a.id, a.type, a.username, a.uuid, a.state) })
            })
                .addChild(ArgumentNode("filter", AccountParser, executable = true)),
            LiteralNode("remove").apply {
                addFilter { stack, accounts ->
                    var count = 0
                    accounts.forEach { AccountProfileManager.selected.entries.remove(it.id); count++ }
                    stack.print.print("Removed $count accounts.")
                }
            },
            LiteralNode("select").apply {
                addFilter(false) { stack, accounts ->
                    val account = accounts.first()
                    AccountProfileManager.selected.selected = account
                    stack.print.print("Selected $account")
                }
            },
            LiteralNode("add").addChild(
                LiteralNode("offline").addChild(ArgumentNode("username", StringParser(), executor = { stack ->
                    val name = stack.get<String>("username")!!
                    if (!ProtocolDefinition.MINECRAFT_NAME_VALIDATOR.matcher(name).matches()) throw CommandException("Invalid username: $name")
                    val profile = AccountProfileManager.selected
                    if (profile.entries.containsKey(name)) throw CommandException("Account does already exist!")
                    val account = OfflineAccount(name, profile.storage)
                    profile.entries[account.id] = account
                    profile.selected = account
                    stack.print.print("Successfully created and selected offline account ${account.username}!")
                })),
                LiteralNode("online", aliases = setOf("microsoft"), executor = { stack ->
                    stack.print.print("Obtaining device code...")
                    DefaultThreadPool += {
                        MicrosoftOAuthUtils.obtainDeviceCodeAsync({
                            stack.print.print("Open §e${it.verificationURI}§r and enter the code §e${it.userCode}§r to sign in to your online account.")
                        }, { it.printStackTrace() }, {
                            stack.print.print("Signing in...")
                            val account = MicrosoftOAuthUtils.loginToMicrosoftAccount(it)
                            val profile = AccountProfileManager.selected
                            account.storage = profile.storage
                            profile.entries[account.id] = account
                            profile.selected = account

                            stack.print.print("Signed in and selected online account ${account.username}!")
                        })
                    }
                }).apply { suggestAliases = false },
            ),
        )


    private fun CommandNode.addFilter(multi: Boolean = true, executor: (stack: CommandStack, accounts: Collection<Account>) -> Unit): CommandNode {
        val node = ArgumentNode("filter", AccountParser, executor = {
            val filtered = it.collect()
            if (filtered.isEmpty()) throw CommandException("No accounts matched your filter!")
            if (!multi && filtered.size > 1) throw CommandException("Can not select multiple accounts!")
            executor(it, filtered)
        })
        addChild(node)
        return node
    }


    private fun CommandStack.collect(): Collection<Account> {
        val accounts = AccountProfileManager.selected.entries.values
        if (accounts.isEmpty()) throw CommandException("Not accounts available!")
        return this.get<AbstractTarget<Account>?>("filter")?.filter(accounts) ?: accounts
    }
}
