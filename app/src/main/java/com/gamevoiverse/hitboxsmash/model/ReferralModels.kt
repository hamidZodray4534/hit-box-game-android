package com.gamevoiverse.hitboxsmash.model

import com.google.gson.annotations.SerializedName

data class ReferralTrackRequest(
    @SerializedName("referral_code")
    val referralCode: String,
    @SerializedName("device_id")
    val deviceId: String? = null
)

data class ReferralTrackResponse(
    @SerializedName("success")
    val success: Boolean,
    @SerializedName("message")
    val message: String?
)
