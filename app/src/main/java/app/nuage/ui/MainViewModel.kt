package app.nuage.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.nuage.NuageApp
import app.nuage.data.Locator
import app.nuage.data.OpenMeteo
import app.nuage.data.Place
import app.nuage.widget.NuageWidget
import app.nuage.work.Background
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NuageApp
    val store = app.store
    val repo = app.repo
    val updater = app.updater

    /** Pages affichées : « Ma position » d'abord (si utilisée), puis les villes enregistrées. */
    val pages: StateFlow<List<Place>> = combine(store.useLocation, store.current, store.places, store.locationName) { use, current, places, nameMode ->
        // Nom de la ville masqué (captures d'écran) : la page s'appelle simplement « Ma position »
        val here = if (use) listOf((current ?: Place(Place.CURRENT_ID, Place.CURRENT_LABEL, "", 0.0, 0.0, isCurrent = true))
            .let { it.copy(name = it.shownName(nameMode)) }) else emptyList()
        here + places
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val states = repo.states
    val locating = repo.locating
    val locationProblem = repo.locationProblem

    private val _locationDenied = MutableStateFlow(false)
    /** La position est utilisée mais l'autorisation manque. */
    val locationDenied: StateFlow<Boolean> = _locationDenied.asStateFlow()

    private var refreshJob: Job? = null

    /** À l'ouverture (et au retour dans l'appli) : position puis prévisions de tous les lieux. */
    fun refreshAll(force: Boolean = false) {
        if (refreshJob?.isActive == true && !force) return
        refreshJob?.cancel() // une seule mise à jour générale à la fois
        refreshJob = viewModelScope.launch {
            pages.value.forEach { if (!it.isCurrent || it.lat != 0.0 || it.lon != 0.0) repo.loadCached(it) }
            // La position (parfois longue sur GrapheneOS : GPS seul) ne retarde pas les villes enregistrées
            val located = if (store.useLocation.value) launch {
                _locationDenied.value = !Locator.hasPermission(app)
                if (!_locationDenied.value) repo.locate(force)
                updateWidget()
            } else null
            pages.value.filterNot { it.isCurrent }.forEach { repo.refresh(it, force) }
            updateWidget()
            located?.join()
        }
    }

    /** Glisser vers le bas sur une page : mise à jour de ce lieu uniquement. */
    fun refresh(place: Place) {
        viewModelScope.launch {
            if (place.isCurrent) {
                _locationDenied.value = !Locator.hasPermission(app)
                if (!_locationDenied.value) repo.locate(force = true)
            } else repo.refresh(place, force = true)
            updateWidget()
        }
    }

    private fun updateWidget() {
        NuageWidget.updateAll(app)
        Background.primaryPlace(app)?.let { Background.notifyAlerts(app, it) }
    }

    private val _openPlace = MutableStateFlow<String?>(null)
    /** Lieu à afficher (ouvert depuis un widget ou une notification), consommé par l'écran. */
    val openPlace: StateFlow<String?> = _openPlace.asStateFlow()
    fun requestPlace(id: String?) { _openPlace.value = id }
    fun consumeOpenPlace() { _openPlace.value = null }

    /** Unités d'affichage : réenregistrées, puis widgets redessinés. */
    fun setUnits(u: app.nuage.data.Units.Settings) {
        store.setUnits(u)
        NuageWidget.updateAll(app)
    }

    fun onLocationPermissionResult() = refreshAll(force = true)

    // ---------------------------------------------------------------- Recherche de villes

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val _results = MutableStateFlow<List<Place>?>(null)
    /** null = rien cherché ; liste vide = aucun résultat. */
    val results: StateFlow<List<Place>?> = _results.asStateFlow()
    private val _searchError = MutableStateFlow(false)
    val searchError: StateFlow<Boolean> = _searchError.asStateFlow()
    private var searchJob: Job? = null

    @OptIn(FlowPreview::class)
    fun setQuery(q: String) {
        _query.value = q
        searchJob?.cancel()
        if (q.trim().length < 2) { _results.value = null; return }
        searchJob = viewModelScope.launch {
            delay(350) // on attend la fin de la frappe
            _searchError.value = false
            _results.value = runCatching { OpenMeteo.searchPlaces(q) }.onFailure { _searchError.value = true }.getOrDefault(emptyList())
        }
    }

    fun addPlace(p: Place) {
        store.addPlace(p)
        setQuery("")
        viewModelScope.launch { repo.refresh(p) }
    }

    fun removePlace(id: String) {
        store.removePlace(id)
        // Un widget qui affichait cette ville repasse aussitôt en automatique
        NuageWidget.updateAll(app)
    }
    fun movePlace(id: String, delta: Int) = store.movePlace(id, delta)

    fun checkUpdate() { viewModelScope.launch { updater.check() } }
    fun installUpdate(r: app.nuage.update.Updater.Release) { app.scope.launch { updater.downloadAndInstall(r) } }
}
