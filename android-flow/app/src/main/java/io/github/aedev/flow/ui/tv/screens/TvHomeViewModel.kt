package io.github.aedev.flow.ui.tv.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.local.PlayerPreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** TV Home's reselect setting. The shared HomeViewModel owns feed loading and visibility. */
@HiltViewModel
class TvHomeViewModel
    @Inject
    constructor(
        preferences: PlayerPreferences,
    ) : ViewModel() {
        val refreshOnReselect: StateFlow<Boolean> =
            preferences.refreshHomeOnReselect.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    }
