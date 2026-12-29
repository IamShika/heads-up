package com.headsup.assistant

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream

/**
 * The words the speech model can hear. Its file Gr.fst starts with a list of them, in OpenFst's format:
 * numbers with the low byte first, and texts with their length in front.
 */
class Vocabulary private constructor(private val words: Set<String>) {
    operator fun contains(word: String) = word in words

    companion object {
        private const val SYMBOLS = 2125658996
        private const val FAR = 4096 // The list begins within the first bytes of the file.

        @Throws(IOException::class)
        fun read(file: InputStream): Vocabulary = DataInputStream(file.buffered(1 shl 16)).use { data ->
            fun int() = Integer.reverseBytes(data.readInt())
            fun long() = java.lang.Long.reverseBytes(data.readLong())
            fun text(): String {
                val size = int()
                if (size !in 0..1000) throw IOException("Not a word list")
                return String(ByteArray(size).also(data::readFully))
            }
            var last = 0
            var passed = 0
            // The file's own first number has the same shape, so the last four bytes are checked at every place.
            while (last != SYMBOLS) {
                if (++passed > FAR) throw IOException("No word list found")
                last = (last ushr 8) or (data.readUnsignedByte() shl 24)
            }
            text() // The list's own name.
            long()
            val count = long()
            if (count !in 1..2_000_000) throw IOException("Not a word list")
            val words = HashSet<String>(count.toInt() * 2)
            repeat(count.toInt()) { words += text(); long() }
            Vocabulary(words)
        }
    }
}
