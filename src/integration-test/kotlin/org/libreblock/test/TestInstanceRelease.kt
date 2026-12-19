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

import org.testng.IClassListener
import org.testng.IConfigurationListener
import org.testng.ISuite
import org.testng.ISuiteListener
import org.testng.ITestClass
import org.testng.ITestResult
import java.lang.annotation.Inherited
import java.lang.management.ManagementFactory
import java.lang.management.MemoryType
import java.lang.reflect.Field
import java.lang.reflect.Modifier

/**
 * TestNG keeps every test class instance until the suite ends, so whatever a test class keeps in its fields
 * (sessions, render contexts, clients, recorders) would stay on the heap for the rest of the suite.
 * Once all methods of a class ran and all its @AfterClass methods finished (in whatever order TestNG reports the two),
 * its instances' object fields are cleared, unless the class is [Shared]. Fields it cannot clear are logged.
 * At the end of the suite it prints what is left on the heap. It prints directly: the asynchronous log may not flush before the test JVM exits.
 */
class TestInstanceRelease : IClassListener, IConfigurationListener, ISuiteListener {
    private val classes = HashMap<ITestClass, ClassState>()

    /** Instances of this class are used by other test classes after their own methods ran, so their fields are kept. */
    @Target(AnnotationTarget.CLASS)
    @Retention(AnnotationRetention.RUNTIME)
    @Inherited
    annotation class Shared

    private class ClassState {
        var afterClass = 0
        var finished = false
    }

    private fun ITestClass.expectedAfterClass() = afterClassMethods.size * getInstances(false).count { it != null }.coerceAtLeast(1)

    override fun onAfterClass(testClass: ITestClass) {
        if (testClass.realClass.isAnnotationPresent(Shared::class.java)) return
        val release = synchronized(classes) {
            val state = classes.getOrPut(testClass) { ClassState() }
            state.finished = true
            state.afterClass >= testClass.expectedAfterClass()
        }
        if (release) release(testClass)
    }

    private fun afterClass(result: ITestResult) {
        val method = result.method ?: return
        if (!method.isAfterClassConfiguration) return
        val testClass = method.testClass ?: return
        if (testClass.realClass.isAnnotationPresent(Shared::class.java)) return
        val release = synchronized(classes) {
            val state = classes.getOrPut(testClass) { ClassState() }
            state.afterClass++
            state.finished && state.afterClass >= testClass.expectedAfterClass()
        }
        if (release) release(testClass)
    }

    override fun onConfigurationSuccess(result: ITestResult) = afterClass(result)
    override fun onConfigurationFailure(result: ITestResult) = afterClass(result)
    override fun onConfigurationSkip(result: ITestResult) = afterClass(result)

    override fun onFinish(suite: ISuite) {
        val left = synchronized(classes) { classes.filterValues { it.finished }.keys.toList().also { classes.clear() } }
        for (testClass in left) {
            System.err.println("Test instances of ${testClass.realClass.name} were released at the end of the suite: not all of their @AfterClass methods were reported")
            release(testClass)
        }
        logHeap()
    }

    /** What the suite left on the heap, after a full collection, and the most the old generation held during it. */
    private fun logHeap() {
        System.gc()
        val used = ManagementFactory.getMemoryMXBean().heapMemoryUsage
        val peak = ManagementFactory.getMemoryPoolMXBeans().filter { it.type == MemoryType.HEAP && it.peakUsage != null && ("Old" in it.name || "Tenured" in it.name) }.sumOf { it.peakUsage.used }
        println("Heap at the end of the suite: ${used.used.mib()} MiB used after a full collection, ${used.max.mib()} MiB max, ${peak.mib()} MiB old generation peak")
    }

    private fun Long.mib() = this / (1024 * 1024)

    private fun release(testClass: ITestClass) {
        synchronized(classes) { classes.remove(testClass) }
        for (instance in testClass.getInstances(false)) {
            release(instance ?: continue)
        }
    }

    private fun release(instance: Any) {
        var type: Class<*>? = instance.javaClass
        while (type != null && type != Any::class.java && !type.isLibrary()) {
            for (field in type.declaredFields) {
                if (!field.isReleasable()) continue
                try {
                    field.isAccessible = true
                    field.set(instance, null)
                } catch (error: ReflectiveOperationException) {
                    failed(instance, field, error)
                } catch (error: RuntimeException) {
                    failed(instance, field, error)
                }
            }
            type = type.superclass
        }
    }

    private fun failed(instance: Any, field: Field, error: Exception) {
        System.err.println("Could not release ${field.declaringClass.name}.${field.name} of a ${instance.javaClass.name} test instance: $error")
    }

    private fun Class<*>.isLibrary(): Boolean {
        val name = this.name
        return name.startsWith("java.") || name.startsWith("kotlin.") || name.startsWith("org.testng.")
    }

    private fun Field.isReleasable(): Boolean {
        if (type.isPrimitive || isSynthetic && name.startsWith("this$")) return false
        return !Modifier.isStatic(modifiers)
    }
}
