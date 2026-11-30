package com.destructor_0_0.memewe

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import org.json.JSONObject

class LevelPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Item(val rect: RectF, val color: Int)

    private val items = mutableListOf<Item>()
    private val paint = Paint()
    private var top = 0f
    private var worldWidth = 0f
    private var worldHeight = 432f

    fun setLevel(json: JSONObject) {
        items.clear()
        val root = json.optJSONObject("S0") ?: json.optJSONObject("MAIN") ?: return

        addLayer(root, listOf("S2", "SUELO", "GROUND"), 16f, 16f) { Color.rgb(160, 100, 50) }
        addLayer(root, listOf("S4", "NIVEL", "OBJETOS", "ENEMIGOS", "BLOQUES"), 16f, 16f) { colorFor(it) }
        addLayer(root, listOf("S5", "TUBERIAS"), 32f, 32f) { Color.rgb(40, 180, 70) }
        addLayer(root, listOf("S7", "PLATAFORMAS"), 48f, 8f) { Color.LTGRAY }
        addLayer(root, listOf("S8", "PUERTAS"), 16f, 32f) { Color.rgb(170, 90, 220) }

        if (items.isNotEmpty()) {
            val minY = items.minOf { it.rect.top }
            val maxY = items.maxOf { it.rect.bottom }
            top = minOf(minY, maxY - 432f)
            worldHeight = maxY - top
            worldWidth = items.maxOf { it.rect.right }
        } else {
            worldWidth = 0f
        }

        requestLayout()
        invalidate()
    }

    private fun addLayer(
        root: JSONObject,
        keys: List<String>,
        w: Float,
        h: Float,
        color: (String) -> Int
    ) {
        keys.forEach { key ->
            val array = root.optJSONArray(key) ?: return@forEach
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val x = o.optDouble("xx", o.optDouble("x_pos", 0.0)).toFloat()
                val y = o.optDouble("yy", o.optDouble("y_pos", 0.0)).toFloat()
                val id = o.optString("ID", o.optString("object", ""))
                items.add(Item(RectF(x, y, x + w, y + h), color(id)))
            }
        }
    }

    private fun colorFor(id: String): Int {
        val enemies = listOf(
            "goomb", "koopa", "spiny", "boo_", "bowser", "bro", "thwomp", "blooper",
            "cheep", "lakitu", "bomb", "chuck", "pplant", "beetle", "bones"
        )
        return when {
            "goal" in id || "flagpole" in id -> Color.CYAN
            "coin" in id -> Color.YELLOW
            "block" in id -> Color.rgb(255, 150, 0)
            enemies.any { it in id } -> Color.rgb(230, 50, 50)
            else -> Color.WHITE
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val width = (worldWidth * height / worldHeight).toInt()
        setMeasuredDimension(maxOf(width, suggestedMinimumWidth), height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = height / worldHeight
        canvas.scale(scale, scale)
        canvas.translate(0f, -top)
        items.forEach {
            paint.color = it.color
            canvas.drawRect(it.rect, paint)
        }
    }
}