package de.bixilon.kutil.enums.inline

@JvmInline
value class LongInlineSet(
    val data: Long = 0,
) {
    inline val size get() = java.lang.Long.bitCount(data)


    inline operator fun plus(index: Int) = LongInlineSet(data or (1L shl index))
    inline operator fun minus(index: Int) = LongInlineSet(data and (1L shl index).inv())

    inline operator fun plus(set: LongInlineSet) = LongInlineSet(data or set.data)
    inline operator fun minus(set: LongInlineSet) = LongInlineSet(data and set.data.inv())

    inline fun or(set: LongInlineSet) = LongInlineSet(data or set.data)
    inline fun and(set: LongInlineSet) = LongInlineSet(data and set.data)
    inline fun xor(set: LongInlineSet) = LongInlineSet(data xor set.data)

    inline operator fun contains(index: Int) = data and (1L shl index) != 0L
}
