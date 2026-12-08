package de.bixilon.kutil.enums.inline.enums

import de.bixilon.kutil.enums.inline.IntInlineSet

@JvmInline
value class IntInlineEnumSet<E : Enum<*>>(
    val set: IntInlineSet,
) {
    inline val size get() = set.size

    constructor() : this(IntInlineSet())

    inline operator fun plus(element: E) = IntInlineEnumSet<E>(this.set + element.ordinal)
    inline operator fun minus(element: E) = IntInlineEnumSet<E>(this.set - element.ordinal)

    inline operator fun plus(set: IntInlineEnumSet<E>) = IntInlineEnumSet<E>(this.set + set.set)
    inline operator fun minus(set: IntInlineEnumSet<E>) = IntInlineEnumSet<E>(this.set - set.set)

    inline operator fun contains(element: E) = element.ordinal in set


    companion object {

        inline operator fun <E : Enum<*>> E.plus(other: E): IntInlineEnumSet<E> {
            var set = IntInlineEnumSet<E>()
            set += this
            set += other

            return set
        }
    }
}
