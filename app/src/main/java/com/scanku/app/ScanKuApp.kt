package com.scanku.app

import android.app.Application
import android.content.Context
import com.scanku.app.data.AppDatabase
import com.scanku.app.data.ExportManager
import com.scanku.app.data.FileStore
import com.scanku.app.data.OcrService
import com.scanku.app.data.ScanRepository
import com.scanku.app.data.SettingsStore
import com.scanku.app.processing.SignatureStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    val context: Context = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val db = AppDatabase.build(this.context)
    val fileStore = FileStore(this.context)
    val settingsStore = SettingsStore(this.context)
    val repository = ScanRepository(db, fileStore)
    val exportManager = ExportManager(this.context, fileStore)
    val signatureStore = SignatureStore(this.context)
    val ocrService = OcrService(repository, settingsStore)
}

class ScanKuApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch {
            container.fileStore.clearShareDir()
            container.repository.purgeExpiredTrash(30)
        }
    }
}
