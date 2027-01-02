package com.semo.alarm.ui.activities

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * 내용을 시스템 바 안쪽에 맞춘다. setContentView 뒤에 부른다.
 *
 * targetSdk 35부터 Android 15 이상 기기에서는 화면이 상태 바와 내비게이션 바 뒤까지 그려지고, 36부터는 이것을 끌 수 없다.
 * 내용이 시스템 바·카메라 구멍·키보드에 가리지 않도록 내용 영역을 그만큼 안쪽으로 들이고,
 * 위아래 바 뒤에는 거기 맞닿은 화면 요소(툴바, 아래 버튼 줄)와 같은 색을 칠해 이어져 보이게 한다.
 * 색을 주지 않은 쪽은 창 배경색이 보인다.
 *
 * Android 14 이하에서는 버전을 보고 건너뛴다. 거기서는 창이 시스템 바 안쪽에만 그려지고 키보드가 뜨면 시스템이 내용 영역을
 * 줄여 주는데(adjustResize), WindowInsetsCompat은 API 30 미만에서 키보드와 카메라 구멍의 크기를 위쪽 뷰가 이미 쓴 것과
 * 상관없이 돌려주므로 여기서 또 들이면 여백이 두 번 들어간다.
 */
fun Activity.fitContentInsideSystemBars(
    @ColorRes topBarColor: Int? = null,
    @ColorRes bottomBarColor: Int? = null
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return

    val content = findViewById<View>(android.R.id.content)
    val barBackground = SystemBarBackground(
        topColor = topBarColor?.let { ContextCompat.getColor(this, it) } ?: Color.TRANSPARENT,
        bottomColor = bottomBarColor?.let { ContextCompat.getColor(this, it) } ?: Color.TRANSPARENT
    )
    content.background = barBackground

    ViewCompat.setOnApplyWindowInsetsListener(content) { view, windowInsets ->
        val bars = windowInsets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        val keyboard = windowInsets.getInsets(WindowInsetsCompat.Type.ime())

        view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
        barBackground.setBarHeights(top = bars.top, bottom = bars.bottom)

        // 여기서 다 들였으므로 안쪽 뷰(BottomNavigationView 등)가 같은 여백을 또 더하지 않게 한다
        WindowInsetsCompat.CONSUMED
    }
}

/**
 * 위쪽 [topColor]와 아래쪽 [bottomColor] 띠만 칠하는 배경. 띠의 높이는 시스템 바 높이를 따른다.
 */
private class SystemBarBackground(
    private val topColor: Int,
    private val bottomColor: Int
) : Drawable() {

    private val paint = Paint()
    private var topHeight = 0
    private var bottomHeight = 0

    fun setBarHeights(top: Int, bottom: Int) {
        if (top == topHeight && bottom == bottomHeight) return
        topHeight = top
        bottomHeight = bottom
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val area = bounds
        if (topHeight > 0 && topColor != Color.TRANSPARENT) {
            paint.color = topColor
            canvas.drawRect(
                area.left.toFloat(), area.top.toFloat(),
                area.right.toFloat(), (area.top + topHeight).toFloat(),
                paint
            )
        }
        if (bottomHeight > 0 && bottomColor != Color.TRANSPARENT) {
            paint.color = bottomColor
            canvas.drawRect(
                area.left.toFloat(), (area.bottom - bottomHeight).toFloat(),
                area.right.toFloat(), area.bottom.toFloat(),
                paint
            )
        }
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
