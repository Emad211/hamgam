package com.olerast.suflyor.script

/** Compare an exact code or a spoken cardinal. Never infer a number from an approximate match. */
internal object PersianNumbers {
    private val small = "صفر یک دو سه چهار پنج شش هفت هشت نه ده یازده دوازده سیزده چهارده پانزده شانزده هفده هجده نوزده".split(' ')
    private val tens = "بیست سی چهل پنجاه شصت هفتاد هشتاد نود".split(' ')
    private val hundreds = "صد دویست سیصد چهارصد پانصد ششصد هفتصد هشتصد نهصد".split(' ')

    fun spell(digits: String): List<String> {
        if (digits.length !in 1..6 || !digits.all { it in '0'..'9' }) return emptyList()
        if (digits.startsWith('0')) return digits.map { small[it - '0'] }
        return cardinal(digits.toInt())
    }

    private fun cardinal(value: Int): List<String> {
        if (value < 20) return listOf(small[value])
        val (head, rest) = when {
            value >= 1000 -> {
                val prefix = if (value < 2000) emptyList() else cardinal(value / 1000)
                (prefix + "هزار") to value % 1000
            }
            value >= 100 -> listOf(hundreds[value / 100 - 1]) to value % 100
            else -> listOf(tens[value / 10 - 2]) to value % 10
        }
        return if (rest == 0) head else head + "و" + cardinal(rest)
    }
}
