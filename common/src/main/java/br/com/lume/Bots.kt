package br.com.lume

import android.content.Context
import android.graphics.*
import android.util.LruCache
import android.view.View

data class Bot(val title: String, val id: String)
// Preference indices are stable across upgrades and shared with the Companion.
val bots = listOf(
    Bot("Lume","lume"), Bot("Gato","cat"), Bot("Cachorro","dog"), Bot("Pato","duck"),
    Bot("Vaca","bull"), Bot("Coelho","bunny"), Bot("Nuvem","cloud"), Bot("Foguete","rocket"),
    Bot("Círculo","circle"), Bot("Quadrado","square"), Bot("Broto","sprout"), Bot("Controle","controller"),
    Bot("Ovo","egg"), Bot("Fantasma","ghost"), Bot("Caneca","mug"), Bot("Livro","book"),
    Bot("Paleta","palette"), Bot("Halter","barbell"), Bot("Estrela","star"), Bot("Lâmpada","lightbulb"),
    Bot("Pincel","paint-brush"), Bot("Regador","watering-can"), Bot("Lupa","magnifier"), Bot("Escudo","shield"),
    Bot("Conversa","chat"), Bot("Chapéu","witch-hat"), Bot("Cérebro","brain"), Bot("Câmera","camera")
)
/** The mascot a stored or synced value names. One that no longer exists is Lume. */
fun mascotOrLume(value: Int) = if (value in bots.indices) value else 0
val gallery = listOf(0,12,13,14,15,16,17,4,11,18,1,19,20,10,6,21,22,23,24,25,26,5,27,7,2,3,8,9)

// Gallery, Companion preview and loading fallback. The Open Bot Avatar stills are exported in white.
// Mascots wear the theme color chosen in Aparência, like Lume's own eyes.
class BotStill(context: Context, index: Int, color: Int) {
    private val id = bots[index].id
    private val image = "bots/$id.png".let { path ->
        cache[path] ?: context.assets.open(path).use {
            requireNotNull(BitmapFactory.decodeStream(it)).also { bitmap -> cache.put(path, bitmap) }
        }
    }
    private val rect = RectF()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        // The stills are grayscale: map white to the theme color, preserving the #151515 eyes.
        val matrix = FloatArray(20)
        listOf(Color.red(color),Color.green(color),Color.blue(color)).forEachIndexed { i,v ->
            val gain = (v-21f)/(255-21)
            matrix[i*5] = gain
            matrix[i*5+4] = 21f*(1f-gain)
        }
        matrix[18] = 1f
        colorFilter = ColorMatrixColorFilter(matrix)
    }
    fun draw(c: Canvas, size: Float) {
        val r = size/2
        rect.set(-r,-r,r,r)
        c.drawBitmap(image,null,rect,paint)
    }
    companion object { private val cache = LruCache<String,Bitmap>(bots.size) }
}

/** A mascot standing still, in a color of its own. */
open class BotView(context: Context, bot: Int, color: Int) : View(context) {
    private val still = BotStill(context, bot, color)
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    /** How much of the view the mascot takes. */
    protected open val part = 1f
    override fun onDraw(c: Canvas) {
        c.save()
        c.translate(width / 2f, height / 2f)
        still.draw(c, minOf(width, height) * part)
        c.restore()
    }
}
