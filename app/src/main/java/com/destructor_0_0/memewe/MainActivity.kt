package com.destructor_0_0.memewe

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {
    private lateinit var prefs: SharedPreferences

    companion object {
        const val EXTRA_USERNAME = "EXTRA_USERNAME"
        const val EXTRA_LEVEL_FILE_PATH = "EXTRA_LEVEL_FILE_PATH"
        private const val TAG = "MainActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        setContentView(R.layout.activity_main)

        // ViewPager2 setup
        val viewPager = findViewById<androidx.viewpager2.widget.ViewPager2>(R.id.viewPager)
        viewPager.adapter = MainPagerAdapter(this)
        viewPager.isUserInputEnabled = true  // permite deslizar

        // Tabs de navegación inferior
        val tabMain = findViewById<android.view.View>(R.id.tabMain)
        val tabSettings = findViewById<android.view.View>(R.id.tabSettings)
        val iconMain = findViewById<android.widget.ImageView>(R.id.iconMain)
        val iconSettings = findViewById<android.widget.ImageView>(R.id.iconSettings)
        val labelMain = findViewById<android.widget.TextView>(R.id.labelMain)
        val labelSettings = findViewById<android.widget.TextView>(R.id.labelSettings)

        fun updateTabColors(selectedIndex: Int) {
            val activeColor = android.graphics.Color.parseColor("#FFCC00")
            val inactiveColor = android.graphics.Color.parseColor("#888888")
            iconMain.setColorFilter(if (selectedIndex == 0) activeColor else inactiveColor)
            iconSettings.setColorFilter(if (selectedIndex == 1) activeColor else inactiveColor)
            labelMain.setTextColor(if (selectedIndex == 0) activeColor else inactiveColor)
            labelSettings.setTextColor(if (selectedIndex == 1) activeColor else inactiveColor)
        }

        tabMain.setOnClickListener { viewPager.currentItem = 0 }
        tabSettings.setOnClickListener { viewPager.currentItem = 1 }

        viewPager.registerOnPageChangeCallback(object :
            androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = updateTabColors(position)
        })

        updateTabColors(0)

        prefs = getSharedPreferences("MEMEWE_Prefs", Context.MODE_PRIVATE)

        KeywordsLoader.load(this)
    }

    override fun onResume() {
        super.onResume()
    }

    override fun attachBaseContext(newBase: Context) {
        val lang = newBase.getSharedPreferences("MEMEWE_Prefs", Context.MODE_PRIVATE)
            .getString("language", "es") ?: "es"
        super.attachBaseContext(LocaleHelper.applyLocale(newBase, lang))
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.action == android.view.MotionEvent.ACTION_DOWN) {
            val v = currentFocus
            if (v is EditText) {
                val outRect = android.graphics.Rect()
                v.getGlobalVisibleRect(outRect)
                if (!outRect.contains(ev.rawX.toInt(), ev.rawY.toInt())) {
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    imm.hideSoftInputFromWindow(v.windowToken, 0)
                    // El guardado y Toast lo maneja el listener del teclado
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}