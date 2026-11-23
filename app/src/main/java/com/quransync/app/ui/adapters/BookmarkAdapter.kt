package com.quransync.app.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.quransync.app.databinding.ItemBookmarkBinding
import com.quransync.core.model.Bookmark
import com.quransync.core.model.Surah

class BookmarkAdapter(
    private val surahsMap: Map<Int, Surah>,
    private val onClick: (Bookmark) -> Unit,
    private val onDelete: (Bookmark) -> Unit
) : RecyclerView.Adapter<BookmarkAdapter.VH>() {

    private var items: List<Bookmark> = emptyList()

    fun submit(list: List<Bookmark>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemBookmarkBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VH(private val b: ItemBookmarkBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: Bookmark) {
            val surah = surahsMap[item.surah]
            val sName = surah?.nameEnglish ?: "Surah ${item.surah}"
            val sAr = surah?.nameArabic ?: ""

            b.bookmarkTitle.text = "${item.surah}. $sName • Ayah ${item.ayah}"
            b.bookmarkSubtitle.text = if (sAr.isNotBlank()) "سُورَةُ $sAr" else ""

            b.root.setOnClickListener { onClick(item) }
            b.btnDeleteBookmark.setOnClickListener { onDelete(item) }
        }
    }
}
