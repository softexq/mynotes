package com.mynotes.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.math.BigDecimal
import java.math.MathContext

enum class LinkKind { Web, Email, Phone, Sum }

/** Something in the typed text that can be acted on. For a sum, [result] is its answer. */
data class Found(val start: Int, val end: Int, val kind: LinkKind, val text: String, val result: String = "")

private val Email = Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+")
private val Web = Regex(
    "(?i)\\b(https?://[^\\s]+|www\\.[^\\s]+|" +
        "([a-z0-9-]+\\.)+(com|net|org|lt|lv|ee|pl|de|uk|eu|io|co|info|app|dev)\\b(/[^\\s]*)?)"
)
// Not part of a longer word, a price, a date written with slashes or a decimal number.
private val Phone = Regex("(?<![\\w€$£/]|\\d[.,])\\+?\\d[\\d ()-]{5,}\\d(?![\\w€$£/]|[.,]\\d)")
private val IsoDate = Regex("\\d{4}-\\d{1,2}-\\d{1,2}.*")
private const val NUMBER = "\\d+(?:[.,]\\d+)?"
private val Sum = Regex("(?<![\\w.,])($NUMBER(?:[ \\t]*[-+*/×÷][ \\t]*$NUMBER)+)[ \\t]*=(?![ \\t]*\\d)")

fun findLinks(text: String): List<Found> {
    val found = ArrayList<Found>()
    fun add(start: Int, end: Int, kind: LinkKind, value: String, result: String = "") {
        if (found.none { start < it.end && end > it.start }) found.add(Found(start, end, kind, value, result))
    }
    for (match in Email.findAll(text)) add(match.range.first, match.range.last + 1, LinkKind.Email, match.value)
    for (match in Web.findAll(text)) {
        val value = match.value.trimEnd('.', ',', ')', ';', ':', '!', '?')
        add(match.range.first, match.range.first + value.length, LinkKind.Web, value)
    }
    for (match in Sum.findAll(text)) {
        val result = solve(match.groupValues[1]) ?: continue
        add(match.range.first, match.range.last + 1, LinkKind.Sum, match.value, result)
    }
    for (match in Phone.findAll(text)) {
        val digits = match.value.count(Char::isDigit)
        if (digits in 7..15 && !IsoDate.matches(match.value)) {
            add(match.range.first, match.range.last + 1, LinkKind.Phone, match.value)
        }
    }
    return found.sortedBy { it.start }
}

/** Works out a sum of + - × ÷ with the usual order; null if it cannot be done. */
fun solve(sum: String): String? {
    val tokens = Regex("$NUMBER|[-+*/×÷]").findAll(sum).map { it.value }.toList()
    fun number(token: String) = BigDecimal(token.replace(',', '.'))
    val terms = ArrayList<BigDecimal>()
    val signs = ArrayList<String>()
    terms.add(number(tokens[0]))
    var i = 1
    while (i + 1 < tokens.size) {
        val sign = tokens[i]
        val next = number(tokens[i + 1])
        when (sign) {
            "*", "×" -> terms[terms.lastIndex] = terms.last().multiply(next, MathContext.DECIMAL64)
            "/", "÷" -> {
                if (next.signum() == 0) return null
                terms[terms.lastIndex] = terms.last().divide(next, MathContext.DECIMAL64)
            }
            else -> {
                signs.add(sign)
                terms.add(next)
            }
        }
        i += 2
    }
    var total = terms[0]
    signs.forEachIndexed { at, sign -> total = if (sign == "+") total + terms[at + 1] else total - terms[at + 1] }
    if (total.signum() == 0) return "0"
    return total.round(MathContext(12)).stripTrailingZeros().toPlainString()
}

/** Hands a link to the app that handles it. Dialling only fills in the number; it does not call. */
fun openLink(context: Context, link: Found) {
    val intent = when (link.kind) {
        LinkKind.Web -> Intent(
            Intent.ACTION_VIEW,
            Uri.parse(if (link.text.startsWith("http", true)) link.text else "https://${link.text}"),
        )
        LinkKind.Email -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${link.text}"))
        LinkKind.Phone -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(link.text)}"))
        LinkKind.Sum -> return
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        android.widget.Toast.makeText(context, "No app can open this", android.widget.Toast.LENGTH_SHORT).show()
    }
}
