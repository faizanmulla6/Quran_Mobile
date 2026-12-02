package com.quransync.app.ui.adapters

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.quransync.app.R
import com.quransync.app.databinding.ItemAyahBinding
import com.quransync.core.model.Ayah
import com.quransync.core.model.AyahWord

class AyahAdapter(
    private val onClick: (Ayah) -> Unit,
    private val onLongClick: (Ayah) -> Unit = {}
) : RecyclerView.Adapter<AyahAdapter.VH>() {

    private var ayahs: List<Ayah> = emptyList()
    private var currentAyahNumber = 1
    private var bookmarkedAyahs: Set<Int> = emptySet()
    private var wordsMap: Map<Int, List<AyahWord>> = emptyMap()

    var arabicFontSizeSp = 36
    var translationFontSizeSp = 15
    var showTranslation = true
    var showWordByWord = false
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
        words: Map<Int, List<AyahWord>> = emptyMap()
    ) {
        ayahs = list
        currentAyahNumber = current
        bookmarkedAyahs = bookmarks
        wordsMap = words
        notifyDataSetChanged()
    }

    fun updateCurrentAyah(current: Int) {
        val old = currentAyahNumber
        if (old == current) return
        currentAyahNumber = current
        notifyItemChanged(old - 1)
        notifyItemChanged(current - 1)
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

            // Arabic text styling with Arabic-Indic Ayah digits
            val arabicDigits = toArabicDigits(ayah.number)
            b.textArabic.text = if (ayah.arabic.trimEnd().endsWith(arabicDigits)) {
                ayah.arabic
            } else {
                "${ayah.arabic}  $arabicDigits"
            }
            b.textArabic.typeface = arabicTypeface
            b.textArabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, arabicFontSizeSp.toFloat())
            b.textArabic.setTextColor(if (isCurrent) themeAccentColor else themeTextPrimary)

            // English Translation
            if (showTranslation && ayah.translation.isNotBlank()) {
                b.textTranslation.visibility = View.VISIBLE
                b.textTranslation.text = ayah.translation
                b.textTranslation.setTextColor(themeTextSecondary)
                b.textTranslation.setTextSize(TypedValue.COMPLEX_UNIT_SP, translationFontSizeSp.toFloat())
            } else {
                b.textTranslation.visibility = View.GONE
            }

            // Word by Word breakdown
            val words = wordsMap[ayah.number]
            if (showWordByWord && !words.isNullOrEmpty()) {
                b.textWordByWord.visibility = View.VISIBLE
                b.textWordByWord.text = words.joinToString("  •  ") {
                    "${it.arabic} (${it.translation})"
                }
            } else {
                b.textWordByWord.visibility = View.GONE
            }

            b.root.setOnClickListener { onClick(ayah) }
            b.root.setOnLongClickListener {
                onLongClick(ayah)
                true
            }
        }
    }
}
