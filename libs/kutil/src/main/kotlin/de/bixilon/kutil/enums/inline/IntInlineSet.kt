package de.bixilon.kutil.enums.inline

@JvmInline
value class IntInlineSet(
    val data: Int = 0,
) {
    inline val size get() = Integer.bitCount(data)


    inline operator fun plus(index: Int) = IntInlineSet(data or (1 shl index))
    inline operator fun minus(index: Int) = IntInlineSet(data and (1 shl index).inv())

    inline operator fun plus(set: IntInlineSet) = IntInlineSet(data or set.data)
    inline operator fun minus(set: IntInlineSet) = IntInlineSet(data and set.data.inv())

    inline fun or(set: IntInlineSet) = IntInlineSet(data or set.data)
    inline fun and(set: IntInlineSet) = IntInlineSet(data and set.data)
    inline fun xor(set: IntInlineSet) = IntInlineSet(data xor set.data)

    inline operator fun contains(index: Int) = data and (1 shl index) != 0
}
