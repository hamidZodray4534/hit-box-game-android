package com.gamevoiverse.hitbox.main

import com.gamevoiverse.hitbox.helper.apicall.ApiService
import com.gamevoiverse.hitbox.helper.apicall.BaseRepository
import com.gamevoiverse.hitbox.helper.apicall.Resource
import com.gamevoiverse.hitbox.helper.apicall.RetrofitClient
import com.gamevoiverse.hitbox.model.HomeResponse

interface MainRepository {
    suspend fun getHomeData(): Resource<HomeResponse>
    suspend fun unlockMegaOffer(offerId: String, slug: String): Resource<com.gamevoiverse.hitbox.model.UnlockMegaOfferResponse>
}

class MainRepositoryImpl(
    private val apiService: ApiService = RetrofitClient.apiService
) : BaseRepository(), MainRepository {

    override suspend fun getHomeData(): Resource<HomeResponse> {
        return safeApiCall { apiService.getHomeData() }
    }

    override suspend fun unlockMegaOffer(offerId: String, slug: String): Resource<com.gamevoiverse.hitbox.model.UnlockMegaOfferResponse> {
        return safeApiCall { apiService.unlockMegaOffer(offerId, slug) }
    }
}
