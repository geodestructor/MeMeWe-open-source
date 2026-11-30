package com.destructor_0_0.memewe
import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.widget.Toast
import org.json.JSONObject
/**
Orquestador del botón "Nivel Personalizado".
Flujo:
Envía el prompt del usuario a la IA para extraer parámetros (tema, estilo, tamaño, categoría).
Mapea esos parámetros a los generadores existentes (Traditional o Kaizo).
Aplica post-procesado de objetos si el usuario pidió elementos específicos.
La IA solo configura "perillas" — nunca genera geometría.
Toda la construcción real la hacen TraditionalLevelGenerator y KaizoLevelGenerator.
 */
object CustomLevelOrchestrator {
    private const val TAG = "CustomOrchestrator"
    // ════════════════════════════════════════════════════════════════════
// MODELO DE PARÁMETROS
// ════════════════════════════════════════════════════════════════════
    enum class LevelCategory { TRADITIONAL, KAIZO }
    data class CustomParams(
        val category:    LevelCategory,
        val levelSize:   TraditionalLevelGenerator.LevelSize,
        val gamestyle:   Int,           // 0-3
        val gametheme:   String,        // sky, ground, castle, etc.
        val nightmode:   Int,           // 0 o 1
        val objectSwaps: Map<String, String>, // id_original → id_pedido
        val swapRequest: ObjectSwapRequest?,
        val levelName:   String         // nombre sugerido por la IA
    )
    data class ObjectSwapRequest(
        val targetId: String,           // ID del objeto a insertar
        val density: SwapDensity,       // cuántos quieres
        val fallbackIds: List<String>,   // objetos alternativos si no hay fuente
        val fixedCount: Int? = null  // null = usar density, número = cantidad exacta con límite
    )
    enum class SwapDensity { POCOS, REGULAR, MUCHOS }
    // ════════════════════════════════════════════════════════════════════
// PUNTO DE ENTRADA
// Llamado desde MainActivity cuando el usuario confirma el prompt.
// ════════════════════════════════════════════════════════════════════
    suspend fun generate(
        context:    Context,
        userPrompt: String,
        username:   String
    ) {
        Log.i(TAG, "🎮 Iniciando generación personalizada: '$userPrompt'")
        val params = interpretPrompt(context, userPrompt)
        Log.i(TAG, "📋 Parámetros extraídos: $params")

        withContext(Dispatchers.Main) {
            Toast.makeText(context, "✨ Creando Nivel Personalizado...", Toast.LENGTH_SHORT).show()
            when (params.category) {
                LevelCategory.TRADITIONAL ->
                    TraditionalLevelGenerator.generate(
                        context      = context,
                        username     = username,
                        levelSize    = params.levelSize,
                        customParams = params
                    )
                LevelCategory.KAIZO ->
                    KaizoLevelGenerator.generate(
                        context      = context,
                        username     = username,
                        levelSize    = params.levelSize,
                        customParams = params
                    )
            }
        }
    }
    // ════════════════════════════════════════════════════════════════════
// INTERPRETACIÓN DEL PROMPT CON LA IA
// ════════════════════════════════════════════════════════════════════
    private suspend fun interpretPrompt(
        context: Context,
        userPrompt: String
    ): CustomParams = withContext(Dispatchers.IO) {
// Siempre usar inferencia por palabras clave — no llamar al LLM aquí.
// El LLM solo se usa para nombre/descripción dentro de los generadores,
// donde el prompt es corto y la sesión está limpia.
        Log.i(TAG, "📝 Interpretando prompt por palabras clave: '$userPrompt'")
        buildDefaults(userPrompt)
    }

// ════════════════════════════════════════════════════════════════════
// DEFAULTS Y FALLBACKS - REFACTORIZADO PARA EVITAR LÍMITE DE 64KB JVM
// ════════════════════════════════════════════════════════════════════

    /**
    Valores por defecto cuando la IA no está disponible o falla.
    Intenta inferir algunos valores del texto crudo del usuario.
    REFACTORIZADO: dividido en métodos pequeños para evitar límite de bytecode JVM.
     */
    private fun buildDefaults(userPrompt: String): CustomParams {
        val lower = userPrompt.lowercase()
            .replace('á','a').replace('é','e').replace('í','i')
            .replace('ó','o').replace('ú','u').replace('ñ','n')
            .replace('ü','u').replace('ö','o').replace('ä','a')

        val swapRequest = detectSwapRequest(lower)
        val fixedCount = detectFixedCount(lower)
        val finalSwapRequest = if (swapRequest != null && fixedCount != null) {
            swapRequest.copy(fixedCount = fixedCount)
        } else {
            swapRequest
        }

        val lowerForSize = if (finalSwapRequest != null) stripSizeWordsNearObjects(lower) else lower
        val detectedSize = detectLevelSize(lowerForSize)

        return CustomParams(
            category    = detectCategory(lower),
            levelSize   = detectedSize,
            gamestyle   = detectGamestyle(lower),
            gametheme   = detectGametheme(lower),
            nightmode   = detectNightmode(lower),
            objectSwaps = emptyMap(),
            swapRequest = finalSwapRequest,
            levelName   = buildFallbackName(detectGametheme(lower))
        )
    }

// ════════════════════════════════════════════════════════════════════
// DETECTORES INDIVIDUALES - Cada uno es un método pequeño (<64KB bytecode)
// ════════════════════════════════════════════════════════════════════

    // 🔹 Detectar categoría: TRADITIONAL o KAIZO
    private fun detectCategory(lower: String): LevelCategory {
        return if (KeywordsLoader.matches(lower, "category_kaizo"))
            LevelCategory.KAIZO
        else
            LevelCategory.TRADITIONAL
    }

    // 🔹 Detectar tamaño de nivel: SMALL, MEDIUM, LARGE
    private fun detectLevelSize(lower: String): TraditionalLevelGenerator.LevelSize {
        return when {
            KeywordsLoader.matches(lower, "size_large") -> TraditionalLevelGenerator.LevelSize.LARGE
            KeywordsLoader.matches(lower, "size_small") -> TraditionalLevelGenerator.LevelSize.SMALL
            else -> TraditionalLevelGenerator.LevelSize.MEDIUM
        }
    }

    // Función pública para que MainFragment pueda precargar el anuncio correcto
    fun detectSizeFromPrompt(userPrompt: String): TraditionalLevelGenerator.LevelSize {
        val lower = userPrompt.lowercase()
            .replace('á','a').replace('é','e').replace('í','i')
            .replace('ó','o').replace('ú','u').replace('ñ','n')
        return detectLevelSize(lower)
    }

    // 🔹 Detectar gamestyle: 0=SMB, 1=SMB3, 2=SMW, 3=NSMBU
    private fun detectGamestyle(lower: String): Int {
        // ✅ GAMESTYLE: Orden de más específico a menos específico
        // Evita que "smb" capture "smb3" o "nsmbu" antes de tiempo
        return when {
            // SMB3 primero (más específico)
            lower.containsWord("smb3") ||
                    KeywordsLoader.matches(lower, "gamestyle_smb3") -> 1

            KeywordsLoader.matches(lower, "gamestyle_nsmbu") -> 3
            KeywordsLoader.matches(lower, "gamestyle_smw")   -> 2
            KeywordsLoader.matches(lower, "gamestyle_smb")   -> 0

            else -> 3
        }
    }

    // 🔹 Detectar gametheme: sky, ground, castle, etc.
    private fun detectGametheme(lower: String): String {
        // ✅ GAMETHEME: Orden de keywords más largas/específicas primero
        // "underwater" va antes de cualquier tema que pudiera usar "water" como keyword
        return when {
            KeywordsLoader.matches(lower, "theme_underwater") -> "underwater"
            KeywordsLoader.matches(lower, "theme_castle")     -> "castle"
            KeywordsLoader.matches(lower, "theme_desert")     -> "desert"
            KeywordsLoader.matches(lower, "theme_snow")       -> "snow"
            KeywordsLoader.matches(lower, "theme_forest")     -> "forest"
            KeywordsLoader.matches(lower, "theme_ghost")      -> "ghost"
            KeywordsLoader.matches(lower, "theme_airship")    -> "airship"
            KeywordsLoader.matches(lower, "theme_sky")        -> "sky"
            KeywordsLoader.matches(lower, "theme_underground")-> "underground"
            KeywordsLoader.matches(lower, "theme_beach")      -> "beach"
            KeywordsLoader.matches(lower, "theme_mountain")   -> "mountain"
            KeywordsLoader.matches(lower, "theme_fall")       -> "fall"
            KeywordsLoader.matches(lower, "theme_ground")     -> "ground"
            else -> listOf("sky", "ground", "castle", "forest", "desert").random()
        }
    }

    // 🔹 Detectar nightmode: 0 o 1
    private fun detectNightmode(lower: String): Int {
        return if (KeywordsLoader.matches(lower, "nightmode_on")) 1 else 0
    }

    // 🔹 Detectar densidad de swaps: POCOS, REGULAR, MUCHOS
    private fun detectSwapDensity(lower: String): SwapDensity {
        return when {
            KeywordsLoader.matches(lower, "density_many") -> SwapDensity.MUCHOS
            KeywordsLoader.matches(lower, "density_few") -> SwapDensity.POCOS
            else -> SwapDensity.REGULAR
        }
    }

// ════════════════════════════════════════════════════════════════════
// DETECTORES DE SWAP REQUEST - DIVIDIDOS POR GRUPOS PARA EVITAR 64KB
// ════════════════════════════════════════════════════════════════════

    // 🔹 Detectar swap request para enemigos básicos
    private fun detectSwapRequestEnemiesBasic(lower: String, density: SwapDensity): ObjectSwapRequest? {
        return when {
            // 🔸 Goomba variants: específicos antes que genérico (evita conflicto con "goomba")
            KeywordsLoader.matches(lower, "enemy_goombrat") ||
                    lower.containsWord("goombrat", "goombrats", "goomba rata", "rat goomba", "goomba marrón", "brown goomba") ->
                ObjectSwapRequest("obj_goombrat_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "enemy_galoomba") ||
                    lower.containsWord("galoomba", "galoombas", "goomba gallo", "galloomba", "goomba volador", "flying goomba") ->
                ObjectSwapRequest("obj_galoomba_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "enemy_goomba") ||
                    lower.containsWord("goomba", "goombas", "hongo enemigo", "enemigo hongo", "goomba normal") ->
                ObjectSwapRequest("obj_goomba_res", density, getFallbackEnemyIds())

            // 🔸 Koopa rojo antes que genérico (evita conflicto con "koopa")
            KeywordsLoader.matches(lower, "enemy_koopa_red") ||
                    lower.containsWord("koopa rojo", "koopas rojos", "koopa red", "tortuga roja", "tortugas rojas", "red koopa", "koopa con caparazón rojo") ->
                ObjectSwapRequest("obj_koopa_red_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "enemy_koopa") ||
                    lower.containsWord("koopa", "tortuga koopa", "tortugas verdes", "koopa verde", "green koopa", "koopa normal") ->
                ObjectSwapRequest("obj_koopa_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "enemy_spiny") ->
                ObjectSwapRequest("obj_spiny_res", density, getFallbackEnemyIds())

            // 🔸 Buzzy Beetle antes que Bony Beetle (ambos tienen "hueso/esqueleto")
            KeywordsLoader.matches(lower, "enemy_buzzybeetle") ||
                    lower.containsWord("buzzy beetle", "escarabajo azul", "blue beetle", "buzzy caparazón") ->
                ObjectSwapRequest("obj_buzzybeetle_res", density, getFallbackEnemyIds())

            // 🔸 Dry Bones con contexto de "huesos" para diferenciar de Bony Beetle
            KeywordsLoader.matches(lower, "enemy_drybones") ||
                    lower.containsWord("dry bones", "huesos secos", "esqueleto caminante", "drybones", "hueso reanimado") ->
                ObjectSwapRequest("obj_drybones_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "enemy_bonybeetle") ||
                    lower.containsWord("bony beetle", "escarabajo hueso", "beetle huesos", "bony escarabajo") ->
                ObjectSwapRequest("obj_bonybeetle_res", density, getFallbackEnemyIds())

            // 🔸 Lakitu enemigo con contexto de "enemigo/nube lanza" para diferenciar de cloud_lakitu
            KeywordsLoader.matches(lower, "enemy_lakitu") ||
                    lower.containsWord("lakitu enemigo", "lakitus", "lakitu lanza", "lakitu spiny", "enemigo nube", "lakitu lanzador") ->
                ObjectSwapRequest("obj_lakitu_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "enemy_boo") ->
                ObjectSwapRequest("obj_boo_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_blooper") ->
                ObjectSwapRequest("obj_blooper_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_bobomb") ->
                ObjectSwapRequest("obj_bobomb_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_charginchuck") ->
                ObjectSwapRequest("obj_charginchuck_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_cheepcheep") ->
                ObjectSwapRequest("obj_cheepcheep_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_fishbone") ->
                ObjectSwapRequest("obj_fishbone_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_floruga") ->
                ObjectSwapRequest("obj_floruga_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_monty") ->
                ObjectSwapRequest("obj_monty_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_ninji") ->
                ObjectSwapRequest("obj_ninji_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_rocky") ->
                ObjectSwapRequest("obj_rocky_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_spike") ->
                ObjectSwapRequest("obj_spike_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_waddlewing") ->
                ObjectSwapRequest("obj_waddlewing_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_mechakoopa") ->
                ObjectSwapRequest("obj_mechakoopa_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_pokey") ->
                ObjectSwapRequest("obj_pokey_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_grrrol") ->
                ObjectSwapRequest("obj_grrrol_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_cooligan") ->
                ObjectSwapRequest("obj_cooligan_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_beachkoopa") ->
                ObjectSwapRequest("obj_beachkoopa_res", density, getFallbackEnemyIds())
            else -> null
        }
    }

    // 🔹 Detectar swap request para enemigos especiales/jefes
    private fun detectSwapRequestEnemiesSpecial(lower: String, density: SwapDensity): ObjectSwapRequest? {
        return when {
            // 🔸 Bowser Jr antes que Bowser genérico (evita que "bowser" capture Jr)
            KeywordsLoader.matches(lower, "enemy_bowserjr") ||
                    lower.containsWord("bowser jr", "bowsers jr", "bowser junior", "hijo bowser", "pequeño bowser", "bowser hijo", "jr bowser") ->
                ObjectSwapRequest("obj_bowserjr_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "enemy_bowser") ||
                    lower.containsWord("bowser", "bowsers", "rey koopa", "bowser final", "bowser jefe", "king koopa") ->
                ObjectSwapRequest("obj_bowser_res", density, getFallbackEnemyIds())

            // 🔸 Boom Boom con contexto de "jefe arena/torre" para diferenciar de otros bosses
            KeywordsLoader.matches(lower, "enemy_boomboom") ||
                    lower.containsWord("boom boom", "boomboom", "jefe boom", "boss boom", "boomboom arena") ->
                ObjectSwapRequest("obj_boomboom_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "enemy_magikoopa") ->
                ObjectSwapRequest("obj_magikoopa_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "enemy_thwomp") ->
                ObjectSwapRequest("obj_thwomp_res", density, getFallbackEnemyIds())

            // 🔸 Sledge bro antes que hammer (evita que "martillo grande" capture hammer bro)
            KeywordsLoader.matches(lower, "enemy_sledgebro") ||
                    lower.containsWord("sledge bro", "hammer grande", "hammer grandes", "hammers grandes", "hammer bro grande", "hammer bros grandes", "sledgebro", "hermano grande", "bro grande",
                        "hammer bro grande", "giant hammer", "big hammer bro", "sledge hermano") ->
                ObjectSwapRequest("obj_sledgebro_res", density, getFallbackEnemyIds())

            // 🔸 Fire bro con contexto de fuego explícito
            KeywordsLoader.matches(lower, "enemy_firebro") ||
                    lower.containsWord("fire bro", "firebro", "hermano fuego", "bro fuego",
                        "hammer bro fuego", "hammer bros fuego", "hammer bros de fuego", "hammer bro de fuego", "hammer de fuego", "bro llamas") ->
                ObjectSwapRequest("obj_firebro_res", density, getFallbackEnemyIds())

            // 🔸 Ice bro con contexto de hielo explícito
            KeywordsLoader.matches(lower, "enemy_icebro") ||
                    lower.containsWord("ice bro", "icebro", "hermano hielo", "bro hielo",
                        "hammer bro hielo", "hammer bros hielo", "hammer bros de hielo", "hammer bro de hielo", "hammer de hielo", "bro congelado") ->
                ObjectSwapRequest("obj_icebro_res", density, getFallbackEnemyIds())

            // 🔸 Boomerang bro con contexto de boomerang explícito
            KeywordsLoader.matches(lower, "enemy_boomerangbro") ||
                    lower.containsWord("boomerang bro", "boomerangbro", "hermano boomerang", "bro boomerang",
                        "hammer bro boomerang", "hammer bros boomerang", "hammer bros de boomerang", "hammer bro de boomerang", "hammer de boomerang", "bro bumerán") ->
                ObjectSwapRequest("obj_boomerangbro_res", density, getFallbackEnemyIds())

            // 🔸 Hammer bro genérico al final — captura "hammer bros" a secas
            KeywordsLoader.matches(lower, "enemy_hammerbro") ||
                    lower.containsWord("hammer bro", "hammerbro", "hammerbros", "hermano martillo", "bro martillo",
                        "hammer bros", "bros martillo", "hammer brother", "brothers martillo") ->
                ObjectSwapRequest("obj_hammerbro_res", density, getFallbackEnemyIds())

            // 🔸 Podoboo con contexto de lava para diferenciar de firebar/angrysun
            KeywordsLoader.matches(lower, "enemy_podoboo") ||
                    lower.containsWord("bola fuego lava", "bolas de fuego", "podoboo", "salto lava", "lava jump", "fuego saltarín", "lava fuego") ->
                ObjectSwapRequest("obj_podoboo_res", density, getFallbackEnemyIds())

            // 🔸 Angry Sun con contexto de "sol/cielo" para diferenciar de otros de fuego
            KeywordsLoader.matches(lower, "enemy_angrysun") ||
                    lower.containsWord("angry sun", "sol", "soles", "sol enojado", "sol furioso", "sun angry", "sol cielo", "enemigo sol") ->
                ObjectSwapRequest("obj_angrysun_res", density, getFallbackEnemyIds())

            // 🔸 Banzai antes que Bullet Bill (evita conflicto con "bala")
            KeywordsLoader.matches(lower, "enemy_banzai") ||
                    lower.containsWord("bala banzai", "banzai bill", "mega bala", "banzai bullet", "bala gigante", "bill banzai") ->
                ObjectSwapRequest("obj_billbanzai_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "enemy_bulletbill") ||
                    lower.containsWord("bala bill", "bullet bill", "bala teledirigida", "misil bill", "bulletbill", "bala voladora") ->
                ObjectSwapRequest("obj_bullebill_base_res", density, getFallbackEnemyIds())

            else -> null
        }
    }

    // 🔹 Detectar swap request para bloques y artilugios
    private fun detectSwapRequestBlocks(lower: String, density: SwapDensity): ObjectSwapRequest? {
        return when {
            // 🔸 BLOQUES: específicos antes que genérico "block_basic"
            KeywordsLoader.matches(lower, "block_question") ||
                    lower.containsWord("bloque pregunta", "bloques de pregunta", "bloque interrogación", "question block", "? block", "bloque ?", "bloque signo") ->
                ObjectSwapRequest("obj_qblock_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "block_onoff") ||
                    lower.containsWord("bloque on off", "bloques onoff", "bloques on off", "bloque interruptor", "on off block", "switch block", "bloque switch", "bloque activar") ->
                ObjectSwapRequest("obj_onoffblock_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "block_hidden") ||
                    lower.containsWord("bloque oculto", "bloques ocultos", "bloque invisible", "bloques invisibles", "hidden block", "invisible block", "bloque secreto", "bloque fantasma") ->
                ObjectSwapRequest("obj_block_hidden_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "block_rock") ||
                    lower.containsWord("bloque roca", "bloques de roca", "rock block", "piedra bloque", "bloque piedra", "bloques de piedra", "bloque duro", "rocky block") ->
                ObjectSwapRequest("obj_block_rock", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "block_ice") ||
                    lower.containsWord("bloque hielo", "bloques de hielo", "ice block", "bloque congelado", "bloque de hielo", "bloque frío", "frozen block") ->
                ObjectSwapRequest("obj_block_ice", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "block_basic") ||
                    lower.containsWord("bloque básico", "bloques basicos", "bloque normal", "basic block", "bloque estándar", "bloque común") ->
                ObjectSwapRequest("obj_block_res", density, getFallbackEnemyIds())

            // 🔸 PLANTAS PIRANHA: grande antes que normal
            KeywordsLoader.matches(lower, "plant_piranha_big") ||
                    lower.containsWord("planta piranha grande", "plantas piranha grande", "plantas piranha de la grande", "big piranha", "piranha gigante", "planta grande", "piranha big", "piranha enorme") ->
                ObjectSwapRequest("obj_big_pplant_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "plant_piranha") ||
                    lower.containsWord("planta piranha", "plantas piranha", "piranha plant", "planta morder", "planta tubo", "piranha verde", "planta mordedora") ->
                ObjectSwapRequest("obj_pplant_res", density, getFallbackEnemyIds())

            // 🔸 PLATAFORMAS: específicas antes que genérica
            KeywordsLoader.matches(lower, "platform_mushroom") ||
                    lower.containsWord("plataforma hongo", "plataformas hongo", "plataformas decorativas", "mushroom platform", "plataforma seta", "hongo plataforma", "plataforma rebotable") ->
                ObjectSwapRequest("obj_mushroom_platform_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "platform_onoff") ||
                    lower.containsWord("plataforma on off", "plataformas on off", "plataformas onoff", "plataforma interruptor", "on off platform", "switch platform", "plataforma activar") ->
                ObjectSwapRequest("obj_onoffplatform_res", density, getFallbackEnemyIds())

            // 🔸 Spring con contexto de "resorte salto" para diferenciar de platform
            KeywordsLoader.matches(lower, "spring") ||
                    lower.containsWord("resorte salto", "resortes", "trampolin", "trampolines", "spring jump", "muelle rebote", "resorte verde", "jump spring", "resorte plataforma") ->
                ObjectSwapRequest("obj_spring_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "platform_basic") ||
                    lower.containsWord("plataforma básica", "plataformas basicas", "plataforma normal", "basic platform", "plataforma móvil", "plataforma estándar") ->
                ObjectSwapRequest("obj_platform_res", density, getFallbackEnemyIds())

            // 🔸 CAÑONES: rojo antes que genérico
            KeywordsLoader.matches(lower, "cannon_red") ||
                    lower.containsWord("cañón rojo", "cañones rojos", "cañon rojo", "red cannon", "cannon red", "cañón colorado", "cañón fuego") ->
                ObjectSwapRequest("obj_cannon_red_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "cannon") ||
                    lower.containsWord("cañón", "cañon", "cannon", "tubo disparo", "cañón bolas") ->
                ObjectSwapRequest("obj_cannon_res", density, getFallbackEnemyIds())

            // 🔸 MONEDAS: específicas antes que genérica
            KeywordsLoader.matches(lower, "coin_pink") ||
                    lower.containsWord("moneda rosada", "moneda rosa", "monedas rosas", "monedas rosadas", "moneda roja", "monedas rojas", "pink coin", "pink coins", "red coins", "red coin") ->
                ObjectSwapRequest("obj_pink_coin_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "coin_ice") ||
                    lower.containsWord("moneda hielo", "monedas hielo", "monedas de hielo", "moneda congelada", "monedas congeladas", "ice coin", "ice coins", "frozen coin", "frozen coins") ->
                ObjectSwapRequest("obj_icecoin_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "coin") ||
                    lower.containsWord("moneda", "coin", "moneda oro", "gold coin", "moneda normal") ->
                ObjectSwapRequest("obj_coin_res", density, getFallbackEnemyIds())

            // 🔸 HONGOS: 1up antes que genérico
            KeywordsLoader.matches(lower, "mushroom_1up") ||
                    lower.containsWord("hongo 1up", "vida", "vidas", "1 up mushroom", "vida extra", "extra life", "hongo verde", "1up", "hongo vida") ->
                ObjectSwapRequest("obj_1up_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "mushroom") ||
                    lower.containsWord("hongo", "hongos", "mushroom", "seta", "hongo rojo", "super mushroom", "hongo poder") ->
                ObjectSwapRequest("obj_mushroom_res", density, getFallbackEnemyIds())

            // 🔸 NUBES: lakitu antes que platform
            KeywordsLoader.matches(lower, "cloud_lakitu") ||
                    lower.containsWord("nube lakitu", "lakitu cloud", "nube enemiga", "nube spawn", "lakitu nube", "nube lanzadora") ->
                ObjectSwapRequest("obj_nube_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "cloud_platform") ||
                    lower.containsWord("nube plataforma", "nubes de plataforma", "plataformas de nube", "cloud platform", "plataforma nube", "nube rebotable", "bounce cloud") ->
                ObjectSwapRequest("obj_bouncycloud_res", density, getFallbackEnemyIds())

            // 🔸 TUBERÍAS: con contexto para evitar conflicto con plantas
            KeywordsLoader.matches(lower, "pipe") ||
                    lower.containsWord("tubería verde", "tubería roja", "tubería azul", "pipe green", "pipe red", "warp pipe", "tubo transporte", "tubería transporte") ->
                ObjectSwapRequest("obj_pipebase_res", density, getFallbackEnemyIds())

            // 🔸 FIREBAR con contexto de "barra giratoria" para diferenciar de flamethrower
            KeywordsLoader.matches(lower, "firebar") ||
                    lower.containsWord("barra fuego", "barras de fuego", "fire bar", "barras giratorias fuego", "firebar giratorio", "barra llamas", "fireball bar") ->
                ObjectSwapRequest("obj_firebar_res", density, getFallbackEnemyIds())

            // 🔸 Flamethrower con contexto de "lanza continuo/soplete" para diferenciar de firebar
            KeywordsLoader.matches(lower, "flamethrower") ||
                    lower.containsWord("lanza fuego continuo", "flamethrower", "soplete fuego", "sopletes de fuego", "fire launcher", "llama continua", "cañón fuego fijo") ->
                ObjectSwapRequest("obj_soplete_res", density, getFallbackEnemyIds())

            // 🔸 Grinder con contexto de "sierra circular" para diferenciar de skewer
            KeywordsLoader.matches(lower, "grinder") ||
                    lower.containsWord("sierra circular", "sierras", "grinder", "rueda sierra", "circular saw", "sierra giratoria", "grinder metal") ->
                ObjectSwapRequest("obj_grinder_res", density, getFallbackEnemyIds())

            // 🔸 Skewer con contexto de "pinchos rectos/pared" para diferenciar de grinder
            KeywordsLoader.matches(lower, "skewer") ||
                    lower.containsWord("pinchos rectos", "skewer", "pared pinchos", "spike wall", "skewer pared", "pinchos deslizantes") ->
                ObjectSwapRequest("obj_skewer_res", density, getFallbackEnemyIds())

            // 🔸 Lava Lift con contexto de "plataforma lava" para diferenciar de podoboo
            KeywordsLoader.matches(lower, "lava_lift") ||
                    lower.containsWord("plataforma lava", "lava lift", "lift lava", "plataforma magma", "lava plataforma móvil", "magma lift") ->
                ObjectSwapRequest("obj_lava_lift_res", density, getFallbackEnemyIds())

            // 🔸 Star con contexto de "estrella poder/invencible" para diferenciar de angrysun
            KeywordsLoader.matches(lower, "star") ||
                    lower.containsWord("estrella poder", "estrellas", "star power", "estrella invencible", "super star", "estrella mario", "power star") ->
                ObjectSwapRequest("obj_star_res", density, getFallbackEnemyIds())

            // 🔸 RESTO DE OBJETOS SIN CONFLICTOS MAYORES (orden original mantenido con containsWord de refuerzo)
            KeywordsLoader.matches(lower, "flower_fire") ||
                    lower.containsWord("flor fuego", "flores de fuego", "fire flower", "flor llama", "flor roja poder") ->
                ObjectSwapRequest("obj_fireflower_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "bumper") ||
                    lower.containsWord("trampolin nube", "trampolines nube", "trampolines de nube", "trampoline cloud", "cloud trampolines") ->
                ObjectSwapRequest("obj_bumper_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "noteblock") ->
                ObjectSwapRequest("obj_noteblock_res", density, getFallbackEnemyIds())
            KeywordsLoader.matches(lower, "musicblock") ->
                ObjectSwapRequest("obj_musicblock_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "chomp") ||
                    lower.containsWord("chomp cadena", "chomps cadena", "chain chomp", "perro cadena", "chomp bola") ->
                ObjectSwapRequest("obj_chomp_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "bridge") ||
                    lower.containsWord("puente madera", "puentes de madera", "bridge", "puente destruíble", "wooden bridge") ->
                ObjectSwapRequest("obj_puente_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "egg") ||
                    lower.containsWord("huevo yoshi", "yoshi", "yoshis", "yoshi egg", "huevo dinosuario", "egg yoshi") ->
                ObjectSwapRequest("obj_egg_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "key") ||
                    lower.containsWord("llave nivel", "llaves", "key level", "llave dorada", "golden key", "llave puerta") ->
                ObjectSwapRequest("obj_key_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "checkpoint") ||
                    lower.containsWord("punto control", "checkpoint", "checkpoints", "bandera nivel", "flag pole", "checkpoint nivel") ->
                ObjectSwapRequest("obj_checkpoint_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "door") ||
                    lower.containsWord("puerta", "puertas", "door", "doors") ->
                ObjectSwapRequest("obj_door_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "arrow") ||
                    lower.containsWord("flecha dirección", "arrow sign", "señal flecha", "direction arrow") ->
                ObjectSwapRequest("obj_arrow_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "claw") ||
                    lower.containsWord("garra enemigo", "garras", "claw enemy", "mano garra", "claw boss") ->
                ObjectSwapRequest("obj_claw_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "pow") ||
                    lower.containsWord("pow bloque", "bloques pow", "pow block", "bloque pow", "explosión pow") ->
                ObjectSwapRequest("obj_pow_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "pswitch") ||
                    lower.containsWord("p switch", "interruptor p", "bloques p", "pswitch azul", "p switch block") ->
                ObjectSwapRequest("obj_pswitch_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "rails") ||
                    lower.containsWord("rieles", "rails", "rail") ->
                ObjectSwapRequest("obj_rails_res", density, getFallbackEnemyIds())

            // 🔸 Whirlpool con contexto de "agua/torbellino mar" para evitar falsos positivos
            KeywordsLoader.matches(lower, "whirlpool") ||
                    lower.containsWord("torbellino agua", "whirlpool mar", "remolino océano", "water whirlpool", "torbellino submarino") ->
                ObjectSwapRequest("obj_torbellino_res", density, getFallbackEnemyIds())

            KeywordsLoader.matches(lower, "icicle") ||
                    lower.containsWord("carámbano hielo", "icicle", "punta hielo", "stalactite hielo", "ice spike") ->
                ObjectSwapRequest("obj_icicle_res", density, getFallbackEnemyIds())

            else -> null
        }
    }

    // 🔹 Función principal que combina todos los detectores de swap
    private fun detectSwapRequest(lower: String): ObjectSwapRequest? {
        val density = detectSwapDensity(lower)
        return detectSwapRequestEnemiesBasic(lower, density)
            ?: detectSwapRequestEnemiesSpecial(lower, density)
            ?: detectSwapRequestBlocks(lower, density)
    }

    private fun detectFixedCount(lower: String): Int? {
        // Ignorar números que parecen referirse a tamaño o estilo, no a cantidad
        val ignorePatterns = listOf(
            Regex("nivel\\s*\\d+"),
            Regex("gamestyle\\s*\\d+"),
            Regex("estilo\\s*\\d+"),
            Regex("tamaño\\s*\\d+"),
            Regex("\\d+\\s*x\\s*\\d+")
        )
        var cleaned = lower
        ignorePatterns.forEach { cleaned = it.replace(cleaned, "") }

        val regex = Regex("(\\d+)")
        val match = regex.find(cleaned) ?: return null
        val number = match.groupValues[1].toIntOrNull() ?: return null
        if (number < 1) return null
        return number
    }

    // Helper: lista de fallbacks para enemigos (reutilizable)
    private fun getFallbackEnemyIds(): List<String> {
        return listOf(
            // Enemigos fuertes primero (más temáticos para bowser)
            "obj_boomboom_res", "obj_boomboom_b_res",
            "obj_bowserjr_res", "obj_magikoopa_res",
            "obj_hammerbro_res", "obj_sledgebro_res",
            "obj_boomerangbro_res", "obj_firebro_res",
            "obj_thwomp_res", "obj_thwomp_b_res",
            "obj_charginchuck_res", "obj_lakitu_res",
            // Enemigos comunes como último recurso
            "obj_koopa_res", "obj_koopa_red_res",
            "obj_goomba_res", "obj_spiny_res",
            "obj_drybones_res", "obj_bobomb_res",
            "obj_boo_res", "obj_podoboo_res",
            "obj_ninji_res", "obj_mechakoopa_res",
            // otros
            "obj_icicle_res", "obj_torbellino_res", "obj_rails_res", "obj_pswitch_res", "obj_pow_res",
            "obj_claw_res", "obj_arrow_res", "obj_checkpoint_res", "obj_door_res", "obj_key_res", "obj_egg_res",
            "obj_puente_res", "obj_chomp_res", "obj_musicblock_res", "obj_bumper_res", "obj_fireflower_res",
            "obj_star_res", "obj_lava_lift_res", "obj_skewer_res", "obj_grinder_res", "obj_soplete_res",
            "obj_firebar_res", "obj_pipebase_res", "obj_bouncycloud_res", "obj_nube_res", "obj_mushroom_res",
            "obj_1up_res", "obj_coin_res", "obj_icecoin_res", "obj_pink_coin_res", "obj_cannon_res",
            "obj_cannon_red_res", "obj_platform_res", "obj_spring_res", "obj_onoffplatform_res",
            "obj_mushroom_platform_res", "obj_pplant_res", "obj_big_pplant_res", "obj_block_res",
            "obj_block_ice", "obj_block_rock", "obj_block_hidden_res", "obj_onoffblock_res", "obj_qblock_res",
            "obj_bullebill_base_res", "obj_billbanzai_res", "obj_angrysun_res", "obj_icebro_res",
            "obj_bowser_res", "obj_beachkoopa_res", "obj_cooligan_res", "obj_grrrol_res", "obj_pokey_res",
            "obj_waddlewing_res", "obj_spike_res", "obj_rocky_res", "obj_monty_res", "obj_floruga_res",
            "obj_fishbone_res", "obj_cheepcheep_res", "obj_blooper_res", "obj_bonybeetle_res",
            "obj_buzzybeetle_res", "obj_galoomba_res", "obj_goombrat_res"
        )
    }

    private fun getMaxCountForObject(targetId: String): Int {
        return when (targetId) {
            // Jefes — muy pocos
            "obj_bowser_res"      -> 3
            "obj_bowserjr_res"    -> 3
            "obj_boomboom_res"    -> 5
            "obj_angrysun_res" -> 1
            "obj_checkpoint_res"   -> 1
            "obj_pink_coin_res"   -> 17
            "obj_door_res"  -> 6
            // Todo lo demás — límite generoso
            else -> 100
        }
    }

    private fun isBigObject(targetId: String): Boolean {
        return targetId in setOf(
            "obj_bowser_res",
            "obj_boomboom_res",
            "obj_angrysun_res",
            "obj_checkpoint_res",
            "obj_thwomp_res",
            "obj_goomba_b_res",
            "obj_chomp_b_res",
            "obj_goombrat_b_res",
            "obj_koopa_b_res",
            "obj_torpedolauncher_res",
            "obj_koopa_red_b_res",
            "obj_bonybeetle_b_res",
            "obj_charginchuck_res",
            "obj_grrrol_new_res",
            "obj_clown_res",
            "obj_podoboo_b_res",
            "obj_buzzybeetle_b_res",
            "obj_sledgebro_res",
            "obj_pipebase_res",
            "plant_piranha_big"
        )
    }

    private fun isBigObject4x4(targetId: String): Boolean {
        return targetId in setOf(
            "obj_billbanzai_res",
            "obj_skewer_res",
            "obj_grrrol_b_res"
        )
    }

    private fun stripSizeWordsNearObjects(lower: String): String {
        val sizeModifiers = listOf(
            // Español
            "grande", "grandes", "gigante", "gigantes", "enorme", "enormes",
            "pequeño", "pequeña", "pequeños", "pequeñas", "chico", "chica", "chicos", "chicas",
            "gordo", "gorda", "gordos", "gordas", "largo", "larga", "largos", "largas",
            // Inglés
            "big", "large", "giant", "giants", "huge", "enormous", "massive", "colossal",
            "small", "tiny", "tinies", "mini", "minis", "little", "petite",
            "fat", "thick", "wide", "broad", "long", "lengthy", "extended",
            // Ruso
            "большой", "большая", "большие", "огромный", "огромная", "огромные",
            "маленький", "маленькая", "маленькие", "крошечный", "крошечная", "крошечные",
            "толстый", "толстая", "толстые", "длинный", "длинная", "длинные",
            // Chino
            "大", "大的", "巨大", "巨大的", "小", "小的", "微小", "微小的", "迷你",
            "胖", "胖的", "肥", "肥的", "长", "长的", "很长",
            // Árabe
            "كبير", "كبيرة", "كبار", "ضخم", "ضخمة", "ضخام",
            "صغير", "صغيرة", "صغار", "صغير جداً", "صغيرة جداً",
            "سمين", "سمينة", "سمان", "طويل", "طويلة", "طوال"
        )

        val objectWords = listOf(
            // Español (base - incluye palabras compartidas con portugués)
            "planta", "plantas", "piranha", "piranhas", "bowser", "goomba", "koopa", "koopas",
            "tortuga", "tortugas", "bala", "balas", "hammer", "hammers", "martillo", "martillos", "bro", "bros",
            "hongo", "hongos", "estrella", "estrellas", "moneda", "monedas",
            "bloque", "bloques", "tuber", "tubers", "pipe", "pipes", "cannon", "cannons",
            "bomba", "bombas", "fantasma", "fantasmas", "boo", "boos", "thwomp", "thwomps",
            "chomp", "chomps", "lakitu", "lakitus", "sol", "soles", "checkpoint", "checkpoints",
            "llave", "llaves", "puerta", "puertas", "huevo", "huevos", "sierra", "sierras",
            "grinder", "grinders", "skewer", "skewers", "firebar", "firebars",
            "soplete", "sopletes", "resorte", "resortes", "plataforma", "plataformas",
            "nube", "nubes", "flor", "flores", "enemigo", "enemigos", "spiny", "spinys",
            "buzzy", "buzzies", "drybones", "dry bones", "blooper", "bloopers",
            "bobomb", "bobombs", "cheep", "cheeps", "fishbone", "fishbones",
            "floruga", "florugas", "monty", "montys", "ninji", "ninjis", "rocky", "rockys",
            "spike", "spikes", "waddlewing", "waddlewings", "mechakoopa", "mechakoopas",
            "pokey", "pokeys", "grrrol", "grrrols", "cooligan", "cooligans",
            "beachkoopa", "beachkoopas", "magikoopa", "magikoopas", "sledge", "sledges",
            "firebro", "firebros", "icebro", "icebros", "boomerang", "boomerangs",
            "hammerbro", "hammerbros", "podoboo", "podobooes", "banzai", "banzais",
            "billboard", "billboards", "angrysun", "angrysuns", "boomboom", "boombooms",
            // Inglés
            "plant", "plants", "piranha plant", "piranha plants", "turtle", "turtles",
            "bullet", "bullets", "hammer", "hammers", "mushroom", "mushrooms",
            "star", "stars", "coin", "coins", "block", "blocks", "cannon", "cannons",
            "bomb", "bombs", "ghost", "ghosts", "sun", "suns", "key", "keys",
            "door", "doors", "egg", "eggs", "saw", "saws", "flamethrower", "flamethrowers",
            "spring", "springs", "platform", "platforms", "cloud", "clouds",
            "flower", "flowers", "enemy", "enemies",
            // Portugués (solo palabras únicas no compartidas)
            "cogumelo", "cogumelos", "estrela", "estrelas", "moeda", "moedas",
            "bloco", "blocos", "canhao", "canhoes", "ovo", "ovos", "serra", "serras",
            "mola", "molas", "nuvem", "nuvens", "inimigo", "inimigos", "porta", "portas",
            "chave", "chaves",
            // Ruso
            "растение", "растения", "пиранья", "пираньи", "черепаха", "черепахи",
            "пуля", "пули", "молот", "молоты", "гриб", "грибы", "звезда", "звезды",
            "монета", "монеты", "блок", "блоки", "труба", "трубы", "пушка", "пушки",
            "бомба", "бомбы", "призрак", "призраки", "яйцо", "яйца", "пила", "пилы",
            "пружина", "пружины", "облако", "облака", "цветок", "цветы", "враг", "враги",
            "дверь", "двери", "ключ", "ключи",
            // Chino
            "植物", "植物们", "食人花", "食人花们", "乌龟", "乌龟们", "子弹", "子弹们",
            "锤子", "锤子们", "蘑菇", "蘑菇们", "星星", "星星们", "金币", "金币们",
            "方块", "方块们", "管道", "管道们", "大炮", "大炮们", "炸弹", "炸弹们",
            "幽灵", "幽灵们", "蛋", "蛋们", "锯", "锯们", "弹簧", "弹簧们",
            "平台", "平台们", "云", "云们", "花", "花们", "敌人", "敌人们",
            "门", "门们", "钥匙", "钥匙们", "检查点", "检查点们",
            // Árabe
            "نبات", "نباتات", "بيرانا", "بيراناس", "سلحفاة", "سلاحف", "رصاصة", "رصاص",
            "مطرقة", "مطارق", "فطر", "فطريات", "نجمة", "نجوم", "عملة", "عملات",
            "كتلة", "كتل", "أنبوب", "أنابيب", "مدفع", "مدافع", "قنبلة", "قنابل",
            "شبح", "أشباح", "بيضة", "بيض", "منشار", "مناشير", "نابض", "نوابض",
            "منصة", "منصات", "سحابة", "سحب", "زهرة", "أزهار", "عدو", "أعداء",
            "باب", "أبواب", "مفتاح", "مفاتيح", "نقطة تفتيش", "نقاط تفتيش"
        )

        val tokens = lower.split(Regex("\\s+")).toMutableList()

        for (i in tokens.indices) {
            val token = tokens[i]
            if (token !in sizeModifiers) continue

            // Verificar ventana de 3 palabras antes y después
            val windowStart = maxOf(0, i - 3)
            val windowEnd = minOf(tokens.size - 1, i + 3)
            val nearObject = (windowStart..windowEnd)
                .filter { it != i }
                .any { j -> objectWords.any { obj -> tokens[j].contains(obj) } }

            if (nearObject) tokens[i] = ""
        }

        return tokens.filter { it.isNotBlank() }.joinToString(" ")
    }

    private fun hasSpaceFor2x2(
        xx: Int,
        yy: Int,
        occupiedPositions: Set<Pair<Int,Int>>,
        selfIdx: Int,
        s4Array: org.json.JSONArray
    ): Boolean {
        // Las 4 celdas que ocupa un objeto 2x2 (cada celda es 16px)
        val cellsNeeded = listOf(
            Pair(xx - 16, yy - 16),
            Pair(xx,      yy - 16),
            Pair(xx - 16, yy),
            Pair(xx + 16, yy - 16),
            Pair(xx - 16, yy + 16),
            Pair(xx + 16, yy),
            Pair(xx,      yy + 16),
            Pair(xx + 16, yy + 16)
        )

        // Obtener posición del objeto que vamos a reemplazar para excluirlo del chequeo
        val selfObj = s4Array.getJSONObject(selfIdx)
        val selfPos = Pair(selfObj.optInt("xx", 0), selfObj.optInt("yy", 0))

        return cellsNeeded.none { cell ->
            cell != selfPos && occupiedPositions.contains(cell)
        }
    }

    private fun hasSpaceFor4x4(
        xx: Int,
        yy: Int,
        occupiedPositions: Set<Pair<Int,Int>>,
        selfIdx: Int,
        s4Array: org.json.JSONArray
    ): Boolean {
        // Las 16 celdas adyacentes alrededor del centro (excluyendo la celda central)
        val cellsNeeded = mutableListOf<Pair<Int,Int>>()
        for (dx in -1..3) {
            for (dy in -1..3) {
                if (dx == 0 && dy == 0) continue
                cellsNeeded.add(Pair(xx + dx * 16, yy + dy * 16))
            }
        }
        val selfObj = s4Array.getJSONObject(selfIdx)
        val selfPos = Pair(selfObj.optInt("xx", 0), selfObj.optInt("yy", 0))
        return cellsNeeded.none { cell ->
            cell != selfPos && occupiedPositions.contains(cell)
        }
    }

    // ════════════════════════════════════════════════════════════════════
// FALLBACK NAME GENERATOR
// ════════════════════════════════════════════════════════════════════
    private fun buildFallbackName(gametheme: String): String {
        val rnd = java.util.Random()
        fun <T> pick(list: List<T>): T = list[rnd.nextInt(list.size)]
        val adj  = pick(LocalAiService.ADJETIVOS)
        val sust = pick(LocalAiService.SUSTANTIVOS)
        val pref = pick(LocalAiService.PREFIJOS)
        val name = when (rnd.nextInt(3)) {
            0    -> "$pref $sust $adj"
            1    -> "el $adj $sust"
            else -> "$sust $adj del $gametheme"
        }
// Limpiar tildes y caracteres no permitidos
        return name.lowercase()
            .replace('á','a').replace('é','e').replace('í','i')
            .replace('ó','o').replace('ú','u').replace('ñ','n')
            .replace(Regex("[^a-z0-9 _\\-]"), "")
            .replace(Regex(" {2,}"), " ").trim()
            .take(46)
    }

// ════════════════════════════════════════════════════════════════════
// EXTENSIONES DE STRING PARA COMPARACIÓN
// ════════════════════════════════════════════════════════════════════

    // Extensión para simplificar las comparaciones múltiples
// Busca subcadenas normalmente (para frases largas)
    private fun String.containsAny(vararg keywords: String): Boolean =
        keywords.any { this.contains(it) }

    // Busca palabras EXACTAS (para abreviaturas como smb, smb3, smw, nsmbu)
    private fun String.containsWord(vararg words: String): Boolean =
        words.any { word ->
            val pattern = "(^|\\s|[^a-z0-9])${Regex.escape(word)}($|\\s|[^a-z0-9])"
            Regex(pattern).containsMatchIn(this)
        }

    // ════════════════════════════════════════════════════════════════════
// POST-PROCESADO DE OBJETOS
// Llamado por los generadores DESPUÉS de ensamblar el nivel,
// antes de guardar. Reemplaza IDs según objectSwaps.
// ════════════════════════════════════════════════════════════════════
    fun applyObjectSwaps(
        s4Array: org.json.JSONArray,
        swapRequest: ObjectSwapRequest?,
        levelSize: TraditionalLevelGenerator.LevelSize,
        s5Array: org.json.JSONArray? = null
    ): Int {
        if (swapRequest == null) return 0
        // Definir cuántos objetos colocar según densidad y tamaño del nivel
        val maxByObject = getMaxCountForObject(swapRequest.targetId)

        val targetCount = if (swapRequest.fixedCount != null) {
            swapRequest.fixedCount.coerceAtMost(maxByObject)
        } else {
            when (swapRequest.density) {
                SwapDensity.POCOS -> when (levelSize) {
                    TraditionalLevelGenerator.LevelSize.SMALL  -> 11
                    TraditionalLevelGenerator.LevelSize.MEDIUM -> 22
                    TraditionalLevelGenerator.LevelSize.LARGE  -> 33
                }
                SwapDensity.REGULAR -> when (levelSize) {
                    TraditionalLevelGenerator.LevelSize.SMALL  -> 17
                    TraditionalLevelGenerator.LevelSize.MEDIUM -> 33
                    TraditionalLevelGenerator.LevelSize.LARGE  -> 50
                }
                SwapDensity.MUCHOS -> when (levelSize) {
                    TraditionalLevelGenerator.LevelSize.SMALL  -> 33
                    TraditionalLevelGenerator.LevelSize.MEDIUM -> 66
                    TraditionalLevelGenerator.LevelSize.LARGE  -> 99
                }
            }.coerceAtMost(maxByObject)
        }

        // Buscar objetos fuente candidatos — primero fallbacks, luego cualquier enemigo
        val candidateIds = buildList {
            addAll(swapRequest.fallbackIds)
            // Objetos enemigos genéricos como último recurso
            addAll(listOf(
                // Enemigos básicos
                "obj_goomba_res", "obj_koopa_res", "obj_koopa_red_res",
                "obj_spiny_res", "obj_buzzybeetle_res", "obj_drybones_res",
                "obj_lakitu_res", "obj_blooper_res", "obj_bobomb_res",
                "obj_bobomb_ready_res", "obj_charginchuck_res", "obj_magikoopa_res",
                "obj_hammerbro_res", "obj_boomerangbro_res", "obj_firebro_res",
                "obj_icebro_res", "obj_sledgebro_res",
                // Enemigos voladores / especiales
                "obj_boo_res", "obj_boomboom_res", "obj_boomboom_b_res",
                "obj_angrysun_res", "obj_thwomp_res", "obj_thwomp_b_res",
                "obj_podoboo_res", "obj_podoboo_b_res",
                "obj_cheepcheep_res", "obj_cheepcheep2_res",
                "obj_fishbone_res", "obj_floruga_res", "obj_galoomba_res",
                "obj_goombrat_res", "obj_bonybeetle_res", "obj_bonybeetle_b_res",
                "obj_monty_res", "obj_ninji_res", "obj_rocky_res",
                "obj_spike_res", "obj_waddlewing_res", "obj_mechakoopa_res",
                "obj_pokey_res", "obj_grrrol_res", "obj_grrrol_b_res",
                "obj_cooligan_res", "obj_beachkoopa_res", "obj_beachkoopa_red_res",
                "obj_billbanzai_res", "obj_billbanzai_red_res",
                "obj_bullebill_base_res", "obj_bullebill_base_red_res",
                "obj_cannon_res", "obj_cannon_red_res",
                // Bloques y artilugios comunes
                "obj_block_res", "obj_qblock_res", "obj_pipebase_res",
                "obj_pplant_res", "obj_coin_res", "obj_bumper_res",
                "obj_noteblock_res", "obj_musicblock_res",
                "obj_onoffblock_res", "obj_spring_res",
                "obj_grinder_res", "obj_skewer_res",
                "obj_firebar_res", "obj_chomp_res", "obj_chomp_b_res",
                "obj_lava_lift_res", "obj_fast_lava_lift_res",
                "obj_bouncycloud_res", "obj_platform_res",
                "obj_mushroom_platform_res", "obj_puente_res",
                "obj_onoffplatform_res", "obj_onoffplatform_blue_res", "obj_door_res"
            ))
        }.distinct()

        // Recopilar índices de objetos fuente disponibles en el S4
        val isPipeTarget = swapRequest.targetId.contains("pipe", ignoreCase = true) ||
                swapRequest.targetId.contains("tuberia", ignoreCase = true) ||
                swapRequest.targetId.contains("pipebase", ignoreCase = true)

        val workArray = if (isPipeTarget && s5Array != null) s5Array else s4Array

        val sourceIndices = mutableListOf<Int>()
        for (i in 0 until workArray.length()) {
            val id = workArray.getJSONObject(i).optString("ID", "")
            if (id in candidateIds || (isPipeTarget && id.isEmpty())) sourceIndices.add(i)
        }

        if (sourceIndices.isEmpty()) {
            Log.w(TAG, "⚠️ No hay objetos fuente para swap, omitiendo")
            return 0
        }

        val needsBigSpace = isBigObject(swapRequest.targetId)
        val needsHugeSpace = isBigObject4x4(swapRequest.targetId)
        val rnd = java.util.Random()
        val validIndices = if (needsBigSpace || needsHugeSpace) {
            val occupiedPositions = mutableSetOf<Pair<Int,Int>>()
            for (i in 0 until workArray.length()) {
                val obj = workArray.getJSONObject(i)
                occupiedPositions.add(Pair(obj.optInt("xx", 0), obj.optInt("yy", 0)))
            }
            sourceIndices.filter { idx ->
                val obj = workArray.getJSONObject(idx)
                val xx = obj.optInt("xx", 0)
                val yy = obj.optInt("yy", 0)
                if (needsHugeSpace)
                    hasSpaceFor4x4(xx, yy, occupiedPositions, idx, workArray)
                else
                    hasSpaceFor2x2(xx, yy, occupiedPositions, idx, workArray)
            }
        } else {
            sourceIndices
        }
        if (validIndices.isEmpty()) {
            Log.w(TAG, "⚠️ No hay posiciones con espacio ${if (needsHugeSpace) "4x4" else "2x2"} para ${swapRequest.targetId}, omitiendo")
            return 0
        }

        val toReplace = if (validIndices.size <= targetCount) {
            validIndices.toMutableList()
        } else {
            validIndices.shuffled(rnd).take(targetCount).toMutableList()
        }

        val truePointers = listOf("air", "fire", "claw", "energy")
        val numericFlags = listOf("pinkcoin", "rock", "can_complement", "sierra", "bumper", "ice")

        var count = 0
        for (idx in toReplace) {
            val obj = workArray.getJSONObject(idx)
            val xx = obj.optInt("xx", 0)
            val yy = obj.optInt("yy", 0)

            val keys = obj.keys().asSequence().toList()
            keys.forEach { obj.remove(it) }

            if (isPipeTarget) {
                // Estructura S5 para tuberías
                obj.put("xx",       xx)
                obj.put("yy",       yy)
                obj.put("sz",       0)
                obj.put("clr",      0)
                obj.put("sclx",     1.0)
                obj.put("t_rot",    0.0)
                obj.put("t_y_pos",  yy)
                obj.put("wrp",      0)
                obj.put("t_s_sclx", 1.0)
                obj.put("msk",      0)
                obj.put("xscl",     1.0)
                obj.put("t_yscl",   1.0)
                obj.put("rot",      0)
                obj.put("t_sz",     0)
                obj.put("t_clr",    0)
                obj.put("t_x_pos",  xx + 32)
                obj.put("yscl",     1.0)
                obj.put("dir",      0)
                obj.put("t_xscl",   1.0)
                obj.put("t_dir",    0)
            } else {
                // Estructura S4 para enemigos y objetos normales
                truePointers.forEach { obj.put(it, 0) }
                numericFlags.forEach { obj.put(it, 0) }

                obj.put("xx",        xx)
                obj.put("yy",        yy)
                obj.put("ID",        swapRequest.targetId)
                obj.put("key",       0)
                obj.put("sprout",    0)
                obj.put("wings",     0)
                obj.put("w_mode",    0)
                obj.put("rot",       0)
                obj.put("parachute", 0)
                obj.put("progress",  0)
                obj.put("inup",      0)
                obj.put("dir",       0)
                obj.put("sz",        0)
                obj.put("i",         0)
                obj.put("clr",       0)
                obj.put("dph",       0)
                obj.put("scl",       1.0)
                obj.put("wth",       0.0)
                obj.put("hht",       0.0)

                when (swapRequest.targetId) {
                    "obj_thwomp_res",
                    "obj_thwomp_b_res" -> obj.put("dir", 1)
                }
            }

            count++
        }

        Log.i(TAG, "🔄 Object swaps: $count ${swapRequest.targetId} colocados " +
                "(densidad=${swapRequest.density}, objetivo=$targetCount, disponibles=${sourceIndices.size})")
        return count
    }
}