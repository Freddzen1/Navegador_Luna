package info.plateaukao.einkbro.activity

import android.content.Context
import android.content.Intent
import android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import info.plateaukao.einkbro.BuildConfig
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.browser.BrowserActionCatalog
import info.plateaukao.einkbro.luna.HojaDeTinta
import info.plateaukao.einkbro.luna.Preguntas
import info.plateaukao.einkbro.luna.TodosLosAjustes
import info.plateaukao.einkbro.luna.Ventana
import info.plateaukao.einkbro.luna.ponerCara
import info.plateaukao.einkbro.luna.ui.Escena
import info.plateaukao.einkbro.luna.ui.HojaDeOpciones
import info.plateaukao.einkbro.luna.ui.HojaDePregunta
import info.plateaukao.einkbro.luna.ui.HojaDeValor
import info.plateaukao.einkbro.luna.ui.Iconos
import info.plateaukao.einkbro.luna.ui.PantallaDeOpciones
import info.plateaukao.einkbro.luna.ui.PantallaDeParte
import info.plateaukao.einkbro.luna.ui.PantallaDeTodos
import info.plateaukao.einkbro.luna.ui.Parte
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.unit.BackupCategory
import info.plateaukao.einkbro.unit.BackupUnit
import info.plateaukao.einkbro.unit.BrowserUnit
import info.plateaukao.einkbro.unit.LocaleManager
import info.plateaukao.einkbro.unit.ShareUtil
import info.plateaukao.einkbro.unit.disablePendingTransitions
import info.plateaukao.einkbro.view.dialog.DialogManager
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

/** «Todos los ajustes»: la lista de partes, el buscador y cada parte por dentro. Lo que hay en cada una lo dice [TodosLosAjustes]. */
class SettingActivity : FragmentActivity() {
    private val config: ConfigManager by inject()
    private val sp: SharedPreferences by inject()
    private val dialogManager: DialogManager by lazy { DialogManager(this) }
    private val backupUnit: BackupUnit by lazy { BackupUnit(this) }

    private var pendingBackupCategories: Set<BackupCategory> = emptySet()

    private val exportBookmarksLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri: Uri = result.data?.data ?: return@registerForActivityResult
            backupUnit.exportBookmarks(uri)
        }

    private val importBookmarksLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri: Uri = result.data?.data ?: return@registerForActivityResult
            backupUnit.importBookmarks(uri)
        }

    private val exportUserscriptsLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri: Uri = result.data?.data ?: return@registerForActivityResult
            backupUnit.exportUserscripts(uri)
        }

    private val importUserscriptsLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri: Uri = result.data?.data ?: return@registerForActivityResult
            backupUnit.importUserscripts(uri)
        }

    private val exportBackupLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri: Uri = result.data?.data ?: return@registerForActivityResult
            val categories = pendingBackupCategories
            pendingBackupCategories = emptySet()
            if (categories.isNotEmpty()) {
                lifecycleScope.launch { backupUnit.backupData(this@SettingActivity, uri, categories) }
            }
        }

    private val importBackupLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri: Uri = result.data?.data ?: return@registerForActivityResult
            lifecycleScope.launch {
                val options = withContext(Dispatchers.IO) {
                    backupUnit.getAvailableCategoryOptions(this@SettingActivity, uri)
                }
                if (options == null) {
                    if (backupUnit.restoreLegacyBackupData(this@SettingActivity, uri)) {
                        dialogManager.showRestartConfirmDialog()
                    }
                } else {
                    dialogManager.showRestoreCategoryDialog(options) { selected ->
                        lifecycleScope.launch {
                            if (backupUnit.restoreBackupData(this@SettingActivity, uri, selected)) {
                                dialogManager.showRestartConfirmDialog()
                            }
                        }
                    }
                }
            }
        }

    private val settings by lazy { TodosLosAjustes(this, config, { ventana = it }, { version++ }) }
    private var version by mutableIntStateOf(0)
    private var ventana by mutableStateOf<Ventana?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val start = SettingRoute.valueOf(intent.getStringExtra(KEY_ROUTE) ?: SettingRoute.Main.name)

        ponerCara(sp) { top, bottom, height ->
            var route by rememberSaveable { mutableStateOf(start) }
            var query by rememberSaveable { mutableStateOf("") }
            val back: () -> Unit = {
                when {
                    ventana != null -> ventana = null
                    route != start -> route = start
                    query.isNotEmpty() -> query = ""
                    else -> finish()
                }
            }
            BackHandler(onBack = back)
            Escena(route) {
                version
                if (it != SettingRoute.Main) PantallaDeParte(it.titulo, settings.de(it), top, bottom, back)
                else PantallaDeTodos(
                    parts { to -> route = to }, query, remember(query, version) { settings.buscar(query) }, top, bottom, back,
                ) { q -> query = q }
            }
            Escena(ventana, clave = { it::class }) { ShowWindow(it, top, bottom, height) }
        }

        if (config.ui.hideStatusbar) {
            hideStatusBar()
        }
    }

    private fun parts(go: (SettingRoute) -> Unit): List<Pair<String, List<Parte>>> {
        fun part(icon: String, route: SettingRoute, detail: String) = Parte(icon, route.titulo, detail) { go(route) }
        return listOf(
            "El navegador" to listOf(
                part(Iconos.paleta, SettingRoute.Ui, "Idioma, colores, zoom y modo lectura"),
                part(Iconos.lista, SettingRoute.Behavior, "Pestañas, direcciones, videos y pantalla"),
                part(Iconos.tocar, SettingRoute.Gesture, "Toques, volumen y dos dedos"),
                part(Iconos.buscar, SettingRoute.Search, "Cuál usas, sugerencias y búsqueda dividida"),
            ),
            "Sitios y datos" to listOf(
                part(Iconos.mundo, SettingRoute.StartControl, "Anuncios, cookies, imágenes y ubicación"),
                part(Iconos.limpiar, SettingRoute.DataControl, "Caché, historial y cookies"),
                part(Iconos.respaldo, SettingRoute.Backup, "Exportar, importar o pasar a otro celular"),
            ),
            "Lo demás" to listOf(
                part(Iconos.varios, SettingRoute.Misc, "Resaltado, traducción y subtítulos dobles"),
                Parte(Iconos.libro, "Manual", "La guía de EinkBro, en la web") { openLink(TodosLosAjustes.MANUAL) },
                part(Iconos.info, SettingRoute.About, "Versión ${BuildConfig.VERSION_NAME}"),
            ),
        )
    }

    @Composable
    private fun ShowWindow(w: Ventana, top: Dp, bottom: Dp, height: Dp) {
        val close = { ventana = null }
        when (w) {
            is Ventana.Lista -> HojaDeOpciones(w.titulo, w.detalle, w.opciones, w.puesta, height, bottom, close) { close(); w.poner(it) }
            is Ventana.Valor -> HojaDeValor(w.titulo, w.detalle, w.nombre, w.valor, height, bottom, close) { close(); w.poner(it) }
            is Ventana.Pregunta -> HojaDePregunta(w.que, w.detalle, w.si, height, bottom, close) { close(); w.hacer() }
            Ventana.Tinta -> {
                version
                HojaDeTinta(config.display.einkImageAdjustment, config.display.einkImageMode, height, bottom, close) { adjustment, mode ->
                    config.display.einkImageAdjustment = adjustment
                    config.display.einkImageMode = mode
                    version++
                }
            }
            is Ventana.Gesto -> {
                val nothing = BrowserActionCatalog.nothingEntry
                val groups = listOf("Sin acción" to listOf(nothing)) + BrowserActionCatalog.categories.map { settings.enUnaLinea(it.titleResId) to it.entries }
                val now = BrowserActionCatalog.entryOf(w.donde.get()).id
                val i = groups.indexOfFirst { (_, entries) -> entries.any { it.id == now } }
                PantallaDeOpciones(
                    w.titulo, groups.map { (name, entries) -> name to entries.map { settings.enUnaLinea(it.labelResId) } },
                    i to (groups.getOrNull(i)?.second?.indexOfFirst { it.id == now } ?: -1), top, bottom, close,
                ) { group, action ->
                    w.donde.set(groups[group].second[action].action)
                    version++
                    close()
                }
            }
        }
    }

    /** Bookmarks, history, saved pages, lists and the rules of every site. The app starts over. */
    fun deleteAllData() {
        deleteDatabase("einkbro_db")
        Preguntas.olvidarTodo()
        File(filesDir, "saved_pages").deleteRecursively()
        BrowserUnit.restartApp(this)
    }

    override fun onResume() {
        super.onResume()
        disablePendingTransitions()
    }

    override fun attachBaseContext(newBase: Context) {
        if (config.uiLocaleLanguage.isNotEmpty()) {
            super.attachBaseContext(
                LocaleManager.setLocale(newBase, config.uiLocaleLanguage)
            )
        } else {
            super.attachBaseContext(newBase)
        }
    }

    fun exportAppData() {
        lifecycleScope.launch {
            dialogManager.showBackupCategoryDialog(backupUnit.getBackupCategoryOptions()) { categories ->
                pendingBackupCategories = categories
                dialogManager.showBackupFilePicker(exportBackupLauncher)
            }
        }
    }

    fun importAppData() {
        dialogManager.showImportBackupFilePicker(importBackupLauncher)
    }

    fun shareAppData() {
        lifecycleScope.launch {
            dialogManager.showBackupCategoryDialog(backupUnit.getBackupCategoryOptions()) { categories ->
                shareAppData(categories)
            }
        }
    }

    fun exportBookmarks() {
        dialogManager.showBookmarkFilePicker(exportBookmarksLauncher)
    }

    fun importBookmarks() {
        dialogManager.showImportBookmarkFilePicker(importBookmarksLauncher)
    }

    fun exportUserscripts() {
        dialogManager.showExportUserscriptsFilePicker(exportUserscriptsLauncher)
    }

    fun importUserscripts() {
        dialogManager.showImportUserscriptsFilePicker(importUserscriptsLauncher)
    }

    private fun shareAppData(categories: Set<BackupCategory>) {
        lifecycleScope.launch(Dispatchers.IO) {
            val tempFile = backupUnit.backupToTempFile(categories) ?: return@launch
            withContext(Dispatchers.Main) {
                ShareUtil.startServingFile(lifecycleScope, tempFile)
                dialogManager.showOkCancelDialog(
                    title = getString(R.string.setting_title_share_appData),
                    message = getString(R.string.share_broadcasting),
                    okAction = { ShareUtil.stopBroadcast(); tempFile.delete() },
                    showNegativeButton = false,
                )
            }
        }
    }

    fun receiveAppData() {
        val tempFile = File(cacheDir, "backup_receive.zip")
        val dialog = dialogManager.showOkCancelDialog(
            title = getString(R.string.setting_title_receive_appData),
            message = getString(R.string.share_waiting),
            okAction = { ShareUtil.stopBroadcast() },
            showNegativeButton = false,
        )

        ShareUtil.startReceivingFile(lifecycleScope, tempFile, onConnected = {
            dialog.findViewById<android.widget.TextView>(android.R.id.message)?.text =
                getString(R.string.share_receiving)
        }) { file ->
            dialog.dismiss()
            lifecycleScope.launch {
                val options = withContext(Dispatchers.IO) {
                    backupUnit.getAvailableCategoryOptions(file)
                }
                if (options != null) {
                    dialogManager.showRestoreCategoryDialog(options) { selected ->
                        lifecycleScope.launch {
                            if (backupUnit.restoreBackupData(file, selected)) {
                                dialogManager.showRestartConfirmDialog()
                            }
                            file.delete()
                        }
                    }
                } else {
                    file.delete()
                }
            }
        }
    }

    fun openLink(url: String) {
        startActivity(
            Intent(this, BrowserActivity::class.java).apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TEXT, url)
            }
        )
        finish()
        disablePendingTransitions()
    }

    @Suppress("DEPRECATION")
    private fun hideStatusBar() {
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.hide(WindowInsets.Type.systemBars())
            window.setDecorFitsSystemWindows(false)
        }
    }

    companion object {
        private const val KEY_ROUTE = "route"

        // create an intent to navigate to desired setting screen route
        fun createIntent(context: Context, route: SettingRoute): Intent {
            return Intent(context, SettingActivity::class.java).apply {
                addFlags(FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(KEY_ROUTE, route.name)
            }
        }
    }
}

enum class SettingRoute(val titulo: String) {
    Main("Todos los ajustes"),
    Ui("Apariencia"),
    Behavior("Comportamiento"),
    Gesture("Gestos"),
    Search("Buscador"),
    StartControl("Sitios"),
    DataControl("Borrar datos"),
    Backup("Copia de seguridad"),
    Misc("Varios"),
    About("Sobre Luna Web"),
}
