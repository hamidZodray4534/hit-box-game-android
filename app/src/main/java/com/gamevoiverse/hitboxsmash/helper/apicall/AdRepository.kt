package com.gamevoiverse.hitboxsmash.helper.apicall

import com.gamevoiverse.hitboxsmash.model.AdxUpdateRequest
import com.gamevoiverse.hitboxsmash.model.AdxUpdateResponse
import com.gamevoiverse.hitboxsmash.model.CoinCreditResponse
import com.gamevoiverse.hitboxsmash.model.TrackAdsRequest


class AdRepository(
    private val apiService: ApiService = RetrofitClient.apiService
) : BaseRepository() {

    suspend fun updateAdx(request: AdxUpdateRequest): Resource<AdxUpdateResponse> {
        return safeApiCall { apiService.updateAdx(request) }
    }

    suspend fun trackDtAds(request: TrackAdsRequest): Resource<CoinCreditResponse> {
        return safeApiCall { apiService.trackDtAds(request) }
    }

    suspend fun creditMegaOffer(offerId: String,clickId: String,subId: String, offerData: String): Resource<CoinCreditResponse> {
        return safeApiCall { apiService.addMegaOffer(offerId,"mega_offer",clickId,subId, offerData) }
    }
}
