package pk.org.x.stickerport.di

import android.content.Context
import pk.org.x.stickerport.BuildConfig
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.emoji.EmojiSuggester
import pk.org.x.stickerport.data.local.AppDatabase
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.data.network.FileDownloader
import pk.org.x.stickerport.data.network.ProxyAuthManager
import pk.org.x.stickerport.data.network.TelegramBotApi
import pk.org.x.stickerport.data.backup.PackBackup
import pk.org.x.stickerport.data.signal.SignalImporter
import pk.org.x.stickerport.data.telegram.TelegramSender
import pk.org.x.stickerport.data.repository.PackBin
import pk.org.x.stickerport.data.repository.PackEditor
import pk.org.x.stickerport.data.repository.PackOrganizer
import pk.org.x.stickerport.data.repository.StickerAdder
import pk.org.x.stickerport.data.repository.StickerRepository
import pk.org.x.stickerport.engine.StickerConversionEngine
import pk.org.x.stickerport.service.ConversionManager
import pk.org.x.stickerport.update.AppUpdateManager
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Application-scoped dependency container.
 * Centralizes shared OkHttpClient, ECDSA ProxyAuthManager, Room database, Repository, and ConversionManager.
 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val okHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 16
            maxRequestsPerHost = 16
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .build()
    }

    val proxyAuthManager: ProxyAuthManager by lazy {
        ProxyAuthManager(appContext, okHttpClient, BuildConfig.PROXY_BASE_URL)
    }

    val database: AppDatabase by lazy {
        AppDatabase.getDatabase(appContext)
    }

    val telegramBotApi: TelegramBotApi by lazy {
        TelegramBotApi(okHttpClient, proxyAuthManager)
    }

    val fileDownloader: FileDownloader by lazy {
        FileDownloader(okHttpClient, proxyAuthManager)
    }

    val repository: StickerRepository by lazy {
        StickerRepository(
            stickerDao = database.stickerDao(),
            telegramBotApi = telegramBotApi,
            fileDownloader = fileDownloader,
            conversionEngine = conversionEngine
        )
    }

    val packBackup: PackBackup by lazy {
        PackBackup(repository, appContext.filesDir) { appContext.getString(R.string.cd_sticker_number, it) }
    }

    val packEditor: PackEditor by lazy {
        PackEditor(database.stickerEditDao())
    }

    val stickerAdder: StickerAdder by lazy {
        StickerAdder(appContext, repository, packEditor, conversionEngine) { appContext.getString(R.string.cd_sticker_number, it) }
    }

    val packOrganizer: PackOrganizer by lazy {
        PackOrganizer(repository, packEditor, preferences, appContext.filesDir)
    }

    val signalImporter: SignalImporter by lazy {
        SignalImporter(appContext, fileDownloader, repository, conversionEngine, preferences, packBin)
    }

    val emojiSuggester: EmojiSuggester by lazy { EmojiSuggester(appContext) }

    val telegramSender: TelegramSender by lazy {
        TelegramSender(okHttpClient, proxyAuthManager, preferences)
    }

    val preferences: AppPreferences by lazy {
        AppPreferences(appContext)
    }

    val conversionEngine: StickerConversionEngine by lazy {
        StickerConversionEngine(appContext) { preferences.stickerQuality }
    }

    val packBin: PackBin by lazy {
        PackBin(repository, database.stickerEditDao(), preferences, appContext.filesDir, appContext.cacheDir)
    }

    val conversionManager: ConversionManager by lazy {
        ConversionManager(appContext, repository, conversionEngine, preferences, packEditor, packBin)
    }

    val updateManager: AppUpdateManager by lazy {
        AppUpdateManager(appContext, okHttpClient, preferences)
    }
}
