package com.kongeskog.stocks

/** Helpers for symbol lists kept on disk and names shown on the narrow screen. */
object Symbols {
    fun format(entries: List<Entry>) = entries.joinToString("\n") { "${it.symbol}\t${it.name}" }

    fun parse(text: String): List<Entry> = text.lineSequence().mapNotNull { line ->
        val tab = line.indexOf('\t')
        if (tab <= 0) null else Entry(line.substring(0, tab), line.substring(tab + 1))
    }.toList()

    private val suffix = Regex(
        "\\s+(Class [A-Z] )?(Common Stock|Common Shares|Ordinary Shares|American Depositary Shares|Capital Stock)\\b.*$",
        RegexOption.IGNORE_CASE,
    )

    /** "Apple Inc. Common Stock" is just "Apple Inc." on a narrow screen. */
    fun cleanName(name: String): String = name.replace(suffix, "").trim().trimEnd(',')

    /** Best matches first: the exact symbol, symbols starting with the query, then company names. */
    fun search(entries: List<Entry>, query: String, limit: Int = 40): List<Entry> {
        val q = query.trim().uppercase()
        if (q.isEmpty()) return emptyList()
        fun rank(e: Entry): Int {
            val name = e.name.uppercase()
            return when {
                e.symbol == q -> 0
                e.symbol.startsWith(q) -> 1
                name.startsWith(q) -> 2
                name.contains(" $q") -> 3
                q.length >= 3 && name.contains(q) -> 4
                else -> -1
            }
        }
        return entries.mapNotNull { e -> rank(e).takeIf { it >= 0 }?.let { it to e } }
            .sortedWith(compareBy({ it.first }, { it.second.symbol.length }, { it.second.symbol }))
            .take(limit).map { it.second }
    }
}
