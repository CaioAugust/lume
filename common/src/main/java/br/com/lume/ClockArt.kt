package br.com.lume

import android.graphics.*
import kotlin.math.*

/** Vector scenes in a 700 × 250 viewport. Only the minute change invalidates the view. */
internal class ClockArt(private val style: ClockFace, face: Typeface) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        typeface = face
        textAlign = Paint.Align.CENTER
        letterSpacing = -.045f
    }
    private val path = Path()
    private val pearl = 0xfff5f3ff.toInt()
    private val violet = 0xff9271ff.toInt()
    private val pink = 0xffff728a.toInt()
    private val aqua = 0xff65f5dd.toInt()
    private val clamp = Shader.TileMode.CLAMP

    private fun fill(tint: Int, gradient: Shader? = null): Paint = paint.apply {
        style = Paint.Style.FILL
        shader = gradient
        color = tint
    }

    private fun line(tint: Int, weight: Float, gradient: Shader? = null): Paint =
        fill(tint, gradient).apply {
            style = Paint.Style.STROKE
            strokeWidth = weight
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }

    private fun Canvas.numbers(value: String, size: Float, x: Float = 0f, y: Float = 0f) {
        paint.textSize = size
        drawText(value, x, y + size * .355f, paint)
    }

    fun draw(c: Canvas, time: String) = with(c) {
        val minute = time.takeLast(2).toInt()
        when (style) {
            ClockFace.SATURN -> saturn(time, minute)
            ClockFace.AURORA -> aurora(time, minute)
            ClockFace.MOSAIC -> mosaic(time)
            ClockFace.SUNSET -> sunset(time, minute)
            ClockFace.PRISM -> prism(time)
            ClockFace.ECLIPSE -> eclipse(time, minute)
            else -> error("Unknown artwork $style")
        }
    }

    private fun Canvas.star(x: Float, y: Float, radius: Float, tint: Int) {
        path.rewind()
        path.moveTo(x, y-radius)
        path.quadTo(x, y, x+radius, y)
        path.quadTo(x, y, x, y+radius)
        path.quadTo(x, y, x-radius, y)
        path.quadTo(x, y, x, y-radius)
        drawPath(path, fill(tint))
    }

    private fun Canvas.saturn(time: String, minute: Int) {
        fill(pearl)
        numbers(time.take(2), 166f, -220f)
        numbers(time.takeLast(2), 166f, 220f)
        star(-76f,-67f,14f,accent)
        star(77f,60f,9f,pearl)
        drawCircle(32f,-95f,3f,fill(pearl))
        drawCircle(-42f,91f,4f,fill(violet))
        save()
        rotate(-24f)
        val rings = LinearGradient(-112f,0f,112f,0f,intArrayOf(violet,pearl,accent),null,clamp)
        drawOval(-108f,-24f,108f,24f,line(pearl,6f,rings))
        val globe = RadialGradient(-25f,-44f,114f,
            intArrayOf(pearl,accent,pink,0xff723cd5.toInt(),0xff241645.toInt()),
            floatArrayOf(0f,.27f,.61f,.87f,1f),clamp)
        drawCircle(0f,0f,66f,fill(pearl,globe))
        drawArc(-107f,-24f,107f,24f,53f,74f,false,line(0x552b1240,12f))
        drawArc(-108f,-24f,108f,24f,0f,180f,false,line(pearl,6f,rings))
        drawArc(-116f,-30f,116f,30f,5f,170f,false,line(pearl,1.5f,rings))
        val theta = minute * PI / 30
        // The small moon passes behind the planet on the far half of its orbit.
        if (minute <= 30 || abs(cos(theta)) > .65)
            drawCircle(108f*cos(theta).toFloat(),24f*sin(theta).toFloat(),7f,fill(pearl))
        restore()
    }

    private fun Canvas.aurora(time: String, minute: Int) {
        val ribbon = LinearGradient(-346f,0f,346f,0f,
            intArrayOf(0x006b5fff, violet, 0xff347ffc.toInt(), aqua, accent, 0x00ffa8aa),
            floatArrayOf(0f,.16f,.39f,.65f,.83f,1f),clamp)
        val sway = 20f*sin(minute*PI/30).toFloat()
        for (i in 0..36) {
            val t = i / 36f
            path.rewind()
            path.moveTo(-348f,108f-152*t)
            path.cubicTo(-226f,-260f+348*t,-100f,126f-74*t,0f,80f+20*t)
            path.cubicTo(130f,20f+142*t,218f,-191f-sway+190*t,348f,75f-138*t)
            line(pearl, if (i%6 == 0) 2.4f else 1.35f, ribbon)
            paint.alpha = (215-120*sin(PI*t)).toInt()
            drawPath(path, paint)
        }
        save()
        translate(0f,-17f)
        scale(1f,.52f)
        drawCircle(0f,0f,267f,fill(pearl,RadialGradient(0f,0f,267f,
            intArrayOf(Color.BLACK,0xe9000000.toInt(),0),floatArrayOf(0f,.58f,1f),clamp)))
        restore()
        fill(pearl)
        numbers(time, 163f, y = -15f)
    }

    private fun Canvas.eclipse(time: String, minute: Int) {
        val halo = RadialGradient(0f,0f,125f,
            intArrayOf(0xff050311.toInt(),0xff191029.toInt(),violet,pearl,accent,0x77fb5f59,0x00ec4665),
            floatArrayOf(0f,.57f,.725f,.755f,.776f,.839f,1f),clamp)
        drawCircle(0f,0f,125f,fill(pearl,halo))
        drawCircle(-2f,5f,94f,fill(Color.BLACK))
        val sky = LinearGradient(-337f,0f,337f,0f,
            intArrayOf(0,0xaaafa7ff.toInt(),0x22473c9f,0xaaffd390.toInt(),0),null,clamp)
        save()
        rotate(-11f)
        drawOval(-325f,-57f,325f,57f,line(pearl,1.8f,sky))
        val theta = minute * PI / 30
        drawCircle(302f*cos(theta).toFloat(),57f*sin(theta).toFloat(),6f,fill(accent))
        restore()
        for (i in 0..67) {
            val x = (i*137%662-331).toFloat()
            val y = (i*i*39%223-111).toFloat()
            if (abs(x)>214 || (abs(y)>69 && abs(x)>107))
                drawCircle(x,y,if (i%4==0) 2.5f else 1.3f,fill(if (i%3==0) accent else 0x99e3ddff.toInt()))
        }
        star(-257f,-22f,16f,pearl)
        star(252f,33f,13f,accent)
        star(182f,-88f,8f,pearl)
        drawRect(-170f,-90f,170f,90f,fill(pearl,LinearGradient(0f,-90f,0f,90f,
            intArrayOf(0,0xf1000000.toInt(),0xf1000000.toInt(),0),
            floatArrayOf(0f,.22f,.78f,1f),clamp)))
        fill(pearl)
        numbers(time,154f)
    }

    private fun Canvas.sunset(time: String, minute: Int) {
        save()
        translate(202f,0f)
        val y = -16f + 10f * cos(minute*PI/30).toFloat()
        drawCircle(0f,y,98f,fill(pearl,RadialGradient(0f,y,98f,0xbaff4138.toInt(),0x00ff3a77,clamp)))
        val sun = LinearGradient(0f,y-77f,0f,y+60f,intArrayOf(accent,0xffff8751.toInt(),pink,violet),null,clamp)
        drawCircle(0f,y,78f,fill(pearl,sun))
        save()
        path.rewind()
        path.addCircle(0f,y,78f,Path.Direction.CW)
        clipPath(path)
        for (i in 0..6) drawRect(-79f,y-23+i*13,79f,y-22+i*14,fill(Color.BLACK))
        restore()
        fun ridge(tint: Int, vararg points: Float) {
            path.rewind()
            path.moveTo(-163f,50f)
            for (i in points.indices step 2) path.lineTo(points[i],points[i+1])
            path.lineTo(145f,50f)
            path.close()
            drawPath(path,fill(tint))
        }
        ridge(0xff7953aa.toInt(),-120f,11f,-86f,-12f,-37f,21f,-11f,10f,31f,35f,87f,-26f,129f,19f)
        ridge(0xff462c78.toInt(),-140f,31f,-103f,2f,-23f,42f,12f,26f,33f,33f,78f,6f,125f,24f)
        ridge(0xff17152e.toInt(),-142f,40f,-117f,26f,-51f,45f,33f,47f,96f,18f,118f,23f)
        for (i in 0..8) {
            val w = if (i==0) 136f else (77-i*8).toFloat()
            val x = if (i==0) 0f else sin(i*3.4f)*15f
            drawLine(x-w,52f+i*8,x+w,52f+i*8,line(pearl,4f,LinearGradient(x-w,0f,x+w,0f,
                intArrayOf(0x002a40af,violet,pink,accent,pink,violet,0x002a40af),null,clamp)))
        }
        restore()
        fill(pearl)
        numbers(time, 145f, -140f)
    }

    private fun Canvas.prism(time: String) {
        val spectrum = LinearGradient(-229f,0f,213f,0f,
            intArrayOf(aqua, violet, pink, accent),null,clamp)
        save()
        skew(-.12f,0f)
        for (layer in 5 downTo 0) {
            val x = (layer - 2.5f) * 8f
            val y = (layer - 2.5f) * 9f
            if (layer > 0) {
                line(pearl,3.6f,spectrum)
                paint.alpha = 255 - 25*layer
                numbers(time,204f,x,y)
                fill(Color.BLACK)
            } else fill(pearl)
            numbers(time,204f,x,y)
        }
        restore()
    }

    // Rounded modular numerals with a contrasting joint at the end of each stroke.
    private fun Canvas.mosaic(time: String) {
        val colors = intArrayOf(accent,0xffff8e79.toInt(),pearl,0xffab97ff.toInt(),aqua)
        for (i in time.indices) {
            if (i == 2) {
                drawCircle(0f,-30f,15f,fill(pearl))
                drawCircle(0f,30f,15f,fill(pearl))
                continue
            }
            save()
            translate(153f*(i-2) + if (i<2) 50f else -50f,0f)
            path.rewind()
            when (time[i]) {
                '0' -> path.addRoundRect(-47f,-71f,47f,71f,47f,47f,Path.Direction.CW)
                '1' -> {
                    path.moveTo(-30f,-37f)
                    path.lineTo(13f,-71f)
                    path.lineTo(13f,71f)
                }
                '2' -> {
                    path.moveTo(-45f,-39f)
                    path.cubicTo(-28f,-99f,64f,-71f,42f,-15f)
                    path.cubicTo(31f,14f,-45f,21f,-45f,71f)
                    path.lineTo(46f,71f)
                }
                '3' -> {
                    path.moveTo(-42f,-71f)
                    path.lineTo(39f,-71f)
                    path.lineTo(-6f,-12f)
                    path.cubicTo(74f,-18f,55f,107f,-43f,61f)
                }
                '4' -> {
                    path.moveTo(30f,71f)
                    path.lineTo(30f,-71f)
                    path.lineTo(-50f,24f)
                    path.lineTo(50f,24f)
                }
                '5' -> {
                    path.moveTo(42f,-71f)
                    path.lineTo(-38f,-71f)
                    path.lineTo(-42f,-9f)
                    path.cubicTo(68f,-55f,72f,112f,-42f,61f)
                }
                '6','9' -> {
                    if (time[i]=='9') rotate(180f)
                    path.moveTo(24f,-71f)
                    path.lineTo(-37f,-2f)
                    path.arcTo(-46f,-18f,46f,72f,215f,-360f,false)
                }
                '7' -> {
                    path.moveTo(-45f,-71f)
                    path.lineTo(45f,-71f)
                    path.lineTo(-17f,71f)
                }
                '8' -> {
                    path.addOval(-40f,-72f,40f,-4f,Path.Direction.CW)
                    path.addOval(-46f,-4f,46f,72f,Path.Direction.CW)
                }
            }
            drawPath(path,line(colors[i],40f))
            val marker = FloatArray(2)
            if (PathMeasure(path,false).getPosTan(0f,marker,null)) {
                drawCircle(marker[0],marker[1],20f,fill(0x40ffffff))
            }
            restore()
        }
    }
}
