package com.develop.traiscore.presentation.viewmodels

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.develop.traiscore.R
import com.develop.traiscore.core.TimeRange
import com.develop.traiscore.data.local.entity.WorkoutEntry
import com.develop.traiscore.data.repository.ExerciseRepository
import com.develop.traiscore.data.repository.RoutineRepository
import com.develop.traiscore.data.repository.WorkoutRepository
import com.develop.traiscore.domain.model.ExerciseChartBuilder
import com.develop.traiscore.domain.model.ExerciseChartData
import com.develop.traiscore.domain.model.ExerciseProgressCalculator
import com.develop.traiscore.domain.model.OneRepMax
import com.develop.traiscore.domain.model.PeriodProgress
import com.develop.traiscore.domain.model.PeriodProgressBuilder
import com.develop.traiscore.domain.model.RadarChartData
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.firestore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.math.roundToInt

data class SocialShareData(
    val topExercise: String,
    val maxRepsExercise : String,
    val topWeight: Float,
    val maxReps: Int,
    val totalWeight: Double,
    val trainingDays: Int
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatScreenViewModel @Inject constructor(
    private val context: Context,
    private val workoutRepository: WorkoutRepository,
    private val exerciseRepository: ExerciseRepository,
    private val routineRepository: RoutineRepository
) : ViewModel() {
    private val db = Firebase.firestore

    // NUEVO: Estado para el cliente que se está visualizando
    private val _targetUserId = MutableStateFlow<String?>(null)
    val targetUserId: StateFlow<String?> = _targetUserId

    // Estado de selección
    private val _selectedExercise = MutableStateFlow<String?>(null)
    val selectedExercise: StateFlow<String?> = _selectedExercise

    private val _selectedTimeRange = MutableStateFlow(TimeRange.ONE_MONTH)
    val selectedTimeRange: StateFlow<TimeRange> = _selectedTimeRange

    // Opciones de ejercicios (para el dropdown)
    val exerciseOptions: StateFlow<List<String>> =
        exerciseRepository.exercises
            .map { it.map { ex -> ex.name }.sorted() }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // Datos para las gráficas
    private val _weightProgress = MutableStateFlow<List<Pair<String, Float>>>(emptyList())
    val weightProgress: StateFlow<List<Pair<String, Float>>> = _weightProgress

    private val _repsProgress = MutableStateFlow<List<Pair<String, Float>>>(emptyList())
    val repsProgress: StateFlow<List<Pair<String, Float>>> = _repsProgress

    private val _rirProgress = MutableStateFlow<List<Pair<String, Float>>>(emptyList())
    val rirProgress: StateFlow<List<Pair<String, Float>>> = _rirProgress

    // Datos circulares
    private val _circularData = MutableStateFlow(Triple(0f, 0, 0))
    val circularData: StateFlow<Triple<Float, Int, Int>> = _circularData

    private val _errorState = MutableStateFlow<String?>(null)
    val errorState: StateFlow<String?> = _errorState

    private val _radarChartData = MutableStateFlow<RadarChartData?>(null)
    val radarChartData: StateFlow<RadarChartData?> = _radarChartData

    private val _isLoadingRadarData = MutableStateFlow(false)
    val isLoadingRadarData: StateFlow<Boolean> = _isLoadingRadarData



    private val _currentMonthTrainingDays = MutableStateFlow(0)
    val currentMonthTrainingDays: StateFlow<Int> = _currentMonthTrainingDays

    private val _bestWeight = MutableStateFlow(0f)
    val bestWeight: StateFlow<Float> = _bestWeight

    /** Serie con más peso del periodo (se muestra cuando no se puede estimar el 1RM) */
    private val _heaviestSet = MutableStateFlow<WorkoutEntry?>(null)
    val heaviestSet: StateFlow<WorkoutEntry?> = _heaviestSet

    private val _periodProgress = MutableStateFlow<PeriodProgress?>(null)
    val periodProgress: StateFlow<PeriodProgress?> = _periodProgress

    private val _percentOfRm = MutableStateFlow(0f)
    val percentOfRm: StateFlow<Float> = _percentOfRm


    fun getCurrentMonthTrainingDays(): Int {
        return _currentMonthTrainingDays.value
    }
    init {
        // ✅ BLOQUE INICIAL (ya lo tienes)
        viewModelScope.launch {
            if (_targetUserId.value == null) {
                _targetUserId.value = FirebaseAuth.getInstance().currentUser?.uid
            }

            // 🆕 AÑADIR importación de ejercicios
            exerciseRepository.importGlobalExercisesIfNeeded()
            exerciseRepository.importUserExercises()

            exerciseOptions
                .filter { it.isNotEmpty() }
                .take(1)
                .collect {
                    if (_selectedExercise.value == null) fetchLastWorkoutEntry()
                }
        }


        // Gráficas: una sola cadena reactiva. collectLatest cancela el cálculo anterior,
        // así un ejercicio o rango antiguo nunca pisa al que está seleccionado.
        viewModelScope.launch {
            val routineChanges = routineRepository.routineHistoryUpdated.onStart { emit(Unit) }

            // Los registros no dependen del rango: cambiar de rango no vuelve a leerlos
            val exerciseEntries = combine(
                _selectedExercise.filterNotNull(),
                _targetUserId,
                workoutRepository.workouts,
                routineChanges
            ) { exercise, _, workouts, _ -> exercise to workouts }
                .mapLatest { (exercise, workouts) -> loadEntriesFor(exercise, workouts) }

            combine(exerciseEntries, _selectedTimeRange) { entries, range ->
                ExerciseChartBuilder.build(entries, range)
            }
                .flowOn(Dispatchers.Default)
                .collectLatest { publishStats(it) }
        }

        // Al añadir un registro se selecciona su ejercicio. Se compara el último registro
        // para que una sincronización o edición no cambie lo que ha elegido el usuario.
        viewModelScope.launch {
            workoutRepository.workouts
                .map { workouts -> workouts.maxByOrNull { it.timestamp }?.let { it.id to it.title } }
                .distinctUntilChanged()
                .filterNotNull()
                .collect { (_, title) -> _selectedExercise.value = title }
        }

        // Radar y días entrenados: se actualizan al cambiar los registros
        viewModelScope.launch {
            workoutRepository.workouts.collect {
                loadRadarChartData()
                calculateCurrentMonthTrainingDays()
            }
        }
    }
    fun calculateCurrentMonthTrainingDays() {
        viewModelScope.launch {
            try {
                // ✅ Usar first() en lugar de collect
                val allWorkouts = workoutRepository.workouts.first()

                if (allWorkouts.isEmpty()) {
                    _currentMonthTrainingDays.value = 0
                    return@launch
                }

                val calendar = Calendar.getInstance()
                calendar.set(Calendar.DAY_OF_MONTH, 1)
                calendar.set(Calendar.HOUR_OF_DAY, 0)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
                val startOfMonth = calendar.time

                calendar.add(Calendar.MONTH, 1)
                calendar.set(Calendar.DAY_OF_MONTH, 1)
                calendar.add(Calendar.DATE, -1)
                calendar.set(Calendar.HOUR_OF_DAY, 23)
                calendar.set(Calendar.MINUTE, 59)
                calendar.set(Calendar.SECOND, 59)
                calendar.set(Calendar.MILLISECOND, 999)
                val endOfMonth = calendar.time

                val trainingDays = allWorkouts.mapNotNull { entry ->
                    entry.timestamp.takeIf { it.after(startOfMonth) && it.before(endOfMonth) }?.let {
                        val c = Calendar.getInstance().apply { time = it }
                        "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}-${c.get(Calendar.DAY_OF_MONTH)}"
                    }
                }.toSet().size

                _currentMonthTrainingDays.value = trainingDays
                Log.d("StatsVM", "📅 Días únicos de entrenamiento: $trainingDays")
            } catch (e: Exception) {
                Log.e("StatsVM", "Error calculando días de entrenamiento", e)
                _currentMonthTrainingDays.value = 0
            }
        }
    }
    fun calculateSocialShareData(callback: (SocialShareData?) -> Unit) {
        viewModelScope.launch {
            try {
                // ✅ Usar first() en lugar de collect
                val allWorkouts = workoutRepository.workouts.first()

                if (allWorkouts.isEmpty()) {
                    callback(SocialShareData(
                        topExercise = context.getString(R.string.filter_no_main_exercise),
                        maxRepsExercise = context.getString(R.string.filter_no_max_reps),
                        topWeight = 0f,
                        maxReps = 0,
                        totalWeight = 0.0,
                        trainingDays = _currentMonthTrainingDays.value
                    ))
                    return@launch
                }

                val calendar = Calendar.getInstance()
                calendar.set(Calendar.HOUR_OF_DAY, 0)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
                val startOfDay = calendar.time

                calendar.set(Calendar.HOUR_OF_DAY, 23)
                calendar.set(Calendar.MINUTE, 59)
                calendar.set(Calendar.SECOND, 59)
                calendar.set(Calendar.MILLISECOND, 999)
                val endOfDay = calendar.time

                val todayEntries = allWorkouts.filter {
                    it.timestamp.after(startOfDay) && it.timestamp.before(endOfDay)
                }

                if (todayEntries.isEmpty()) {
                    callback(SocialShareData(
                        topExercise = context.getString(R.string.filter_no_main_exercise),
                        maxRepsExercise = context.getString(R.string.filter_no_max_reps),
                        topWeight = 0f,
                        maxReps = 0,
                        totalWeight = 0.0,
                        trainingDays = _currentMonthTrainingDays.value
                    ))
                    return@launch
                }

                var topExercise = ""
                var topWeight = 0f
                var maxReps = 0
                var totalWeight = 0.0
                var maxRepsExercise = ""

                todayEntries.forEach { entry ->
                    if (entry.weight > topWeight) {
                        topWeight = entry.weight
                        topExercise = entry.title
                    }
                    if (entry.reps > maxReps) {
                        maxReps = entry.reps
                        maxRepsExercise = entry.title
                    }
                    totalWeight += entry.weight
                }

                callback(SocialShareData(
                    topExercise = topExercise,
                    maxRepsExercise = maxRepsExercise,
                    topWeight = topWeight,
                    maxReps = maxReps,
                    totalWeight = totalWeight,
                    trainingDays = _currentMonthTrainingDays.value
                ))
            } catch (e: Exception) {
                Log.e("StatsVM", "Error calculando social share data", e)
                callback(null)
            }
        }
    }


    fun loadRadarChartData() {
        _isLoadingRadarData.value = _radarChartData.value == null
        viewModelScope.launch {
            try {
                // ✅ Usar first() para obtener datos una vez
                val allWorkouts = workoutRepository.workouts.first()

                if (allWorkouts.isEmpty()) {
                    _radarChartData.value = ExerciseProgressCalculator.generateRadarChartData(emptyList())
                    _isLoadingRadarData.value = false
                    return@launch
                }

                Log.d("StatsVM", "📊 ${allWorkouts.size} workouts obtenidos del almacenamiento local")

                _radarChartData.value = withContext(Dispatchers.Default) {
                    ExerciseProgressCalculator.generateRadarChartData(
                        allWorkouts.groupBy { it.title }.map { (name, entries) ->
                            ExerciseProgressCalculator.calculateProgressScore(name, entries)
                        }
                    )
                }
                _isLoadingRadarData.value = false
            } catch (e: Exception) {
                Log.e("StatsVM", "Error cargando radar chart local", e)
                _radarChartData.value = ExerciseProgressCalculator.generateRadarChartData(emptyList())
                _isLoadingRadarData.value = false
            }
        }
    }

    /**
     * NUEVO: Establecer el ID del usuario del cual queremos ver estadísticas
     * @param userId ID del cliente o null para usar el usuario actual
     */
    fun setTargetUser(userId: String?) {
        _targetUserId.value = userId ?: FirebaseAuth.getInstance().currentUser?.uid

        // Recargar datos para el nuevo usuario
        viewModelScope.launch {
            exerciseRepository.importGlobalExercisesIfNeeded()
            exerciseRepository.importUserExercises()

            loadRadarChartData()
            calculateCurrentMonthTrainingDays()
        }
    }

    /**
     * NUEVO: Obtener el ID del usuario objetivo (cliente o usuario actual)
     */
    private fun getTargetUserId(): String? {
        return _targetUserId.value ?: FirebaseAuth.getInstance().currentUser?.uid
    }

    private fun handleError(operation: String, exception: Exception) {
        Log.e("StatsVM", "Error en $operation", exception)
        _errorState.value = "Error en $operation: ${exception.message}"

        // Auto-limpiar error después de 5 segundos
        viewModelScope.launch {
            delay(5000)
            _errorState.value = null
        }
    }



    fun onExerciseSelected(name: String) {
        _selectedExercise.value = name
    }

    fun setTimeRange(range: TimeRange) {
        _selectedTimeRange.value = range
    }

    /** Registros del ejercicio: los de entrenamientos más los del historial de rutinas. */
    private suspend fun loadEntriesFor(
        exerciseName: String,
        workouts: List<WorkoutEntry>
    ): List<WorkoutEntry> {
        val workoutEntries = workouts.filter { it.title == exerciseName }
        val userId = getTargetUserId() ?: return workoutEntries

        val routineEntries = try {
            // Se pide el rango más largo para cubrir cualquier selección
            val since = System.currentTimeMillis() -
                    TimeUnit.DAYS.toMillis(TimeRange.entries.maxOf { it.days } + 1L)
            routineRepository.getWorkoutEntriesFromRoutineHistory(userId, exerciseName, since)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("StatsVM", "Historial de rutinas no disponible para $exerciseName", e)
            emptyList()
        }
        return workoutEntries + routineEntries
    }

    private fun publishStats(chart: ExerciseChartData) {
        _weightProgress.value = chart.weight
        _repsProgress.value = chart.reps
        _rirProgress.value = chart.rir
        _periodProgress.value = chart.progress

        val sorted = chart.entriesInRange
        val allRir = sorted.mapNotNull { it.rir }

        // Calcular datos circulares (máximos y promedio)
        val oneRm = OneRepMax.best(sorted)?.value ?: 0f
        _heaviestSet.value =
            if (sorted.isEmpty()) null else PeriodProgressBuilder.heaviest(sorted)

        val bestWeightValue = sorted.maxOfOrNull { it.weight } ?: 0f
        _bestWeight.value = bestWeightValue

// ⭐ Intensidad relativa (%1RM)
        val percent = if (oneRm > 0f) bestWeightValue / oneRm else 0f
        _percentOfRm.value = percent

// ⭐ MR: reps totales posibles
        val maxRp = sorted.maxOfOrNull { entry ->
            entry.reps + (entry.rir ?: 0)
        } ?: 0

// ⭐ RIR promedio
        val avgRir = if (allRir.isNotEmpty()) allRir.average().roundToInt() else 0

        _circularData.value = Triple(oneRm, maxRp, avgRir)

        Log.d("StatsVM", "📊 Procesados ${sorted.size} registros")
    }


    private fun fetchLastWorkoutEntry() {
        viewModelScope.launch {
            try {
                // ✅ Obtener todos los workouts de Room
                val allWorkouts = workoutRepository.workouts.first()
                if (allWorkouts.isEmpty()) {
                    Log.d("StatsVM", "No hay workouts locales, usando primer ejercicio disponible")
                    exerciseOptions.value.firstOrNull()?.let { // 🔄 CAMBIO AQUÍ
                        _selectedExercise.value = it
                    }
                    return@launch
                }

                // ✅ Encontrar el workout más reciente
                val lastWorkout = allWorkouts.maxByOrNull { it.timestamp }
                if (lastWorkout != null) {
                    Log.d("StatsVM", "✅ Último ejercicio encontrado en Room: ${lastWorkout.title}")
                    _selectedExercise.value = lastWorkout.title
                } else {
                    Log.d("StatsVM", "No se pudo determinar último ejercicio, usando fallback")
                    exerciseOptions.value.firstOrNull()?.let { // 🔄 CAMBIO AQUÍ
                        _selectedExercise.value = it
                    }
                }
            } catch (e: Exception) {
                Log.e("StatsVM", "Error obteniendo último workout de Room", e)
                // Fallback en caso de error
                exerciseOptions.value.firstOrNull()?.let { // 🔄 CAMBIO AQUÍ
                    _selectedExercise.value = it
                }
            }
        }
    }
}