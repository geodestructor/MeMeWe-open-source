package com.destructor_0_0.memewe

import android.util.Base64
import java.nio.charset.StandardCharsets
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object SWEGenerator {
    private val KEY: String get() {
        val a = "2559F3"
        val b = "5097-"
        val c = "2021"
        return a + b + c
    }

    /**
     * Toma el JSON, lo convierte a Base64 y le añade la firma HMAC-SHA1 requerida por el juego.
     */
    fun signLevel(minifiedJson: String): String {
        // 1. Convertir JSON a Base64 (Sin saltos de línea)
        val data = minifiedJson.toByteArray(StandardCharsets.UTF_8)
        val base64Data = Base64.encodeToString(data, Base64.NO_WRAP)

        // 2. Configurar HMAC-SHA1
        val mac = Mac.getInstance("HmacSHA1")
        val secretKey = SecretKeySpec(KEY.toByteArray(StandardCharsets.UTF_8), "HmacSHA1")
        mac.init(secretKey)

        // 3. Calcular Hash sobre la cadena Base64
        val hashBytes = mac.doFinal(base64Data.toByteArray(StandardCharsets.UTF_8))

        // 4. Convertir Hash a Hexadecimal minúscula
        val hexString = hashBytes.joinToString("") { byte ->
            "%02x".format(byte)
        }

        // 5. El formato final es Base64 + FirmaHex
        return base64Data + hexString
    }
}