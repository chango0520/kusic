package com.kusic.app.ui.screens.login

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kusic.app.KusicApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class QrLoginStatus {
    IDLE,
    LOADING,
    WAITING,
    SCANNED,
    EXPIRED,
    SUCCESS,
    ERROR,
}

data class LoginUiState(
    val qrStatus: QrLoginStatus = QrLoginStatus.IDLE,
    val qrContent: String? = null,
    val qrError: String? = null,
    val isLoggedIn: Boolean = false,
    val cookieInput: String = "",
    val isVerifyingCookie: Boolean = false,
    val cookieError: String? = null,
)

class LoginViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as KusicApp).container
    private val authRepository = container.authRepository

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    private var qrJob: Job? = null
    private var cookieJob: Job? = null

    fun refreshQr() {
        qrJob?.cancel()
        _state.update {
            it.copy(
                qrStatus = QrLoginStatus.LOADING,
                qrContent = null,
                qrError = null,
            )
        }
        qrJob = viewModelScope.launch {
            val key = authRepository.createQrKey()
            if (key == null) {
                _state.update {
                    it.copy(
                        qrStatus = QrLoginStatus.ERROR,
                        qrError = "获取二维码失败，请重试",
                    )
                }
                return@launch
            }
            _state.update {
                it.copy(
                    qrContent = "https://music.163.com/login?codekey=$key",
                    qrStatus = QrLoginStatus.WAITING,
                )
            }
            pollQrStatus(key)
        }
    }

    private suspend fun pollQrStatus(key: String) {
        var failures = 0
        while (true) {
            delay(2000)
            val code = authRepository.checkQrStatus(key)
            when (code) {
                800 -> {
                    _state.update { it.copy(qrStatus = QrLoginStatus.EXPIRED) }
                    return
                }
                801 -> {
                    failures = 0
                    _state.update { it.copy(qrStatus = QrLoginStatus.WAITING) }
                }
                802 -> {
                    failures = 0
                    _state.update { it.copy(qrStatus = QrLoginStatus.SCANNED) }
                }
                803 -> {
                    val profile = authRepository.refreshProfile()
                    _state.update {
                        it.copy(
                            qrStatus = if (profile != null) QrLoginStatus.SUCCESS else QrLoginStatus.ERROR,
                            qrError = if (profile == null) "登录成功但获取用户信息失败" else null,
                            isLoggedIn = profile != null,
                        )
                    }
                    return
                }
                else -> {
                    failures++
                    if (failures >= 3) {
                        _state.update {
                            it.copy(
                                qrStatus = QrLoginStatus.ERROR,
                                qrError = "网络错误，请点击刷新二维码",
                            )
                        }
                        return
                    }
                }
            }
        }
    }

    fun onCookieInputChange(value: String) {
        _state.update {
            it.copy(
                cookieInput = value,
                cookieError = null,
            )
        }
    }

    fun loginWithCookie() {
        val input = _state.value.cookieInput.trim()
        if (input.isEmpty()) {
            _state.update { it.copy(cookieError = "请输入 MUSIC_U") }
            return
        }
        cookieJob?.cancel()
        _state.update { it.copy(isVerifyingCookie = true, cookieError = null) }
        cookieJob = viewModelScope.launch {
            val profile = authRepository.loginWithManualCookie(input)
            if (profile != null) {
                _state.update {
                    it.copy(
                        isVerifyingCookie = false,
                        isLoggedIn = true,
                        cookieError = null,
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isVerifyingCookie = false,
                        cookieError = "Cookie 无效或已过期",
                    )
                }
            }
        }
    }
}
