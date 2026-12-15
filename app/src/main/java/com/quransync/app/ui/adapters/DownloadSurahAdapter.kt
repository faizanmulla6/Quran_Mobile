package com.quransync.app.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.quransync.app.R
import com.quransync.app.databinding.ItemDownloadSurahBinding
import com.quransync.core.model.Surah
import com.quransync.core.ui.ResolvedThemeColors

data class DownloadSurahItem(
    val surah: Surah,
    val isDownloaded: Boolean,
    val fileSizeFormatted: String? = null,
    val isDownloading: Boolean = false,
    val progress: Int = 0
)

class DownloadSurahAdapter(
    private val onActionClick: (DownloadSurahItem) -> Unit
) : RecyclerView.Adapter<DownloadSurahAdapter.VH>() {

    private var items: List<DownloadSurahItem> = emptyList()
    private var themeColors: ResolvedThemeColors? = null

    fun applyTheme(c: ResolvedThemeColors) {
        themeColors = c
        notifyDataSetChanged()
    }

    fun submit(list: List<DownloadSurahItem>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemDownloadSurahBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VH(private val b: ItemDownloadSurahBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: DownloadSurahItem) {
            b.dlSurahNumber.text = item.surah.number.toString()
            b.dlSurahName.text = "${item.surah.number}. ${item.surah.nameEnglish} (${item.surah.nameArabic})"

            themeColors?.let { c ->
                (b.root as? androidx.cardview.widget.CardView)?.setCardBackgroundColor(c.card)
                b.dlSurahNumber.setTextColor(c.accent)
                b.dlSurahName.setTextColor(c.textPrimary)
            }

            if (item.isDownloading) {
                b.dlStatusText.text = "Downloading… ${item.progress}%"
                b.dlStatusText.setTextColor(b.root.context.getColor(com.quransync.core.R.color.gold))
                b.dlProgressBar.visibility = View.VISIBLE
                b.dlProgressBar.progress = item.progress
                b.btnDlAction.setImageResource(R.drawable.ic_close)
            } else if (item.isDownloaded) {
                b.dlStatusText.text = "Downloaded ${item.fileSizeFormatted ?: ""}".trim()
                b.dlStatusText.setTextColor(b.root.context.getColor(com.quransync.core.R.color.accent_green))
                b.dlProgressBar.visibility = View.GONE
                b.btnDlAction.setImageResource(R.drawable.ic_close) // or trash to delete
            } else {
                b.dlStatusText.text = "Available to download"
                b.dlStatusText.setTextColor(b.root.context.getColor(com.quransync.core.R.color.text_muted))
                b.dlProgressBar.visibility = View.GONE
                b.btnDlAction.setImageResource(R.drawable.ic_nav_downloads)
            }

            b.btnDlAction.setOnClickListener { onActionClick(item) }
        }
    }
}
