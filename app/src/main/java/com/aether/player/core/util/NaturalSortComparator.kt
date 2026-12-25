package com.aether.player.core.util

/**
 * Fast, allocation-free natural alphanumeric comparator so episode & numbered filenames
 * sort in true numerical order:
 * - `S01E01` < `S01E02` < `S01E09` < `S01E10`
 * - `Episode 2` < `Episode 10`
 * - `Movie 1` < `Movie 2` < `Movie 10`
 */
object NaturalSortComparator : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val na = a.length
        val nb = b.length

        while (ia < na && ib < nb) {
            val ca = a[ia]
            val cb = b[ib]

            if (ca.isDigit() && cb.isDigit()) {
                // Skip leading zeros while tracking count for tie-breaking
                val startA = ia
                val startB = ib
                while (ia < na && a[ia] == '0') ia++
                while (ib < nb && b[ib] == '0') ib++
                val nzStartA = ia
                val nzStartB = ib
                while (ia < na && a[ia].isDigit()) ia++
                while (ib < nb && b[ib].isDigit()) ib++

                val lenA = ia - nzStartA
                val lenB = ib - nzStartB
                if (lenA != lenB) return lenA - lenB

                for (k in 0 until lenA) {
                    val diff = a[nzStartA + k] - b[nzStartB + k]
                    if (diff != 0) return diff
                }

                // Same numeric value; shorter leading-zero run sorts first ("2" before "02")
                val totalA = ia - startA
                val totalB = ib - startB
                if (totalA != totalB) return totalA - totalB
            } else {
                val la = ca.lowercaseChar()
                val lb = cb.lowercaseChar()
                if (la != lb) return la - lb
                ia++
                ib++
            }
        }
        return (na - ia) - (nb - ib)
    }
}
