package com.develop.traiscore.presentation.splashScreen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.develop.traiscore.data.repository.SessionRepository
import com.develop.traiscore.data.repository.WorkoutRepository
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val workoutRepository: WorkoutRepository
) : ViewModel() {

    private companion object {
        const val MAX_SPLASH_MILLIS = 3000L
    }

    // Sin usuario no hay nada que precargar: se va directo al login
    private val isLoggedIn = FirebaseAuth.getInstance().currentUser != null

    private val _isDataReady = MutableStateFlow(!isLoggedIn)
    val isDataReady: StateFlow<Boolean> = _isDataReady.asStateFlow()

    init {
        if (isLoggedIn) {
            preloadData()
            // Si la red va lenta se entra igualmente; la precarga sigue en segundo
            // plano (no se cancela: cortar la sincronización perdería sesiones locales)
            viewModelScope.launch {
                delay(MAX_SPLASH_MILLIS)
                _isDataReady.value = true
            }
        }
    }

    private fun preloadData() {
        viewModelScope.launch {
            try {
                // Precargar sesiones desde Room + iniciar sync con Firebase
                sessionRepository.getUserAvailableSessions()
                sessionRepository.syncPendingSessions()
                // Importar workouts de Firebase a Room si es necesario
                workoutRepository.importWorkoutsFromFirebaseToRoom()
            } catch (e: Exception) {
                // Si falla la precarga, continuamos igualmente
                android.util.Log.w("SplashViewModel", "Precarga con errores: ${e.message}")
            } finally {
                _isDataReady.value = true
            }
        }
    }
}
