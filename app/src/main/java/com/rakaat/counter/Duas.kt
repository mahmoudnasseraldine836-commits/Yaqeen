package com.rakaat.counter

import android.content.Context

/**
 * Duas live as plain text files in app/src/main/assets/duas/.
 * File format:
 *   title: ...        (shown in the list)
 *   category: ...     (section the dua is listed under)
 *   order: N          (position in the list)
 *   source: ...       (attribution shown in Settings > Sources)
 *   <blank line>
 *   then one paragraph per line; a line starting with "# " is an introduction/note, not dua text.
 * To add a dua, just add a new .txt file there.
 */
object Duas {
    class Item(val id: String, val title: String, val order: Int, val category: String, val source: String)
    class Paragraph(val isNote: Boolean, val text: String)
    class Text(val title: String, val source: String, val paragraphs: List<Paragraph>)

    fun list(ctx: Context): List<Item> {
        val files = ctx.assets.list("duas") ?: return emptyList()
        return files.filter { it.endsWith(".txt") }.mapNotNull { f ->
            try {
                val id = f.removeSuffix(".txt")
                val t = parseHeader(ctx, id)
                Item(id, t.title, t.order, displayCategory(id, t.title, t.category), t.source)
            } catch (_: Exception) {
                null
            }
        }.sortedWith(compareBy<Item>({ categoryRank(it.category) }, { it.order }))
    }

    private fun displayCategory(id: String, title: String, original: String): String = when {
        id.startsWith("taqib_") -> "تعقيبات الصلاة"
        id == "sabah" || title.contains("يوم ") -> "أدعية يومية"
        id in setOf("kumayl", "nadba", "import_1001") -> "أدعية أسبوعية"
        id in setOf("iftitah", "baha", "jawshan_kabir", "jawshan_saghir") -> "أدعية شهر رمضان"
        title.startsWith("زيارة") || title.startsWith("الزيارة") || original.contains("زيارات") -> "الزيارات"
        else -> "أدعية عامة"
    }
    private fun categoryRank(c: String): Int = when (c) {
        "أدعية يومية" -> 0
        "تعقيبات الصلاة" -> 1
        "أدعية أسبوعية" -> 2
        "أدعية شهر رمضان" -> 3
        "أدعية عامة" -> 4
        else -> 5
    }

    fun load(ctx: Context, id: String): Text? = try {
        val t = parse(ctx, id)
        Text(t.title, t.source, t.paragraphs)
    } catch (_: Exception) {
        null
    }

    private class Header(val title: String, val order: Int, val category: String, val source: String)

    /** List and Sources screens need metadata only; do not parse every lengthy prayer body on the UI thread. */
    private fun parseHeader(ctx: Context, id: String): Header {
        var title = id
        var order = 999
        var category = ""
        var source = ""
        ctx.assets.open("duas/$id.txt").bufferedReader(Charsets.UTF_8).use { reader ->
            while (true) {
                val line = reader.readLine()?.trim() ?: break
                if (line.isEmpty()) break
                when {
                    line.startsWith("title:") -> title = line.removePrefix("title:").trim()
                    line.startsWith("order:") -> order = line.removePrefix("order:").trim().toIntOrNull() ?: 999
                    line.startsWith("category:") -> category = line.removePrefix("category:").trim()
                    line.startsWith("source:") -> source = line.removePrefix("source:").trim()
                }
            }
        }
        return Header(title, order, category, source)
    }

    private class Parsed(val title: String, val order: Int, val category: String, val source: String, val paragraphs: List<Paragraph>)

    private fun parse(ctx: Context, id: String): Parsed {
        val lines = ctx.assets.open("duas/$id.txt").bufferedReader(Charsets.UTF_8).use { it.readLines() }
        var title = id
        var order = 999
        var category = ""
        var source = ""
        val paragraphs = ArrayList<Paragraph>()
        var inHeader = true
        for (raw in lines) {
            val line = raw.trim()
            if (inHeader) {
                when {
                    line.startsWith("title:") -> title = line.removePrefix("title:").trim()
                    line.startsWith("order:") -> order = line.removePrefix("order:").trim().toIntOrNull() ?: 999
                    line.startsWith("category:") -> category = line.removePrefix("category:").trim()
                    line.startsWith("source:") -> source = line.removePrefix("source:").trim()
                    line.isEmpty() -> inHeader = false
                }
                continue
            }
            if (line.isEmpty()) continue
            if (line.startsWith("# ")) paragraphs.add(Paragraph(true, line.removePrefix("# ")))
            else paragraphs.add(Paragraph(false, line))
        }
        return Parsed(title, order, category, source, paragraphs)
    }
}
