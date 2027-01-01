package com.rakaat.counter

import android.graphics.Typeface
import android.os.Bundle
import android.text.util.Linkify
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.color.MaterialColors

/** "المصادر والمراجع": where every text and tool in the app comes from, with licences. */
class SourcesFragment : Fragment(R.layout.fragment_sources) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val box = view.findViewById<LinearLayout>(R.id.sourcesContainer)
        val ctx = requireContext()

        fun readAsset(path: String): String =
            try {
                ctx.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (e: Exception) {
                ""
            }

        // --- Quran
        val sha = try { Quran.meta(ctx, "xml_sha256") } catch (e: Exception) { null }
                section(
            box, getString(R.string.src_quran_title),
            """
            المصدر: Tanzil Project
            الرابط: https://tanzil.net/
            النسخة: Uthmani Quran Text (Version 1.1) — الرسم العثماني
            الترخيص: Creative Commons Attribution 3.0
            
            النص القرآني منقول من ملف Tanzil كما هو دون أي تعديل، ويُحفظ في قاعدة بيانات داخل التطبيق للقراءة والبحث دون إنترنت فقط. شروط Tanzil: يجوز نسخ النص وتوزيعه دون تغيير، مع ذكر المصدر ووضع رابط tanzil.net، وإبقاء إشعار الحقوق الأصلي (مذكور أدناه).
            
            علامات السجدة (۩) مأخوذة من بيانات Tanzil (ملف quran-data.xml). ملاحظة: Tanzil تضع سجدة فصّلت عند الآية ٣٨، وقد وُضعت في التطبيق عند الآية ٣٧ (آخرها «تعبدون») وفق المذهب الجعفري. يُنصح بمطابقة المواضع مع رسالة مرجعك.
            الخط فوق كلمات السجدة محدَّد من صور مصحف مرجعي قدّمها صاحب التطبيق، وطُوبقت كلماته مع نص Tanzil دون أي تعديل على النص.
            
            بصمة SHA-256 لملف النص:
            ${sha ?: Quran.EXPECTED_SHA256}
            """.trimIndent()
        )
        section(box, getString(R.string.src_tanzil_notice), readAsset("quran/TANZIL-NOTICE.txt"), mono = true)

        // --- Font
        section(
            box, getString(R.string.src_font_title),
            """
            الخط: Amiri Quran
            المصمم: Amiri Project Authors — https://github.com/aliftype/amiri
            الترخيص: SIL Open Font License 1.1 (نصّها أدناه).
            """.trimIndent()
        )
        section(box, getString(R.string.src_font_license), readAsset("licenses/OFL-Amiri-Quran.txt"), mono = true)

        section(
            box, getString(R.string.src_font2_title),
            """
            الخط: me_quran (الإصدار 1.003، 2005)
            صاحب الخط: Meor Ridzuan.
            يُستخدم كما هو دون أي تعديل. نصّ الترخيص أدناه منسوخ من الخط نفسه، ويقول إنه مجاني للاستخدام غير التجاري، وإن أي استخدام آخر يتطلب مراسلة صاحبه.
            """.trimIndent()
        )
        section(box, getString(R.string.src_font_license), readAsset("licenses/me_quran-LICENSE.txt"), mono = true)

        // --- Audio
        section(
            box, getString(R.string.src_audio_title),
            """
            المصدر: everyayah.com
            القرّاء المتاحون: عبد الباسط عبد الصمد، محمد صديق المنشاوي، محمود خليل الحصري (مرتّل ومجوّد).
            أسماء القرّاء ومجلدات تسجيلاتهم مأخوذة من ملف recitations.js المنشور في الموقع نفسه.
            يُنزَّل تسجيل الآية المطلوبة فقط عند الاستماع، ويُحفظ على الجهاز للاستماع دون إنترنت.
            ملاحظة: لم تُراجَع بعدُ شروط الاستخدام الخاصة بالموقع، ولذلك لا يُذكر هنا أي ترخيص.
            """.trimIndent()
        )

        // Detailed provenance of each imported dua/ziyarat; original source metadata is unchanged.
        val duaSources = Duas.list(ctx).mapNotNull { item ->
            val source = item.source
            if (source.isBlank()) null else "• ${item.title}: $source"
        }.joinToString("\n")
        section(box, "مصادر الأدعية والزيارات بالتفصيل", duaSources)

        // --- Duas
        section(
            box, getString(R.string.src_duas_title),
            """
            بعض الأدعية والتعقيبات مأخوذ من نصوص منشورة ضمن «مفاتيح الجنان»؛ والملفات المستوردة تحمل إحالاتها الأصلية في قائمة المصادر التفصيلية أعلاه.
            • شبكة السراج: https://alseraj.net/
            • موقع إسلام أصيل: https://islamasil.com/
            
            هذه الإحالات توثيق لمصادر النقل، وليست شهادة بتحقيق كل دعاء أو كل زيارة. يلزم التحقق من الكتاب والباب والطبعة حيث أمكن قبل النشر العام، مع مراعاة حقوق المحتوى.
            """.trimIndent()
        )

        // --- Prayer times
        section(
            box, getString(R.string.src_times_title),
            """
            تُحسب الأوقات فلكياً على الجهاز دون إنترنت، بخوارزمية PrayTimes.org (https://praytimes.org/).
            طريقة «لبنان - تقويم المعراج» مضبوطة على جداول مواقيت الصلاة المنشورة في لبنان (جمعية المعراج) لثلاثة تواريخ في خريف 2026 وست مدن: الفجر 16° والمغرب 4.5° ومنتصف الليل = منتصف الغروب←الشروق ناقص 45 دقيقة. قد تختلف الأوقات دقيقة أو أكثر عن تقويمك، ويمكنك المطابقة من «ضبط متقدّم».
            """.trimIndent()
        )
    }

    private fun section(box: LinearLayout, title: String, body: String, mono: Boolean = false) {
        val ctx = requireContext()
        val dp = resources.displayMetrics.density
        box.addView(TextView(ctx).apply {
            text = title
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (20 * dp).toInt(); bottomMargin = (8 * dp).toInt() }
        })
        box.addView(TextView(ctx).apply {
            text = body
            textSize = if (mono) 11f else 15f
            if (mono) typeface = Typeface.MONOSPACE
            setLineSpacing(0f, 1.25f)
            layoutDirection = if (mono) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
            setTextIsSelectable(true)
            Linkify.addLinks(this, Linkify.WEB_URLS)
        })
    }
}
