package io.github.iampopovich.myoframe.catalog.search

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.catalog.data.CatalogRepository
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.ui.CatalogLabels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Catalog plus its search index, built once per process off the main thread and shared by every
 * library screen. Warmed up at app start ([MyoframeApp]), so opening the library is instant.
 * Rebuilt when the UI language changes (localized muscle names are part of the index).
 */
@Singleton
class LibraryIndex @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalog: CatalogRepository,
) {
    class Index(val language: String, val exercises: List<Exercise>, val search: ExerciseSearch)

    private val mutex = Mutex()
    private var cached: Index? = null

    suspend fun get(): Index = mutex.withLock {
        val language = if (context.resources.configuration.locales[0].language == "ru") "ru" else "en"
        cached?.takeIf { it.language == language } ?: withContext(Dispatchers.Default) {
            val all = catalog.exercises()
            val muscleNames = CatalogLabels.musclesAll().associateWith { context.getString(CatalogLabels.muscle(it)) }
            val equipmentNames = CatalogLabels.EQUIPMENT.associateWith { context.getString(CatalogLabels.equipment(it)) }
            val engine = ExerciseSearch(all, language) { e ->
                e.muscles.mapNotNull { muscleNames[it.muscle] } + listOfNotNull(equipmentNames[e.equipment])
            }
            Index(language, all, engine)
        }.also { cached = it }
    }
}
