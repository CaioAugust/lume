package br.com.lume

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import kotlin.math.*

/** [daily]: by itself on the home screen, once a day. [hold]: how long it stays, in milliseconds. */
fun MainActivity.animateSky(eyes: Eyes, daily: Boolean, hold: Long = 4400) {
    val forecast = weather ?: return
    if (!android.animation.ValueAnimator.areAnimatorsEnabled() || root.findViewWithTag<View>("sky") != null) return
    if (daily) {
        if (page != Page.HOME || formOpen || eyes.sleeping || eyes.act.urgent || reactions.mood != Mood.CALM) return
        val date = now().fmt("yyyy-MM-dd")
        if (prefs.getString("skyDay", "") == date) return
        prefs.edit().putString("skyDay", date).apply()
    }
    val home = page == Page.HOME
    val art = ClimateArt(this, eyes, forecast.sky(), home, hold)
    art.tag = "sky"
    // Next to the face in the order of drawing, so that the rain never falls over the window that tells about it.
    if (home) root.addView(art, root.indexOfChild(eyes) + 1, android.widget.FrameLayout.LayoutParams(900, 302).apply { leftMargin = 30; topMargin = 78 })
    else root.place(art, 648, 84, 310, 133)
}
/** The weather left the screen: its sky fades with it. */
fun MainActivity.clearSky() { root.findViewWithTag<ClimateArt>("sky")?.leave() }

// All transient particles share the eyes' coordinate system and one 25 fps drawing pass.
class ClimateArt(context: Context, private val eyes: Eyes, private val sky: Sky,
                         private val home: Boolean, private var hold: Long) : View(context) {
    fun leave() { hold = min(hold, SystemClock.uptimeMillis() - start + 550) }
    private val start = SystemClock.uptimeMillis()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val gold = 0xffffcb54.toInt()
    private val ice = 0xffbcecff.toInt()
    private val shine = RadialGradient(0f, 0f, 92f, 0x7affb737, 0x00ffaf2c, Shader.TileMode.CLAMP)
    private val water = LinearGradient(0f,-18f,6f,14f,0xffbceaff.toInt(),0xff42b9fc.toInt(),Shader.TileMode.CLAMP)
    private val cloud = LinearGradient(0f,-35f,0f,25f,0xffeff6ff.toInt(),0xff98b4d2.toInt(),Shader.TileMode.CLAMP)
    private var fade = 1f
    private var t = 0f
    private fun pen(color: Int, thickness: Float = 0f, opacity: Float = 1f) {
        p.shader = null
        p.color = color
        p.alpha = (255 * fade * opacity).roundToInt().coerceIn(0,255)
        p.style = if (thickness > 0) Paint.Style.STROKE else Paint.Style.FILL
        p.strokeWidth = thickness
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        eyes.sky = sky
    }
    override fun onDetachedFromWindow() {
        // On the weather page the mascot goes on with the weather after the rain has passed.
        if (home) eyes.sky = null
        super.onDetachedFromWindow()
    }
    override fun onDraw(c: Canvas) {
        val elapsed = SystemClock.uptimeMillis() - start
        if (elapsed >= hold) {
            post { (parent as? ViewGroup)?.removeView(this) }
            return
        }
        t = elapsed / 1000f
        fade = min(1f, min(t/.36f,(hold/1000f-t)/.55f))
        if (home && fade < 1f && t > .4f) eyes.sky = null
        val scale = if (home) .99f * eyes.scaleY else .358f
        c.translate(width/2f, if (home) 146f + eyes.translationY else height/2f)
        c.scale(scale,scale)
        when (sky) {
            Sky.RAIN, Sky.STORM -> rain(c)
            Sky.SNOW -> snow(c)
            Sky.SUN, Sky.HEAT -> sunshine(c)
            Sky.WIND -> breeze(c)
            Sky.MOON -> moon(c)
            Sky.CLOUD -> {
                puff(c, -267f+32*sin(t), -62f, 1.05f)
                puff(c, 295f-36*t/4, 40f, .74f)
                puff(c, 215f-23*sin(t), 67f, .46f)
            }
            Sky.MIST -> for (i in 0..8) {
                pen(ice, 8f, .32f+.04f*i)
                val x = (if (i%2==0) -320f else 213f)+40*sin(t*1.6f+i)
                c.drawLine(x,-80f+i*20,x+92,-80f+i*20,p)
            }
        }
        postInvalidateDelayed(40)
    }
    private fun puff(c: Canvas, x: Float, y: Float, size: Float) {
        c.save()
        c.translate(x, y+6*sin(t*2))
        c.scale(size,size)
        path.rewind()
        path.moveTo(-51f,26f)
        path.cubicTo(-92f,25f,-89f,-32f,-48f,-22f)
        path.cubicTo(-45f,-63f,22f,-66f,28f,-26f)
        path.cubicTo(77f,-40f,94f,24f,51f,26f)
        path.close()
        pen(white)
        p.shader = cloud
        c.drawPath(path,p)
        c.restore()
    }
    private fun rain(c: Canvas) {
        for (i in 0..41) {
            val step = (t*(.92f+i%5*.21f)+i*.383f)%1
            val x = (if (i%2 == 0) -268 else 279) + (i*43%134) - 55 - step*34
            val y = -58+step*181
            pen(0xff70caff.toInt(), 2.5f+i%3, (.85f * sin(step*PI)).toFloat())
            c.drawLine(x,y,x-4,y+16,p)
        }
        puff(c,-267f+12*sin(t*2),-76f,1.04f)
        puff(c,272f-14*sin(t*2),-64f,.91f)
        if (sky == Sky.STORM) {
            pen(gold,opacity = .5f+.45f*sin(t*6))
            path.rewind()
            path.moveTo(276f,-54f); path.lineTo(235f,10f); path.lineTo(265f,5f)
            path.lineTo(249f,52f); path.lineTo(304f,-10f); path.lineTo(275f,-5f); path.close()
            c.drawPath(path,p)
        }
    }
    private fun sunshine(c: Canvas) {
        c.save()
        c.translate(273f,-53f+6*sin(t*2))
        c.rotate(t*19)
        pen(gold)
        p.shader = shine
        c.drawCircle(0f,0f,92f,p)
        pen(gold,7f)
        repeat(12) {
            c.drawLine(0f,-49f,0f,-64f-4*sin(t*5),p)
            c.rotate(30f)
        }
        pen(gold)
        c.drawCircle(0f,0f,37f,p)
        pen(0xffffef9c.toInt(),5f)
        c.drawArc(-25f,-25f,25f,25f,207f,58f,false,p)
        c.restore()
        if (sky == Sky.SUN) puff(c,-267f+20*t,-32f,.79f)
        else for (i in 0..2) {
            val v = (t*.77f+i*.34f)%1
            c.save()
            c.translate(if (i == 1) 191f else -193f-i*22,-84f+173*v*v)
            val r = (.56f + .52f*sin(PI*v).toFloat()) * if (i==2) .73f else 1f
            c.scale(r,r)
            pen(ice,opacity = sin(PI*v).toFloat()); p.shader = water
            path.rewind()
            path.moveTo(0f,-24f); path.cubicTo(-4f,-14f,-15f,-6f,-15f,4f)
            path.cubicTo(-15f,24f,15f,24f,15f,4f); path.quadTo(15f,-6f,0f,-24f)
            c.drawPath(path,p)
            pen(white,4f,.8f*sin(PI*v).toFloat())
            c.drawLine(-8f,1f,-6f,-4f,p)
            c.restore()
        }
    }
    private fun snow(c: Canvas) {
        for (i in 0..35) {
            val step = (t*(.26f+.05f*(i%5))+i*.423f)%1
            val x = i*131%784 - 392 + 16*sin(3*t+i)
            val y = -148f + step*292
            if (abs(x)<184 && abs(y)<82) continue
            pen(ice, 2f, sin(PI*step).toFloat())
            if (i%4 != 0) c.drawCircle(x,y,1f+i%4,p) else {
                c.save()
                c.translate(x,y); c.rotate(i+46*t)
                repeat(6) {
                    c.drawLine(0f,0f,0f,-12f,p)
                    c.drawLine(0f,-7f,3f,-10f,p)
                    c.drawLine(0f,-7f,-3f,-10f,p)
                    c.rotate(60f)
                }
                c.restore()
            }
        }
    }
    private fun breeze(c: Canvas) {
        for (i in 0..6) {
            val v = (t*.64f+i*.229f)%1
            val y = -102f + (i*67%200)
            val x = -533f + v*1000
            pen(ice, 4f, if (abs(y)<80 && x in -309f..154f) .14f else .61f)
            path.rewind()
            path.moveTo(x,y); path.cubicTo(x+65,y-10,x+125,y+22,x+147,y)
            path.cubicTo(x+165,y-22,x+130,y-30,x+132,y-10)
            c.drawPath(path,p)
            if (i%2 == 0) {
                c.save()
                c.translate(x+181,y+10*sin(t*6+i)); c.rotate(t*180+i*50)
                pen(if (i==4) gold else 0xff8fdb98.toInt())
                path.rewind()
                path.moveTo(-18f,0f); path.quadTo(4f,-22f,19f,0f); path.quadTo(6f,20f,-18f,0f)
                c.drawPath(path,p)
                pen(0xff365e47.toInt(),2f); c.drawLine(-19f,0f,9f,0f,p)
                c.restore()
            }
        }
    }
    private fun moon(c: Canvas) {
        pen(0xffffe0a4.toInt())
        c.save()
        c.translate(271f,-47f+7*sin(2*t))
        path.rewind()
        path.moveTo(3f,-47f); path.cubicTo(-65f,-44f,-55f,66f,17f,42f)
        path.quadTo(35f,37f,43f,14f); path.cubicTo(-3f,32f,-31f,-16f,3f,-47f)
        c.drawPath(path,p); c.restore()
        for (i in 0..12) {
            val x = i*173%754 - 363f
            val y = (i*71%196) - 97f
            if (abs(x)<180 && abs(y)<80) continue
            val size = 6f+4*sin(t*3+i)
            pen(0xffffdf9b.toInt(),2.8f,.8f)
            c.drawLine(x-size,y,x+size,y,p); c.drawLine(x,y-size,x,y+size,p)
        }
    }
}

