package io.github.iampopovich.myoframe

import android.app.Application
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MyoframeApp : Application() {
    @Inject lateinit var libraryIndex: LibraryIndex
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // Parse the catalog and build the search index in the background right away:
        // by the time the user opens the library it is ready.
        appScope.launch {
            val t0 = System.nanoTime()
            libraryIndex.get()
            Log.i("LibraryPerf", "warm-up ${(System.nanoTime() - t0) / 1_000_000} ms")
        }
    }
}
