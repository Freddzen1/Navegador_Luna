@file:Suppress("DEPRECATION")

package info.plateaukao.einkbro

import info.plateaukao.einkbro.viewmodel.TranslationViewModel
import android.app.Application
import android.content.SharedPreferences
import android.preference.PreferenceManager
import info.plateaukao.einkbro.browser.AdBlock
import info.plateaukao.einkbro.view.compose.UiThemeState
import info.plateaukao.einkbro.browser.Cookie
import info.plateaukao.einkbro.browser.Javascript
import info.plateaukao.einkbro.database.BookmarkManager
import info.plateaukao.einkbro.database.RecordRepository
import info.plateaukao.einkbro.luna.ListasDeAnuncios
import info.plateaukao.einkbro.luna.Rastro
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.search.suggestion.SearchSuggestionViewModel
import info.plateaukao.einkbro.data.remote.InstapaperRepository
import info.plateaukao.einkbro.data.remote.SharedHttpClient
import info.plateaukao.einkbro.service.TtsManager
import info.plateaukao.einkbro.service.TtsNotificationManager
import info.plateaukao.einkbro.service.WebSpeechHandler
import info.plateaukao.einkbro.unit.EinkImageCache
import info.plateaukao.einkbro.unit.LocaleManager
import info.plateaukao.einkbro.util.WebViewUtil
import io.github.edsuns.adfilter.AdFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import info.plateaukao.einkbro.viewmodel.ActionModeMenuViewModel
import info.plateaukao.einkbro.viewmodel.ExternalSearchViewModel
import info.plateaukao.einkbro.viewmodel.HighlightViewModel
import info.plateaukao.einkbro.viewmodel.InstapaperViewModel
import info.plateaukao.einkbro.viewmodel.RemoteConnViewModel
import info.plateaukao.einkbro.viewmodel.SavedPageViewModel
import info.plateaukao.einkbro.viewmodel.TtsViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.core.context.GlobalContext.startKoin
import org.koin.dsl.module
import timber.log.Timber

class EinkBroApplication : Application() {

    private val sp: SharedPreferences by lazy {
        PreferenceManager.getDefaultSharedPreferences(applicationContext)
    }

    private val einkImageCache: EinkImageCache by lazy { EinkImageCache(this) }

    private val config: ConfigManager by lazy {
        ConfigManager(applicationContext, sp)
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val ttsManager: TtsManager = TtsManager(this, appScope)

    private val myModule = module {
        single<CoroutineScope> { appScope }
        single { SharedHttpClient.default }
        single { config }
        single { sp }
        single { BookmarkManager(androidContext()) }
        single { info.plateaukao.einkbro.unit.FaviconFetcher(get(), get()) }
        single { einkImageCache }
        single { info.plateaukao.einkbro.userscript.UserScriptManager(androidContext(), get()) }
        single { RecordRepository() }
        single { AdBlock(androidContext()) }
        single { Javascript(androidContext()) }
        single { Cookie(androidContext()) }
        single { ttsManager }
        single { TtsNotificationManager(androidContext()) }
        single { WebSpeechHandler(androidContext()) }
        single { InstapaperRepository(get()) }
        single { SearchSuggestionViewModel() }
        viewModel { TtsViewModel(get(), get(), get()) }
        viewModel { ActionModeMenuViewModel(get()) }
        viewModel { TranslationViewModel(get()) }
        viewModel { ExternalSearchViewModel(get()) }
        viewModel { RemoteConnViewModel(get()) }
        viewModel { InstapaperViewModel(get()) }
        viewModel { HighlightViewModel(get()) }
        viewModel { SavedPageViewModel(get()) }
    }

    override fun onCreate() {
        super.onCreate()
        Rastro.empezar(this)

        startKoin {
            androidContext(this@EinkBroApplication)
            modules(myModule)
        }
        config.forgetOutsideAis()

        UiThemeState.current.value = config.display.uiTheme
        UiThemeState.darkMode.value = config.display.darkMode
        UiThemeState.customColor.value = androidx.compose.ui.graphics.Color(config.display.customThemeColor)
        UiThemeState.uiBorder.value = config.display.uiBorder
        UiThemeState.uiFill.value = config.display.uiFill
        UiThemeState.inverted.value = config.display.uiThemeInverted
        UiThemeState.gradientAngle.value = config.display.gradientAngle
        UiThemeState.gradientLevel.value = config.display.gradientLevel

        if (config.uiLocaleLanguage.isNotEmpty()) {
            LocaleManager.setLocale(this, config.uiLocaleLanguage)
        }

        setupAdBlock()
    }

    private fun setupAdBlock() {
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }

        val filter = AdFilter.create(this)
        filter.isEnabledFor = { url ->
            config.browser.adBlock && config.getEffectiveConfig(url).enableAdBlock != false
        }
        // Enabling loads every processed filter blob (multi-MB file reads plus
        // native parsing), so it must not run on the main thread before the
        // first frame. Until it finishes the detector simply has no clients
        // and shouldIntercept blocks nothing.
        appScope.launch(Dispatchers.IO) {
            filter.setEnabled(config.browser.adBlock)
            val viejas = ListasDeAnuncios(this@EinkBroApplication, sp, filter.viewModel).preparar()
            // Ponerlas al día es trabajo pesado: que espere a que ya estés navegando.
            if (viejas.isNotEmpty()) delay(60_000)
            viejas.forEach(filter.viewModel::download)
        }
    }

    // The image cache is process-wide, so it is trimmed from the Application
    // rather than from an Activity that may already be gone when the system
    // asks for memory back.
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        einkImageCache.trimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        einkImageCache.clearMemory()
    }

    override fun onTerminate() {
        super.onTerminate()
        ttsManager.release()
    }

    // Chromium's BuildInfo/ApkInfo reads getPackageName() once during initial WebView
    // bootstrap to populate the X-Requested-With header. Once chromiumInitialized is
    // marked true after the first WebView finishes configuring, this becomes a single
    // volatile read with zero stack-trace overhead. Before then, inspect only the
    // calling thread (never Looper.mainLooper from another thread, which triggers ART
    // safepoint pauses).
    override fun getPackageName(): String {
        if (!chromiumInitialized && resolvingSpoofedPackage.get() != true) {
            try {
                for (trace in Throwable().stackTrace) {
                    val cls = trace.className
                    if ((cls.equals(CHROMIUM_BUILD_INFO, ignoreCase = true) ||
                            cls.equals(CHROMIUM_APK_INFO, ignoreCase = true)) &&
                        (trace.methodName.equals("getAll", ignoreCase = true) ||
                            trace.methodName.equals("getPackageName", ignoreCase = true) ||
                            trace.methodName == "<init>")
                    ) {
                        resolvingSpoofedPackage.set(true)
                        return try {
                            WebViewUtil.spoofedPackageName(applicationContext)
                        } finally {
                            resolvingSpoofedPackage.set(false)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        return super.getPackageName()
    }

    companion object {
        private const val CHROMIUM_BUILD_INFO = "org.chromium.base.BuildInfo"
        private const val CHROMIUM_APK_INFO = "org.chromium.base.ApkInfo"

        @Volatile
        private var chromiumInitialized = false

        private val resolvingSpoofedPackage = object : ThreadLocal<Boolean>() {
            override fun initialValue(): Boolean = false
        }

        fun markChromiumInitialized() {
            chromiumInitialized = true
        }
    }

}
