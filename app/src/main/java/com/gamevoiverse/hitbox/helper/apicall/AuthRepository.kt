package com.gamevoiverse.hitbox.helper.apicall

import com.gamevoiverse.hitbox.model.LoginResponse
import com.gamevoiverse.hitbox.model.SignupRequest

/**
 * Interface detailing exact Network interaction demands for Auth
 */
import com.gamevoiverse.hitbox.model.SplashResponse

/**
 * Interface detailing exact Network interaction demands for Auth
 */
interface AuthRepository {
    suspend fun signUp(request: SignupRequest): Resource<LoginResponse>
    suspend fun getSplashData(): Resource<SplashResponse>
}


class AuthRepositoryImpl : BaseRepository(), AuthRepository {

    override suspend fun signUp(request: SignupRequest): Resource<LoginResponse> {
        return safeApiCall { RetrofitClient.authApiService.signUp(request) }
    }

    override suspend fun getSplashData(): Resource<SplashResponse> {
        return safeApiCall { RetrofitClient.apiService.getSplashData() }
    }
}
