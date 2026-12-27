package app.wayside

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebView

/**
 * The car screen's page. At a [zoom] below 1 it is laid out bigger than its place and drawn scaled back into it, so
 * the site sees a bigger screen and more of it shows. Android maps touches through the scale by itself; anything
 * that works out positions from [getWidth] or [getHeight] must multiply by [zoom].
 */
@SuppressLint("ViewConstructor")
class PageWebView(context: Context) : WebView(context) {
    var zoom = 1f
        set(v) {
            if (field == v) return
            field = v
            pivotX = 0f; pivotY = 0f; scaleX = v; scaleY = v
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        fun grown(spec: Int) = MeasureSpec.makeMeasureSpec((MeasureSpec.getSize(spec) / zoom).toInt(), MeasureSpec.EXACTLY)
        if (zoom == 1f) super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        else super.onMeasure(grown(widthMeasureSpec), grown(heightMeasureSpec))
    }
}
