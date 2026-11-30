package com.destructor_0_0.memewe

import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlin.text.Charsets
import android.content.Context
import android.util.Base64
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

object Level1_1Generator {
    private const val TAG = "Level1_1Generator"
    private const val FOLDER_1_1_SMB = "1-1 SMB"

    fun loadRandomLevel(context: Context, username: String) {
        Toast.makeText(context, "🏰 Creando nivel 1-1...", Toast.LENGTH_SHORT).show()

        GlobalScope.launch(Dispatchers.IO) {
            try {
                val availableLevels = listLevelsInFolder(context, FOLDER_1_1_SMB).shuffled()
                Log.i(TAG, "📁 Niveles en $FOLDER_1_1_SMB: ${availableLevels.size}")

                if (availableLevels.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        getMainFragment(context)?.hideButtonLoading(R.id.btnLevel1_1)
                        Toast.makeText(context, "❌ Error al recuperar los datos", Toast.LENGTH_LONG).show()
                        getMainFragment(context)?.onProcessingFinished()
                    }
                    return@launch
                }

                // Paso 2: Intentar decodificar archivos hasta encontrar uno válido
                var jsonString: String? = null
                var selectedFileName: String? = null

                for (fileName in availableLevels) {
                    val decoded = tryDecodeFile(context, fileName)
                    if (decoded != null) {
                        jsonString = decoded
                        selectedFileName = fileName
                        Log.i(TAG, "✅ Archivo decodificado correctamente: $fileName")
                        break
                    } else {
                        Log.w(TAG, "⚠️ Saltando archivo corrupto: $fileName, buscando otro...")
                    }
                }

                if (jsonString == null || selectedFileName == null) {
                    Log.e(TAG, "❌ Ningún archivo pudo decodificarse")
                    withContext(Dispatchers.Main) {
                        getMainFragment(context)?.hideButtonLoading(R.id.btnLevel1_1)
                        Toast.makeText(context, "❌ No se pudo leer ningún dato", Toast.LENGTH_LONG).show()
                        getMainFragment(context)?.onProcessingFinished()
                    }
                    return@launch
                }

                // Paso 3: Generar nombre y descripción fallback inmediatamente
                val (fallbackSuffix, fallbackDesc) = buildFallbackNameAndDesc()
                val fallbackName = "1-1 $fallbackSuffix"
                Log.i(TAG, "🎲 Nombre fallback: $fallbackName | Desc: $fallbackDesc")

                fun cleanText(text: String): String {
                    val accentMap = mapOf(
                        'á' to 'a', 'à' to 'a', 'ä' to 'a', 'â' to 'a',
                        'é' to 'e', 'è' to 'e', 'ë' to 'e', 'ê' to 'e',
                        'í' to 'i', 'ì' to 'i', 'ï' to 'i', 'î' to 'i',
                        'ó' to 'o', 'ò' to 'o', 'ö' to 'o', 'ô' to 'o',
                        'ú' to 'u', 'ù' to 'u', 'ü' to 'u', 'û' to 'u',
                        'ñ' to 'n', 'Ñ' to 'n',
                        'Á' to 'a', 'É' to 'e', 'Í' to 'i', 'Ó' to 'o', 'Ú' to 'u',
                        'ã' to 'a', 'õ' to 'o', 'ç' to 'c', 'Ã' to 'a', 'Õ' to 'o', 'Ç' to 'c'
                    )
                    var result = text.lowercase()
                    accentMap.forEach { (bad, good) -> result = result.replace(bad, good) }
                    result = result.replace(Regex("[^a-z0-9 _\\-.]"), "")
                    result = result.replace(Regex(" {2,}"), " ").trim()
                    return result
                }

                val finalName = cleanText(fallbackName).take(46)
                val finalDesc = cleanText(fallbackDesc).take(80).ifBlank { finalName }

                Log.i(TAG, "🏷️ Nombre final: $finalName | Desc: $finalDesc")

// Paso 5: Actualizar nombre y descripción en el JSON
                val updatedJson = updateLevelNameAndDesc(jsonString, finalName, finalDesc)
                Log.i(TAG, "✅ JSON procesado: ${updatedJson.length} chars")

                // Paso 6: Guardar en archivo temporal y enviar a DownloadActivity
                val tempFile = File(context.cacheDir, "temp_level_1_1.json")
                tempFile.writeText(updatedJson)

                withContext(Dispatchers.Main) {
                    getMainFragment(context)?.hideButtonLoading(R.id.btnLevel1_1)
                    getMainFragment(context)?.irADescarga(
                        tempFile.absolutePath,
                        isAiGenerated = false,
                        levelName = finalName,
                        username = username
                    )
                    getMainFragment(context)?.onProcessingFinished()
                }

            } catch (e: Exception) {
                Log.e(TAG, "❌ Error crítico: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    getMainFragment(context)?.hideButtonLoading(R.id.btnLevel1_1)
                    Toast.makeText(context, "❌ Error: ${e.message}", Toast.LENGTH_LONG).show()
                    getMainFragment(context)?.onProcessingFinished()
                }
            }
        }
    }

    private fun getMainFragment(context: Context): MainFragment? =
        (context as? MainActivity)
            ?.supportFragmentManager
            ?.fragments
            ?.filterIsInstance<MainFragment>()
            ?.firstOrNull()

    private suspend fun listLevelsInFolder(context: Context, folderName: String): List<String> {
        return try {
            LocalLevelsService.listFiles(context, folderName).sorted()
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error listando en $folderName: ${e.message}")
            emptyList()
        }
    }

    // Intenta leer y decodificar un archivo .swe, retorna null si falla
    private suspend fun tryDecodeFile(context: Context, fileName: String): String? {
        return try {
            var raw = LocalLevelsService.readSwe(context, FOLDER_1_1_SMB, fileName) ?: return null
            if (raw.length < 40) return null
            raw = raw.replace(Regex("[\\x00-\\x1F\\x7F-\\x9F]"), "").trim()
            val base64Part = raw.substring(0, raw.length - 40)
            val jsonBytes = try {
                Base64.decode(base64Part.replace(Regex("[^A-Za-z0-9+/=]"), ""), Base64.NO_WRAP)
            } catch (e: Exception) {
                Base64.decode(base64Part.replace(Regex("[^A-Za-z0-9+/=]"), ""), Base64.DEFAULT)
            }
            String(jsonBytes, Charsets.UTF_8).trim()
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error decodificando $fileName: ${e.message}")
            null
        }
    }

    // Genera un sufijo aleatorio sin marcas registradas
    private fun buildFallbackNameAndDesc(): Pair<String, String> {
        val rnd = java.util.Random()
        fun <T> pick(list: List<T>): T = list[rnd.nextInt(list.size)]
        val adj1 = pick(LocalAiService.ADJETIVOS)
        val adj2 = pick(LocalAiService.ADJETIVOS)
        val sust1 = pick(LocalAiService.SUSTANTIVOS)
        val sust2 = pick(LocalAiService.SUSTANTIVOS)
        val verb = pick(LocalAiService.VERBOS_POETICOS)
        val comp = pick(LocalAiService.COMPLEMENTOS)

        val nameSuffix = "$adj1 $sust1"
        val desc = when (rnd.nextInt(4)) {
            0 -> "un nivel $adj1 $verb las sombras"
            1 -> "desafio $adj2 en tierras del $sust2"
            2 -> "el $sust1 $verb $comp"
            else -> "la $sust2 $adj2 aguarda en el $sust1"
        }.ifBlank { "1-1 $nameSuffix" }
        return Pair(nameSuffix, desc)
    }

    // Actualiza nombre y descripción en el JSON del nivel
    private fun updateLevelNameAndDesc(jsonString: String, name: String, desc: String): String {
        return try {
            val json = JSONObject(jsonString)

            // === FORMATO MODERNO: S0 → S1[0] con campo "desc" ===
            val s0 = json.optJSONObject("S0")
            if (s0 != null) {
                val s1Array = s0.optJSONArray("S1")
                if (s1Array != null && s1Array.length() > 0) {
                    val s1 = s1Array.getJSONObject(0)
                    s1.put("desc", desc)
                    // Algunos también tienen "name" aunque no es común en este formato
                    if (s1.has("name")) s1.put("name", name)
                    Log.i(TAG, "✅ desc aplicado en S0 → S1[0] (formato moderno)")
                    return json.toString()
                }
            }

            // === FORMATO LEGACY: MAIN → AJUSTES[0] con campo "description" ===
            val main = json.optJSONObject("MAIN")
            if (main != null) {
                val ajustes = main.optJSONArray("AJUSTES")
                if (ajustes != null && ajustes.length() > 0) {
                    val ajuste = ajustes.getJSONObject(0)
                    ajuste.put("description", desc)
                    // Algunos también tienen "name" o "desc"
                    if (ajuste.has("name")) ajuste.put("name", name)
                    if (ajuste.has("desc")) ajuste.put("desc", desc)
                    Log.i(TAG, "✅ description aplicado en MAIN → AJUSTES[0] (formato legacy)")
                    return json.toString()
                }
            }

            Log.e(TAG, "❌ No se encontró ningún bloque donde aplicar name/desc")
            jsonString
        } catch (e: Exception) {
            Log.e(TAG, "⚠️ Error actualizando nombre/desc: ${e.message}")
            jsonString
        }
    }
}