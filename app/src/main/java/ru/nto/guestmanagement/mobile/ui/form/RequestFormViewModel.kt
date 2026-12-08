package ru.nto.guestmanagement.mobile.ui.form

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.di.AppContainer

class RequestFormViewModel(private val container: AppContainer) : ViewModel() {
    private val api = RequestsApi(container.httpClient)
    private var attempted = false
    private var code: String? = null

    var input by mutableStateOf(FormInput())
        private set
    var clientErrors by mutableStateOf<Map<FormField, Int>>(emptyMap())
        private set
    var serverErrors by mutableStateOf<Map<FormField, String>>(emptyMap())
        private set
    var commonError by mutableStateOf<Int?>(null)
        private set
    var submitting by mutableStateOf(false)
        private set
    var created by mutableStateOf(false)
        private set
    var sessionExpired by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            if (code == null) code = runCatching { container.session.current() }.getOrNull()
        }
    }

    fun update(field: FormField, value: String) {
        if (input[field] == value) return
        input = input.with(field, value)
        if (field in serverErrors) serverErrors = serverErrors - field
        if (attempted) clientErrors = validateForm(input, container.timeProvider.now()).errors
    }

    fun submit() {
        if (submitting || created || sessionExpired) return
        attempted = true
        commonError = null
        val result = validateForm(input, container.timeProvider.now())
        clientErrors = result.errors
        val body = result.body ?: return

        submitting = true
        serverErrors = emptyMap()
        viewModelScope.launch {
            val code = employeeCode()
            if (code == null) {
                expire()
                return@launch
            }
            when (val response = api.create(code, body)) {
                is ApiResult.Success -> {
                    created = true
                    return@launch
                }
                is ApiResult.FieldErrors -> {
                    serverErrors = response.errors.mapNotNull { (key, message) ->
                        FormField.byApiKey(key)?.let { it to message }
                    }.toMap()
                    if (serverErrors.isEmpty()) commonError = R.string.form_error_other
                }
                is ApiResult.Conflict -> commonError = R.string.form_error_duplicate
                ApiResult.Unauthorized -> {
                    expire()
                    return@launch
                }
                ApiResult.Network -> commonError = R.string.form_error_network
                is ApiResult.Failure -> commonError = R.string.form_error_network
                ApiResult.NotFound -> commonError = R.string.form_error_other
            }
            submitting = false
        }
    }

    private suspend fun employeeCode(): String? = code ?: container.session.current().also { code = it }

    private suspend fun expire() {
        code = null
        container.session.clear()
        sessionExpired = true
    }
}
