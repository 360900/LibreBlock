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

package org.libreblock.client.notifications

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.libreblock.client.notifications.PeriodicNotifications.Notification
import java.util.Locale
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Part 3 of spec other/gaps-9: regional periodic notifications. */
class PeriodicNotificationsTest {
    private val toasts = ArrayList<Triple<String, String, Long>>()
    private val notifications = PeriodicNotifications({ title, message, argument -> toasts += Triple(title, message, argument) }, { Idle() })

    /** A timer that never runs its checks, so the test drives them. */
    private class Idle : ScheduledThreadPoolExecutor(1) {
        override fun scheduleAtFixedRate(command: Runnable, initialDelay: Long, period: Long, unit: TimeUnit): ScheduledFuture<*> = schedule({}, 1, TimeUnit.DAYS)
    }

    private val builtIn by lazy { PeriodicNotifications.parse(javaClass.getResourceAsStream("/assets_defaults/minecraft/regional_compliancies.json")!!.readBytes().decodeToString()) }
    private val a = Notification(30, 60, "a", "a.message")
    private val b = Notification(90, 45, "b", "b.message")

    @AfterEach
    fun stop() = notifications.stop()

    /** Runs the checks until the counter reaches [counter] and returns the toast of that check. */
    private fun checkAt(counter: Long): Triple<String, String, Long>? {
        while (notifications.counter!! < counter) notifications.check()
        toasts.clear()
        notifications.check()
        return toasts.singleOrNull()
    }

    @Test
    fun `built-in file`() {
        assertEquals(setOf("KOR"), builtIn.keys)
        assertEquals(2, builtIn["KOR"]!!.size)
        assertEquals(0L to 60L, PeriodicNotifications.schedule(builtIn["KOR"]!!))
        notifications.reload(PeriodicNotifications.list(builtIn, "KOR"))
        assertEquals(Triple("compliance.playtime.hours", "compliance.playtime.message", 0L), checkAt(0))
        assertEquals(Triple("compliance.playtime.hours", "compliance.playtime.message", 1L), checkAt(60))
        assertEquals(Triple("compliance.playtime.hours", "compliance.playtime.message", 23L), checkAt(1380))
        assertEquals(Triple("compliance.playtime.greaterThan24Hours", "compliance.playtime.message", 24L), checkAt(1440))
        assertEquals(Triple("compliance.playtime.greaterThan24Hours", "compliance.playtime.message", 25L), checkAt(1500))
    }

    @Test
    fun `reload keeps the counter`() {
        notifications.reload(PeriodicNotifications.list(builtIn, "KOR"))
        notifications.check()
        assertEquals(60L, notifications.counter)
        notifications.reload(PeriodicNotifications.list(builtIn, "KOR"))
        toasts.clear()
        notifications.check()
        assertEquals(listOf(Triple("compliance.playtime.hours", "compliance.playtime.message", 1L)), toasts)
    }

    @Test
    fun `other regions`() {
        notifications.reload(PeriodicNotifications.list(builtIn, "USA"))
        assertFalse(notifications.running)
        assertNull(notifications.counter)
        assertTrue(PeriodicNotifications.list(builtIn, null).isEmpty())
        assertEquals("KOR", PeriodicNotifications.region(Locale.KOREA))
        assertEquals("", PeriodicNotifications.region(Locale.ENGLISH))
    }

    @Test
    fun `two notifications`() {
        assertEquals(30L to 15L, PeriodicNotifications.schedule(listOf(a, b)))
        notifications.reload(listOf(a, b))
        assertEquals(30L, notifications.counter)
        val results = (30L..120L step 15).map { checkAt(it)?.let { (title, _, argument) -> title to argument } }
        assertEquals(listOf(null, "a" to 0L, null, null, null, "a" to 1L, "b" to 2L), results)
    }

    @Test
    fun `zero period stops the timer`() {
        notifications.reload(listOf(a))
        assertTrue(notifications.running)
        notifications.reload(listOf(a, Notification(0, 0, "z", "z")))
        assertFalse(notifications.running)
    }

    @Test
    fun `fractional numbers are truncated`() {
        val map = PeriodicNotifications.parse("""{"KOR": [{"delay": 1.9, "period": 60.7, "title": "t", "message": "m"}]}""")
        assertEquals(listOf(Notification(1, 60, "t", "m")), map["KOR"])
    }

    @Test
    fun `bad files give the empty map`() {
        assertTrue(PeriodicNotifications.parse("""{"KOR": [{"period": "60", "title": "t", "message": "m"}]}""").isEmpty())
        assertTrue(PeriodicNotifications.parse("""{"KOR": [{"title": "t", "message": "m"}], "USA": []}""").isEmpty())
        assertTrue(PeriodicNotifications.parse("""{"KOR": [{"period": -60, "title": "t", "message": "m"}]}""").isEmpty())
        assertTrue(PeriodicNotifications.parse("""{"KOR": [{"period": 60, "title": "t", "message": "m"},]}""").isEmpty())
        assertTrue(PeriodicNotifications.parse("[]").isEmpty())
    }

    @Test
    fun `trailing JSON invalidates the whole map`() {
        val root = """{"KOR": []}"""
        assertEquals(setOf("KOR"), PeriodicNotifications.parse("$root \n").keys)
        assertTrue(PeriodicNotifications.parse("""$root {"USA": []}""").isEmpty())
    }

    @Test
    fun `timer starts at the second reload`() {
        notifications.reload(emptyList())
        assertFalse(notifications.running)
        notifications.reload(PeriodicNotifications.list(builtIn, "KOR"))
        assertTrue(notifications.running)
        assertEquals(0L, notifications.counter)
        assertEquals(0L, checkAt(0)!!.third)
    }

    @Test
    fun `stopped timer is replaced`() {
        notifications.reload(listOf(a))
        notifications.check()
        notifications.reload(emptyList())
        assertFalse(notifications.running)
        notifications.reload(listOf(a))
        assertTrue(notifications.running)
        assertEquals(90L, notifications.counter)
    }
}
