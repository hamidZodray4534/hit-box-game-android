package com.gamevoiverse.hitboxsmash.login

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gamevoiverse.hitboxsmash.AppController
import com.gamevoiverse.hitboxsmash.Constant
import com.gamevoiverse.hitboxsmash.helper.apicall.AuthRepository
import com.gamevoiverse.hitboxsmash.helper.apicall.AuthRepositoryImpl
import com.gamevoiverse.hitboxsmash.helper.apicall.Resource
import com.gamevoiverse.hitboxsmash.model.SignupRequest
import kotlinx.coroutines.launch

class LoginViewModel : ViewModel() {

    private val TAG = "LoginViewModel"
    private val authRepository: AuthRepository = AuthRepositoryImpl()


    private val _loading = MutableLiveData(false)
    val loading: LiveData<Boolean> get() = _loading

    private val _event = MutableLiveData<LoginEvent?>()
    val event: LiveData<LoginEvent?> get() = _event


    fun onGoogleAccountReceived(account: com.google.android.gms.auth.api.signin.GoogleSignInAccount,clickId: String,subId: String) {
        _loading.value = true
        Log.d(TAG, "Google account received → name=${account.displayName} email=${account.email}")

        val email = account.email
        val idToken = account.idToken?:""
        Constant.setString(AppController.instance.applicationContext, Constant.GOOGLE_TOKEN,idToken)
        Log.d(TAG, "Google account received → idToken= ${account.idToken} ")

        if (email.isNullOrBlank()) {
            _loading.value = false
            _event.value = LoginEvent.ShowError("Google email not found. Please try again.")
            return
        }

        val userId = account.id ?: ""

        // Fetch FCM Token asynchronously before performing Signup
        com.google.firebase.messaging.FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            val fcmToken = if (task.isSuccessful) task.result ?: "" else ""

            val request = SignupRequest(
                name = account.displayName ?: "",
                email = email,
                signupType = "app",
                uId = userId,
                refer = "",
                fcmtoken = fcmToken,
                clickId = clickId,
                subId = subId
            )

            viewModelScope.launch {
                val result = authRepository.signUp(request)
                _loading.value = false
                when (result) {
                    is Resource.Success -> {
                        val loginResponse = result.data
                        if (loginResponse.success) {
                            val apiUser = loginResponse.data.user
                            val mappedUser = com.gamevoiverse.hitboxsmash.helper.model.User(
                                name = apiUser.name,
                                email = apiUser.email,
                                image = account.photoUrl?.toString() ?: "",
                                token = loginResponse.data.token,
                                userId = apiUser.id.toString(),
                                gems = apiUser.gems,
                                coins = apiUser.coins,
                                referCode = ""
                            )
                            // Save token for header interceptor if needed immediately
                            try {
                                Constant.setString(AppController.instance.applicationContext, Constant.USER_TOKEN, loginResponse.data.token)
                            } catch (e: Exception) {}

                            // Call Splash API before navigating to ensure AdX credentials load
                            val splashResult = authRepository.getSplashData()
                            if (splashResult is Resource.Success && splashResult.data.success) {
                                val adx = splashResult.data.data.adx_account
                                val mappedAdx = com.gamevoiverse.hitboxsmash.helper.model.AdxAccount(
                                    app_id = adx.app_id,
                                    reward_id = adx.reward_unit_id,
                                    banner_id = adx.banner_unit_id,
                                    inter_id = adx.interstitial_unit_id
                                )
                                com.gamevoiverse.hitboxsmash.helper.AppManager.getInstance(AppController.instance.applicationContext).saveAdx(mappedAdx)

                                // Save OneSignal App ID immediately on first login so notifications work
                                splashResult.data.data.onesignal_app_id?.takeIf { it.isNotBlank() }?.let {
                                    Constant.setString(AppController.instance.applicationContext, Constant.ONE_SIGNAL_ID, it)
                                    // Trigger immediate initialization now that we have the ID
                                    com.gamevoiverse.hitboxsmash.helper.monetize.SdkInitManager.initOneSignalNow(AppController.instance.applicationContext)
                                }
                            }

                            _event.value = LoginEvent.NavigateToMain(mappedUser)
                        } else {
                            _event.value = LoginEvent.ShowError(loginResponse.message)
                        }
                    }
                    is Resource.Error -> {
                        _event.value = LoginEvent.ShowError(result.message)
                    }
                    Resource.Loading -> {}
                }
            }
        }
    }

    fun onGoogleSignInCancelled() {
        Log.d(TAG, "Google sign-in cancelled by user")
        _event.value = LoginEvent.ShowError("Sign-in cancelled. Please try again.")
    }

    fun onGoogleSignInFailed(statusCode: Int) {
        Log.w(TAG, "Google sign-in failed → statusCode=$statusCode")
        _event.value = LoginEvent.ShowError("Google sign-in failed (code $statusCode). Please try again.")
    }

    fun clearEvent() {
        _event.value = null
    }

    sealed class LoginEvent {
        data class NavigateToMain(val user: com.gamevoiverse.hitboxsmash.helper.model.User) : LoginEvent()
        data class ShowError(val message: String) : LoginEvent()
    }


    data class GoogleUser(
        val name: String,
        val email: String,
        val photoUrl: String,
        val idToken: String
    )
}
