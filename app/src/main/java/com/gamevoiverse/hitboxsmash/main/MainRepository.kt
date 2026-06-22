package com.gamevoiverse.hitboxsmash.main

import com.gamevoiverse.hitboxsmash.helper.apicall.ApiService
import com.gamevoiverse.hitboxsmash.helper.apicall.BaseRepository
import com.gamevoiverse.hitboxsmash.helper.apicall.Resource
import com.gamevoiverse.hitboxsmash.helper.apicall.RetrofitClient
import com.gamevoiverse.hitboxsmash.model.HomeResponse

interface MainRepository {
    suspend fun getHomeData(offerData: String): Resource<HomeResponse>
    suspend fun unlockMegaOffer(offerId: String, slug: String): Resource<com.gamevoiverse.hitboxsmash.model.UnlockMegaOfferResponse>
}

class MainRepositoryImpl(
    private val apiService: ApiService = RetrofitClient.apiService
) : BaseRepository(), MainRepository {

    override suspend fun getHomeData(offerData: String): Resource<HomeResponse> {
        return safeApiCall { apiService.getHomeData(offerData) }
    }

    override suspend fun unlockMegaOffer(offerId: String, slug: String): Resource<com.gamevoiverse.hitboxsmash.model.UnlockMegaOfferResponse> {
        return safeApiCall { apiService.unlockMegaOffer(offerId, slug) }
    }
}
