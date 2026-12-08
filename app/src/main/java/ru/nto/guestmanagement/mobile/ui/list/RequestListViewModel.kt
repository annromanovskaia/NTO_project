package ru.nto.guestmanagement.mobile.ui.list

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestSummary
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate

enum class ListFilter(val status: RequestStatus?, val label: Int, val tag: String) {
    ALL(null, R.string.filter_all, TestIds.REQUESTS_FILTER_ALL),
    PENDING(RequestStatus.PENDING, R.string.filter_pending, TestIds.REQUESTS_FILTER_PENDING),
    APPROVED(RequestStatus.APPROVED, R.string.filter_approved, TestIds.REQUESTS_FILTER_APPROVED),
    REJECTED(RequestStatus.REJECTED, R.string.filter_rejected, TestIds.REQUESTS_FILTER_REJECTED),
    CANCELLED(RequestStatus.CANCELLED, R.string.filter_cancelled, TestIds.REQUESTS_FILTER_CANCELLED),
}

class RequestListViewModel(private val container: AppContainer) : ViewModel() {
    private val api = RequestsApi(container.httpClient)
    private val gate = RefreshGate()
    private var code: String? = null

    var filter by mutableStateOf(ListFilter.ALL)
        private set

    var items by mutableStateOf<List<RequestSummary>?>(null)
        private set
    var loading by mutableStateOf(false)
        private set

    var initialError by mutableStateOf(false)
        private set

    var offline by mutableStateOf(false)
        private set

    var sessionExpired by mutableStateOf(false)
        private set
    var loggedOut by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            if (code == null) code = runCatching { container.session.current() }.getOrNull()
        }
    }

    fun refresh() {
        if (sessionExpired || loggedOut) return
        gate.launch(viewModelScope) {
            loading = true
            load(filter)
            loading = false
        }
    }

    fun selectFilter(value: ListFilter) {
        if (value == filter) {
            refresh()
            return
        }
        gate.cancel()
        filter = value
        items = null
        initialError = false
        offline = false
        refresh()
    }

    fun logout() {
        if (loggedOut) return
        gate.cancel()
        code = null
        viewModelScope.launch {
            container.session.clear()
            loggedOut = true
        }
    }

    private suspend fun employeeCode(): String? = code ?: container.session.current().also { code = it }

    private suspend fun load(requested: ListFilter) {
        val code = employeeCode()
        if (code == null) {
            expire()
            return
        }
        val result = api.list(code, requested.status)
        if (requested != filter) return
        when (result) {
            is ApiResult.Success -> {
                items = result.value
                initialError = false
                offline = false
            }
            ApiResult.Unauthorized -> expire()
            else -> if (items == null) {
                offline = false
                initialError = true
            } else {
                initialError = false
                offline = true
            }
        }
    }

    private suspend fun expire() {
        code = null
        container.session.clear()
        sessionExpired = true
    }
}
