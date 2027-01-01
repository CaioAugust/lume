package br.com.lume

import android.widget.FrameLayout
import android.widget.ImageView

/** The name of the Lume, [h] tall. It is drawn, never typed; its "m" wears the color of the theme. See Marca in DESIGN.md. */
fun FrameLayout.logo(x: Int, y: Int, h: Int, tint: Int = accent) = box(x, y, h * 512 / 160, h).apply {
    contentDescription = "Lume"
    for (layer in listOf(R.drawable.lume_name, R.drawable.lume_name_m)) place(ImageView(context).apply {
        setImageResource(layer)
        if (layer == R.drawable.lume_name_m) setColorFilter(tint)
        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, 0, 0, h * 512 / 160, h)
}
