package com.destructor_0_0.memewe

import android.content.Context
import android.util.Base64
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

object TraditionalLevelGenerator {
    private const val TAG = "TraditionalGenerator"
    private const val FOLDER_TRADICIONAL = "Tradicional"
    private const val SEGMENT_LENGTH = 448
    private const val GRID_SIZE = 16
    private const val GB_LEVEL_ID = "obj_gb_level"
    private const val SAFE_ZONE_END = 96

    // ── Tamaños de nivel ────────────────────────────────────────────────────
    enum class LevelSize(val numSegments: Int, val goalPosition: Int, val totalSize: Int) {
        SMALL(5,   2256, 2416),
        MEDIUM(10, 4496, 4656),
        LARGE(20,  8976, 9136)
    }

    private const val MODEL_FILE = "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"

    private const val DEFAULT_PIPE_ID = "obj_tuberia"
    private const val DEFAULT_SCALE = 1.0
    private const val DEFAULT_SCL = 1.0

    private val PIPE_ID_KEYWORDS = listOf("pipe", "tuberia", "tubo", "pipebase", "gb_level")
    private val TILE_LAYERS = setOf("S2", "S3")

    private fun isPipeObject(id: String): Boolean {
        val lower = id.lowercase()
        return PIPE_ID_KEYWORDS.any { lower.contains(it) }
    }

    private val TRUE_POINTERS = listOf("air", "fire", "claw", "energy")
    private val NUMERIC_FLAGS = listOf("pinkcoin", "rock", "can_complement", "sierra", "bumper", "ice")

    private fun resolveGbLevelSprite(gamestyle: Int): String = when (gamestyle) {
        0    -> "spr_SMB_gb_level"
        1    -> "spr_SMB3_gb_level"
        2    -> "spr_SMW_gb_level"
        3    -> "spr_NSMBU_gb_level"
        4    -> "spr_SM3DW_gb_level"
        else -> "spr_SMB3_gb_level"
    }

    private fun cleanLevelText(text: String): String {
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
        result = result.replace(Regex("[^a-z0-9 _\\-]"), "")
        result = result.replace(Regex(" {2,}"), " ").trim()
        return result
    }

    private fun buildUniqueFallback(themeName: String, styleName: String): Pair<String, String> {
        val rnd = java.util.Random()
        fun <T> pick(list: List<T>): T = list[rnd.nextInt(list.size)]

        val adj1  = pick(LocalAiService.ADJETIVOS)
        val adj2  = pick(LocalAiService.ADJETIVOS)
        val sust1 = pick(LocalAiService.SUSTANTIVOS)
        val sust2 = pick(LocalAiService.SUSTANTIVOS)
        val verb  = pick(LocalAiService.VERBOS_POETICOS)
        val comp  = pick(LocalAiService.COMPLEMENTOS)
        val pref  = pick(LocalAiService.PREFIJOS)

        val name = when (rnd.nextInt(5)) {
            0 -> "$pref $sust1 $adj1"
            1 -> "el $sust1 $verb $comp"
            2 -> "$sust1 y $sust2 $adj1"
            3 -> "$pref $adj1 $sust1 del $themeName"
            else -> "el $adj1 $sust2"
        }

        val desc = when (rnd.nextInt(4)) {
            0 -> "un nivel $adj1 de $themeName al estilo $styleName"
            1 -> "desafio $adj2 en tierras de $themeName"
            2 -> "$themeName $verb $comp en $styleName"
            else -> "la $sust1 $adj1 aguarda en $themeName"
        }

        return Pair(
            cleanLevelText(name).take(46).ifBlank { "nivel mix $themeName" },
            cleanLevelText(desc).take(80).ifBlank { "nivel clasico de $themeName" }
        )
    }

    // ════════════════════════════════════════════════════════════════════════
    // PUNTO DE ENTRADA PÚBLICO — ahora recibe LevelSize
    // ════════════════════════════════════════════════════════════════════════
    fun generate(context: Context, username: String, levelSize: LevelSize = LevelSize.LARGE, customParams: CustomLevelOrchestrator.CustomParams? = null) {
        GlobalScope.launch(Dispatchers.Main) {
            if (customParams == null) {
                Toast.makeText(context, "🍄 Creando Nivel Tradicional...", Toast.LENGTH_SHORT).show()
            }
            withContext(Dispatchers.IO) {
                try {
                    val allFiles = LocalLevelsService.listFiles(context, FOLDER_TRADICIONAL)
                    val sweFiles = allFiles.shuffled()
                    val filesToProcess = sweFiles.take((levelSize.numSegments * 2).coerceAtMost(sweFiles.size))
                    if (filesToProcess.isEmpty()) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "❌ No se pudo obtener los datos", Toast.LENGTH_LONG).show()
                            getMainFragment(context)?.hideButtonLoading(R.id.btnTraditional)
                            getMainFragment(context)?.onProcessingFinished()
                        }
                        return@withContext
                    }
                    executeMegaMapping(context, filesToProcess, username, levelSize, customParams)
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Error crítico: ${e.message}", e)
                    withContext(Dispatchers.Main) {
                        getMainFragment(context)?.hideButtonLoading(R.id.btnTraditional)
                        getMainFragment(context)?.onProcessingFinished()
                    }
                }
            }
        }
    }

    private suspend fun executeMegaMapping(
        context: Context,
        filesToProcess: List<String>,
        username: String,
        levelSize: LevelSize,
        customParams: CustomLevelOrchestrator.CustomParams? = null
    ) {
        try {
            val res = JSONObject()
            val s0 = JSONObject()

            val firstFileStr = run {
                var decoded: String? = null
                for (file in filesToProcess) {
                    decoded = loadAndDecodeSwe(context, file)
                    if (decoded != null) break
                    Log.w(TAG, "⚠️ Primer archivo fallido ($file), intentando siguiente...")
                }
                decoded
            } ?: run {
                Log.e(TAG, "❌ Ningún archivo pudo decodificarse")
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "❌ No se pudo leer ningún dato", Toast.LENGTH_LONG).show()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "❌ No se pudo leer ningún dato", Toast.LENGTH_LONG).show()
                        getMainFragment(context)?.hideButtonLoading(R.id.btnTraditional)
                        getMainFragment(context)?.onProcessingFinished()
                    }
                }
                return
            }
            val firstFileJson = JSONObject(firstFileStr)
            val srcBase = firstFileJson.optJSONObject("S0")
                ?: firstFileJson.optJSONObject("MAIN")!!
            val oldS1 = srcBase.optJSONArray("S1")?.optJSONObject(0)
                ?: firstFileJson.optJSONArray("AJUSTES")?.optJSONObject(0)
                ?: srcBase.optJSONArray("AJUSTES")?.optJSONObject(0)
                ?: JSONObject()

            val gamestyle = oldS1.optInt("gamestyle", oldS1.optInt("apariencia", 0))
            val gametheme = oldS1.optString("gametheme", oldS1.optString("entorno", "ground"))

            val (aiName, localDesc) = buildUniqueFallback(
                gametheme.replace("_", " "),
                when (gamestyle) {
                    0 -> "memeweriano clasico"; 1 -> "super memewe 3"
                    2 -> "super meme world"; 3 -> "new memeweriano u hd"
                    4 -> "memewe 3d"; else -> "memewe"
                }
            )
            val aiDesc = localDesc

            // Parámetros según tamaño elegido
            val goalPosition = levelSize.goalPosition
            val totalSize    = levelSize.totalSize

            val s1 = JSONObject()
            s1.put("goal_y",       oldS1.optInt("goal_y", oldS1.optInt("goal_y_pos", 368)))
            s1.put("nightmode",    oldS1.optInt("nightmode", oldS1.optInt("modo_noche", 0)))
            s1.put("label_1",      0)
            s1.put("autoscroll",   0)
            s1.put("t_conditions", 0)
            s1.put("wl",           oldS1.optInt("wl", oldS1.optInt("water_level", 416)))
            s1.put("mtrs",         0)
            s1.put("wl_speed",     0.2)
            s1.put("c_conditions", 0)
            s1.put("conditions",   0)
            s1.put("t",            1)
            s1.put("start_y",      oldS1.optInt("start_y", 400))
            s1.put("date",         SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(java.util.Date()))
            s1.put("time", SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date()))
            s1.put("goal_x",       goalPosition)
            s1.put("size",         totalSize)
            s1.put("gamestyle",    gamestyle)
            s1.put("gametheme",    gametheme)
            s1.put("ds_s",         0)
            s1.put("label_2",      7)
            s1.put("user",         username)
            s1.put("wl_limit",     416)
            s1.put("o_conditions", 0)
            s1.put("timer",        500)
            s1.put("name",         aiName)
            s1.put("desc",         aiDesc)
            s1.put("tag1",         0)
            s1.put("tag2",         7)

            customParams?.let { cp ->
                s1.put("gamestyle", cp.gamestyle)
                s1.put("gametheme", cp.gametheme)
                s1.put("nightmode", cp.nightmode)
                s1.put("name",      cp.levelName)
            }

            s0.put("S1", JSONArray().put(s1))
            listOf("S2", "S3", "S4", "S5", "S6", "S7", "S8").forEach { s0.put(it, JSONArray()) }
            res.put("S0", s0)

            val sb1 = JSONObject()
            sb1.put("S1", JSONArray().put(JSONObject(s1.toString())))
            listOf("S2", "S3", "S4", "S5", "S6", "S7", "S8").forEach { sb1.put(it, JSONArray()) }
            res.put("SB1", sb1)

            val goalIds = listOf(
                "obj_goalcard", "obj_flagpole", "obj_goalgate",
                "obj_goalcard_res", "obj_goalcard_get", "obj_goalcard_res_smw"
            )
            var goalObjectMoved: JSONObject? = null
            val spawnY = s1.optInt("start_y", 400)
            val clearMin = spawnY - 48
            val clearMax = spawnY - 16

            Log.d(TAG, "🎯 spawnY=$spawnY → zona segura: $clearMin..$clearMax (x <= $SAFE_ZONE_END)")
            Log.d(TAG, "📐 Tamaño: ${levelSize.name} | Segmentos: ${levelSize.numSegments} | Meta X: $goalPosition")

            // Construir lista de segmentos válidos: exactamente numSegments archivos decodificables
            val validSegments = mutableListOf<String>()
            validSegments.add(firstFileStr) // el primero ya se decodificó exitosamente

            for (i in 1 until filesToProcess.size) {
                if (validSegments.size >= levelSize.numSegments) break
                val decoded = loadAndDecodeSwe(context, filesToProcess[i])
                if (decoded != null) {
                    validSegments.add(decoded)
                } else {
                    Log.w(TAG, "⚠️ Saltando ${filesToProcess[i]}, buscando reemplazo...")
                }
            }

            if (validSegments.size < levelSize.numSegments) {
                Log.w(TAG, "⚠️ Solo se pudieron decodificar ${validSegments.size}/${levelSize.numSegments} segmentos")
            }

            for (i in validSegments.indices) {
                val jsonStr = validSegments[i]

                val src = JSONObject(jsonStr).let { json ->
                    json.optJSONObject("S0") ?: json.optJSONObject("MAIN")
                } ?: continue

                val widthOffset = i * SEGMENT_LENGTH
                val maxX = getMaxX(src)
                val cropStart = if (maxX > SEGMENT_LENGTH)
                    (0..(maxX - SEGMENT_LENGTH) / GRID_SIZE).random() * GRID_SIZE else 0
                val cropEnd = cropStart + SEGMENT_LENGTH

                val layersMap = mapOf(
                    "S2" to listOf("S2", "SUELO", "GROUND"),
                    "S3" to listOf("S3", "DECORACION"),
                    "S4" to listOf("S4", "NIVEL", "OBJETOS", "ENEMIGOS", "BLOQUES"),
                    "S5" to listOf("S5", "TUBERIAS"),
                    "S7" to listOf("S7", "PLATAFORMAS"),
                    "S8" to listOf("S8", "PUERTAS")
                )

                layersMap.forEach { (target, keys) ->
                    keys.forEach keyLoop@{ key ->
                        val arr = src.optJSONArray(key) ?: return@keyLoop
                        for (j in 0 until arr.length()) {
                            val o = arr.getJSONObject(j)
                            val id = o.optString("ID", o.optString("object", ""))
                            val ox = o.optDouble("xx", o.optDouble("x_pos", 0.0))
                            val isGoal = goalIds.contains(id)

                            if (id.isEmpty() && !TILE_LAYERS.contains(target) && target != "S5") continue

                            if (isGoal) {
                                if (i == 0 && goalObjectMoved == null) {
                                    val oy = o.optInt("yy", o.optInt("y_pos", 368))
                                    goalObjectMoved = JSONObject(o.toString())
                                    goalObjectMoved!!.put("xx", goalPosition)
                                    goalObjectMoved!!.put("yy", oy)
                                    normalizeObjectStable(goalObjectMoved!!, o)
                                }
                                continue
                            }

                            if (ox < cropStart || ox > cropEnd) continue

                            val newXX = (ox.toInt() - cropStart) + widthOffset
                            val newYY = o.optInt("yy", o.optInt("y_pos", 0))

                            if (i == 0 && newXX <= SAFE_ZONE_END && newYY >= clearMin && newYY <= clearMax) continue

                            val clone: JSONObject = when {
                                TILE_LAYERS.contains(target)       -> buildTileClone(o, newXX, newYY, target)
                                target == "S5" || isPipeObject(id) -> buildS5Clone(o, id, newXX, newYY, gamestyle)
                                target == "S7"                     -> buildS7Clone(o, id, newXX, newYY)
                                target == "S8"                     -> buildS8Clone(o, id, newXX, newYY)
                                else                               -> buildS4Clone(o, id, newXX, newYY)
                            }

                            val destLayer = if (isPipeObject(id) && target != "S5") "S5" else target
                            if (destLayer == "S5") {
                                val cloneId = clone.optString("ID", "")
                                if (cloneId.isEmpty()) clone.put("ID", DEFAULT_PIPE_ID)
                            }

                            res.getJSONObject("S0").getJSONArray(destLayer).put(clone)
                        }
                    }
                }
            }

            goalObjectMoved?.let { res.getJSONObject("S0").getJSONArray("S4").put(it) }

            val s2Array = res.getJSONObject("S0").getJSONArray("S2")
            Log.d(TAG, "✅ Suelo de spawn inyectado en yy=$spawnY (x=0..80)")

            applySmmweAutotile(s2Array)
            Log.d(TAG, "✅ Autotile aplicado a ${s2Array.length()} tiles de S2")

            customParams?.let { cp ->
                if (cp.swapRequest != null) {
                    val s4Array = res.getJSONObject("S0").getJSONArray("S4")
                    val s5Array = res.getJSONObject("S0").getJSONArray("S5")
                    CustomLevelOrchestrator.applyObjectSwaps(s4Array, cp.swapRequest, levelSize, s5Array)
                }
            }

            // El nombre final ya está decidido (IA con timeout o fallback)
            // Solo actualizar el JSON con el nombre que ganó y guardar UNA sola vez
            res.getJSONObject("S0").getJSONArray("S1").getJSONObject(0).put("name", aiName)
            res.getJSONObject("S0").getJSONArray("S1").getJSONObject(0).put("desc", aiDesc)
            res.getJSONObject("SB1").getJSONArray("S1").getJSONObject(0).put("name", aiName)
            res.getJSONObject("SB1").getJSONArray("S1").getJSONObject(0).put("desc", aiDesc)
            finalizeAndSave(context, res, username, aiName)

        } catch (e: Exception) {
            Log.e(TAG, "❌ Error en mapping: ${e.message}", e)
            withContext(Dispatchers.Main) {
                getMainFragment(context)?.hideButtonLoading(R.id.btnTraditional)
                getMainFragment(context)?.hideButtonLoading(R.id.btnCustom)
                getMainFragment(context)?.onProcessingFinished()
            }
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    // AUTOTILE
    // ════════════════════════════════════════════════════════════════════════

    private fun rng(gx: Int, gy: Int, seed: Int): Long {
        var h = (gx.toLong() * 374761393L + gy.toLong() * 1234567891L + seed.toLong() * 2654435769L) and 0xFFFFFFFFL
        h = h xor (h ushr 13)
        h = (h * 1540483477L) and 0xFFFFFFFFL
        h = h xor (h ushr 15)
        return h and 0xFFFFFFFFL
    }

    private fun pick(arr: IntArray, gx: Int, gy: Int, seed: Int): Int {
        if (arr.isEmpty()) return 0
        return arr[(rng(gx, gy, seed) % arr.size).toInt()]
    }

    private fun getAutotileIndex(grid: Set<String>, gx: Int, gy: Int): Int {
        val has = { dx: Int, dy: Int -> grid.contains("${gx + dx},${gy + dy}") }

        val T  = has( 0, -1)
        val L  = has(-1,  0)
        val R  = has( 1,  0)
        val B  = has( 0,  1)
        val TL = has(-1, -1)
        val TR = has( 1, -1)
        val BL = has(-1,  1)
        val BR = has( 1,  1)

        if (!T && !L && !R && !B) return 44

        if ( T && !L && !R && !B) return 0
        if (!T && !L && !R &&  B) return 2
        if (!T && !L &&  R && !B) return 1
        if (!T &&  L && !R && !B) return 3

        if ( T && !L && !R &&  B) return 45
        if (!T &&  L &&  R && !B) return pick(intArrayOf(46, 50, 51, 52), gx, gy, 1)

        if ( T && !L &&  R && !B) return if (TR) 8  else 4
        if ( T &&  L && !R && !B) return if (TL) 11 else 7
        if (!T && !L &&  R &&  B) return if (BR) 9  else 5
        if (!T &&  L && !R &&  B) return if (BL) 10 else 6

        if (!T && L && R && B) {
            return when {
                !BL && !BR -> 13
                !BL &&  BR -> 19
                BL && !BR  -> 20
                !TL && !TR -> pick(intArrayOf(21, 53, 54, 55), gx, gy, 5)
                TL  && !TR -> pick(intArrayOf(53, 54), gx, gy, 3)
                !TL &&  TR -> pick(intArrayOf(54, 55), gx, gy, 4)
                else       -> pick(intArrayOf(21, 53, 54, 55), gx, gy, 5)
            }
        }

        if (T && L && R && !B) {
            if (!TL && !TR) return 15
            if ( TL && !TR) return 42
            if (!TL &&  TR) return if (BR) 25 else 39
            return pick(intArrayOf(27, 56, 57, 58), gx, gy, 9)
        }

        if (T && L && !R && B) {
            return when {
                !TL       -> 22
                TL && !BL -> 23
                else      -> pick(intArrayOf(24, 62, 63, 64), gx, gy, 16)
            }
        }

        if (T && !L && R && B) {
            return when {
                !TR       -> 17
                TR && !BR -> pick(intArrayOf(18, 59, 60, 61), gx, gy, 19)
                else      -> pick(intArrayOf(18, 59, 60, 61), gx, gy, 20)
            }
        }

        val mTL = !TL; val mTR = !TR; val mBL = !BL; val mBR = !BR
        val missing = (if (mTL) 1 else 0) + (if (mTR) 1 else 0) +
                (if (mBL) 1 else 0) + (if (mBR) 1 else 0)

        if (missing == 0) return pick(intArrayOf(43, 47, 48, 49), gx, gy, 0)

        if (missing == 1) {
            if (mTL) return 39
            if (mTR) return 42
            if (mBL) return 40
            if (mBR) return 41
        }

        if (missing == 2) {
            if (mTL && mTR && !mBL && !mBR) return 34
            if (mTL && mBR)                 return 35
            if (mTR && mBL)                 return 35
            if (mTL && mTR)                 return pick(intArrayOf(39, 42), gx, gy, 21)
            if (mBL && mBR)                 return pick(intArrayOf(40, 41), gx, gy, 22)
            if (mTL && mBL)                 return pick(intArrayOf(39, 40), gx, gy, 23)
            if (mTR && mBR)                 return pick(intArrayOf(42, 41), gx, gy, 24)
        }

        if (missing == 3) {
            if (!mTL) return pick(intArrayOf(39, 43, 47, 48, 49), gx, gy, 25)
            if (!mTR) return pick(intArrayOf(42, 43, 47, 48, 49), gx, gy, 26)
            if (!mBL) return pick(intArrayOf(40, 43, 47, 48, 49), gx, gy, 27)
            if (!mBR) return pick(intArrayOf(41, 43, 47, 48, 49), gx, gy, 28)
        }

        return pick(intArrayOf(43, 47, 48, 49), gx, gy, 29)
    }

    private fun applySmmweAutotile(s2Array: JSONArray) {
        val tileSet = mutableSetOf<String>()
        for (idx in 0 until s2Array.length()) {
            val tile = s2Array.getJSONObject(idx)
            val id = tile.optString("ID", "")
            if (id.isEmpty() || id.contains("ground", ignoreCase = true) ||
                id.contains("suelo", ignoreCase = true) ||
                id.contains("block", ignoreCase = true) ||
                id.contains("bloque", ignoreCase = true)) {
                val gx = tile.optInt("xx", 0) / GRID_SIZE
                val gy = tile.optInt("yy", 0) / GRID_SIZE
                tileSet.add("$gx,$gy")
            }
        }
        Log.d(TAG, "🗺️ Autotile: ${tileSet.size} tiles de suelo en el set")

        var updated = 0
        for (idx in 0 until s2Array.length()) {
            val tile = s2Array.getJSONObject(idx)
            val id = tile.optString("ID", "")
            if (id.isEmpty() || id.contains("ground", ignoreCase = true) ||
                id.contains("suelo", ignoreCase = true) ||
                id.contains("block", ignoreCase = true) ||
                id.contains("bloque", ignoreCase = true)) {
                val gx = tile.optInt("xx", 0) / GRID_SIZE
                val gy = tile.optInt("yy", 0) / GRID_SIZE
                tile.put("i", getAutotileIndex(tileSet, gx, gy))
                updated++
            }
        }
        Log.d(TAG, "✅ Autotile: $updated tiles actualizados")
    }

    // ════════════════════════════════════════════════════════════════════════
    // NORMALIZACIÓN
    // ════════════════════════════════════════════════════════════════════════

    private fun normalizeObjectStable(clone: JSONObject, original: JSONObject) {
        if (clone.has("x_pos"))      { clone.remove("x_pos") }
        if (clone.has("y_pos"))      { clone.put("yy", original.optInt("y_pos", 368)); clone.remove("y_pos") }
        if (clone.has("object"))     { clone.put("ID", clone.optString("object")); clone.remove("object") }
        if (clone.has("index"))      { clone.put("i", clone.optInt("index", 0)); clone.remove("index") }
        if (clone.has("sprite"))     { clone.put("spr", clone.optString("sprite")); clone.remove("sprite") }
        if (clone.has("color"))      { clone.put("clr", clone.optInt("color", 0)); clone.remove("color") }
        if (clone.has("size"))       { clone.put("sz", clone.optInt("size", 0)); clone.remove("size") }
        if (clone.has("width"))      { clone.put("wth", clone.optInt("width", 0)); clone.remove("width") }
        if (clone.has("height"))     { clone.put("hht", clone.optInt("height", 0)); clone.remove("height") }
        if (clone.has("depth"))      { clone.put("dph", clone.optInt("depth", 0)); clone.remove("depth") }
        if (clone.has("paracaidas")) { clone.put("parachute", clone.optInt("paracaidas", 0)); clone.remove("paracaidas") }
        if (clone.has("progresivo")) { clone.put("progress", clone.optInt("progresivo", 0)); clone.remove("progresivo") }
        if (clone.has("modo_water")) { clone.put("w_mode", clone.optInt("modo_water", 0)); clone.remove("modo_water") }
        if (clone.has("direct_t"))   { clone.put("dir", clone.optInt("direct_t", 0)); clone.remove("direct_t") }
        if (clone.has("rotacion"))   { clone.put("rot", clone.optInt("rotacion", 0)); clone.remove("rotacion") }

        if (clone.has("s_scaley")) {
            val rawScl = clone.optDouble("s_scaley", DEFAULT_SCL)
            clone.put("scl", if (rawScl == 0.0) DEFAULT_SCL else rawScl)
            clone.remove("s_scaley")
        }

        TRUE_POINTERS.forEach { k ->
            if (!clone.has(k) || clone.opt(k) == null || clone.opt(k) == JSONObject.NULL)
                clone.put(k, JSONObject.NULL)
        }

        NUMERIC_FLAGS.forEach { k ->
            val v = clone.opt(k)
            if (v == null || v == JSONObject.NULL)
                clone.put(k, 0)
        }

        listOf("parachute", "progress", "wings", "sprout", "rot", "dir", "inup", "w_mode",
            "key", "sz", "i", "clr", "dph", "wth", "hht").forEach { k ->
            if (!clone.has(k) || clone.opt(k) == null || clone.opt(k) == JSONObject.NULL)
                clone.put(k, 0)
        }

        val rawScl = clone.optDouble("scl", DEFAULT_SCL)
        clone.put("scl", if (rawScl <= 0.0) DEFAULT_SCL else rawScl)
        clone.put("sprout", maxOf(0, clone.optInt("sprout", 0)))
        if (clone.optString("spr", "").isEmpty()) clone.remove("spr")
    }

    // ════════════════════════════════════════════════════════════════════════
    // CONSTRUCTORES DE OBJETOS
    // ════════════════════════════════════════════════════════════════════════

    private fun buildTileClone(o: JSONObject, xx: Int, yy: Int, layer: String = "S2"): JSONObject {
        val clone = JSONObject()
        clone.put("yy", yy)
        clone.put("i",  o.optInt("i", o.optInt("index", 0)))
        clone.put("xx", xx)
        val tileId = when {
            o.has("ID")     -> o.optString("ID", "")
            o.has("object") -> o.optString("object", "")
            else            -> ""
        }
        when {
            tileId.isNotEmpty() -> clone.put("ID", tileId)
            layer == "S2"       -> clone.put("ID", "obj_ground")
        }
        return clone
    }

    private fun buildS4Clone(o: JSONObject, id: String, xx: Int, yy: Int): JSONObject {
        val clone = JSONObject()

        TRUE_POINTERS.forEach { clone.put(it, JSONObject.NULL) }
        NUMERIC_FLAGS.forEach { k -> clone.put(k, safeInt(o, k, k, 0)) }

        clone.put("yy",        yy)
        clone.put("xx",        xx)
        clone.put("ID",        id)
        clone.put("key",       safeInt(o, "key",       "key",        0))
        clone.put("sprout",    maxOf(0, safeInt(o, "sprout", "sprout", 0)))
        clone.put("wings",     safeInt(o, "wings",     "wings",      0))
        clone.put("w_mode",    safeInt(o, "w_mode",    "modo_water", 0))
        clone.put("rot",       safeInt(o, "rot",       "rotacion",   0))
        clone.put("parachute", safeInt(o, "parachute", "paracaidas", 0))
        clone.put("progress",  safeInt(o, "progress",  "progresivo", 0))
        clone.put("inup",      safeInt(o, "inup",      "inup",       0))
        clone.put("dir",       safeInt(o, "dir",       "direct_t",   0))
        clone.put("sz",        safeInt(o, "sz",        "size",       0))
        clone.put("i",         safeInt(o, "i",         "index",      0))
        clone.put("clr",       safeInt(o, "clr",       "color",      0))
        clone.put("dph",       safeInt(o, "dph",       "depth",      0))

        val rawScl = safeDouble(o, "scl", "s_scaley", DEFAULT_SCL)
        clone.put("scl", if (rawScl <= 0.0) DEFAULT_SCL else rawScl)
        clone.put("wth", safeDouble(o, "wth", "width",  0.0))
        clone.put("hht", safeDouble(o, "hht", "height", 0.0))

        val spr = o.optString("spr", o.optString("sprite", ""))
        if (spr.isNotEmpty()) clone.put("spr", spr)

        return clone
    }

    private fun buildS5Clone(o: JSONObject, id: String, xx: Int, yy: Int, gamestyle: Int = 0): JSONObject {
        val clone = buildS4Clone(o, id, xx, yy)

        if (id == GB_LEVEL_ID) {
            clone.put("spr", resolveGbLevelSprite(gamestyle))
        }

        clone.put("sclx",     safeDoublePreserveSign(o, "sclx",    "sclx",       DEFAULT_SCALE))
        clone.put("wrp",      safeInt(o,              "wrp",       "wrp",        0))
        clone.put("msk",      safeInt(o,              "msk",       "msk",        0))
        clone.put("xscl",     safeDoublePreserveSign(o, "xscl",   "xscale",     DEFAULT_SCALE))
        clone.put("yscl",     safeDoublePreserveSign(o, "yscl",   "yscale",     DEFAULT_SCALE))
        clone.put("t_sz",     safeInt(o,              "t_sz",      "t_size",     0))

        val tDir = safeInt(o, "t_dir", "t_direct_t", 0)
        clone.put("t_dir",      tDir)
        clone.put("t_direct_t", tDir)

        clone.put("t_clr",    safeInt(o,                "t_clr",   "t_color",    0))
        clone.put("t_s_sclx", safeDoublePreserveSign(o, "t_s_sclx","t_s_scalex", DEFAULT_SCALE))
        clone.put("t_s_scly", safeDoublePreserveSign(o, "t_s_scly","s_scaley",   DEFAULT_SCALE))
        clone.put("t_rot",    safeDoublePreserveSign(o, "t_rot",   "t_rot",      0.0))
        clone.put("t_xscl",   safeDoublePreserveSign(o, "t_xscl",  "t_xscl",    DEFAULT_SCALE))
        clone.put("t_yscl",   safeDoublePreserveSign(o, "t_yscl",  "t_yscl",    DEFAULT_SCALE))
        clone.put("t_x_pos",  safeIntDefaultMinus1(o,   "t_x_pos", "t_x_pos"))
        clone.put("t_y_pos",  safeIntDefaultMinus1(o,   "t_y_pos", "t_y_pos"))

        return clone
    }

    private fun buildS7Clone(o: JSONObject, id: String, xx: Int, yy: Int): JSONObject {
        val clone = buildS4Clone(o, id, xx, yy)
        clone.put("xscl", safeDoublePreserveSign(o, "xscl", "xscale", DEFAULT_SCALE))
        clone.put("yscl", safeDoublePreserveSign(o, "yscl", "yscale", DEFAULT_SCALE))
        val wth = clone.optDouble("wth", 0.0)
        val hht = clone.optDouble("hht", 0.0)
        clone.put("wth", if (wth < 1.0) 1.0 else wth)
        clone.put("hht", if (hht < 1.0) 1.0 else hht)
        return clone
    }

    private fun buildS8Clone(o: JSONObject, id: String, xx: Int, yy: Int): JSONObject {
        val clone = buildS4Clone(o, id, xx, yy)

        val drX = safeIntDefaultMinus1(o, "dr_x",
            listOf("dr_x", "dest_x", "target_x", "door_x", "link_x")
        )
        val drY = safeIntDefaultMinus1(o, "dr_y",
            listOf("dr_y", "dest_y", "target_y", "door_y", "link_y")
        )

        if (drX >= 0) clone.put("dr_x", drX)
        if (drY >= 0) clone.put("dr_y", drY)

        val doorScl = clone.optDouble("scl", DEFAULT_SCL)
        clone.put("scl", if (doorScl <= 0.0) DEFAULT_SCL else doorScl)

        listOf("sclx", "xscl", "yscl", "t_s_sclx", "t_s_scly", "t_xscl", "t_yscl",
            "wrp", "msk", "t_sz", "t_dir", "t_direct_t", "t_clr", "t_rot",
            "t_x_pos", "t_y_pos").forEach { if (clone.has(it)) clone.remove(it) }

        return clone
    }

    // ════════════════════════════════════════════════════════════════════════
    // HELPERS
    // ════════════════════════════════════════════════════════════════════════

    private fun safeInt(o: JSONObject, key: String, legacyKey: String, default: Int): Int {
        if (o.has(key) && o.opt(key) != JSONObject.NULL) return o.optInt(key, default)
        if (o.has(legacyKey) && o.opt(legacyKey) != JSONObject.NULL) return o.optInt(legacyKey, default)
        return default
    }

    private fun safeIntDefaultMinus1(o: JSONObject, key: String, legacyKeys: List<String>): Int {
        if (o.has(key) && o.opt(key) != JSONObject.NULL) return o.optInt(key, -1)
        for (alias in legacyKeys) {
            if (alias != key && o.has(alias) && o.opt(alias) != JSONObject.NULL)
                return o.optInt(alias, -1)
        }
        return -1
    }

    private fun safeDouble(o: JSONObject, key: String, legacyKey: String, default: Double): Double {
        if (o.has(key) && o.opt(key) != JSONObject.NULL) return o.optDouble(key, default)
        if (o.has(legacyKey) && o.opt(legacyKey) != JSONObject.NULL) return o.optDouble(legacyKey, default)
        return default
    }

    private fun safeDoublePreserveSign(o: JSONObject, key: String, legacyKey: String, default: Double): Double {
        if (o.has(key) && o.opt(key) != JSONObject.NULL) return o.optDouble(key, default)
        if (o.has(legacyKey) && o.opt(legacyKey) != JSONObject.NULL) return o.optDouble(legacyKey, default)
        return default
    }

    private fun safeIntDefaultMinus1(o: JSONObject, key: String, legacyKey: String): Int {
        if (o.has(key) && o.opt(key) != JSONObject.NULL) return o.optInt(key, -1)
        if (o.has(legacyKey) && o.opt(legacyKey) != JSONObject.NULL) return o.optInt(legacyKey, -1)
        return -1
    }

    private fun getMaxX(json: JSONObject): Int {
        var max = 0
        listOf("S2", "S4", "SUELO", "OBJETOS").forEach { layer ->
            val arr = json.optJSONArray(layer) ?: return@forEach
            for (i in 0 until arr.length()) {
                val x = arr.getJSONObject(i)
                    .optDouble("xx", arr.getJSONObject(i).optDouble("x_pos", 0.0)).toInt()
                if (x > max) max = x
            }
        }
        return if (max == 0) 2500 else max
    }

    private suspend fun loadAndDecodeSwe(context: Context, file: String): String? {
        return try {
            var raw = LocalLevelsService.readSwe(context, FOLDER_TRADICIONAL, file) ?: return null
            raw = raw.replace(Regex("[\\x00-\\x1F\\x7F-\\x9F]"), "").trim()
            val base64Part = raw.substring(0, raw.length - 40)
            val jsonBytes = Base64.decode(
                base64Part.replace(Regex("[^A-Za-z0-9+/=]"), ""), Base64.DEFAULT
            )
            String(jsonBytes, Charsets.UTF_8).trim()
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error decodificando $file: ${e.message}")
            null
        }
    }

    private fun getMainFragment(context: Context): MainFragment? =
        (context as? MainActivity)
            ?.supportFragmentManager
            ?.fragments
            ?.filterIsInstance<MainFragment>()
            ?.firstOrNull()

    private suspend fun finalizeAndSave(
        context: Context,
        res: JSONObject,
        username: String,
        levelName: String
    ) {
        val tempFile = File(context.cacheDir, "temp_level.json")
        tempFile.writeText(res.toString())
        withContext(Dispatchers.Main) {
            val safeFileName = levelName.trim().take(46).ifBlank { "Nivel Mix Tradicional" }
            getMainFragment(context)?.hideButtonLoading(R.id.btnTraditional)
            getMainFragment(context)?.hideButtonLoading(R.id.btnCustom)
            getMainFragment(context)?.irADescarga(tempFile.absolutePath, false, safeFileName, username)
            getMainFragment(context)?.onProcessingFinished()
        }
    }
}