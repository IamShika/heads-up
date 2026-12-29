package com.headsup.assistant

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.text.LineBreaker
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The shared look of the setup screen and the panel: colors come from res/values, sizes from here. */
class Ui(private val context: Context) {
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    fun headline(words: String) = text(words, 28f, R.color.on_surface).apply { isAccessibilityHeading = true }
    fun title(words: String) = text(words, 20f, R.color.on_surface, medium = true).apply { isAccessibilityHeading = true }
    fun strong(words: String) = text(words, 16f, R.color.on_surface, medium = true)
    fun body(words: String) = text(words, 16f, R.color.on_surface)
    fun small(words: String) = text(words, 14f, R.color.on_surface_soft)

    fun text(words: String, size: Float, color: Int, medium: Boolean = false) = TextView(context).apply {
        text = words
        textSize = size
        setTextColor(context.getColor(color))
        if (medium) typeface = MEDIUM
    }

    fun primaryButton(label: String, onClick: () -> Unit) = button(label, R.color.on_primary, shape(R.color.primary, 28), onClick)
        .apply { minHeight = dp(56); setPadding(dp(24), 0, dp(24), 0) }

    /** For the less important of two buttons. */
    fun quietButton(label: String, onClick: () -> Unit) = button(label, R.color.on_state, shape(R.color.state, 28), onClick)
        .apply { minHeight = dp(56); setPadding(dp(24), 0, dp(24), 0) }

    fun textButton(label: String, onClick: () -> Unit) = button(label, R.color.primary, null, onClick)
        .apply { minHeight = dp(48); minWidth = dp(64); setPadding(dp(12), 0, dp(12), 0) }

    private fun button(label: String, color: Int, fill: Drawable?, onClick: () -> Unit) = Button(context).apply {
        text = label
        textSize = 16f
        isAllCaps = false
        typeface = MEDIUM
        stateListAnimator = null
        setTextColor(context.getColor(color))
        background = ripple(color, fill, 28)
        setOnClickListener { onClick() }
    }

    fun iconButton(icon: Int, description: String, onClick: () -> Unit) = ImageView(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(context.getColor(R.color.on_surface_soft))
        contentDescription = description
        scaleType = ImageView.ScaleType.CENTER
        background = ripple(R.color.on_surface, null, 24)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
    }

    /** Icon, name, and a line below it. The package name tells apps with the same name apart. */
    fun appRow(name: String, below: String, icon: Drawable) = row().apply {
        minimumHeight = dp(64)
        addView(ImageView(context).apply { setImageDrawable(icon) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        addView(column().apply {
            setPadding(dp(16), dp(8), 0, dp(8))
            addView(strong(name))
            addView(small(below))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    }

    fun iconOf(component: String): Drawable = try {
        context.packageManager.getActivityIcon(ComponentName.unflattenFromString(component)!!)
    } catch (e: PackageManager.NameNotFoundException) {
        context.packageManager.defaultActivityIcon // The app was removed.
    }

    /** Words in the middle of the page. */
    fun <T : TextView> centered(view: T) = view.apply {
        gravity = Gravity.CENTER
        breakStrategy = LineBreaker.BREAK_STRATEGY_BALANCED // No single word on the last line.
    }

    /** Dark glass: planets shine through a little, and words stay easy to read. The gaps show them fully. */
    fun glass(title: String, fill: LinearLayout.() -> Unit) = column().apply {
        background = shape(R.color.glass, 24)
        setPadding(dp(20), dp(18), dp(20), dp(16))
        add(title(title))
        fill()
    }

    /** Two lines that open something. */
    fun openRow(first: String, second: String, onClick: () -> Unit) = column().apply {
        minimumHeight = dp(56)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(8), 0, dp(8))
        background = ripple(R.color.on_surface, null, 12)
        add(strong(first))
        add(small(second))
        setOnClickListener { onClick() }
    }

    fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(context.getColor(color))
        cornerRadius = dp(radius).toFloat()
    }

    fun ripple(color: Int, fill: Drawable?, radius: Int): Drawable =
        RippleDrawable(ColorStateList.valueOf(context.getColor(color) and 0xFFFFFF or 0x1F000000), fill, shape(R.color.on_surface, radius))

    private companion object {
        val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
}

/** Adds a view with space above it, in dp. */
fun LinearLayout.add(view: View, above: Int = 0) = addView(view, LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (above * resources.displayMetrics.density).toInt() })

/** A page over the stars, with space at the sides so lines stay easy to read. Returns the column to fill. */
fun Activity.spacePage(): LinearLayout {
    val ui = Ui(this)
    val screen = resources.displayMetrics
    val side = maxOf(ui.dp(20), (screen.widthPixels - ui.dp(600)) / 2)
    val page = ui.column().apply { setPadding(side, ui.dp(24), side, ui.dp(32)) }
    val sky = SkyView(this)
    val scroll = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength(ui.dp(32))
        addView(page)
        setOnScrollChangeListener { _, _, y, _, _ -> sky.flyTo(y, FAR) }
    }
    sky.flyTo(0, FAR) // No horizon here.
    setContentView(FrameLayout(this).apply {
        addView(sky)
        addView(FrameLayout(context).apply { fitsSystemWindows = true; addView(scroll) })
    })
    return page
}

private const val FAR = 1_000_000
