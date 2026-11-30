package com.destructor_0_0.memewe

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

class MainFragment : Fragment() {

    private lateinit var etUser: EditText
    private lateinit var btnSizeSmall: TextView
    private lateinit var btnSizeMedium: TextView
    private lateinit var btnSizeLarge: TextView
    private var selectedLevelSize = TraditionalLevelGenerator.LevelSize.SMALL
    private var isProcessing = false

    private val downloadLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val fileName = result.data?.getStringExtra("SAVED_FILE_NAME")
        if (result.resultCode == android.app.Activity.RESULT_OK && fileName != null) {
            showSavedMessage(fileName)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_main, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val prefs = requireContext().getSharedPreferences("MEMEWE_Prefs", Context.MODE_PRIVATE)

        etUser = view.findViewById(R.id.etUser)
        etUser.setText(prefs.getString("username", "Player"))

        btnSizeSmall  = view.findViewById(R.id.btnSizeSmall)
        btnSizeMedium = view.findViewById(R.id.btnSizeMedium)
        btnSizeLarge  = view.findViewById(R.id.btnSizeLarge)

        setupSizeSelector()
        setupButtons(view, prefs)

        view.viewTreeObserver.addOnGlobalLayoutListener {
            val rect = android.graphics.Rect()
            view.getWindowVisibleDisplayFrame(rect)
            val screenHeight = view.rootView.height
            val keypadHeight = screenHeight - rect.bottom
            val isKeyboardVisible = keypadHeight > screenHeight * 0.15
            if (!isKeyboardVisible && etUser.hasFocus()) {
                prefs.edit().putString("username", etUser.text.toString()).apply()
                etUser.clearFocus()
            }
        }
    }

    override fun onAttach(context: Context) {
        val lang = context.getSharedPreferences("MEMEWE_Prefs", Context.MODE_PRIVATE)
            .getString("language", "es") ?: "es"
        super.onAttach(LocaleHelper.applyLocale(context, lang))
    }

    private fun runOnce(action: () -> Unit) {
        if (isProcessing) {
            Toast.makeText(requireContext(), "⏳ Espera, ya hay una operación en curso...", Toast.LENGTH_SHORT).show()
            return
        }
        isProcessing = true
        setButtonsEnabled(false)
        action()
    }

    fun onProcessingFinished() {
        isProcessing = false
        setButtonsEnabled(true)
    }

    private fun setButtonsEnabled(enabled: Boolean) {
        listOf(
            R.id.btnTraditional, R.id.btnCustom, R.id.btnLevel1_1,
            R.id.btnKaizo, R.id.btnSave,
            R.id.btnSizeSmall, R.id.btnSizeMedium, R.id.btnSizeLarge
        ).forEach { id -> view?.findViewById<View>(id)?.isEnabled = enabled }
    }

    fun showButtonLoading(buttonId: Int) {
        val progressId = when (buttonId) {
            R.id.btnLevel1_1    -> R.id.progressLevel1_1
            R.id.btnTraditional -> R.id.progressTraditional
            R.id.btnKaizo       -> R.id.progressKaizo
            R.id.btnCustom      -> R.id.progressCustom
            else                -> return
        }
        view?.findViewById<android.widget.ProgressBar>(progressId)?.visibility = View.VISIBLE
    }

    fun hideButtonLoading(buttonId: Int) {
        val progressId = when (buttonId) {
            R.id.btnLevel1_1    -> R.id.progressLevel1_1
            R.id.btnTraditional -> R.id.progressTraditional
            R.id.btnKaizo       -> R.id.progressKaizo
            R.id.btnCustom      -> R.id.progressCustom
            else                -> return
        }
        view?.findViewById<android.widget.ProgressBar>(progressId)?.visibility = View.GONE
    }

    private fun setupSizeSelector() {
        updateSizeSelection(TraditionalLevelGenerator.LevelSize.SMALL)
        btnSizeSmall.setOnClickListener  { updateSizeSelection(TraditionalLevelGenerator.LevelSize.SMALL)  }
        btnSizeMedium.setOnClickListener { updateSizeSelection(TraditionalLevelGenerator.LevelSize.MEDIUM) }
        btnSizeLarge.setOnClickListener  { updateSizeSelection(TraditionalLevelGenerator.LevelSize.LARGE)  }
    }

    private fun updateSizeSelection(size: TraditionalLevelGenerator.LevelSize) {
        selectedLevelSize = size
        val activeDrawable   = R.drawable.bg_size_option_selected
        val inactiveDrawable = R.drawable.bg_size_option_unselected
        val activeColor      = android.graphics.Color.parseColor("#000000")
        val inactiveColor    = android.graphics.Color.parseColor("#888888")
        listOf(
            btnSizeSmall  to TraditionalLevelGenerator.LevelSize.SMALL,
            btnSizeMedium to TraditionalLevelGenerator.LevelSize.MEDIUM,
            btnSizeLarge  to TraditionalLevelGenerator.LevelSize.LARGE
        ).forEach { (btn, btnSize) ->
            val isSelected = btnSize == size
            btn.setBackgroundResource(if (isSelected) activeDrawable else inactiveDrawable)
            btn.setTextColor(if (isSelected) activeColor else inactiveColor)
        }
    }

    private fun setupButtons(view: View, prefs: android.content.SharedPreferences) {

        view.findViewById<View>(R.id.btnSave).setOnClickListener {
            prefs.edit().putString("username", etUser.text.toString()).apply()
            Toast.makeText(requireContext(), "Usuario guardado", Toast.LENGTH_SHORT).show()
            etUser.clearFocus()
            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE)
                    as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(etUser.windowToken, 0)
        }

        view.findViewById<View>(R.id.btnTraditional).setOnClickListener {
            runOnce {
                showButtonLoading(R.id.btnTraditional)
                TraditionalLevelGenerator.generate(
                    context   = requireContext(),
                    username  = etUser.text.toString().trim(),
                    levelSize = selectedLevelSize
                )
            }
        }

        view.findViewById<View>(R.id.btnCustom).setOnClickListener {
            runOnce { showPromptDialog() }
        }

        view.findViewById<View>(R.id.btnLevel1_1).setOnClickListener {
            runOnce {
                showButtonLoading(R.id.btnLevel1_1)
                Level1_1Generator.loadRandomLevel(requireContext(), etUser.text.toString().trim())
            }
        }

        view.findViewById<View>(R.id.btnKaizo).setOnClickListener {
            runOnce {
                showButtonLoading(R.id.btnKaizo)
                KaizoLevelGenerator.generate(
                    context   = requireContext(),
                    username  = etUser.text.toString().trim(),
                    levelSize = selectedLevelSize
                )
            }
        }
    }

    private fun validateLevelStructure(jsonString: String): Boolean {
        return try {
            val json = JSONObject(jsonString)
            json.has("S0") || json.has("MAIN")
        } catch (e: Exception) { false }
    }

    fun irADescarga(
        filePath: String,
        isAiGenerated: Boolean,
        levelName: String? = null,
        username: String? = null
    ) {
        val file = File(filePath)
        if (!file.exists() || file.length() == 0L) return

        try {
            val jsonContent = file.readText()
            if (!validateLevelStructure(jsonContent)) {
                Toast.makeText(requireContext(), "❌ Nivel inválido", Toast.LENGTH_SHORT).show()
                return
            }
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "❌ Error al leer nivel", Toast.LENGTH_SHORT).show()
            return
        }

        val navigateToDownload = {
            val intent = Intent(requireContext(), DownloadActivity::class.java).apply {
                putExtra("LEVEL_FILE_PATH", filePath)
                putExtra("IS_AI_GENERATED", isAiGenerated)
                if (levelName != null) putExtra("LEVEL_NAME", levelName)
                putExtra(MainActivity.EXTRA_USERNAME, username ?: etUser.text.toString().trim())
            }
            downloadLauncher.launch(intent)
        }

        navigateToDownload()
    }

    private fun showSavedMessage(fileName: String) {
        val activity = requireActivity()
        val snackbar = com.google.android.material.snackbar.Snackbar.make(
            activity.findViewById(android.R.id.content),
            "${getString(R.string.toast_download_success)} $fileName",
            5000
        )

        val openDownloads = View.OnClickListener {
            try {
                activity.startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS))
            } catch (e: android.content.ActivityNotFoundException) {
                Toast.makeText(activity, "Downloads/$fileName", Toast.LENGTH_LONG).show()
            }
            snackbar.dismiss()
        }

        snackbar.setAction(getString(R.string.action_open), openDownloads)
        snackbar.view.setOnClickListener(openDownloads)
        snackbar.setAnchorView(R.id.tabMain) // para no tapar la navegación inferior
        snackbar.show()
    }

    private fun showPromptDialog() {
        val input = EditText(requireContext()).apply {
            hint = getString(R.string.dialog_custom_hint)
            setSingleLine(false)
            minLines = 2
        }
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.dialog_custom_title))
            .setMessage(getString(R.string.dialog_custom_message))
            .setView(input)
            .setPositiveButton(getString(R.string.dialog_btn_generate)) { _, _ ->
                val prompt = input.text.toString()
                if (prompt.isNotBlank()) {
                    showButtonLoading(R.id.btnCustom)
                    lifecycleScope.launch {
                        kotlinx.coroutines.delay(120)
                        try {
                            CustomLevelOrchestrator.generate(
                                context    = requireContext(),
                                userPrompt = prompt,
                                username   = etUser.text.toString().trim()
                            )
                        } catch (e: Exception) {
                            hideButtonLoading(R.id.btnCustom)
                            onProcessingFinished()
                        }
                    }
                } else {
                    onProcessingFinished()
                }
            }
            .setNegativeButton(getString(R.string.dialog_btn_cancel)) { _, _ -> onProcessingFinished() }
            .setOnCancelListener { onProcessingFinished() }
            .show()
    }

    override fun onResume() {
        super.onResume()
        if (isProcessing) onProcessingFinished()
    }
}