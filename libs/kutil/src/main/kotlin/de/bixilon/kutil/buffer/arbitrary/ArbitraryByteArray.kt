package de.bixilon.kutil.buffer.arbitrary

class ArbitraryByteArray(
    val offset: Int,
    val size: Int,
    val array: ByteArray,
) : Cloneable {

    constructor(data: ByteArray) : this(0, data.size, data)

    public override fun clone() = ArbitraryByteArray(offset, size, array.clone())

    inline operator fun get(index: Int) = array[index]
}
