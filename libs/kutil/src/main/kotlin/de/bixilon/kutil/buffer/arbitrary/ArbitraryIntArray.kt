package de.bixilon.kutil.buffer.arbitrary

class ArbitraryIntArray(
    val offset: Int,
    val size: Int,
    val array: IntArray,
) : Cloneable {

    constructor(data: IntArray) : this(0, data.size, data)

    public override fun clone() = ArbitraryIntArray(offset, size, array.clone())

    inline operator fun get(index: Int) = array[index]
}
