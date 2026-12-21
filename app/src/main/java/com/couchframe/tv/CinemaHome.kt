package com.couchframe.tv

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.dispose
import org.json.JSONObject

/** Original FrameXTV visual system, with bounded, recycled artwork on TV. */
internal class CinemaHome(
    context: Context,
    private val featured: JSONObject?,
    private val shelves: List<Shelf>,
    private val filter: String,
    private val navActions: List<Pair<String, () -> Unit>>,
    private val onPlay: (JSONObject) -> Unit,
    private val onDetails: (JSONObject) -> Unit
) : LinearLayout(context) {
    data class Shelf(val title: String, val items: List<JSONObject>, val resume: Boolean = false)
    private val dark = 0xff0b0d12.toInt()
    private val ink = 0xff181d26.toInt()
    private val accent = 0xffbb91ee.toInt()
    private val pool = RecyclerView.RecycledViewPool().apply { setMaxRecycledViews(0, 14) }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun text(t: String, s: Float, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(context).apply { text = t; textSize = s; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD) }
    private fun rounded(color: Int, radius: Int = 9, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat(); if (stroke != null) setStroke(dp(2), stroke)
    }
    private fun btn(title: String, primary: Boolean = false, action: () -> Unit) = TextView(context).apply {
        id = View.generateViewId(); text = title; textSize = 14f; gravity = Gravity.CENTER
        setTypeface(null, Typeface.BOLD); setPadding(dp(13), 0, dp(13), 0); isFocusable = true; isClickable = true
        fun style(f: Boolean) {
            setTextColor(if (f || primary) dark else 0xffe3e6ef.toInt())
            background = rounded(if (f) Color.WHITE else if (primary) accent else Color.TRANSPARENT, 8)
        }
        style(false); setOnFocusChangeListener { _, f -> style(f) }; setOnClickListener { action() }
    }
    private val content = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context)
        itemAnimator = null; setHasFixedSize(false); isFocusable = false; clipToPadding = false
        setPadding(dp(24), 0, dp(24), dp(14)); setItemViewCacheSize(1)
    }
    private val nav = LinearLayout(context).apply {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(24), 0, dp(24), 0); setBackgroundColor(dark)
    }
    private val navButtons = mutableListOf<View>()
    init {
        orientation = VERTICAL; setBackgroundColor(dark)
        nav.addView(text("FrameXTV", 17f, accent, true), LayoutParams(0, -1, 1f).apply { gravity = Gravity.CENTER_VERTICAL })
        (nav.getChildAt(0) as TextView).gravity = Gravity.CENTER_VERTICAL
        for ((title, action) in navActions) {
            val b = btn(title, action = action)
            navButtons.add(b); nav.addView(b, LayoutParams(-2, dp(40)).apply { marginStart = dp(2) })
        }
        navButtons.forEachIndexed { i, v ->
            v.nextFocusLeftId = navButtons[(i - 1 + navButtons.size) % navButtons.size].id
            v.nextFocusRightId = navButtons[(i + 1) % navButtons.size].id
        }
        addView(nav, LayoutParams(-1, dp(52)))
        addView(content, LayoutParams(-1, 0, 1f))
        content.adapter = HomeAdapter()
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
    }
    fun focusInitial() { navButtons.getOrNull(if (featured == null && shelves.isEmpty()) 2 else 0)?.requestFocus() }

    private inner class HomeAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = shelves.size + 2
        override fun getItemViewType(position: Int) = when (position) { 0 -> 1; itemCount - 1 -> 2; else -> 3 }
        override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder = when(type) {
            1 -> object : RecyclerView.ViewHolder(hero()) {}
            2 -> object : RecyclerView.ViewHolder(text("Metadados: TMDB • Não endossado nem certificado pelo TMDB.", 11f, 0xff959ba8.toInt()).apply {
                layoutParams = RecyclerView.LayoutParams(-1, dp(34)); gravity = Gravity.CENTER_VERTICAL
            }) {}
            else -> ShelfHolder()
        }
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is ShelfHolder) holder.bind(shelves[position - 1])
        }
        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            if (holder is ShelfHolder) holder.strip.adapter = null
            super.onViewRecycled(holder)
        }
    }
    private fun hero(): View {
        if (featured == null) return text(if (filter == "Todos") "Sua biblioteca" else filter, 22f, Color.WHITE, true).apply {
            layoutParams = RecyclerView.LayoutParams(-1, dp(56)); gravity = Gravity.CENTER_VERTICAL
            if (shelves.isEmpty()) text = if(filter=="Todos") "Adicione um vídeo autorizado para começar." else "Nenhum título nesta categoria."
        }
        val m = featured
        val height = (resources.displayMetrics.heightPixels * .41f).toInt().coerceAtLeast(dp(210))
        val hero = FrameLayout(context).apply {
            layoutParams = RecyclerView.LayoutParams(-1, height); background = rounded(ink, 12); clipToOutline = true
        }
        val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val meta = m.optJSONObject("meta")
        val path = meta?.optString("backdrop_path").orEmpty()
        if (path.startsWith("/")) image.load("https://image.tmdb.org/t/p/w780$path") { size(960, 540); crossfade(false) }
        hero.addView(image, FrameLayout.LayoutParams(-1, -1))
        hero.addView(View(context).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(dark, 0xe00b0d12.toInt(), 0x110b0d12))
        }, FrameLayout.LayoutParams(-1, -1))
        val copy = LinearLayout(context).apply { orientation = VERTICAL; setPadding(dp(23), dp(12), dp(12), dp(13)) }
        copy.addView(text(m.optString("title", "Sem título"), 28f, Color.WHITE, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        val year = (meta?.optString("release_date").orEmpty().ifBlank { meta?.optString("first_air_date").orEmpty() }).take(4)
        val facts = listOf(year, QualityInfo.summary(m.optJSONObject("technical"))).filter { it.isNotBlank() }.joinToString("  •  ")
        if (facts.isNotBlank()) copy.addView(text(facts, 13f, accent).apply { setPadding(0, dp(4), 0, dp(6)) })
        val overview = meta?.optString("overview").orEmpty()
        if (overview.isNotBlank()) copy.addView(text(overview, 14f, 0xffe0e3eb.toInt()).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        val buttons = LinearLayout(context).apply { orientation = HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        val play = btn(if(m.optLong("position") > 0) "▶  Continuar" else "▶  Assistir", true) { onPlay(m) }
        val detail = btn("Detalhes") { onDetails(m) }
        play.nextFocusRightId = detail.id; detail.nextFocusLeftId = play.id
        buttons.addView(play, LayoutParams(-2, dp(42))); buttons.addView(detail, LayoutParams(-2, dp(42)).apply { marginStart = dp(6) })
        copy.addView(buttons)
        hero.addView(copy, FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * .58f).toInt(), -2, Gravity.BOTTOM or Gravity.START))
        return hero
    }
    private inner class ShelfHolder : RecyclerView.ViewHolder(LinearLayout(context).apply {
        orientation = VERTICAL; layoutParams = RecyclerView.LayoutParams(-1, -2); setPadding(0, dp(12), 0, 0)
    }) {
        private val container = itemView as LinearLayout
        private val heading = text("", 18f, Color.WHITE, true)
        val strip = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false).apply { initialPrefetchItemCount = 3 }
            setRecycledViewPool(pool); itemAnimator = null; isNestedScrollingEnabled = false; isFocusable = false
            clipToPadding = false; setPadding(0, dp(5), 0, 0); setItemViewCacheSize(1)
        }
        init { container.addView(heading, LayoutParams(-1, dp(26))); container.addView(strip, LayoutParams(-1, dp(220))) }
        fun bind(shelf: Shelf) { heading.text = shelf.title; strip.adapter = PosterAdapter(shelf) }
    }
    private inner class PosterAdapter(private val shelf: Shelf) : RecyclerView.Adapter<PosterHolder>() {
        override fun getItemCount() = shelf.items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = PosterHolder()
        override fun onBindViewHolder(holder: PosterHolder, position: Int) = holder.bind(shelf.items[position], shelf.resume)
        override fun onViewRecycled(holder: PosterHolder) { holder.poster.dispose(); holder.poster.setImageDrawable(null); super.onViewRecycled(holder) }
    }
    private inner class PosterHolder : RecyclerView.ViewHolder(LinearLayout(context).apply {
        orientation = VERTICAL; isFocusable = true; isClickable = true; setPadding(dp(3), dp(3), dp(3), dp(3))
        layoutParams = RecyclerView.LayoutParams(dp(130), dp(215)).apply { marginEnd = dp(8) }
    }) {
        private val card = itemView as LinearLayout
        val poster = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = rounded(ink, 6); clipToOutline = true }
        private val caption = text("", 12f, Color.WHITE, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        private val quality = text("", 10f, 0xffb9bfd0.toInt()).apply { maxLines = 1 }
        private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progressTintList = android.content.res.ColorStateList.valueOf(accent)
        }
        init {
            card.addView(poster, LayoutParams(-1, dp(169))); card.addView(caption, LayoutParams(-1, dp(21)))
            card.addView(quality, LayoutParams(-1, dp(14))); card.addView(progress, LayoutParams(-1, dp(3)))
            card.background = rounded(ink)
            card.setOnFocusChangeListener { _, f -> card.background = rounded(if (f) 0xff343245.toInt() else ink, 8, if (f) Color.WHITE else null) }
        }
        fun bind(m: JSONObject, resume: Boolean) {
            val title = m.optString("title", "Sem título"); caption.text = title; card.contentDescription = title
            poster.dispose(); poster.setImageDrawable(null)
            val path = m.optJSONObject("meta")?.optString("poster_path").orEmpty()
            if (path.startsWith("/")) poster.load("https://image.tmdb.org/t/p/w342$path") { size(260, 390); crossfade(false) }
            else poster.setImageResource(android.R.drawable.ic_media_play)
            val technical=m.optJSONObject("technical")
            quality.text=if(technical==null)"Resolução não verificada" else QualityInfo.label(technical.optInt("width"),technical.optInt("height"))
            val p = m.optLong("position"); val d = m.optLong("duration")
            progress.visibility = if (p > 0 && d > 0) View.VISIBLE else View.INVISIBLE
            progress.progress = if (d > 0) (p * 100 / d).coerceIn(0, 100).toInt() else 0
            card.setOnClickListener { if (resume) onPlay(m) else onDetails(m) }
        }
    }
}
