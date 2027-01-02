package com.semo.alarm.screenshots

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.appcompat.app.AlertDialog
import androidx.core.view.children
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.semo.alarm.R
import com.semo.alarm.data.database.AlarmDatabase
import com.semo.alarm.ui.activities.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowNotificationManager
import java.io.File
import java.time.Duration

/**
 * 기기 없이 JVM에서 실제 화면을 그려 PNG로 남기는 테스트의 바탕. `./gradlew captureScreenshots`로만 돈다.
 *
 * 화면 하나가 `@Test` 함수 하나이고, 함수 이름이 그대로 파일 이름이 된다(`alarmTab` → `alarmTab.png`).
 * 함수 안에서는 견본 자료를 [database]에 넣고, 화면을 열고([openTab], [open]), 자료가 화면에 나올 때까지 기다린 뒤
 * ([waitForText]) 그린다([capture]). 데이터베이스는 함수마다 새로 만들어진다.
 *
 * 앱의 Application·Hilt·Room이 그대로 돈다. 갈음하는 것은 권한을 받은 상태와 시스템 바 높이뿐이다.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [36],
    qualifiers = "ko-rKR-w360dp-h800dp-port-night-xxhdpi",
    shadows = [FullScreenIntentPermission::class]
)
abstract class ScreenshotTest {

    @get:Rule
    val testName = TestName()

    /** 앱이 필요한 권한을 모두 받은 상태로 시작할지. 권한을 묻는 화면을 그릴 때 false로 재정의한다. */
    protected open val permissionsGranted = true

    protected val database: AlarmDatabase
        get() = AlarmDatabase.getDatabase(application)

    protected val application: Application
        get() = RuntimeEnvironment.getApplication()

    private val mainLooper = shadowOf(Looper.getMainLooper())

    private var controller: ActivityController<out Activity>? = null

    @Before
    fun prepareDevice() {
        setPermissions(permissionsGranted)
        showSystemBars()
        // 기기처럼 손가락으로 쓰는 상태. 아니면 입력칸이 처음부터 커서를 쥔 채 그려진다.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)

        // 앱이 뜨면서 넣는 기본 카테고리보다 견본이 먼저 들어가면 순서가 엇갈린다
        waitUntil("앱이 기본 카테고리를 넣기") {
            runBlocking { database.timerCategoryDao().getDefaultCategoryCount() } > 0
        }
    }

    @After
    fun closeApp() {
        controller?.pause()?.stop()?.destroy()
        mainLooper.idle()
        resetDatabase()
    }

    /** 앱을 열고 아래 탭 가운데 [tabId]를 누른다. */
    protected fun openTab(@IdRes tabId: Int): Activity =
        open<MainActivity>().also {
            it.findViewById<BottomNavigationView>(R.id.bottomNavigation).selectedItemId = tabId
        }

    /** 탭이 아닌 화면을 연다. */
    protected inline fun <reified T : Activity> open(extras: Intent.() -> Unit = {}): Activity =
        open(Intent(RuntimeEnvironment.getApplication(), T::class.java).apply(extras))

    protected fun open(intent: Intent): Activity {
        check(controller == null) { "화면은 함수마다 하나만 연다" }
        @Suppress("UNCHECKED_CAST")
        val activityClass = Class.forName(intent.component!!.className) as Class<out Activity>
        return Robolectric.buildActivity(activityClass, intent).also { controller = it }.setup().get()
    }

    /** [text]가 든 글자가 화면에 보일 때까지 기다린다. 끝내 나오지 않으면 실패한다. */
    protected fun waitForText(text: String) {
        waitUntil("'$text' 글자가 화면에 나오기") { shownTexts().any { text in it } }
    }

    /** 맨 위에 뜬 고르기 창에서 [position]번째 줄을 누른다. */
    protected fun chooseInDialog(position: Int) {
        mainLooper.idle()
        val list = (ShadowDialog.getLatestDialog() as AlertDialog).listView
        list.performItemClick(list.getChildAt(position), position, list.getItemIdAtPosition(position))
    }

    /** [viewId]가 가운데에 오도록 스크롤한다. */
    protected fun scrollTo(@IdRes viewId: Int) {
        mainLooper.idle()
        val target = controller!!.get().findViewById<View>(viewId)
        val container = generateSequence(target.parent) { it.parent }
            .filterIsInstance<ViewGroup>()
            .first { it.canScrollVertically(1) || it.canScrollVertically(-1) }
        val bounds = Rect(0, 0, target.width, target.height)
        container.offsetDescendantRectToMyCoords(target, bounds)
        container.scrollBy(0, bounds.centerY() - container.scrollY - container.height / 2)
    }

    /** 지금 화면을 `<함수 이름>.png`로 남긴다. [settle]만큼 앱의 시계를 흘려 애니메이션을 끝낸 뒤 그린다. */
    protected fun capture(settle: Duration = Duration.ofSeconds(1)) {
        mainLooper.idleFor(settle)
        val directory = File(checkNotNull(System.getProperty("semor.screenshots.dir")) {
            "스크린샷은 ./gradlew captureScreenshots로 그린다"
        })
        directory.mkdirs()
        File(directory, "${testName.methodName}.png").outputStream().use {
            check(drawScreen().compress(Bitmap.CompressFormat.PNG, 100, it)) { "PNG로 저장하지 못했다" }
        }
    }

    /** 떠 있는 창을 아래부터 겹쳐 그린다. 쌓는 순서를 정하고 다이얼로그 뒤를 어둡게 하는 것은 시스템이 하는 일이라 여기서 한다. */
    private fun drawScreen(): Bitmap {
        val metrics = application.resources.displayMetrics
        val screen = Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(screen)
        val location = IntArray(2)
        for (window in shownWindows()) {
            hideWhatPhonesHide(window)

            val params = window.windowParams
            if (params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                canvas.drawColor(Color.argb((params.dimAmount * 255).toInt(), 0, 0, 0))
            }
            window.getLocationOnScreen(location)
            canvas.drawBitmap(drawWindow(window), location[0].toFloat(), location[1].toFloat(), null)
        }
        return screen
    }

    private fun hideWhatPhonesHide(window: View) {
        // 단추 내비게이션에서만 까는 어두운 막이 제스처 내비게이션인데도 깔린다
        window.findViewById<View>(android.R.id.navigationBarBackground)?.visibility = View.INVISIBLE

        // 화면이 열릴 때 잠깐 보였다 사라지는 스크롤 막대가 사라지지 않고 남는다
        window.selfAndDescendants().filter { it.isScrollbarFadingEnabled }.forEach {
            it.isVerticalScrollBarEnabled = false
            it.isHorizontalScrollBarEnabled = false
        }
    }

    /** 액티비티의 창은 onCreate에서 띄운 다이얼로그보다 늦게 등록되지만 종류 번호가 가장 작아 맨 아래에 온다. */
    private fun shownWindows(): List<View> =
        WindowInspector.getGlobalWindowViews().filter { it.isShown }.sortedBy { it.windowParams.type }

    private val View.windowParams: WindowManager.LayoutParams
        get() = layoutParams as WindowManager.LayoutParams

    private fun drawWindow(window: View): Bitmap {
        val bitmap = Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888)
        val request = PixelCopy.Request.Builder.ofWindow(window)
            .setSourceRect(Rect(0, 0, window.width, window.height))
            .setDestinationBitmap(bitmap)
            .build()
        var status: Int? = null
        PixelCopy.request(request, { it.run() }, { status = it.status })
        check(status == PixelCopy.SUCCESS) { "화면을 그리지 못했다(PixelCopy $status)" }
        return bitmap
    }

    private fun shownTexts(): List<String> =
        shownWindows()
            .flatMap { it.selfAndDescendants() }
            .filter { it.isShown }
            .filterIsInstance<TextView>()
            .map { it.text.toString() }
            .filter { it.isNotBlank() }

    private fun View.selfAndDescendants(): List<View> =
        listOf(this) + (this as? ViewGroup)?.children.orEmpty().flatMap { it.selfAndDescendants() }

    /** 데이터베이스와 목록 비교는 다른 스레드에서 돌므로 진짜 시간으로 기다린다. */
    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TIMEOUT.toNanos()
        while (true) {
            mainLooper.idle()
            if (condition()) return
            check(System.nanoTime() < deadline) {
                "${TIMEOUT.seconds}초를 기다려도 되지 않음: $what. 지금 보이는 글자: ${shownTexts()}"
            }
            Thread.sleep(10)
        }
    }

    private fun setPermissions(granted: Boolean) {
        val app = shadowOf(application)
        if (granted) {
            app.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            app.denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
        ShadowAlarmManager.setCanScheduleExactAlarms(granted)
        FullScreenIntentPermission.granted = granted
    }

    /**
     * 상태 바와 제스처 내비게이션 바 자리를 만든다(아이콘은 그려지지 않는다).
     * Robolectric 4.16.1에는 있지만 아직 공개되지 않은 클래스라 리플렉션으로 부른다.
     */
    private fun showSystemBars() {
        val systemUi = Class.forName("org.robolectric.shadows.SystemUi")
        fun constant(name: String) = systemUi.getDeclaredField(name).apply { isAccessible = true }.get(null)
        val display = systemUi.getDeclaredMethod("systemUiForDefaultDisplay")
            .apply { isAccessible = true }
            .invoke(null)
        systemUi.declaredMethods.single { it.name == "setBehavior" }
            .apply { isAccessible = true }
            .invoke(display, constant("STANDARD_STATUS_BAR"), constant("GESTURAL_NAVIGATION"))
    }

    /** 앱은 데이터베이스를 프로세스에 하나만 둔다. 다음 화면이 새것을 만들도록 비운다. */
    private fun resetDatabase() {
        database.close()
        AlarmDatabase::class.java.getDeclaredField("INSTANCE")
            .apply { isAccessible = true }
            .set(null, null)
    }

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(20)
    }
}

/** 전체 화면 알림 권한. Robolectric 4.16.1은 이 권한을 흉내 내지 않아 늘 거부된 것으로 나온다. */
@Implements(NotificationManager::class)
class FullScreenIntentPermission : ShadowNotificationManager() {

    @Implementation
    fun canUseFullScreenIntent(): Boolean = granted

    companion object {
        var granted = true
    }
}
