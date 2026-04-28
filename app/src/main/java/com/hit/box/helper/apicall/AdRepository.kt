package com.hit.box.helper.apicall

import com.hit.box.model.AdxUpdateRequest
import com.hit.box.model.AdxUpdateResponse
import com.hit.box.model.CoinCreditResponse
import com.hit.box.model.TrackAdsRequest

/**
 * Repository for handling Ad-related API calls.
 * Uses the existing ApiService.
 */
class AdRepository(
    private val apiService: ApiService = RetrofitClient.apiService
) : BaseRepository() {

    suspend fun updateAdx(request: AdxUpdateRequest): Resource<AdxUpdateResponse> {
        return safeApiCall { apiService.updateAdx(request) }
    }

    suspend fun trackDtAds(request: TrackAdsRequest): Resource<CoinCreditResponse> {
        return safeApiCall { apiService.trackDtAds(request) }
    }

    suspend fun creditMegaOffer(offerId: String): Resource<CoinCreditResponse> {
        return safeApiCall { apiService.addMegaOffer(offerId,"mega_offer") }
    }
}
