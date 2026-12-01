package io.github.mohanvishe.plainscan

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

/** A LinearLayout no wider than 560dp, so buttons and text stay readable on tablets and in landscape. */
class NarrowLayout(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {
    private val maxWidth = (560 * resources.displayMetrics.density).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val spec = if (width > maxWidth) MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.EXACTLY) else widthMeasureSpec
        super.onMeasure(spec, heightMeasureSpec)
    }
}
