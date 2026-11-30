package com.destructor_0_0.memewe

import org.json.JSONObject

// ✅ Definición de S4Object
data class S4Object(
    val id: String,
    val xx: Int,
    val yy: Int,
    val sprout: Int,
    val attributes: JSONObject = JSONObject()
)

// ✅ Definición de AiThemeConfig con la función faltante
data class AiThemeConfig(
    val levelName: String = "Nivel Mix",
    val gamestyle: Int = 3,
    val gametheme: String = "sky",
    val nightmode: Int = 0,
    val timer: Int = 300,
    val label1: Int = 0,
    val label2: Int = 7,
    val connectionObjects: List<S4Object> = emptyList()
) {
    // 🚩 ESTA ES LA FUNCIÓN QUE FALTA:
    fun toS1Config(): S1Config {
        return S1Config(
            gamestyle = gamestyle,
            gametheme = gametheme,
            timer = timer,
            nightmode = nightmode,
            label1 = label1,
            label2 = label2
        )
    }
}

data class S1Config(
    val gamestyle: Int = 3,
    val gametheme: String = "sky",
    val timer: Int = 300,
    val nightmode: Int = 0,
    val autoscroll: Int = 0,
    val label1: Int = 0,
    val label2: Int = 7
)