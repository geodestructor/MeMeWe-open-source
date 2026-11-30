package com.destructor_0_0.memewe

import android.content.ContentValues
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import android.view.KeyEvent
import android.content.Context
import android.content.Intent

class DownloadActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "DownloadActivity"
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        controller.hide(
            androidx.core.view.WindowInsetsCompat.Type.statusBars() or
                    androidx.core.view.WindowInsetsCompat.Type.navigationBars()
        )
        controller.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        setContentView(R.layout.activity_download)

        val btnDownload = findViewById<Button>(R.id.btnDownloadSWE)
        val btnShareSWE = findViewById<Button>(R.id.btnShareSWE)
        val tvPreview = findViewById<TextView>(R.id.tvJsonPreview)
        findViewById<android.view.View>(R.id.btnClose).setOnClickListener { finish() }
        setupPreviewZoom()

        // Estado inicial: botón deshabilitado
        btnDownload.isEnabled = false
        btnDownload.text = getString(R.string.btn_preparing)
        tvPreview.text = getString(R.string.tv_loading_level)

        // ✅ RECUPERAR DATOS: Priorizar archivo temporal sobre JSON directo
        val filePath = intent.getStringExtra("LEVEL_FILE_PATH")
        val rawJson = if (filePath != null && File(filePath).exists()) {
            Log.i(TAG, "📁 Leyendo JSON desde archivo: $filePath")
            try {
                File(filePath).readText()
            } catch (e: Exception) {
                Log.e(TAG, "❌ Error leyendo archivo: ${e.message}", e)
                intent.getStringExtra("LEVEL_JSON") ?: ""
            }
        } else {
            Log.i(TAG, "📄 Usando JSON directo del Intent")
            intent.getStringExtra("LEVEL_JSON") ?: ""
        }

        val targetUsername = intent.getStringExtra(MainActivity.EXTRA_USERNAME) ?: "Jugador"
        val isAiGenerated = intent.getBooleanExtra("IS_AI_GENERATED", false)
        val levelName = intent.getStringExtra("LEVEL_NAME")

        Log.i(TAG, "📥 DownloadActivity iniciada - Username: $targetUsername, Level: $levelName, JSON length: ${rawJson.length}")

        // ✅ Esperar 1.5 segundos y luego actualizar username recursivamente
        Handler(Looper.getMainLooper()).postDelayed({
            if (rawJson.isNotEmpty()) {
                try {
                    val json = JSONObject(rawJson)
                    findViewById<LevelPreviewView>(R.id.levelPreview).setLevel(json)

                    // ✅ LÓGICA "CTRL + F" RECURSIVA: Busca TODOS los campos 'user' en todo el JSON
                    val changesCount = recursiveUpdateUser(json, targetUsername)

                    val processedJson = json.toString()
                    tvPreview.text = if (processedJson.length > 500)
                        "${processedJson.take(500)}..." else processedJson

                    // Habilitar botones de descarga y compartir
                    btnDownload.isEnabled = true
                    btnDownload.text = getString(R.string.btn_download_ready)
                    btnShareSWE.isEnabled = true
                    btnShareSWE.backgroundTintList =
                        android.content.res.ColorStateList.valueOf(
                            android.graphics.Color.parseColor("#00CCFF"))

                    if (changesCount > 0) {
                        Log.i(TAG, "✅ Se actualizaron $changesCount campos 'user' a: $targetUsername")
                    }


                    // Configurar clic de descarga
                    btnDownload.setOnClickListener {
                        performDownload(processedJson, targetUsername, isAiGenerated, levelName)
                    }

                    btnShareSWE.setOnClickListener {
                        shareLevelFile(processedJson, levelName)
                    }

                } catch (e: Exception) {
                    Log.e(TAG, "❌ Error procesando JSON: ${e.message}", e)
                    tvPreview.text = "Error: ${e.message}"
                    btnDownload.text = "❌ Error"
                }
            } else {
                Log.e(TAG, "❌ rawJson está vacío")
                tvPreview.text = getString(R.string.error_no_data)
            }
        }, 1500) // ⏱️ Tiempo de espera: 1.5 segundos
    }

    private fun setupPreviewZoom() {
        val container = findViewById<android.view.View>(R.id.previewContainer)
        val preview = findViewById<android.view.View>(R.id.previewScroll)
        val btnOut = findViewById<Button>(R.id.btnZoomOut)
        val btnIn = findViewById<Button>(R.id.btnZoomIn)

        val minSize = 40
        val maxSize = 100
        val step = 15
        var size = 70

        fun applySize() {
            val params = preview.layoutParams
            params.height = container.height * size / 100
            preview.layoutParams = params

            btnOut.isEnabled = size > minSize
            btnIn.isEnabled = size < maxSize
            btnOut.alpha = if (btnOut.isEnabled) 1f else 0.4f
            btnIn.alpha = if (btnIn.isEnabled) 1f else 0.4f
        }

        btnOut.setOnClickListener {
            size = (size - step).coerceAtLeast(minSize)
            applySize()
        }
        btnIn.setOnClickListener {
            size = (size + step).coerceAtMost(maxSize)
            applySize()
        }

        // Espera a que Android calcule el espacio disponible
        container.post { applySize() }
    }

    // Bloquea el gesto/botón atrás en Android 13+
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // No hacer nada = bloquea el regreso
    }

    // Bloquea tecla Esc y cualquier otra tecla de navegación
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            return true  // Consumir el evento sin hacer nada
        }
        return super.onKeyDown(keyCode, event)
    }

    // ✅ FUNCIÓN RECURSIVA: Busca y reemplaza TODOS los campos "user" en cualquier nivel del JSON
    private fun recursiveUpdateUser(obj: Any, newUsername: String): Int {
        var count = 0

        when (obj) {
            is JSONObject -> {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "user") {
                        // ✅ Reemplazar valor del campo 'user'
                        obj.put(key, newUsername)
                        count++
                        Log.d(TAG, "🔄 Actualizado 'user' en JSONObject: $newUsername")
                    } else {
                        // ✅ Recursión en el valor
                        val value = obj.opt(key)
                        if (value != null) {
                            count += recursiveUpdateUser(value, newUsername)
                        }
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until obj.length()) {
                    count += recursiveUpdateUser(obj.get(i), newUsername)
                }
            }
        }

        return count
    }

    private fun performDownload(jsonContent: String, username: String, isAiGenerated: Boolean, levelName: String?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 200)
            return
        }
        try {
            Log.i(TAG, "📤 Iniciando descarga...")

            // ✅ Firmar el nivel con HMAC-SHA1
            val signedData = SWEGenerator.signLevel(jsonContent)

            // ✅ Sanitizar username para nombre de archivo
            val safeUsername = username.replace(Regex("[^a-zA-Z0-9_-]"), "_")

            // Código nuevo: Solo el nombre y la extensión
            val baseFileName = when {
                !levelName.isNullOrBlank() -> levelName!!
                isAiGenerated -> "Nivel IA"
                else -> "Nivel Tradicional"
            }
            val fileName = "$baseFileName.swe"

            Log.i(TAG, "📁 Guardando como: $fileName")

            // ✅ Guardar según versión de Android
            val success = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveWithMediaStore(signedData, fileName)
            } else {
                saveWithLegacyMethod(signedData, fileName)
            }

            if (success) {
                setResult(RESULT_OK, Intent().putExtra("SAVED_FILE_NAME", fileName))
                Log.i(TAG, "✅ Descarga completada exitosamente")
                finish()
            } else {
                Toast.makeText(this, "❌ Error al guardar el archivo", Toast.LENGTH_LONG).show()
                Log.e(TAG, "❌ Error: saveWithMediaStore/saveWithLegacyMethod retornó false")
            }

        } catch (e: Exception) {
            Log.e(TAG, "❌ Error en performDownload: ${e.message}", e)
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showSavedMessage(fileName: String) {
        val snackbar = com.google.android.material.snackbar.Snackbar.make(
            findViewById(android.R.id.content),
            "${getString(R.string.toast_download_success)} $fileName",
            5000 // milisegundos visible
        )

        val openDownloads = android.view.View.OnClickListener {
            try {
                startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS))
            } catch (e: android.content.ActivityNotFoundException) {
                Toast.makeText(this, "Downloads/$fileName", Toast.LENGTH_LONG).show()
            }
            snackbar.dismiss()
        }

        snackbar.setAction(getString(R.string.action_open), openDownloads) // botón
        snackbar.view.setOnClickListener(openDownloads)                    // todo el mensaje

        snackbar.addCallback(object : com.google.android.material.snackbar.Snackbar.Callback() {
            override fun onDismissed(
                transientBottomBar: com.google.android.material.snackbar.Snackbar?,
                event: Int
            ) {
                finish() // vuelve a la pantalla principal, como antes
            }
        })

        snackbar.show()
    }

    private fun saveWithMediaStore(data: String, fileName: String): Boolean {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            uri?.let {
                contentResolver.openOutputStream(it)?.use { os -> os.write(data.toByteArray()) }
                true
            } ?: false
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error en saveWithMediaStore: ${e.message}", e)
            false
        }
    }

    private fun saveWithLegacyMethod(data: String, fileName: String): Boolean {
        return try {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            FileOutputStream(File(dir, fileName)).use { it.write(data.toByteArray()) }
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error en saveWithLegacyMethod: ${e.message}", e)
            false
        }
    }

    private fun shareLevelFile(jsonContent: String, levelName: String?) {
        try {
            val signedData = SWEGenerator.signLevel(jsonContent)
            val fileName = "${levelName ?: "Nivel"}.swe"
            val tempFile = File(cacheDir, fileName)
            tempFile.writeText(signedData)
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "${packageName}.provider", tempFile)
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                putExtra(android.content.Intent.EXTRA_SUBJECT, fileName)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(android.content.Intent.createChooser(intent, "Compartir nivel"))
        } catch (e: Exception) {
            Toast.makeText(this, "❌ Error al compartir: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun attachBaseContext(newBase: Context) {
        val lang = newBase.getSharedPreferences("MEMEWE_Prefs", Context.MODE_PRIVATE)
            .getString("language", "es") ?: "es"
        super.attachBaseContext(LocaleHelper.applyLocale(newBase, lang))
    }
}  // ← cierre de la clase DownloadActivity