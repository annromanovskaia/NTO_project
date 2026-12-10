package ru.nto.guestmanagement.mobile.ui.details

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestDetails
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate

internal const val DETAILS_NOT_FOUND = "Заявка не найдена"

class RequestDetailsViewModel(
    private val container: AppContainer,
    private val requestId: Long,
) : ViewModel() {
    private val api = RequestsApi(container.httpClient)
    private val gate = RefreshGate()
    private var code: String? = null

    var details by mutableStateOf<RequestDetails?>(null)
        private set
    var loading by mutableStateOf(false)
        private set

    var initialError by mutableStateOf(false)
        private set
    var notFound by mutableStateOf(false)
        private set

    var offline by mutableStateOf(false)
        private set

    var confirmVisible by mutableStateOf(false)
        private set
    var cancelling by mutableStateOf(false)
        private set

    var cancelError by mutableStateOf<Int?>(null)
        private set

    var sessionExpired by mutableStateOf(false)
        private set

    val canCancel: Boolean get() = details?.status == RequestStatus.PENDING

    init {
        viewModelScope.launch {
            if (code == null) code = runCatching { container.session.current() }.getOrNull()
        }
    }

    fun refresh() {
        if (sessionExpired) return
        gate.launch(viewModelScope) {
            loading = true
            load()
            loading = false
        }
    }

    fun askCancel() {
        if (canCancel && !cancelling) confirmVisible = true
    }

    fun dismissCancel() {
        confirmVisible = false
    }

    fun confirmCancel() {
        confirmVisible = false
        if (cancelling || !canCancel || sessionExpired) return
        cancelling = true
        viewModelScope.launch {
            val code = employeeCode()
            if (code == null) {
                expire()
                return@launch
            }
            when (val result = api.cancel(code, requestId)) {
                is ApiResult.Success -> {
                    details = result.value
                    cancelError = null
                    offline = false
                }
                is ApiResult.Conflict -> {
                    cancelError = R.string.details_cancel_conflict
                    reloadNow()
                }
                ApiResult.Unauthorized -> expire()
                ApiResult.Network, is ApiResult.Failure -> cancelError = R.string.details_cancel_network
                ApiResult.NotFound -> {
                    cancelError = R.string.details_cancel_other
                    reloadNow()
                }
                is ApiResult.FieldErrors -> cancelError = R.string.details_cancel_other
            }
            cancelling = false
        }
    }

    private fun reloadNow() {
        gate.cancel()
        refresh()
    }

    private suspend fun employeeCode(): String? = code ?: container.session.current().also { code = it }

    private suspend fun load() {
        val code = employeeCode()
        if (code == null) {
            expire()
            return
        }
        when (val result = api.get(code, requestId)) {
            is ApiResult.Success -> {
                details = result.value
                initialError = false
                notFound = false
                offline = false
            }
            ApiResult.Unauthorized -> expire()
            else -> if (details == null) {
                offline = false
                initialError = true
                notFound = result == ApiResult.NotFound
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
