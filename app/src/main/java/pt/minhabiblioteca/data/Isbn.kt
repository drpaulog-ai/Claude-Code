package pt.minhabiblioteca.data

object Isbn {
    fun clean(raw: String): String = raw.uppercase().filter { it.isDigit() || it == 'X' }

    private fun checksum13(first12: String): Int {
        val sum = first12.mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum()
        return (10 - sum % 10) % 10
    }

    fun isValid13(s: String): Boolean =
        s.length == 13 && s.all { it.isDigit() } && checksum13(s.substring(0, 12)) == (s[12] - '0')

    fun isValid10(s: String): Boolean {
        if (s.length != 10) return false
        var sum = 0
        for (i in 0 until 10) {
            val c = s[i]
            val v = when {
                c.isDigit() -> c - '0'
                c == 'X' && i == 9 -> 10
                else -> return false
            }
            sum += v * (10 - i)
        }
        return sum % 11 == 0
    }

    /** Devolve o ISBN-13 válido (converte ISBN-10) ou null se não for um ISBN de livro. */
    fun to13(raw: String): String? {
        val s = clean(raw)
        return when {
            s.length == 13 && isValid13(s) && (s.startsWith("978") || s.startsWith("979")) -> s
            s.length == 10 && isValid10(s) -> {
                val base = "978" + s.substring(0, 9)
                base + checksum13(base)
            }
            else -> null
        }
    }
}
