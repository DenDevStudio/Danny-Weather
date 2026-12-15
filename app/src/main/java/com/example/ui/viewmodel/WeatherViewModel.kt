package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.api.OpenMeteoApi
import com.example.data.local.CityPreferences
import com.example.data.local.WeatherDatabase
import com.example.data.model.AppAccentTheme
import com.example.data.model.City
import com.example.data.model.FullWeatherData
import com.example.data.model.PressureUnit
import com.example.data.model.ReleaseUpdateNotice
import com.example.data.model.SkyType
import com.example.data.model.TemperatureUnit
import com.example.data.model.WeatherHomeBlock
import com.example.data.model.WindUnit
import com.example.data.model.WorldRegion
import com.example.data.repository.CloudReleaseRepository
import com.example.data.repository.WeatherRepository
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.filterCitiesLocally
import com.example.ui.i18n.localizedName
import com.example.widget.DannyWeatherWidgetProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class WeatherViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: WeatherRepository by lazy {
        val database = WeatherDatabase.getInstance(application)
        val api = OpenMeteoApi.create()
        WeatherRepository(api, database.weatherDao())
    }

    private val cloudReleaseRepository: CloudReleaseRepository by lazy {
        CloudReleaseRepository(application)
    }

    private val firebaseAuth: FirebaseAuth? by lazy {
        try {
            Firebase.auth
        } catch (_: Exception) {
            null
        }
    }

    private val _uiState = MutableStateFlow(WeatherUiState())
    val uiState: StateFlow<WeatherUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var articleJob: Job? = null
    private var cloudReleaseJob: Job? = null
    private var ownVipJob: Job? = null
    private var lastBroadcastEmergencyId: String? = null

    private val authStateListener = FirebaseAuth.AuthStateListener { auth ->
        val user = auth.currentUser
        if (user != null) {
            val isOwnerFreePro = user.isEmailVerified &&
                CloudReleaseRepository.isFreeProOwnerEmail(user.email)
            if (isOwnerFreePro) {
                CityPreferences.saveVipWhitelistedCache(getApplication(), true)
            }
            _uiState.update {
                it.copy(
                    isGoogleSignedIn = true,
                    cloudUserEmail = user.email,
                    isVipWhitelisted = if (isOwnerFreePro) true else it.isVipWhitelisted,
                    cloudSyncError = null
                )
            }
            startOwnVipObserver()
        } else {
            stopOwnVipObserver()
            CityPreferences.saveVipWhitelistedCache(getApplication(), false)
            _uiState.update {
                it.copy(
                    isGoogleSignedIn = false,
                    cloudUserEmail = null,
                    isVipWhitelisted = false,
                    pendingConnectedAccountNotice = false
                )
            }
        }
    }

    init {
        val savedCity = CityPreferences.getSelectedCity(application)
        val savedPinned = CityPreferences.getPinnedCities(application)

        val initialTempUnit = CityPreferences.getTempUnit(application)
        val initialBlockOrder = CityPreferences.getHomeBlockOrder(application)
        val initialUpdateNotice = CityPreferences.getReleaseUpdateNotice(application)
        val initialCustomization = CityPreferences.getCustomizationConfig(application)
        val languageOverride = CityPreferences.getAppLanguageOverride(application)
        val resolvedLanguage = languageOverride ?: AppLanguage.fromConfiguration(application)
        val showFirstLaunch = !CityPreferences.isFirstLaunchCompleted(application)
        val initialPro = CityPreferences.isProSubscribed(application)
        val initialVip = CityPreferences.isVipWhitelistedCache(application)

        _uiState.update {
            it.copy(
                selectedCity = savedCity,
                inspectedCity = savedCity,
                pinnedCities = savedPinned,
                isProSubscribed = initialPro,
                isVipWhitelisted = initialVip,
                settings = it.settings.copy(tempUnit = initialTempUnit),
                homeBlockOrder = initialBlockOrder,
                releaseUpdateNotice = initialUpdateNotice,
                customization = initialCustomization,
                appLanguage = resolvedLanguage,
                appLanguageOverride = languageOverride,
                isFirstLaunchPickerVisible = showFirstLaunch
            )
        }
        loadWeather(savedCity)
        inspectCity(savedCity)
        startCloudReleaseObserver()
        firebaseAuth?.addAuthStateListener(authStateListener)
    }

    private fun startCloudReleaseObserver() {
        if (cloudReleaseJob?.isActive == true) return
        cloudReleaseJob = viewModelScope.launch {
            cloudReleaseRepository.observeLatestRelease()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    _uiState.update {
                        it.copy(
                            cloudSyncError = rootError.localizedMessage
                                ?: AppStrings.forLanguage(it.appLanguage).cloudSyncErrorFallback
                        )
                    }
                }
                .collect { cloudRelease ->
                    if (cloudRelease != null) {
                        val cloudNotice = ReleaseUpdateNotice(
                            isAvailable = cloudRelease.isAvailable,
                            targetVersion = cloudRelease.targetVersion.ifBlank {
                                suggestNextVersion(BuildConfig.VERSION_NAME)
                            },
                            releaseNotes = cloudRelease.releaseNotes
                        )
                        CityPreferences.saveReleaseUpdateNotice(getApplication(), cloudNotice)

                        val incomingAccent = AppAccentTheme.fromName(cloudRelease.accentTheme)
                        val updatedConfig = _uiState.value.customization.copy(
                            accentTheme = incomingAccent,
                            appTitle = cloudRelease.appTitle.ifBlank { _uiState.value.customization.appTitle }
                        )
                        CityPreferences.saveCustomizationConfig(getApplication(), updatedConfig)

                        val emergencyMsg = cloudRelease.emergencyMessage.trim()
                        val emergencyId = cloudRelease.emergencyId.trim()
                        val hasEmergency = emergencyMsg.isNotBlank() && emergencyId.isNotBlank()
                        val dismissedId = CityPreferences.getDismissedEmergencyId(getApplication())
                        val isDismissed = hasEmergency && emergencyId == dismissedId
                        val shouldFirePush = hasEmergency && !isDismissed && emergencyId != lastBroadcastEmergencyId
                        if (shouldFirePush) {
                            lastBroadcastEmergencyId = emergencyId
                        }

                        _uiState.update { current ->
                            val strings = AppStrings.forLanguage(current.appLanguage)
                            current.copy(
                                releaseUpdateNotice = cloudNotice,
                                customization = updatedConfig,
                                emergencyAlertMessage = emergencyMsg,
                                emergencyAlertId = emergencyId,
                                isEmergencyAlertDismissed = isDismissed,
                                pendingEmergencyNotification = if (shouldFirePush) {
                                    "🚨 ${strings.emergencyBannerBadge}" to emergencyMsg
                                } else {
                                    current.pendingEmergencyNotification
                                },
                                cloudSyncError = null
                            )
                        }
                    }
                }
        }
    }

    private fun startOwnVipObserver() {
        stopOwnVipObserver()
        ownVipJob = viewModelScope.launch {
            cloudReleaseRepository.observeOwnVipStatus()
                .collect { isVip ->
                    CityPreferences.saveVipWhitelistedCache(getApplication(), isVip)
                    _uiState.update { it.copy(isVipWhitelisted = isVip) }
                }
        }
    }

    private fun stopOwnVipObserver() {
        ownVipJob?.cancel()
        ownVipJob = null
    }

    private fun stopCloudReleaseObserver() {
        cloudReleaseJob?.cancel()
        cloudReleaseJob = null
    }

    override fun onCleared() {
        super.onCleared()
        firebaseAuth?.removeAuthStateListener(authStateListener)
        stopCloudReleaseObserver()
        stopOwnVipObserver()
    }

    fun loadWeather(city: City = _uiState.value.selectedCity, isRefresh: Boolean = false) {
        viewModelScope.launch {
            if (isRefresh) {
                _uiState.update {
                    it.copy(
                        isRefreshing = true,
                        refreshAnimationCount = it.refreshAnimationCount + 1,
                        errorMessage = null
                    )
                }
            } else {
                _uiState.update { it.copy(isLoading = true, selectedCity = city, errorMessage = null) }
            }

            val result = repository.getWeatherData(city)
            result.onSuccess { data ->
                val currentLang = _uiState.value.appLanguage
                val strings = AppStrings.forLanguage(currentLang)
                val hazard = detectWeatherEmergency(data, strings)
                var weatherEmergencyPush: Pair<String, String>? = null
                if (hazard != null) {
                    val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    val dedupKey = "${city.id}_${hazard.first}_$todayKey"
                    if (!CityPreferences.hasNotifiedWeatherEmergency(getApplication(), dedupKey)) {
                        CityPreferences.markWeatherEmergencyNotified(getApplication(), dedupKey)
                        val title = "⚠️ ${strings.emergencyWeatherTitle}: ${city.localizedName(currentLang)}"
                        weatherEmergencyPush = title to hazard.second
                    }
                }
                _uiState.update {
                    it.copy(
                        selectedCity = city,
                        weatherData = data,
                        isLoading = false,
                        isRefreshing = false,
                        pendingEmergencyNotification = weatherEmergencyPush ?: it.pendingEmergencyNotification,
                        errorMessage = null
                    )
                }
                try {
                    DannyWeatherWidgetProvider.updateAllWidgets(getApplication())
                } catch (_: Exception) {
                    // ignore
                }
            }.onFailure { ex ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = ex.localizedMessage
                            ?: AppStrings.forLanguage(it.appLanguage).weatherLoadErrorFallback
                    )
                }
            }
        }
    }

    fun selectCity(city: City, switchToWeatherTab: Boolean = false) {
        CityPreferences.saveSelectedCity(getApplication(), city)
        _uiState.update {
            it.copy(
                isCityPickerVisible = false,
                searchQuery = "",
                searchResults = emptyList(),
                selectedTab = if (switchToWeatherTab) 0 else it.selectedTab
            )
        }
        loadWeather(city)
        inspectCity(city)
    }

    fun togglePinCity(city: City) {
        val currentPinned = _uiState.value.pinnedCities
        val exists = currentPinned.any { it.id == city.id }
        val updated = if (exists) {
            currentPinned.filterNot { it.id == city.id }
        } else {
            listOf(city) + currentPinned
        }
        CityPreferences.savePinnedCities(getApplication(), updated)
        _uiState.update { it.copy(pinnedCities = updated) }
    }

    fun inspectCity(city: City) {
        articleJob?.cancel()
        val langCode = _uiState.value.appLanguage.code
        _uiState.update {
            it.copy(
                inspectedCity = city,
                isLoadingArticle = true,
                cityArticle = if (it.cityArticle?.city?.id == city.id) it.cityArticle else null
            )
        }
        articleJob = viewModelScope.launch {
            val article = repository.getCityInfo(city, langCode)
            _uiState.update {
                if (it.inspectedCity.id == city.id) {
                    it.copy(cityArticle = article, isLoadingArticle = false)
                } else {
                    it
                }
            }
        }
    }

    fun selectTab(tabIndex: Int) {
        _uiState.update { it.copy(selectedTab = tabIndex) }
    }

    fun selectWorldRegion(region: WorldRegion) {
        _uiState.update { it.copy(selectedWorldRegion = region) }
    }

    fun toggleCityPicker(show: Boolean) {
        _uiState.update {
            it.copy(
                isCityPickerVisible = show,
                searchQuery = if (!show) "" else it.searchQuery,
                searchResults = if (!show) emptyList() else it.searchResults
            )
        }
    }

    fun completeFirstLaunchWithCity(city: City) {
        CityPreferences.setFirstLaunchCompleted(getApplication(), true)
        _uiState.update {
            it.copy(
                isFirstLaunchPickerVisible = false,
                searchQuery = "",
                searchResults = emptyList(),
                isSearching = false
            )
        }
        selectCity(city, switchToWeatherTab = true)
    }

    fun dismissFirstLaunchPicker() {
        CityPreferences.setFirstLaunchCompleted(getApplication(), true)
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                isFirstLaunchPickerVisible = false,
                searchQuery = "",
                searchResults = emptyList(),
                isSearching = false
            )
        }
    }

    fun updateAppLanguage(override: AppLanguage?) {
        CityPreferences.saveAppLanguageMode(getApplication(), override)
        val resolved = override ?: AppLanguage.fromConfiguration(getApplication())
        _uiState.update {
            it.copy(
                appLanguage = resolved,
                appLanguageOverride = override
            )
        }
        inspectCity(_uiState.value.inspectedCity)
        try {
            DannyWeatherWidgetProvider.updateAllWidgets(getApplication())
        } catch (_: Exception) {
            // ignore
        }
    }

    fun syncSystemLanguage() {
        val currentState = _uiState.value
        if (currentState.appLanguageOverride != null) return
        val systemLang = AppLanguage.fromConfiguration(getApplication())
        if (currentState.appLanguage != systemLang) {
            _uiState.update { it.copy(appLanguage = systemLang) }
            inspectCity(currentState.inspectedCity)
            try {
                DannyWeatherWidgetProvider.updateAllWidgets(getApplication())
            } catch (_: Exception) {
                // ignore
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(searchQuery = query, searchResults = emptyList(), isSearching = false) }
            return
        }
        val lang = _uiState.value.appLanguage
        val instantLocalMatches = filterCitiesLocally(
            cities = _uiState.value.presetCities,
            query = query,
            language = lang
        )
        _uiState.update {
            it.copy(
                searchQuery = query,
                searchResults = instantLocalMatches,
                isSearching = true
            )
        }
        searchJob = viewModelScope.launch {
            delay(220)
            val results = repository.searchCities(query, lang.code)
            _uiState.update { state ->
                if (state.searchQuery == query) {
                    state.copy(searchResults = results, isSearching = false)
                } else {
                    state
                }
            }
        }
    }

    fun updateTempUnit(unit: TemperatureUnit) {
        CityPreferences.saveTempUnit(getApplication(), unit)
        _uiState.update { it.copy(settings = it.settings.copy(tempUnit = unit)) }
        try {
            DannyWeatherWidgetProvider.updateAllWidgets(getApplication())
        } catch (_: Exception) {
            // ignore
        }
    }

    fun updatePressureUnit(unit: PressureUnit) {
        _uiState.update { it.copy(settings = it.settings.copy(pressureUnit = unit)) }
    }

    fun updateWindUnit(unit: WindUnit) {
        _uiState.update { it.copy(settings = it.settings.copy(windUnit = unit)) }
    }

    // Value formatting helpers
    fun formatTemp(tempC: Double): String {
        val unit = _uiState.value.settings.tempUnit
        return when (unit) {
            TemperatureUnit.CELSIUS -> {
                val round = Math.round(tempC).toInt()
                (if (round > 0) "+$round" else "$round") + "°"
            }
            TemperatureUnit.FAHRENHEIT -> {
                val tempF = (tempC * 9.0 / 5.0) + 32.0
                val round = Math.round(tempF).toInt()
                "$round°F"
            }
        }
    }

    fun formatPressure(pressureHpa: Double): String {
        val unit = _uiState.value.settings.pressureUnit
        val isUk = _uiState.value.appLanguage == AppLanguage.UKRAINIAN
        return when (unit) {
            PressureUnit.HPA -> if (isUk) "${Math.round(pressureHpa)} гПа" else "${Math.round(pressureHpa)} hPa"
            PressureUnit.MMHG -> {
                val mmHg = pressureHpa * 0.750062
                if (isUk) "${Math.round(mmHg)} мм рт. ст." else "${Math.round(mmHg)} mmHg"
            }
        }
    }

    fun formatWind(windKmh: Double): String {
        val unit = _uiState.value.settings.windUnit
        val isUk = _uiState.value.appLanguage == AppLanguage.UKRAINIAN
        return when (unit) {
            WindUnit.KMH -> if (isUk) "${String.format("%.1f", windKmh)} км/год" else "${String.format("%.1f", windKmh)} km/h"
            WindUnit.MS -> {
                val ms = windKmh / 3.6
                if (isUk) "${String.format("%.1f", ms)} м/с" else "${String.format("%.1f", ms)} m/s"
            }
        }
    }

    fun dismissUpdateBannerLocally() {
        val hiddenNotice = _uiState.value.releaseUpdateNotice.copy(isAvailable = false)
        CityPreferences.saveReleaseUpdateNotice(getApplication(), hiddenNotice)
        _uiState.update {
            it.copy(
                releaseUpdateNotice = hiddenNotice,
                isAccountUpdateBannerDismissed = true
            )
        }
    }

    fun triggerManualAccountUpdateNotice() {
        _uiState.update {
            it.copy(
                isAccountUpdateBannerDismissed = false,
                pendingConnectedAccountNotice = true
            )
        }
    }

    fun consumePendingConnectedAccountNotice() {
        _uiState.update { it.copy(pendingConnectedAccountNotice = false) }
    }

    fun dismissEmergencyAlertLocally() {
        val currentId = _uiState.value.emergencyAlertId
        if (currentId.isNotBlank()) {
            CityPreferences.saveDismissedEmergencyId(getApplication(), currentId)
        }
        _uiState.update { it.copy(isEmergencyAlertDismissed = true) }
    }

    fun consumePendingEmergencyNotification() {
        _uiState.update { it.copy(pendingEmergencyNotification = null) }
    }

    companion object {
        fun swapHomeBlocks(
            order: List<WeatherHomeBlock>,
            index: Int,
            delta: Int
        ): List<WeatherHomeBlock> {
            val target = index + delta
            if (index !in order.indices || target !in order.indices || index == target) return order
            return order.toMutableList().apply {
                val moved = this[index]
                this[index] = this[target]
                this[target] = moved
            }
        }

        fun suggestNextVersion(current: String): String {
            val numeric = Regex("""(\d+)\.(\d+)""").find(current)
            if (numeric != null) {
                val major = numeric.groupValues[1].toIntOrNull() ?: 2
                val minor = numeric.groupValues[2].toIntOrNull() ?: 0
                return "$major.${minor + 1}"
            }
            return "2.1"
        }

        fun isCloudVersionNewer(cloudVersion: String, installedVersion: String): Boolean {
            val cloudParts = parseVersionParts(cloudVersion)
            val installedParts = parseVersionParts(installedVersion)
            if (cloudParts.isEmpty() || installedParts.isEmpty()) return false
            val maxLen = maxOf(cloudParts.size, installedParts.size)
            for (i in 0 until maxLen) {
                val c = cloudParts.getOrElse(i) { 0 }
                val inst = installedParts.getOrElse(i) { 0 }
                if (c != inst) return c > inst
            }
            return false
        }

        private fun parseVersionParts(raw: String): List<Int> {
            val clean = Regex("""\d+(?:\.\d+)*""").find(raw.trim())?.value ?: return emptyList()
            return clean.split(".").mapNotNull { it.toIntOrNull() }
        }

        fun buildReleaseNotesFromOrder(order: List<WeatherHomeBlock>): String {
            val blocksLabel = order.joinToString(" → ") { it.titleUk }
            return "Оновлено порядок карток ($blocksLabel), покращено стабільність віджетів головного екрана та продуктивність Danny Weather."
        }

        fun detectWeatherEmergency(
            data: FullWeatherData,
            strings: AppStrings
        ): Pair<String, String>? {
            val current = data.current
            val aqi = data.airQuality?.europeanAqi ?: 0
            return when {
                current.condition.skyType == SkyType.THUNDERSTORM ->
                    "thunderstorm" to strings.emergencyThunderstormBody
                current.condition.skyType == SkyType.HEAVY_RAIN ||
                    current.condition.code in setOf(65, 82, 86, 96, 99) ->
                    "heavy_rain" to strings.emergencyHeavyRainBody
                current.windSpeedKmh >= 55.0 ->
                    "wind" to strings.emergencyHighWindBody
                current.tempCelsius >= 36.0 ->
                    "heat" to strings.emergencyExtremeHeatBody
                current.tempCelsius <= -18.0 ->
                    "cold" to strings.emergencyExtremeColdBody
                aqi >= 100 ->
                    "aqi" to strings.emergencyBadAqiBody
                else -> null
            }
        }
    }
}
