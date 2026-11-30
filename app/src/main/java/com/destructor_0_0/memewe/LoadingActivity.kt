package com.destructor_0_0.memewe

import android.content.Intent
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class LoadingActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.hide(
            WindowInsetsCompat.Type.statusBars() or
                    WindowInsetsCompat.Type.navigationBars()
        )
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        setContentView(R.layout.activity_loading)

        startLoadingAnimation()
    }

    override fun attachBaseContext(newBase: Context) {
        val lang = newBase.getSharedPreferences("MEMEWE_Prefs", Context.MODE_PRIVATE)
            .getString("language", "es") ?: "es"
        super.attachBaseContext(LocaleHelper.applyLocale(newBase, lang))
    }

    private fun startLoadingAnimation() {
        val prefs = getSharedPreferences("MEMEWE_Prefs", Context.MODE_PRIVATE)
        val lang = prefs.getString("language", "es") ?: "es"
        val progressBar = findViewById<ProgressBar>(R.id.progressBar)
        val tvMsg       = findViewById<TextView>(R.id.tvLoadingMsg)
        val handler     = Handler(Looper.getMainLooper())

        val stepsMessages = mapOf(
            "es" to listOf("Iniciando MEMEWE...", "Cargando recursos...", "Preparando generadores...", "Casi listo...", "¡Listo!"),
            "en" to listOf("Starting MEMEWE...", "Loading resources...", "Preparing generators...", "Almost ready...", "Ready!"),
            "pt" to listOf("Iniciando MEMEWE...", "Carregando recursos...", "Preparando geradores...", "Quase pronto...", "Pronto!"),
            "ru" to listOf("Запуск MEMEWE...", "Загрузка ресурсов...", "Подготовка генераторов...", "Почти готово...", "Готово!"),
            "zh" to listOf("正在启动 MEMEWE...", "正在加载资源...", "正在准备生成器...", "快完成了...", "完成！"),
            "ar" to listOf("بدء تشغيل MEMEWE...", "تحميل الموارد...", "تجهيز المولدات...", "تقريباً جاهز...", "جاهز!")
        )
        val msgs = stepsMessages[lang] ?: stepsMessages["es"]!!
        val steps = listOf(0 to msgs[0], 25 to msgs[1], 55 to msgs[2], 80 to msgs[3], 100 to msgs[4])

        var stepIndex = 0

        fun runStep() {
            if (stepIndex >= steps.size) {
                handler.postDelayed({
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                }, 300)
                return
            }
            val (progress, msg) = steps[stepIndex]

            progressBar.progress = progress
            tvMsg.text = msg
            stepIndex++
            handler.postDelayed({ runStep() }, 400)
        }

        runStep()
    }
}