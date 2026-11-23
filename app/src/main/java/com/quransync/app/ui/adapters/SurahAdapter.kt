package com.quransync.app.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.quransync.app.databinding.ItemSurahBinding
import com.quransync.core.model.Surah

class SurahAdapter(
    private val onClick: (Surah) -> Unit,
    private val onLongClick: (Surah) -> Unit = {}
) : RecyclerView.Adapter<SurahAdapter.VH>() {

    private var items: List<Surah> = emptyList()
    private var downloadedSet: Set<Int> = emptySet()

    fun submit(list: List<Surah>, downloaded: Set<Int> = emptySet()) {
        items = list
        downloadedSet = downloaded
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemSurahBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position], downloadedSet.contains(items[position].number))
    }

    override fun getItemCount(): Int = items.size

    inner class VH(private val b: ItemSurahBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(surah: Surah, isDownloaded: Boolean) {
            b.surahNumber.text = surah.number.toString()
            b.surahNameEnglish.text = surah.nameEnglish
            b.surahNameArabic.text = surah.nameArabic
            b.surahMeaning.text = surah.translatedName
            b.surahVersesCount.text = "${surah.ayahCount} Verses"
            b.surahPlaceBadge.text = surah.revelationPlace.replaceFirstChar { it.uppercase() }

            b.iconDownloaded.visibility = if (isDownloaded) View.VISIBLE else View.GONE

            b.root.setOnClickListener { onClick(surah) }
            b.root.setOnLongClickListener {
                onLongClick(surah)
                true
            }
        }
    }
}
