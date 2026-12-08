package ru.nto.guestmanagement.mobile.ui.login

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

private val CODE_FORMAT = Regex("^[A-Za-z0-9]{4}$")

internal fun isValidCode(code: String): Boolean = CODE_FORMAT.matches(code)

class LoginViewModel(
    private val container: AppContainer,
    sessionExpired: Boolean,
) : ViewModel() {
    private val api = RequestsApi(container.httpClient)

    var code by mutableStateOf("")
        private set
    var loading by mutableStateOf(false)
        private set

    var error by mutableStateOf<Int?>(null)
        private set

    var loggedIn by mutableStateOf(false)
        private set

    val canSubmit: Boolean get() = !loading && !loggedIn && isValidCode(code)

    init {
        if (!sessionExpired) {
            viewModelScope.launch {
                val saved = runCatching { container.session.current() }.getOrNull()
                if (!saved.isNullOrEmpty() && !loading) loggedIn = true
            }
        }
    }

    fun onCodeChange(value: String) {
        code = value
        error = null
    }

    fun submit() {
        val attempt = code
        if (loading || loggedIn || !isValidCode(attempt)) return
        loading = true
        error = null
        viewModelScope.launch {
            when (api.auth(attempt)) {
                is ApiResult.Success -> {
                    container.session.save(attempt)
                    loggedIn = true
                    return@launch
                }
                ApiResult.Unauthorized -> error = R.string.login_error_unknown_code
                ApiResult.Network, is ApiResult.Failure -> error = R.string.login_error_network
                else -> error = R.string.login_error_other
            }
            loading = false
        }
    }
}
