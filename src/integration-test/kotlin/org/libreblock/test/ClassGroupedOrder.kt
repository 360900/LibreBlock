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

package org.libreblock.test

import org.testng.IMethodInstance
import org.testng.IMethodInterceptor
import org.testng.ITestContext

/**
 * Runs the methods of a test class one after another.
 *
 * Without it, TestNG orders the methods of all classes by priority and then by method name, which spreads every class over
 * the whole suite: a class keeps its sessions and render contexts until its last method ran, so all of them are alive at once.
 * TestNG runs methods in the order an interceptor returns them, so this keeps the priority first, then groups by class
 * (in the order TestNG found them) and keeps the method name order within a class.
 */
class ClassGroupedOrder : IMethodInterceptor {

    override fun intercept(methods: List<IMethodInstance>, context: ITestContext): List<IMethodInstance> {
        val classes = HashMap<Class<*>, Int>()
        for (method in methods) classes.putIfAbsent(method.method.realClass, classes.size)

        return methods.sortedWith(
            compareBy<IMethodInstance> { it.method.priority }
                .thenBy { classes[it.method.realClass] }
                .thenBy { it.method.methodName }
        )
    }
}
