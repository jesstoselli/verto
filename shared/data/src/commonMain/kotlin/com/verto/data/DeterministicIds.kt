package com.verto.data

/**
 * Ids derived from their inputs instead of random: two phones generating the same occurrence offline
 * produce the same record, so the server's last-write-wins merges them instead of duplicating the task.
 */
object DeterministicIds {
    private const val PRIME = 0x100000001b3L
    private const val BASIS_A = -0x340d631b7bdddcdbL // standard FNV-64 offset basis
    private const val BASIS_B = 0x6c62272e07bb0142L

    fun of(vararg parts: String): String {
        // NUL cannot appear in the parts, so ("ab","c") and ("a","bc") hash differently.
        val bytes = parts.joinToString("\u0000").encodeToByteArray()
        val high = fnv1a(bytes, BASIS_A)
        val low = fnv1a(bytes, BASIS_B)
        val hex = high.toHex() + low.toHex()
        val variant = ((hex[16].digitToInt(16) and 0x3) or 0x8).toString(16)
        return buildString {
            append(hex, 0, 8).append('-')
            append(hex, 8, 12).append('-')
            append('8').append(hex, 13, 16).append('-')
            append(variant).append(hex, 17, 20).append('-')
            append(hex, 20, 32)
        }
    }

    private fun fnv1a(bytes: ByteArray, basis: Long): Long {
        var hash = basis
        for (b in bytes) hash = (hash xor (b.toLong() and 0xff)) * PRIME
        return hash
    }

    private fun Long.toHex(): String = toULong().toString(16).padStart(16, '0')
}
