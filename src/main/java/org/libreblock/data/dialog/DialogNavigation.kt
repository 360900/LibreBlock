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
package org.libreblock.data.dialog

/**
 * Screen transitions of spec ui/dialogs on a screen stack (top first).
 * A dialog or waiting screen's previous screen is the one below it; a warning screen's return screen is the one below it.
 */
object DialogNavigation {

    enum class Kind { DIALOG, WAITING, WARNING, OTHER }

    enum class Target { CURRENT, PREVIOUS, WAITING }

    interface Stack<S> {
        val screens: List<S>
        fun kind(screen: S): Kind
        fun push(screen: S)
        fun insert(index: Int, screen: S)
        fun remove(screen: S)

        /** Puts [next] in the place of [screen]; the screen below does not come up in between. */
        fun replace(screen: S, next: S) {
            insert(screens.indexOf(screen) + 1, next)
            remove(screen)
        }
    }

    fun target(afterAction: DialogAfterAction) = when (afterAction) {
        DialogAfterAction.NONE -> Target.CURRENT
        DialogAfterAction.CLOSE -> Target.PREVIOUS
        DialogAfterAction.WAIT_FOR_RESPONSE -> Target.WAITING
    }

    fun <S> open(stack: Stack<S>, dialog: S) {
        val top = stack.screens.firstOrNull()
        when (top?.let { stack.kind(it) }) {
            Kind.WARNING -> {
                stack.screens.getOrNull(1)?.takeIf { stack.kind(it) == Kind.DIALOG }?.let { stack.remove(it) }
                stack.insert(1, dialog)
            }

            Kind.DIALOG, Kind.WAITING -> stack.replace(top, dialog)

            else -> stack.push(dialog)
        }
    }

    fun <S> clear(stack: Stack<S>) {
        val top = stack.screens.firstOrNull() ?: return
        when (stack.kind(top)) {
            Kind.WARNING -> stack.screens.getOrNull(1)?.takeIf { stack.kind(it) == Kind.DIALOG }?.let { stack.remove(it) }
            Kind.DIALOG -> stack.remove(top)
            else -> Unit
        }
    }

    /** Switches from [dialog] (and every screen above it) to [target]. */
    fun <S> switch(stack: Stack<S>, dialog: S, target: Target, waiting: () -> S) {
        val index = stack.screens.indexOf(dialog)
        if (index < 0) return
        for (screen in stack.screens.subList(0, index).toList()) stack.remove(screen)
        when (target) {
            Target.CURRENT -> Unit
            Target.PREVIOUS -> stack.remove(dialog)
            Target.WAITING -> stack.replace(dialog, waiting())
        }
    }

    /** Opens [next] from an action of [dialog]: every after action keeps the original previous screen. */
    fun <S> replace(stack: Stack<S>, dialog: S, next: S) {
        if (dialog !in stack.screens) return open(stack, next)
        switch(stack, dialog, Target.CURRENT) { dialog }
        val previous = stack.screens.getOrNull(1)
        if (previous == null || stack.kind(previous) == Kind.OTHER) return stack.replace(dialog, next)
        stack.remove(dialog)
        open(stack, next)
    }

    /** Whether switching to [target] from [dialog] leaves no screen open. */
    fun <S> targetIsNone(stack: Stack<S>, dialog: S, target: Target) = target == Target.PREVIOUS && stack.screens.lastOrNull() == dialog
}
