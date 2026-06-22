package com.gamevoiverse.hitboxsmash.helper.apicall


import com.gamevoiverse.hitboxsmash.model.AdxUpdateRequest
import com.gamevoiverse.hitboxsmash.model.AdxUpdateResponse
import com.gamevoiverse.hitboxsmash.model.CoinCreditResponse
import com.gamevoiverse.hitboxsmash.model.HomeResponse
import com.gamevoiverse.hitboxsmash.model.LoginResponse
import com.gamevoiverse.hitboxsmash.model.MegaOfferResponse
import com.gamevoiverse.hitboxsmash.model.PlayGameResponse
import com.gamevoiverse.hitboxsmash.model.ReferralTrackRequest
import com.gamevoiverse.hitboxsmash.model.ReferralTrackResponse
import com.gamevoiverse.hitboxsmash.model.SignupRequest
import com.gamevoiverse.hitboxsmash.model.SplashResponse
import com.gamevoiverse.hitboxsmash.model.TrackAdsRequest
import com.gamevoiverse.hitboxsmash.model.UnlockMegaOfferResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface ApiService {

    @GET("offers")
    suspend fun getOffer(@Query("slug") slug: String = "mega-offer"): Response<MegaOfferResponse>

    @GET("home-page")
    suspend fun getHomeData(@Query("offer_data") offerData: String): Response<HomeResponse>
    @GET("splash-screen")
    suspend fun getSplashData(): Response<SplashResponse>

    @POST("play-game")
    suspend fun playGameCredit(@Query("slug") slug: String): Response<PlayGameResponse>

    @POST("login")
    suspend fun login(): Response<LoginResponse>

    @POST("auth/signup")
    suspend fun signUp(@Body request: SignupRequest): Response<LoginResponse>

    @POST("adx/update")
    suspend fun updateAdx(@Body request: AdxUpdateRequest): Response<AdxUpdateResponse>

    @POST("track/dt-ads")
    suspend fun trackDtAds(@Body request: TrackAdsRequest): Response<CoinCreditResponse>

    @FormUrlEncoded
    @POST("offers/mega-offer/credit")
    suspend fun addMegaOffer(
        @Field("offer_id") offerId: String,
        @Field("slug") offerType: String,
        @Field("clickId") clickId: String,
        @Field("subId") subId: String,
        @Field("offer_data") offerData: String
    ): Response<CoinCreditResponse>

    @FormUrlEncoded
    @POST("offers/mega-offer/unlock")
    suspend fun unlockMegaOffer(
        @Field("offer_id") offerId: String,
        @Field("slug") slug: String
    ): Response<UnlockMegaOfferResponse>


}