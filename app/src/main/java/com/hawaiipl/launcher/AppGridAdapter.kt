package com.hawaiipl.launcher

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppGridAdapter(
    private val onAppClick: (AppEntry) -> Unit,
    private val onAppLongClick: (AppEntry) -> Unit
) : RecyclerView.Adapter<AppGridAdapter.AppViewHolder>() {

    private var items: List<AppEntry> = emptyList()
    private var pausedPackages: Set<String> = emptySet()
    private var iconSizePx: Int = 96
    private var isListMode: Boolean = false

    private val grayscaleFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })

    fun submit(
        apps: List<AppEntry>,
        iconSizePx: Int,
        isListMode: Boolean,
        pausedPackages: Set<String> = emptySet(),
        forceNotify: Boolean = false
    ) {
        if (!forceNotify &&
            this.iconSizePx == iconSizePx &&
            this.isListMode == isListMode &&
            this.pausedPackages == pausedPackages &&
            this.items == apps
        ) {
            return
        }
        this.items = apps
        this.iconSizePx = iconSizePx
        this.isListMode = isListMode
        this.pausedPackages = pausedPackages
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = items[position]
        val ctx = holder.itemView.context
        val res = holder.itemView.resources
        val isPaused = app.packageName in pausedPackages

        holder.root.orientation = if (isListMode) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        holder.root.gravity = if (isListMode) Gravity.CENTER_VERTICAL or Gravity.START else Gravity.CENTER_HORIZONTAL

        val iconParams = holder.icon.layoutParams
        if (iconParams.width != iconSizePx || iconParams.height != iconSizePx) {
            iconParams.width = iconSizePx
            iconParams.height = iconSizePx
            holder.icon.layoutParams = iconParams
        }

        val labelParams = holder.label.layoutParams as LinearLayout.LayoutParams
        if (isListMode) {
            labelParams.topMargin = 0
            labelParams.marginStart = (12 * res.displayMetrics.density).toInt()
            holder.label.gravity = Gravity.START
        } else {
            labelParams.topMargin = (4 * res.displayMetrics.density).toInt()
            labelParams.marginStart = 0
            holder.label.gravity = Gravity.CENTER
        }
        holder.label.layoutParams = labelParams
        holder.label.text = if (isPaused) "${app.label} (Paused)" else app.label
        holder.label.alpha = if (isPaused) 0.55f else 1.0f

        holder.icon.colorFilter = if (isPaused) grayscaleFilter else null
        holder.icon.alpha = if (isPaused) 0.45f else 1.0f

        IconCache.loadIcon(ctx, app.packageName, app.activityName, iconSizePx, holder.icon)

        holder.itemView.setOnClickListener { onAppClick(app) }
        holder.itemView.setOnLongClickListener {
            onAppLongClick(app)
            true
        }
    }

    override fun getItemCount(): Int = items.size

    class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val root: LinearLayout = view.findViewById(R.id.itemRoot)
        val icon: ImageView = view.findViewById(R.id.appIcon)
        val label: TextView = view.findViewById(R.id.appLabel)
    }
}
