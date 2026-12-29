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
import com.bdixstream.app.data.remote.MetadataEnricher
import com.bdixstream.app.data.repository.BdixRepository
import com.bdixstream.app.player.FtpLocalHttpProxy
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

    val repository: BdixRepository = BdixRepository(
        context = context.applicationContext,
        database = database,
        settingsStore = settingsStore,
        scanner = scanner,
        crawler = crawler,
        enricher = enricher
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
     * Low-RAM Coil ImageLoader:
     * - Caps in-memory decoded bitmaps to 12% of available app heap.
     * - Uses RGB_565 (half the memory of ARGB_8888) for opaque movie/series posters.
     * - Disk-caches thumbnails up to 40 MB using our BDIX-compatible OkHttpClient.
     */
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(container.apiHttpClient)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowRgb565(true)
            .allowHardware(true)
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.12)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("poster_cache"))
                    .maxSizeBytes(40L * 1024L * 1024L)
                    .build()
            }
            .build()
    }

    override fun onTerminate() {
        container.ftpProxy.stop()
        super.onTerminate()
    }
}
