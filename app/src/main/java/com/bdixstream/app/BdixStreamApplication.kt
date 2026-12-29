package com.bdixstream.app

import android.app.Application
import android.content.Context
import com.bdixstream.app.data.local.BdixDatabase
import com.bdixstream.app.data.local.SettingsStore
import com.bdixstream.app.data.remote.BdixMediaCrawler
import com.bdixstream.app.data.remote.BdixServerScanner
import com.bdixstream.app.data.remote.MetadataEnricher
import com.bdixstream.app.data.repository.BdixRepository
import com.bdixstream.app.player.FtpLocalHttpProxy
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val database: BdixDatabase = BdixDatabase.getInstance(context)
    val settingsStore: SettingsStore = SettingsStore(context)
    val scanner: BdixServerScanner = BdixServerScanner(okHttpClient)
    val crawler: BdixMediaCrawler = BdixMediaCrawler(okHttpClient)
    val enricher: MetadataEnricher = MetadataEnricher(okHttpClient)
    val ftpProxy: FtpLocalHttpProxy = FtpLocalHttpProxy()

    val repository: BdixRepository = BdixRepository(
        context = context.applicationContext,
        database = database,
        settingsStore = settingsStore,
        scanner = scanner,
        crawler = crawler,
        enricher = enricher
    )
}

class BdixStreamApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTerminate() {
        container.ftpProxy.stop()
        super.onTerminate()
    }
}
