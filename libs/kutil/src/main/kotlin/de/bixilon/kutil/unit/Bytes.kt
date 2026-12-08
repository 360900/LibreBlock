package de.bixilon.kutil.unit

import de.bixilon.kutil.primitive.l
import de.bixilon.kutil.unit.UnitFormatter.formatFractional


@JvmInline
value class Bytes(val bytes: Long) : Comparable<Bytes> {

    init {
        assert(bytes >= 0) { "Bytes can not be negative!" }
    }

    val inWholeKilobytes get() = bytes / SI_FACTOR
    val inWholeMegabytes get() = bytes / SI_FACTOR / SI_FACTOR
    val inWholeGigabytes get() = bytes / SI_FACTOR / SI_FACTOR / SI_FACTOR
    val inWholeTerabytes get() = bytes / SI_FACTOR / SI_FACTOR / SI_FACTOR / SI_FACTOR
    val inWholePetabytes get() = bytes / SI_FACTOR / SI_FACTOR / SI_FACTOR / SI_FACTOR / SI_FACTOR
    val inWholeExabytes get() = bytes / SI_FACTOR / SI_FACTOR / SI_FACTOR / SI_FACTOR / SI_FACTOR / SI_FACTOR

    val inWholeKibibytes get() = bytes / BYTE_FACTOR
    val inWholeMebibytes get() = bytes / BYTE_FACTOR / BYTE_FACTOR
    val inWholeGibibytes get() = bytes / BYTE_FACTOR / BYTE_FACTOR / BYTE_FACTOR
    val inWholeTebibytes get() = bytes / BYTE_FACTOR / BYTE_FACTOR / BYTE_FACTOR / BYTE_FACTOR
    val inWholePebibytes get() = bytes / BYTE_FACTOR / BYTE_FACTOR / BYTE_FACTOR / BYTE_FACTOR / BYTE_FACTOR
    val inWholeExbibytes get() = bytes / BYTE_FACTOR / BYTE_FACTOR / BYTE_FACTOR / BYTE_FACTOR / BYTE_FACTOR / BYTE_FACTOR


    operator fun plus(bytes: Bytes) = Bytes(this.bytes + bytes.bytes)
    operator fun minus(bytes: Bytes) = Bytes(this.bytes - bytes.bytes)

    operator fun times(other: Int) = Bytes(this.bytes * other)
    operator fun times(other: Long) = Bytes(this.bytes * other)

    operator fun div(other: Int) = Bytes(this.bytes / other)
    operator fun div(other: Long) = Bytes(this.bytes / other)

    operator fun rem(other: Int) = Bytes(this.bytes % other)
    operator fun rem(other: Long) = Bytes(this.bytes % other)


    override fun toString() = when {
        this == ZERO -> "0 B"
        this < 1.kibibytes -> "${this.bytes} B"
        this < 1.mebibytes -> formatFractional(this.bytes.toInt(), "KiB", BYTE_FACTOR)
        this < 1.gibibytes -> formatFractional(this.inWholeKibibytes.toInt(), "MiB", BYTE_FACTOR)
        this < 1.tebibytes -> formatFractional(this.inWholeMebibytes.toInt(), "GiB", BYTE_FACTOR)
        this < 1.pebibytes -> formatFractional(this.inWholeGibibytes.toInt(), "TiB", BYTE_FACTOR)
        this < 1.exbibytes -> formatFractional(this.inWholeTebibytes.toInt(), "PiB", BYTE_FACTOR)

        else -> formatFractional(this.inWholePebibytes.toInt(), "EiB", BYTE_FACTOR)
    }


    override fun compareTo(other: Bytes) = bytes.compareTo(other.bytes)

    companion object {
        val ZERO = 0.bytes
        const val SI_FACTOR = 1000
        const val BYTE_FACTOR = 1024

        val Long.bytes get() = Bytes(this)
        val Long.kilobytes get() = Bytes(this * SI_FACTOR)
        val Long.megabytes get() = Bytes(this * SI_FACTOR * SI_FACTOR)
        val Long.gigabytes get() = Bytes(this * SI_FACTOR * SI_FACTOR * SI_FACTOR)
        val Long.terabytes get() = Bytes(this * SI_FACTOR * SI_FACTOR * SI_FACTOR * SI_FACTOR)
        val Long.petabytes get() = Bytes(this * SI_FACTOR * SI_FACTOR * SI_FACTOR * SI_FACTOR * SI_FACTOR)
        val Long.exabytes get() = Bytes(this * SI_FACTOR * SI_FACTOR * SI_FACTOR * SI_FACTOR * SI_FACTOR * SI_FACTOR)

        val Long.kibibytes get() = Bytes(this * BYTE_FACTOR)
        val Long.mebibytes get() = Bytes(this * BYTE_FACTOR * BYTE_FACTOR)
        val Long.gibibytes get() = Bytes(this * BYTE_FACTOR * BYTE_FACTOR * BYTE_FACTOR)
        val Long.tebibytes get() = Bytes(this * BYTE_FACTOR * BYTE_FACTOR * BYTE_FACTOR * BYTE_FACTOR)
        val Long.pebibytes get() = Bytes(this * BYTE_FACTOR * BYTE_FACTOR * BYTE_FACTOR * BYTE_FACTOR * BYTE_FACTOR)
        val Long.exbibytes get() = Bytes(this * BYTE_FACTOR * BYTE_FACTOR * BYTE_FACTOR * BYTE_FACTOR * BYTE_FACTOR * BYTE_FACTOR)


        val Int.bytes get() = this.l.bytes
        val Int.kilobytes get() = this.l.kilobytes
        val Int.megabytes get() = this.l.megabytes
        val Int.gigabytes get() = this.l.gigabytes
        val Int.terabytes get() = this.l.terabytes
        val Int.petabytes get() = this.l.petabytes
        val Int.exabytes get() = this.l.exabytes

        val Int.kibibytes get() = this.l.kibibytes
        val Int.mebibytes get() = this.l.mebibytes
        val Int.gibibytes get() = this.l.gibibytes
        val Int.tebibytes get() = this.l.tebibytes
        val Int.pebibytes get() = this.l.pebibytes
        val Int.exbibytes get() = this.l.exbibytes
    }
}
