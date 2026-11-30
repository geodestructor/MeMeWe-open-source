package com.destructor_0_0.memewe

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Spinner
import androidx.fragment.app.Fragment

class SettingsFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_settings, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val prefs = requireContext().getSharedPreferences("MEMEWE_Prefs", Context.MODE_PRIVATE)
        val spinner = view.findViewById<Spinner>(R.id.spinnerLanguage)

        val languages = listOf(
            "Español", "English", "Português",
            "Русский", "中文", "العربية"
        )
        val langCodes = listOf("es", "en", "pt", "ru", "zh", "ar")

        val adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            languages
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.adapter = adapter

        // Cargar idioma guardado
        val savedLang = prefs.getString("language", "es")
        val savedIndex = langCodes.indexOf(savedLang).coerceAtLeast(0)
        spinner.setSelection(savedIndex)

        spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>, v: View?, pos: Int, id: Long
            ) {
                val selectedCode = langCodes[pos]
                val previousLang = prefs.getString("language", "es")
                if (selectedCode == previousLang) return  // evita bucle al cargar

                prefs.edit().putString("language", selectedCode).apply()

                // Aplicar locale y recrear la Activity al instante
                LocaleHelper.applyLocale(requireContext(), selectedCode)
                requireActivity().recreate()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>) {}
        }
    }

    override fun onAttach(context: Context) {
        val lang = context.getSharedPreferences("MEMEWE_Prefs", Context.MODE_PRIVATE)
            .getString("language", "es") ?: "es"
        super.onAttach(LocaleHelper.applyLocale(context, lang))
    }

}