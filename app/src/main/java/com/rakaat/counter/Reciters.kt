package com.rakaat.counter

import android.content.Context
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Reciters whose per-ayah recordings were checked in the file `recitations.js` published by everyayah.com
 * (supplied by the app owner on 2026-11-10). Only entries found there are listed; nothing is invented.
 * NOT available from any checked source, so deliberately absent: Adel Al-Karbalaei, Mustafa Al-Sarraf.
 *
 * The URL pattern  https://everyayah.com/data/<folder>/<SSS><AAA>.mp3  is the site's known convention;
 * it still has to be confirmed on a real device (it could not be reached from the build environment).
 */
object Reciters {
    class Reciter(
        val id: String,
        val nameAr: String,
        val nameEn: String,
        val styleAr: String,
        /** everyayah.com folder; null for custom reciters (their files live only on the phone). */
        val folder: String?,
        val custom: Boolean = false
    ) {
        val label: String get() = if (custom) nameAr else "$nameAr — $styleAr"
    }

    val builtIn: List<Reciter> = listOf(
        Reciter("basit_murattal", "عبد الباسط عبد الصمد", "Abdul Basit Abdus Samad", "مرتّل", "Abdul_Basit_Murattal_192kbps"),
        Reciter("basit_mujawwad", "عبد الباسط عبد الصمد", "Abdul Basit Abdus Samad", "مجوّد", "Abdul_Basit_Mujawwad_128kbps"),
        Reciter("minshawi_murattal", "محمد صديق المنشاوي", "Mohamed Siddiq El-Minshawi", "مرتّل", "Minshawy_Murattal_128kbps"),
        Reciter("minshawi_mujawwad", "محمد صديق المنشاوي", "Mohamed Siddiq El-Minshawi", "مجوّد", "Minshawy_Mujawwad_192kbps"),
        Reciter("husary_murattal", "محمود خليل الحصري", "Mahmoud Khalil Al-Hussary", "مرتّل", "Husary_128kbps"),
        Reciter("husary_mujawwad", "محمود خليل الحصري", "Mahmoud Khalil Al-Hussary", "مجوّد", "Husary_128kbps_Mujawwad")
    )

    private const val CUSTOM_KEY = "custom_reciters"

    /** Built-in reciters followed by the ones the user added. */
    fun list(ctx: Context): List<Reciter> = builtIn + custom(ctx)

    fun custom(ctx: Context): List<Reciter> {
        val raw = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(CUSTOM_KEY, null)
            ?: return emptyList()
        return try {
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Reciter(o.getString("id"), o.getString("name"), "", "", null, true)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveCustom(ctx: Context, items: List<Reciter>) {
        val arr = org.json.JSONArray()
        items.forEach { arr.put(org.json.JSONObject().put("id", it.id).put("name", it.nameAr)) }
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString(CUSTOM_KEY, arr.toString()).apply()
    }

    fun addCustom(ctx: Context, name: String): Reciter {
        val r = Reciter("c_" + System.currentTimeMillis(), name.trim(), "", "", null, true)
        saveCustom(ctx, custom(ctx) + r)
        return r
    }

    fun renameCustom(ctx: Context, id: String, name: String) {
        saveCustom(ctx, custom(ctx).map { if (it.id == id) Reciter(id, name.trim(), "", "", null, true) else it })
    }

    /** Removes the reciter entry only; the caller deletes the recordings. */
    fun removeCustom(ctx: Context, id: String) {
        saveCustom(ctx, custom(ctx).filter { it.id != id })
        if (AppSettings.reciterId(ctx) == id) AppSettings.setReciterId(ctx, builtIn[0].id)
    }

    fun current(ctx: Context): Reciter {
        val id = AppSettings.reciterId(ctx)
        val all = list(ctx)
        return all.firstOrNull { it.id == id } ?: all[0]
    }

    fun fileName(surah: Int, ayah: Int): String =
        String.format(java.util.Locale.US, "%03d%03d.mp3", surah, ayah)

    /** Only built-in reciters have an online source. */
    fun url(r: Reciter, surah: Int, ayah: Int): String =
        "https://everyayah.com/data/${r.folder}/${fileName(surah, ayah)}"

    /** Single-choice dialog; saves the choice as the default reciter. */
    fun pick(ctx: Context, onPicked: () -> Unit) {
        val all = list(ctx)
        val items = all.map { if (it.custom) it.label else it.label + "\n" + it.nameEn }.toTypedArray()
        val cur = all.indexOfFirst { it.id == current(ctx).id }.coerceAtLeast(0)
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.audio_pick_reciter)
            .setSingleChoiceItems(items, cur) { d, which ->
                AppSettings.setReciterId(ctx, all[which].id)
                d.dismiss()
                onPicked()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
