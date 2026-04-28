package com.hit.box.main

import com.hit.box.helper.apicall.ApiService
import com.hit.box.helper.apicall.BaseRepository
import com.hit.box.helper.apicall.Resource
import com.hit.box.helper.apicall.RetrofitClient
import com.hit.box.model.HomeResponse

interface MainRepository {
    suspend fun getHomeData(): Resource<HomeResponse>
    suspend fun unlockMegaOffer(offerId: String, slug: String): Resource<com.hit.box.model.UnlockMegaOfferResponse>
}

class MainRepositoryImpl(
    private val apiService: ApiService = RetrofitClient.apiService
) : BaseRepository(), MainRepository {

    override suspend fun getHomeData(): Resource<HomeResponse> {
        return safeApiCall { apiService.getHomeData() }
    }

    override suspend fun unlockMegaOffer(offerId: String, slug: String): Resource<com.hit.box.model.UnlockMegaOfferResponse> {
        return safeApiCall { apiService.unlockMegaOffer(offerId, slug) }
    }
}
