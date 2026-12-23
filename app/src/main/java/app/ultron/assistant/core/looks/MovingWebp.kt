package app.ultron.assistant.core.looks

import java.io.ByteArrayOutputStream

/** Joins still WebP pictures into one that moves. Android can write only still ones. The format: developers.google.com/speed/webp/docs/riff_container */
internal object MovingWebp {
    /** [pictures] are whole WebP files of [side] by [side]. Null when one of them is no WebP. */
    fun join(pictures: List<ByteArray>, side: Int, millis: Int): ByteArray? {
        val body = ByteArrayOutputStream()
        body.write("WEBP".toByteArray())
        // It moves, and parts of it are see-through.
        body.chunk("VP8X", byteArrayOf(0x12, 0, 0, 0) + three(side - 1) + three(side - 1))
        // Nothing behind it, and it goes on for ever.
        body.chunk("ANIM", ByteArray(6))
        pictures.forEach { file ->
            val parts = parts(file)?.filter { it.first in PICTURE } ?: return null
            if (parts.none { it.first != "ALPH" }) return null
            val frame = ByteArrayOutputStream()
            frame.write(three(0) + three(0) + three(side - 1) + three(side - 1) + three(millis))
            // Each picture takes the place of the one before it.
            frame.write(0x03)
            parts.forEach { (name, data) -> frame.chunk(name, data) }
            body.chunk("ANMF", frame.toByteArray())
        }
        return "RIFF".toByteArray() + four(body.size()) + body.toByteArray()
    }

    private fun parts(file: ByteArray): List<Pair<String, ByteArray>>? {
        if (file.size < 20 || String(file, 0, 4, Charsets.ISO_8859_1) != "RIFF" || String(file, 8, 4, Charsets.ISO_8859_1) != "WEBP") return null
        val found = mutableListOf<Pair<String, ByteArray>>()
        var at = 12
        while (at + 8 <= file.size) {
            val size = (0..3).fold(0) { sum, i -> sum or ((file[at + 4 + i].toInt() and 0xFF) shl (8 * i)) }
            if (size < 0 || size > file.size - at - 8) return null
            found += String(file, at, 4, Charsets.ISO_8859_1) to file.copyOfRange(at + 8, at + 8 + size)
            at += 8 + size + (size and 1)
        }
        return found
    }

    private fun ByteArrayOutputStream.chunk(name: String, data: ByteArray) { write(name.toByteArray()); write(four(data.size)); write(data); if (data.size % 2 == 1) write(0) }
    private fun three(value: Int) = ByteArray(3) { (value shr (8 * it)).toByte() }
    private fun four(value: Int) = ByteArray(4) { (value shr (8 * it)).toByte() }
    private val PICTURE = setOf("ALPH", "VP8 ", "VP8L")
}
