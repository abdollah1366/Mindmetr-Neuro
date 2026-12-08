package ir.mindmetr.neuro

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.mindmetr.neuro.common.Connectivity
import ir.mindmetr.neuro.datastore.Settings
import ir.mindmetr.neuro.model.Profile
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import retrofit2.HttpException

enum class UiNotice { NETWORK, AUTH, CONFLICT, INVALID, GENERIC, LOGIN_REQUIRED, SAVED }

@HiltViewModel
class NeuroViewModel @Inject constructor(
    private val repository: LearningRepository,
    private val settings: Settings,
    connectivity: Connectivity,
) : ViewModel() {
    val catalog = repository.catalog.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val online = connectivity.online.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val language = settings.language.stateIn(viewModelScope, SharingStarted.Eagerly, "fa-IR")
    val theme = settings.theme.stateIn(viewModelScope, SharingStarted.Eagerly, "system")
    private val account = MutableStateFlow<String?>(null)
    val accountId = account.asStateFlow()
    private val profileState = MutableStateFlow<Profile?>(null)
    val profile = profileState.asStateFlow()
    private val learningState = MutableStateFlow(LearningState())
    val learning = learningState.asStateFlow()
    private val refreshing = MutableStateFlow(false)
    val loading = refreshing.asStateFlow()
    private val catalogError = MutableStateFlow(false)
    val loadFailed = catalogError.asStateFlow()
    private val notices = MutableSharedFlow<UiNotice>(extraBufferCapacity = 1)
    val messages = notices.asSharedFlow()
    private val linkState = MutableStateFlow<String?>(null)
    val link = linkState.asStateFlow()

    init {
        viewModelScope.launch {
            account.value = repository.activeAccount()
            repository.schedule()
            repository.enqueue()
            if (account.value != null) {
                try { profileState.value = repository.profile() }
                catch (_: java.io.IOException) { /* The encrypted session supports offline learning. */ }
                catch (_: HttpException) { /* The user can retry after reconnecting. */ }
            }
        }
        viewModelScope.launch {
            account.collectLatest { id ->
                learningState.value = LearningState()
                if (id != null) repository.learning(id).collect { learningState.value = it }
            }
        }
        refresh()
    }

    fun refresh() {
        if (refreshing.value) return
        refreshing.value = true
        viewModelScope.launch {
            try {
                repository.refreshCatalog()
                catalogError.value = false
                if (account.value != null) {
                    repository.enqueue()
                    try { profileState.value = repository.profile() }
                    catch (_: java.io.IOException) { /* Keep the last known profile. */ }
                    catch (_: HttpException) { /* Content is still available. */ }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                catalogError.value = true
            } finally { refreshing.value = false }
        }
    }

    fun authenticate(user: String, password: String, audience: String?, consent: Boolean) = perform {
        account.value = repository.logIn(user.trim(), password, audience, consent)
        profileState.value = repository.profile()
    }

    fun signOut(delete: Boolean) = perform {
        repository.signOut(delete)
        account.value = null
        profileState.value = null
        linkState.value = null
    }

    fun preferences(audience: String, consent: Boolean) = perform {
        profileState.value = repository.preferences(audience, consent)
    }

    fun language(tag: String) = perform { settings.language(tag) }
    fun theme(theme: String) = perform { settings.theme(theme) }
    fun download(id: String, saved: Boolean) = perform { repository.download(id, saved) }
    fun queue(kind: String, id: String, value: String) {
        if (account.value == null) notices.tryEmit(UiNotice.LOGIN_REQUIRED)
        else perform {
            repository.queue(kind, id, value)
            notices.emit(UiNotice.SAVED)
        }
    }

    fun requestLink() = perform { linkState.value = repository.linkCode().token }
    fun unlink() = perform { repository.unlink(); linkState.value = null }

    private fun perform(action: suspend () -> Unit) = viewModelScope.launch {
        try {
            action()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            notices.emit(when (error) {
                is java.io.IOException -> UiNotice.NETWORK
                is ConsentRequiredException -> UiNotice.AUTH
                is HttpException -> when (error.code()) {
                    401, 403 -> UiNotice.AUTH
                    409 -> UiNotice.CONFLICT
                    422 -> UiNotice.INVALID
                    else -> UiNotice.GENERIC
                }
                else -> UiNotice.GENERIC
            })
        }
    }
}
