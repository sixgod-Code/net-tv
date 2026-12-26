package com.sixgod.tv

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

class GroupAdapter(
    private val onSelect: (String) -> Unit
) : RecyclerView.Adapter<GroupAdapter.VH>() {

    private var groups: List<String> = emptyList()
    private var selectedGroup: String = "全部"

    fun submit(newGroups: List<String>, active: String) {
        groups = newGroups
        selectedGroup = active
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_group, parent, false)
        return VH(view as TextView)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val g = groups[position]
        val isActive = g == selectedGroup
        holder.tv.text = g
        holder.tv.setBackgroundResource(if (isActive) R.drawable.bg_pill_active else R.drawable.bg_pill)
        holder.tv.setTextColor(
            if (isActive) Color.parseColor("#041016")
            else ContextCompat.getColor(holder.tv.context, R.color.text_primary)
        )
        holder.tv.setOnClickListener { onSelect(g) }
    }

    override fun getItemCount(): Int = groups.size

    class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
}

class ChannelAdapter(
    private val onChannelClick: (Channel) -> Unit,
    private val onFavToggle: (Channel) -> Unit
) : RecyclerView.Adapter<ChannelAdapter.VH>() {

    private var items: List<Channel> = emptyList()
    private var currentChannelId: String? = null
    private var favorites: Set<String> = emptySet()

    fun submit(newItems: List<Channel>, playingId: String?, favs: Set<String>) {
        items = newItems
        currentChannelId = playingId
        favorites = favs
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_channel, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val ch = items[position]
        val isPlaying = ch.id == currentChannelId
        val isFav = favorites.contains(ch.id)

        holder.tvIndex.text = String.format("%02d", position + 1)
        holder.tvName.text = ch.name
        holder.tvSub.text = "${ch.group} · ${ch.urls.size} 条线路"
        holder.tvPlaying.visibility = if (isPlaying) View.VISIBLE else View.GONE
        holder.btnFav.text = if (isFav) "★" else "☆"
        holder.cardRoot.setBackgroundResource(if (isPlaying) R.drawable.bg_card_active else R.drawable.bg_card)

        holder.cardRoot.setOnClickListener { onChannelClick(ch) }
        holder.btnFav.setOnClickListener { onFavToggle(ch) }
    }

    override fun getItemCount(): Int = items.size

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val cardRoot: LinearLayout = view.findViewById(R.id.cardRoot)
        val tvIndex: TextView = view.findViewById(R.id.tvIndex)
        val tvName: TextView = view.findViewById(R.id.tvChannelName)
        val tvSub: TextView = view.findViewById(R.id.tvChannelSub)
        val tvPlaying: TextView = view.findViewById(R.id.tvPlayingTag)
        val btnFav: TextView = view.findViewById(R.id.btnItemFav)
    }
}
