package com.kusic.app.model

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val userId: Long = 0L,
    val nickname: String = "",
    val avatarUrl: String = "",
    val vipType: Int = 0,
) {
    val isLoggedIn: Boolean get() = userId > 0L
    val isVip: Boolean get() = vipType > 0
}
