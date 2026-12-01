package tech.hookin.challengor.data.pdf

/**
 * Decompresses zlib (RFC 1950) or raw deflate (RFC 1951) data, as used by PDF's FlateDecode filter.
 * Written for common code, where no platform inflater is available. Throws [IllegalArgumentException]
 * on broken data and stops at [maxOutput] bytes, so a crafted file can't use up all memory.
 */
internal fun inflate(data: ByteArray, maxOutput: Int = 64 * 1024 * 1024): ByteArray {
    // A zlib stream starts with CMF/FLG: method 8 (deflate), header divisible by 31.
    val zlib = data.size >= 2 && (data[0].toInt() and 0x0F) == 8 &&
        ((data[0].toInt() and 0xFF) * 256 + (data[1].toInt() and 0xFF)) % 31 == 0
    return Inflater(data, if (zlib) 2 else 0, maxOutput).run()
}

private class Inflater(private val input: ByteArray, start: Int, private val maxOutput: Int) {
    private var pos = start
    private var bitBuf = 0
    private var bitCount = 0
    private var out = ByteArray(maxOf(1024, input.size * 4).coerceAtMost(maxOutput))
    private var outLen = 0

    fun run(): ByteArray {
        do {
            val last = bits(1) == 1
            when (bits(2)) {
                0 -> stored()
                1 -> codes(FIXED_LENGTH, FIXED_DISTANCE)
                2 -> dynamic()
                else -> throw IllegalArgumentException("Bad deflate block type")
            }
        } while (!last)
        return out.copyOf(outLen)
    }

    private fun bits(need: Int): Int {
        var value = bitBuf
        while (bitCount < need) {
            // Running out of input mid-block is broken data; PDFs sometimes cut the checksum, which is fine.
            require(pos < input.size) { "Deflate data ended early" }
            value = value or ((input[pos++].toInt() and 0xFF) shl bitCount)
            bitCount += 8
        }
        bitBuf = value ushr need
        bitCount -= need
        return value and ((1 shl need) - 1)
    }

    private fun put(byte: Int) {
        if (outLen == out.size) {
            require(out.size < maxOutput) { "Decompressed data too large" }
            out = out.copyOf(minOf(out.size * 2, maxOutput))
        }
        out[outLen++] = byte.toByte()
    }

    private fun stored() {
        bitBuf = 0
        bitCount = 0
        require(pos + 4 <= input.size) { "Deflate data ended early" }
        val len = (input[pos].toInt() and 0xFF) or ((input[pos + 1].toInt() and 0xFF) shl 8)
        val nlen = (input[pos + 2].toInt() and 0xFF) or ((input[pos + 3].toInt() and 0xFF) shl 8)
        require(len == nlen.inv() and 0xFFFF) { "Bad stored block" }
        pos += 4
        require(pos + len <= input.size) { "Deflate data ended early" }
        repeat(len) { put(input[pos++].toInt()) }
    }

    private fun decode(h: Huffman): Int {
        var code = 0
        var first = 0
        var index = 0
        for (len in 1 until Huffman.MAX_BITS + 1) {
            code = code or bits(1)
            val count = h.count[len]
            if (code - count < first) return h.symbol[index + (code - first)]
            index += count
            first += count
            first = first shl 1
            code = code shl 1
        }
        throw IllegalArgumentException("Bad Huffman code")
    }

    private fun codes(lengths: Huffman, distances: Huffman) {
        while (true) {
            var symbol = decode(lengths)
            when {
                symbol < 256 -> put(symbol)
                symbol == 256 -> return
                else -> {
                    symbol -= 257
                    require(symbol < 29) { "Bad length symbol" }
                    val len = LENGTH_BASE[symbol] + bits(LENGTH_EXTRA[symbol])
                    val distSymbol = decode(distances)
                    require(distSymbol < 30) { "Bad distance symbol" }
                    val dist = DIST_BASE[distSymbol] + bits(DIST_EXTRA[distSymbol])
                    require(dist <= outLen) { "Distance too far back" }
                    repeat(len) { put(out[outLen - dist].toInt()) }
                }
            }
        }
    }

    private fun dynamic() {
        val nlen = bits(5) + 257
        val ndist = bits(5) + 1
        val ncode = bits(4) + 4
        require(nlen <= 286 && ndist <= 30) { "Bad dynamic block counts" }
        val lengths = IntArray(320)
        for (i in 0 until ncode) lengths[CODE_ORDER[i]] = bits(3)
        val lencode = Huffman(lengths, 19)
        var index = 0
        while (index < nlen + ndist) {
            val symbol = decode(lencode)
            if (symbol < 16) {
                lengths[index++] = symbol
                continue
            }
            var value = 0
            val repeat = when (symbol) {
                16 -> {
                    require(index > 0) { "Repeat without a length" }
                    value = lengths[index - 1]
                    3 + bits(2)
                }
                17 -> 3 + bits(3)
                else -> 11 + bits(7)
            }
            require(index + repeat <= nlen + ndist) { "Too many lengths" }
            repeat(repeat) { lengths[index++] = value }
        }
        require(lengths[256] != 0) { "No end-of-block code" }
        codes(Huffman(lengths.copyOfRange(0, nlen), nlen), Huffman(lengths.copyOfRange(nlen, nlen + ndist), ndist))
    }

    private class Huffman(lengths: IntArray, n: Int) {
        val count = IntArray(MAX_BITS + 1)
        val symbol = IntArray(n)

        init {
            for (i in 0 until n) count[lengths[i]]++
            count[0] = 0
            val offs = IntArray(MAX_BITS + 1)
            for (len in 1 until MAX_BITS) offs[len + 1] = offs[len] + count[len]
            for (i in 0 until n) if (lengths[i] != 0) symbol[offs[lengths[i]]++] = i
        }

        companion object {
            const val MAX_BITS = 15
        }
    }

    companion object {
        private val LENGTH_BASE = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
        private val LENGTH_EXTRA = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
        private val DIST_BASE = intArrayOf(
            1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073,
            4097, 6145, 8193, 12289, 16385, 24577,
        )
        private val DIST_EXTRA = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
        private val CODE_ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

        private val FIXED_LENGTH = Huffman(IntArray(288) { i -> when { i < 144 -> 8; i < 256 -> 9; i < 280 -> 7; else -> 8 } }, 288)
        private val FIXED_DISTANCE = Huffman(IntArray(30) { 5 }, 30)
    }
}
