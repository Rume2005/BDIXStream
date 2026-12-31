package com.bdixstream.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.bdixstream.app.cast.LanCastManager
import com.bdixstream.app.data.local.BdixDatabase
import com.bdixstream.app.data.local.SettingsStore
import com.bdixstream.app.data.remote.BdixMediaCrawler
import com.bdixstream.app.data.remote.BdixNetworkFactory
import com.bdixstream.app.data.remote.BdixServerScanner
import com.bdixstream.app.data.remote.CircleFtpApi
import com.bdixstream.app.data.remote.MetadataEnricher
import com.bdixstream.app.data.repository.BdixRepository
import com.bdixstream.app.download.BdixDownloadManager
import com.bdixstream.app.player.FtpLocalHttpProxy
import com.bdixstream.app.update.AppUpdateChecker
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    val apiHttpClient: OkHttpClient = BdixNetworkFactory.createApiClient()
    val streamingHttpClient: OkHttpClient = BdixNetworkFactory.createStreamingClient()

    val database: BdixDatabase = BdixDatabase.getInstance(context)
    val settingsStore: SettingsStore = SettingsStore(context)
    val scanner: BdixServerScanner = BdixServerScanner(apiHttpClient)
    val crawler: BdixMediaCrawler = BdixMediaCrawler(apiHttpClient, streamingHttpClient)
    val enricher: MetadataEnricher = MetadataEnricher(apiHttpClient)
    val ftpProxy: FtpLocalHttpProxy = FtpLocalHttpProxy()
    val castManager: LanCastManager = LanCastManager(context.applicationContext, apiHttpClient)
    val updateChecker: AppUpdateChecker = AppUpdateChecker(apiHttpClient)

    val repository: BdixRepository = BdixRepository(
        context = context.applicationContext,
        database = database,
        settingsStore = settingsStore,
        scanner = scanner,
        crawler = crawler,
        enricher = enricher
    )

    val downloadManager: BdixDownloadManager = BdixDownloadManager(
        context = context.applicationContext,
        streamingClient = streamingHttpClient,
        repository = repository,
        ftpProxy = ftpProxy
    )
}

class BdixStreamApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /**
     * Automatic & low-RAM Coil ImageLoader:
     * - Transparently fails over CircleFTP poster URLs (`new.circleftp.net` <-> `15.1.1.50`).
     * - Caps in-memory decoded bitmaps to 12% of available app heap using RGB_565.
     * - Disk-caches posters up to 60 MB for instant repeat loading.
     */
    override fun newImageLoader(): ImageLoader {
        val posterClient = container.apiHttpClient.newBuilder()
            .addInterceptor { chain ->
                val req = chain.request()
                val urlStr = req.url.toString()
                val altUrl = CircleFtpApi.alternateApiUrl(urlStr) ?: CircleFtpApi.toDirectIpUrl(urlStr)
                try {
                    val resp = chain.proceed(req)
                    if (!resp.isSuccessful && altUrl != null) {
                        resp.close()
                        chain.proceed(req.newBuilder().url(altUrl).build())
                    } else {
                        resp
                    }
                } catch (err: Exception) {
                    if (altUrl != null) {
                        chain.proceed(req.newBuilder().url(altUrl).build())
                    } else {
                        throw err
                    }
                }
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(posterClient)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowRgb565(true)
            .allowHardware(true)
            .crossfade(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.12)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("poster_cache"))
                    .maxSizeBytes(60L * 1024L * 1024L)
                    .build()
            }
            .build()
    }

    override fun onTerminate() {
        container.ftpProxy.stop()
        super.onTerminate()
    }
}
