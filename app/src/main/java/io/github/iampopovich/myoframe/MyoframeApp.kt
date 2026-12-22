package io.github.iampopovich.myoframe

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.crash.CrashLog
import io.github.iampopovich.myoframe.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MyoframeApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    @Inject lateinit var libraryIndex: LibraryIndex
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        // The speed test of a local model runs in its own process and needs the memory.
        if (getProcessName() != packageName) return
        // Parse the catalog and build the search index in the background right away:
        // by the time the user opens the library it is ready.
        appScope.launch {
            val t0 = System.nanoTime()
            libraryIndex.get()
            Log.i("LibraryPerf", "warm-up ${(System.nanoTime() - t0) / 1_000_000} ms")
        }
    }
}