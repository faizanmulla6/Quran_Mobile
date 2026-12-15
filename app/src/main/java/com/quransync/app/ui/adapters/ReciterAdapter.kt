package com.quransync.app.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.quransync.app.R
import com.quransync.app.databinding.ItemReciterBinding
import com.quransync.core.model.Moshaf
import com.quransync.core.model.Reciter
import com.quransync.core.ui.ResolvedThemeColors

class ReciterAdapter(
    private var activeMoshafId: Int,
    private val onSelect: (Reciter, Moshaf) -> Unit,
    private val onToggleFavorite: (Reciter, Moshaf) -> Unit
) : RecyclerView.Adapter<ReciterAdapter.VH>() {

    private var items: List<Pair<Reciter, Moshaf>> = emptyList()
    private var favoriteIds: Set<Int> = emptySet()
    private var themeColors: ResolvedThemeColors? = null

    fun applyTheme(c: ResolvedThemeColors) {
        themeColors = c
        notifyDataSetChanged()
    }

    fun submit(list: List<Pair<Reciter, Moshaf>>, favorites: Set<Int>, currentMoshafId: Int) {
        items = list
        favoriteIds = favorites
        activeMoshafId = currentMoshafId
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemReciterBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val (reciter, moshaf) = items[position]
        holder.bind(reciter, moshaf)
    }

    override fun getItemCount(): Int = items.size

    inner class VH(private val b: ItemReciterBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(reciter: Reciter, moshaf: Moshaf) {
            b.reciterName.text = reciter.name
            b.reciterMoshaf.text = moshaf.name.ifBlank { "Hafs A'n Assem" }

            val total = if (moshaf.surahList.isNotEmpty()) moshaf.surahList.size else 114
            val syncBadge = when {
                moshaf.hasWordSync || !moshaf.quaSlug.isNullOrBlank() -> "⚡ Live Sync: Word-by-Word"
                moshaf.hasLiveSync -> "⚡ Live Sync: Ayah"
                else -> "⚪ No Live Sync"
            }
            b.reciterStatus.text = "$total Surahs • ${reciter.source} • $syncBadge"

            val isActive = moshaf.id == activeMoshafId
            b.badgeActive.visibility = if (isActive) View.VISIBLE else View.GONE

            val isFav = favoriteIds.contains(reciter.id)
            b.btnFavorite.setImageResource(
                if (isFav) R.drawable.ic_bookmark else R.drawable.ic_bookmark_border
            )

            themeColors?.let { c ->
                b.reciterCard.setCardBackgroundColor(c.card)
                b.reciterName.setTextColor(c.textPrimary)
                b.reciterMoshaf.setTextColor(c.textSecondary)
                b.reciterStatus.setTextColor(c.textSecondary)
            }

            b.root.setOnClickListener { onSelect(reciter, moshaf) }
            b.btnFavorite.setOnClickListener { onToggleFavorite(reciter, moshaf) }
        }
    }
}
