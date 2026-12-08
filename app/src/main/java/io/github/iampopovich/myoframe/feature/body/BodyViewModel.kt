package io.github.iampopovich.myoframe.feature.body

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.bodymap.BodyMapRepository
import javax.inject.Inject

/** Body tab: for now only the map itself; the four reading modes need workout data (M2). */
@HiltViewModel
class BodyViewModel @Inject constructor(val bodyMap: BodyMapRepository) : ViewModel()
