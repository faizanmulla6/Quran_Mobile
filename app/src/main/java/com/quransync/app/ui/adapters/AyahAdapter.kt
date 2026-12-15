package com.quransync.app.ui.adapters

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.quransync.app.R
import com.quransync.app.databinding.ItemAyahBinding
import com.quransync.core.model.Ayah
import com.quransync.core.model.AyahWord
import com.quransync.core.ui.TajweedParser

class AyahAdapter(
    private val onClick: (Ayah) -> Unit,
    private val onLongClick: (Ayah) -> Unit = {}
) : RecyclerView.Adapter<AyahAdapter.VH>() {

    companion object {
        private const val PAYLOAD_WORD_HIGHLIGHT = "word_highlight"
        private val WAQF_ONLY_REGEX = Regex("^[\\u06D6-\\u06ED]+$")
    }

    private var ayahs: List<Ayah> = emptyList()
    private var currentAyahNumber = 1
    private var currentWordIndex = -1
    private var bookmarkedAyahs: Set<Int> = emptySet()
    private var wordsMap: Map<Int, List<AyahWord>> = emptyMap()
    private var tajweedMap: Map<Int, String> = emptyMap()

    var arabicFontSizeSp = 36
    var translationFontSizeSp = 15
    var showTranslation = true
    var showWordByWord = false
    var showTajweed = true
    var isLightTheme = true
    var arabicTypeface: Typeface = Typeface.DEFAULT

    var themeCardColor: Int = 0xCC08281E.toInt()
    var themeCardElevatedColor: Int = 0xEE0F3E30.toInt()
    var themeAccentColor: Int = 0xFFFFD700.toInt()
    var themeTextPrimary: Int = 0xFFF5F1E3.toInt()
    var themeTextSecondary: Int = 0xFFB8C7BE.toInt()

    fun submit(
        list: List<Ayah>,
        current: Int,
        bookmarks: Set<Int> = emptySet(),
        words: Map<Int, List<AyahWord>> = emptyMap(),
        tajweed: Map<Int, String> = emptyMap()
    ) {
        ayahs = list
        currentAyahNumber = current
        bookmarkedAyahs = bookmarks
        wordsMap = words
        tajweedMap = tajweed
        notifyDataSetChanged()
    }

    fun updateCurrentAyah(current: Int) {
        val old = currentAyahNumber
        if (old == current) return
        currentAyahNumber = current
        currentWordIndex = -1
        notifyItemChanged(old - 1)
        notifyItemChanged(current - 1)
    }

    fun updateWordHighlight(ayahNumber: Int, wordIdx: Int) {
        if (ayahNumber != currentAyahNumber || wordIdx == currentWordIndex) return
        currentWordIndex = wordIdx
        notifyItemChanged(ayahNumber - 1, PAYLOAD_WORD_HIGHLIGHT)
    }

    fun updateBookmarks(bookmarks: Set<Int>) {
        bookmarkedAyahs = bookmarks
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemAyahBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(ayahs[position])
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_WORD_HIGHLIGHT)) {
            holder.updateWordHighlightOnly(ayahs[position])
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    override fun getItemCount(): Int = ayahs.size

    private fun toArabicDigits(number: Int): String {
        val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
        return number.toString().map { ch ->
            if (ch in '0'..'9') arabicDigits[ch - '0'] else ch
        }.joinToString("")
    }

    inner class VH(private val b: ItemAyahBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(ayah: Ayah) {
            val isCurrent = ayah.number == currentAyahNumber
            val isBookmarked = bookmarkedAyahs.contains(ayah.number)

            val density = b.root.resources.displayMetrics.density
            val bgDrawable = GradientDrawable().apply {
                cornerRadius = 12f * density
                if (isCurrent) {
                    setColor(themeCardElevatedColor)
                    setStroke((2f * density).toInt(), themeAccentColor)
                } else {
                    setColor(themeCardColor)
                    setStroke((1f * density).toInt(), (themeTextSecondary and 0x00FFFFFF) or 0x26000000)
                }
            }
            b.ayahContainer.background = bgDrawable

            b.ayahNumberBadge.text = ayah.number.toString()
            b.ayahNumberBadge.setTextColor(themeAccentColor)
            b.ayahNumberText.text = "Ayah ${ayah.number}"
            b.ayahNumberText.setTextColor(themeTextSecondary)
            b.iconBookmarked.visibility = if (isBookmarked) View.VISIBLE else View.GONE

            // Arabic text styling with Colored Tajweed + Arabic-Indic Ayah digits + Karaoke Word Highlight
            val arabicDigits = toArabicDigits(ayah.number)
            val baseColor = if (isCurrent && !showTajweed) themeAccentColor else themeTextPrimary
            val tjRaw = if (showTajweed) tajweedMap[ayah.number] else null

            val ssb: SpannableStringBuilder = if (!tjRaw.isNullOrBlank()) {
                TajweedParser.parse(tjRaw, baseColor, isLightTheme)
            } else {
                SpannableStringBuilder(ayah.arabic)
            }

            if (!ssb.toString().trimEnd().endsWith(arabicDigits)) {
                ssb.append("  ").append(arabicDigits)
            }

            applyWordBackgroundSpan(ssb, isCurrent, arabicDigits)

            b.textArabic.text = ssb
            b.textArabic.typeface = arabicTypeface
            b.textArabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, arabicFontSizeSp.toFloat())
            b.textArabic.setTextColor(baseColor)

            // English Translation
            if (showTranslation && ayah.translation.isNotBlank()) {
                b.textTranslation.visibility = View.VISIBLE
                b.textTranslation.text = ayah.translation
                b.textTranslation.setTextColor(themeTextSecondary)
                b.textTranslation.setTextSize(TypedValue.COMPLEX_UNIT_SP, translationFontSizeSp.toFloat())
            } else {
                b.textTranslation.visibility = View.GONE
            }

            // Word by Word stacked RTL grid (matching clean Mushaf word-by-word look + Karaoke highlight)
            val words = wordsMap[ayah.number]
            if (showWordByWord && !words.isNullOrEmpty()) {
                b.textWordByWord.visibility = View.GONE
                b.wordGridContainer.visibility = View.VISIBLE
                renderWordGrid(b.wordGridContainer, words, isCurrent)
            } else {
                b.wordGridContainer.visibility = View.GONE
                b.textWordByWord.visibility = View.GONE
            }

            b.root.setOnClickListener { onClick(ayah) }
            b.root.setOnLongClickListener {
                onLongClick(ayah)
                true
            }
        }

        fun updateWordHighlightOnly(ayah: Ayah) {
            val isCurrent = ayah.number == currentAyahNumber
            val arabicDigits = toArabicDigits(ayah.number)
            val ssb = (b.textArabic.text as? SpannableStringBuilder)
                ?: SpannableStringBuilder(b.textArabic.text ?: "")
            ssb.getSpans(0, ssb.length, BackgroundColorSpan::class.java).forEach { ssb.removeSpan(it) }
            applyWordBackgroundSpan(ssb, isCurrent, arabicDigits)
            b.textArabic.text = ssb

            if (b.wordGridContainer.visibility == View.VISIBLE) {
                val density = b.root.resources.displayMetrics.density
                var wordIdx = 0
                for (r in 0 until b.wordGridContainer.childCount) {
                    val row = b.wordGridContainer.getChildAt(r) as? android.widget.LinearLayout ?: continue
                    for (c in 0 until row.childCount) {
                        val cell = row.getChildAt(c) as? android.widget.LinearLayout ?: continue
                        val active = isCurrent && wordIdx == currentWordIndex
                        if (active) {
                            cell.background = GradientDrawable().apply {
                                cornerRadius = 8f * density
                                setColor((themeAccentColor and 0x00FFFFFF) or 0x26000000)
                                setStroke((1.5f * density).toInt(), themeAccentColor)
                            }
                        } else {
                            cell.background = null
                        }
                        val tvAr = cell.getChildAt(0) as? android.widget.TextView
                        tvAr?.setTextColor(if (active) themeAccentColor else themeTextPrimary)
                        wordIdx++
                    }
                }
            }
        }

        private fun applyWordBackgroundSpan(
            ssb: SpannableStringBuilder,
            isCurrent: Boolean,
            arabicDigits: String
        ) {
            if (!isCurrent || currentWordIndex < 0) return
            val plain = ssb.toString()
            val wordMatches = Regex("\\S+").findAll(plain)
                .filter { m ->
                    val token = m.value
                    token != arabicDigits && !WAQF_ONLY_REGEX.matches(token)
                }
                .toList()
            val targetMatch = wordMatches.getOrNull(currentWordIndex) ?: return
            val hlColor = (themeAccentColor and 0x00FFFFFF) or 0x38000000
            ssb.setSpan(
                BackgroundColorSpan(hlColor),
                targetMatch.range.first,
                targetMatch.range.last + 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        private fun renderWordGrid(
            container: android.widget.LinearLayout,
            words: List<AyahWord>,
            isCurrentAyah: Boolean
        ) {
            container.removeAllViews()
            val ctx = container.context
            val density = ctx.resources.displayMetrics.density
            val perRow = 4
            var row: android.widget.LinearLayout? = null

            words.forEachIndexed { idx, w ->
                if (idx % perRow == 0) {
                    row = android.widget.LinearLayout(ctx).apply {
                        orientation = android.widget.LinearLayout.HORIZONTAL
                        layoutDirection = View.LAYOUT_DIRECTION_RTL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        layoutParams = android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            topMargin = (6 * density).toInt()
                            bottomMargin = (6 * density).toInt()
                        }
                    }
                    container.addView(row)
                }

                val isWordActive = isCurrentAyah && idx == currentWordIndex
                val cell = android.widget.LinearLayout(ctx).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                    setPadding((6 * density).toInt(), (4 * density).toInt(), (6 * density).toInt(), (4 * density).toInt())
                    if (isWordActive) {
                        background = GradientDrawable().apply {
                            cornerRadius = 8f * density
                            setColor((themeAccentColor and 0x00FFFFFF) or 0x26000000)
                            setStroke((1.5f * density).toInt(), themeAccentColor)
                        }
                    }
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        0,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                }

                val tvAr = android.widget.TextView(ctx).apply {
                    text = w.arabic
                    typeface = arabicTypeface
                    setTextColor(if (isWordActive) themeAccentColor else themeTextPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, (arabicFontSizeSp * 0.65f).coerceIn(18f, 28f))
                    gravity = android.view.Gravity.CENTER
                }
                val tvEn = android.widget.TextView(ctx).apply {
                    text = w.translation
                    setTextColor(themeTextSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    gravity = android.view.Gravity.CENTER
                    maxLines = 2
                }
                cell.addView(tvAr)
                cell.addView(tvEn)
                row?.addView(cell)
            }
        }
    }
}
