package com.gamevoiverse.hitboxsmash

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.AnimationUtils
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.gamevoiverse.hitboxsmash.R
import com.gamevoiverse.hitboxsmash.databinding.ActivityMainBinding
import com.gamevoiverse.hitboxsmash.helper.AppManager
import com.gamevoiverse.hitboxsmash.main.MainViewModel
import com.gamevoiverse.hitboxsmash.utills.AppDialog

class MainActivity : AppCompatActivity() {

    private val TAG = "MainActivity"

    // ── ViewModel ──────────────────────────────────────────────────────────────
    private val mainViewModel: MainViewModel by viewModels()

    // ── ViewBinding ────────────────────────────────────────────────────────────
    private lateinit var binding: ActivityMainBinding

    // ── Game Over launcher ─────────────────────────────────────────────────────
    private lateinit var gameOverLauncher: ActivityResultLauncher<Intent>
    private lateinit var megaOfferLauncher: ActivityResultLauncher<Intent>

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) Log.d(TAG, "Notification permission granted")
        else Log.w(TAG, "Notification permission denied")
    }

    // ── State ─────────────────────────────────────────────────────────────────
    private var bestScore: Int = 0
    private var currentScore: Int = 0
    private var gameReady = false
    private var pendingStart = false
    private var isPlaying = false
    private var hasGameLayoutStarted = false

    private lateinit var assetLoaderInstance: WebViewAssetLoader

    private val PREFS = "rocket_space_prefs"
    private val KEY_BEST = "best_score"
    private val KEY_SOUND = "sound_enabled"
    private var isSoundEnabled = true

    private val KEY_OFFER_PROGRESS = "offer_progress"
    private var currentOfferProgress = 0
    private val KEY_OFFER_CLAIM_COUNT = "offer_claim_count"
    private var megaOfferClaimCount = 0

    private var shineAnimator: android.animation.ValueAnimator? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Enable remote debugging
        WebView.setWebContentsDebuggingEnabled(true)

        // Prevent Android 15 forced edge-to-edge from pushing content under system bars
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Apply immersive mode after the decor view is attached and measured
        window.decorView.post { applyImmersiveMode() }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Apply window insets to UI layers only, so the WebView (game) doesn't get squished
        ViewCompat.setOnApplyWindowInsetsListener(binding.swipeRefreshLayout) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }/* ViewCompat.setOnApplyWindowInsetsListener(binding.gameOverScreen) { view, windowInsets ->
             val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
             view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
             windowInsets
         }*/
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets -> insets }

        bestScore = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_BEST, 0)

        // Register GameOverActivity result handler BEFORE setupClickListeners
        gameOverLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val maxProgress = getMaxOfferProgress()
            val claimed = result.data?.getBooleanExtra("EXTRA_CLAIMED", false) ?: false
            val currentGems = result.data?.getIntExtra("EXTRA_CURRENT_GEMS", 0) ?: 0
            val rewardAmount = result.data?.getIntExtra("EXTRA_REWARD_AMOUNT", 0) ?: 0
            var perfectlyReached = false
            if (claimed) {
                if (currentOfferProgress < maxProgress) {
                    val addAmount = if (rewardAmount > 0) rewardAmount else 1
                    currentOfferProgress += addAmount
                    if (currentOfferProgress > maxProgress) currentOfferProgress = maxProgress
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putInt(KEY_OFFER_PROGRESS, currentOfferProgress).apply()
                    if (currentOfferProgress == maxProgress) {
                        perfectlyReached = true
                    }
                    updateOfferProgressUI()
                }

                if (currentGems > 0) {
                    mainViewModel.updateGems(this, currentGems)
                }
            }

            // Decide where to go next
            val displayGems = mainViewModel.userGems.value ?: 0
            when (result.resultCode) {
                GameOverActivity.RESULT_RETRY -> {
                    if (perfectlyReached || displayGems >= maxProgress) showSplashScreen() else startGame()
                    startGame()
                }

                GameOverActivity.RESULT_HOME -> showSplashScreen()
                else -> showSplashScreen()
            }

            if (perfectlyReached) {
                showTargetReachedDialog()
            }
        }

        megaOfferLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                val data = result.data
                if (data?.getBooleanExtra("EXTRA_AD_FAILED", false) == true) {
                    mainViewModel.onAdFailedToShow()
                } else {
                    val gems = data?.getIntExtra("EXTRA_GEMS", 0) ?: 0
                    val coins = data?.getIntExtra("EXTRA_COINS", 0) ?: 0
                    val rewardCoins = data?.getIntExtra("EXTRA_REWARD_COINS", 0) ?: 0
                    if (rewardCoins > 0) {
                        mainViewModel.onMegaOfferClaimSuccess(this, gems, coins, rewardCoins)
                    } else if (gems > 0 || coins > 0) {
                        // Fallback in case rewardCoins is missing but gems/coins are present
                        mainViewModel.onRewardEarned(this, gems, coins, isMegaOffer = true)
                    } else {
                        mainViewModel.onAdSkipped()
                    }
                }
            } else {
                mainViewModel.onAdSkipped()
            }
        }

        setupWebView()
        setupClickListeners()

        // Initialize sound state
        isSoundEnabled =
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SOUND, true)
        //   updateSoundButtonUI()

        updateHighScoreDisplay()

        currentOfferProgress =
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_OFFER_PROGRESS, 0)
        megaOfferClaimCount =
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_OFFER_CLAIM_COUNT, 0)
        updateOfferProgressUI()

        //  startShineAnimation()

        // ── Gems & UI setup ───────────────────────────────────────────────────
        // Splash already fetched all data — just read from prefs here for instant display
        mainViewModel.loadGems(this)
        observeViewModel()

        // ── Swipe-to-refresh: pull down on home screen to reload data ─────────
        binding.swipeRefreshLayout.setColorSchemeResources(
            R.color.rr_orange, R.color.white
        )
        binding.swipeRefreshLayout.setOnRefreshListener {
            mainViewModel.fetchHomeData(this, forceRefresh = true)
            binding.swipeRefreshLayout.isRefreshing = false
        }


        Log.d(TAG, "Rewarded ad pre-loading disabled")

        // Load using the AssetLoader virtual domain for CORS compatibility
        binding.gameWebView.loadUrl("https://appassets.androidplatform.net/assets/games/index.html")

        checkNotificationPermission()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        binding.gameWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccessFromFileURLs = true
            allowUniversalAccessFromFileURLs = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            allowFileAccess = true
            allowContentAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
        }
        binding.gameWebView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        binding.gameWebView.addJavascriptInterface(GameBridge(), "Android")

        binding.gameWebView.webChromeClient = WebChromeClient()

        assetLoaderInstance = androidx.webkit.WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", androidx.webkit.WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        binding.gameWebView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView, request: WebResourceRequest
            ): WebResourceResponse? {
                return assetLoaderInstance.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                false
        }
    }

    private fun setupClickListeners() {
        // The PLAY button (now a FrameLayout in the new UI)
        binding.btnPlayGame.setOnClickListener {

            val appManager = AppManager.getInstance(this)
            val offerSettings = appManager.getMegaOfferSettings()
            val status = offerSettings?.mega_offer_status ?: "INACTIVE"


            if (status == "ACTIVE") {
                Log.d(TAG, "► Mega Offer is already ACTIVE. Opening ad directly.")
                showMegaOfferActiveDialog()
                return@setOnClickListener
            }


            val maxProgress = getMaxOfferProgress()
            val currentGems = mainViewModel.userGems.value ?: 0
            if (currentGems >= maxProgress) {
                showTargetReachedDialog()
                return@setOnClickListener
            }
            if (gameReady) startGame() else {
                pendingStart = true
                binding.btnPlayGame.isEnabled = false
            }

        }

        binding.btnSettings.setOnClickListener {
            val intent = Intent(this, SettingActivity::class.java)
            startActivity(intent)
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }

        binding.btnClaimReward.setOnClickListener {
            val appManager = AppManager.getInstance(this)
            val offerSettings = appManager.getMegaOfferSettings()
            val status = offerSettings?.mega_offer_status ?: "INACTIVE"

            if (status == "COMPLETED") {
                AppDialog.dailyLimitDialog(this)
                return@setOnClickListener
            }

            if (status == "ACTIVE") {
                Log.d(TAG, "► Mega Offer is already ACTIVE. Opening ad directly.")
                showRewardedAd()
                return@setOnClickListener
            }

            val maxProgress = getMaxOfferProgress()
            val currentGems = mainViewModel.userGems.value ?: 0
            if (currentGems >= maxProgress) {
                val id =
                    appManager.getOffer()?.id?.toString() ?: offerSettings?.id?.toString() ?: "1"
                val slug = offerSettings?.slug ?: "mega-offer"
                Log.d(TAG, "► Proceeding to unlock Mega Offer with ID: $id")
                mainViewModel.unlockMegaOffer(this, id, slug)
            }
        }
    }
    private fun updateOfferProgressUI() {
        val maxProgress = getMaxOfferProgress()

        // ✅ Use gems from ViewModel, not the separate currentOfferProgress counter
        val currentGems = mainViewModel.userGems.value ?: 0
        val displayProgress = if (currentGems > maxProgress) maxProgress else currentGems

        val offerSettings = AppManager.getInstance(this).getMegaOfferSettings()
        val status = offerSettings?.mega_offer_status ?: "INACTIVE"
        val claimVisible = status == "ACTIVE" || status == "COMPLETED" || displayProgress >= maxProgress

        binding.tvOfferCount.text = megaOfferClaimCount.toString()
        binding.pbCollectionProgress.max = maxProgress

        if (claimVisible) {
            binding.pbCollectionProgress.progress = maxProgress
            binding.tvProgressPercent.text = "100%"
            binding.tvProgressPercent.visibility = View.VISIBLE
            binding.tvProgressFraction.visibility = View.GONE
            binding.btnClaimReward.visibility = View.VISIBLE
        } else {
            binding.pbCollectionProgress.progress = displayProgress
            val percent = if (maxProgress > 0) (displayProgress * 100) / maxProgress else 0
            binding.tvProgressPercent.text = "${percent}%"
            binding.tvProgressPercent.visibility = View.VISIBLE
            val fractionStr = if (displayProgress < 10) "0$displayProgress/$maxProgress" else "$displayProgress/$maxProgress"
            binding.tvProgressFraction.text = fractionStr
            binding.tvProgressFraction.visibility = View.VISIBLE
            binding.btnClaimReward.visibility = View.GONE
        }
    }
/*    private fun updateOfferProgressUI() {
        val maxProgress = getMaxOfferProgress()
        val displayProgress = if (currentOfferProgress > maxProgress) maxProgress else currentOfferProgress
        val offerSettings = AppManager.getInstance(this).getMegaOfferSettings()
        val status = offerSettings?.mega_offer_status ?: "INACTIVE"
        val claimVisible = status == "ACTIVE" || status == "COMPLETED" || displayProgress >= maxProgress

        binding.tvOfferCount.text = megaOfferClaimCount.toString()
        binding.pbCollectionProgress.max = maxProgress

        if (claimVisible) {
            binding.pbCollectionProgress.progress = maxProgress
            binding.tvProgressPercent.text = "${100}%"
            binding.tvProgressPercent.visibility = View.VISIBLE
            binding.tvProgressFraction.visibility = View.GONE
            binding.btnClaimReward.visibility = View.VISIBLE
        } else {
            binding.pbCollectionProgress.progress = displayProgress
            val percent = if (maxProgress > 0) (displayProgress * 100) / maxProgress else 0
            binding.tvProgressPercent.text = "${percent}%"
            binding.tvProgressPercent.visibility = View.VISIBLE
            val fractionStr =
                if (displayProgress < 10) "0$displayProgress/$maxProgress" else "$displayProgress/$maxProgress"
            binding.tvProgressFraction.text = fractionStr
            binding.tvProgressFraction.visibility = View.VISIBLE
            binding.btnClaimReward.visibility = View.GONE
        }
    }*/

    private fun showTargetReachedDialog() {
        val dialog = android.app.Dialog(this)
        dialog.setContentView(R.layout.dialog_target_reached)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        dialog.window?.setLayout(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.window?.attributes?.windowAnimations = R.style.DialogAnimation

        val displayProgress = currentOfferProgress
        val tvTargetMessage = dialog.findViewById<android.widget.TextView>(R.id.tvTargetMessage)
        val text = "You've collected $displayProgress gems! You can\nnow open the Mega Offer Box."
        val spannableString = android.text.SpannableString(text)
        val startIndex = text.indexOf("$displayProgress gems!")
        if (startIndex >= 0) {
            spannableString.setSpan(
                android.text.style.ForegroundColorSpan(android.graphics.Color.parseColor("#F74C60")),
                startIndex,
                startIndex + "$displayProgress gems!".length,
                android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        tvTargetMessage.text = spannableString

        dialog.findViewById<android.view.View>(R.id.ivCloseTargetDialog).setOnClickListener {
            dialog.dismiss()
        }
        dialog.findViewById<android.view.View>(R.id.btnClaimLaterDialog).setOnClickListener {
            dialog.dismiss()
        }
        dialog.findViewById<android.view.View>(R.id.btnOpenOfferDialog).setOnClickListener {
            dialog.dismiss()
            binding.btnClaimReward.performClick()
        }
        dialog.setCancelable(false)
        dialog.show()
    }

    private fun showUnlockSuccessDialog() {
        val dialog = android.app.Dialog(this)
        dialog.setContentView(R.layout.dialog_target_reached)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        dialog.window?.setLayout(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.window?.attributes?.windowAnimations = R.style.DialogAnimation

        // Change Text for Success
        dialog.findViewById<android.widget.TextView>(R.id.tvTargetTitle).text = "Unlock Successful!"
        dialog.findViewById<android.widget.TextView>(R.id.tvTargetMessage).text =
            "Your Mega Offer Box is unlocked now. Claim rewards!"

        val btnOpen = dialog.findViewById<android.view.ViewGroup>(R.id.btnOpenOfferDialog)
        val btnClose = dialog.findViewById<android.view.ViewGroup>(R.id.btnClaimLaterDialog)

        (btnOpen?.getChildAt(0) as? android.widget.TextView)?.text = "Claim Reward"
        (btnClose?.getChildAt(0) as? android.widget.TextView)?.text = "Close"

        dialog.findViewById<android.view.View>(R.id.ivCloseTargetDialog)
            .setOnClickListener { dialog.dismiss() }
        btnClose?.setOnClickListener { dialog.dismiss() }
        btnOpen?.setOnClickListener {
            dialog.dismiss()
            showRewardedAd()
        }
        dialog.setCancelable(false)
        dialog.show()
    }

    private fun showMegaOfferActiveDialog() {
        val dialog = android.app.Dialog(this)
        dialog.setContentView(R.layout.dialog_target_reached)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        dialog.window?.setLayout(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.window?.attributes?.windowAnimations = R.style.DialogAnimation

        // Change Text for ACTIVE state
        dialog.findViewById<android.widget.TextView>(R.id.tvTargetTitle).text = "Mega Offer Active!"
        dialog.findViewById<android.widget.TextView>(R.id.tvTargetMessage).text =
            "Your Mega Offer is already active. Please claim it first!"

        val btnOpen = dialog.findViewById<android.view.ViewGroup>(R.id.btnOpenOfferDialog)
        val btnClose = dialog.findViewById<android.view.ViewGroup>(R.id.btnClaimLaterDialog)

        (btnOpen?.getChildAt(0) as? android.widget.TextView)?.text = "Claim Now"
        (btnClose?.getChildAt(0) as? android.widget.TextView)?.text = "Close"

        dialog.findViewById<android.view.View>(R.id.ivCloseTargetDialog)
            .setOnClickListener { dialog.dismiss() }
        btnClose?.setOnClickListener { dialog.dismiss() }
        btnOpen?.setOnClickListener {
            dialog.dismiss()
            showRewardedAd()
        }
        dialog.setCancelable(false)
        dialog.show()
    }

    private fun startGame() {
        isPlaying = true
        currentScore = 0
        binding.tvCoins.text = "0"
        // binding.liveHud.visibility = View.GONE // Shown once game is confirmed active

        // Ensure immersive full-screen mode
        applyGameImmersiveMode()

        // Show WebView BEHIND the splash screen.
        // Splash = natural cover so user never sees the HTML game menu.
        // The WebView IS rendering and processing events even though it's behind the splash.
        binding.gameWebView.visibility = View.VISIBLE
        binding.gameWebView.alpha = 1.0f

        // Apply sound state
        applySoundToGame()

        // Attempt 1: JS runtime navigation (goToLayout via C3 runtime API)
        binding.gameWebView.evaluateJavascript(
            "if(typeof _androidStartGame==='function') _androidStartGame();", null
        )

        // Attempt 2: Native Android MotionEvent dispatch directly into the WebView.
        // This is guaranteed to click "PLAY" successfully because it uses real OS-level touch events.
        hasGameLayoutStarted = false
        dispatchNativeTapToWebView()

        // ⚠️ CRITICAL FAILSAFE TIMEOUT: DO NOT CHANGE THIS TO 50ms! ⚠️
        // This is NOT the start delay. This is a failsafe. If the game breaks and never reports GAME_STARTED,
        // this forcefully shows the game after 1.5 seconds so the user isn't permanently stuck.
        // If you set this to 50ms, the splash screen gets instantly destroyed and the user WILL see the HTML menu.
        binding.gameWebView.postDelayed({
            if (isPlaying) {
                Log.d(TAG, "Fallback: force-revealing game after 1.5s")
                revealGame()
            }
        }, 1500)
    }


    private fun dispatchNativeTapToWebView() {
        val webView = binding.gameWebView
        val yRatios = listOf(0.55f, 0.584f, 0.61f) // 3 Y positions bracketing the PLAY button

        yRatios.forEachIndexed { index, yRatio ->
            val triggerDelay = 100L + (index * 150L) // Sparks at 100ms, 250ms, 400ms
            webView.postDelayed({
                if (!isPlaying || hasGameLayoutStarted) return@postDelayed
                val w = webView.width
                val h = webView.height
                if (w == 0 || h == 0) return@postDelayed

                val x = w * 0.5f
                val y = h * yRatio
                val downTime = SystemClock.uptimeMillis()

                Log.d(TAG, "Native tap #$index at y=$yRatio ($y px / $h px)")

                val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
                webView.dispatchTouchEvent(down)
                down.recycle()

                webView.postDelayed({
                    val upTime = SystemClock.uptimeMillis()
                    val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, x, y, 0)
                    webView.dispatchTouchEvent(up)
                    up.recycle()
                }, 50)
            }, triggerDelay)
        }
    }

    /** Hides the splash cover and reveals the game. Shows the native score HUD. */
    private fun revealGame() {
        binding.splashScreen.visibility = View.GONE
        binding.swipeRefreshLayout.visibility = View.GONE
        binding.gameWebView.bringToFront()
        binding.gameWebView.visibility = View.VISIBLE
        // Show native score number — user wants THEIR score overlay visible
        //binding.liveHud.visibility = View.GONE
    }

    /** Called by the JS bridge once the Construct 3 Game layout is confirmed active. */
    private fun onGameStarted() {
        runOnUiThread {
            hasGameLayoutStarted = true
            if (isPlaying) {
                // Delay revealing the webview by 150ms to ensure Construct 3 has 
                // fully rendered the first frame of the new "Game" layout, avoiding the menu flash.
                binding.gameWebView.postDelayed({
                    revealGame()
                }, 50)
            }
        }
    }

    private fun retryGame() {
        isPlaying = false
        gameReady = false
        pendingStart = true

        // Hide game-over screen instantly
        /*  binding.gameOverScreen.clearAnimation()
          binding.gameOverScreen.visibility = View.GONE
          binding.liveHud.visibility = View.GONE*/

        // Restore UI immersive mode
        applyImmersiveMode()

        // Restore UI immersive mode
        applyImmersiveMode()

        binding.gameWebView.reload()
    }

    private fun showSplashScreen() {
        isPlaying = false
        gameReady = false/* binding.liveHud.visibility = View.GONE

         binding.gameOverScreen.clearAnimation()
         binding.gameOverScreen.visibility = View.GONE*/

        // Hide the webview so the native Android layout shows
        binding.gameWebView.visibility = View.GONE
        binding.gameWebView.reload()

        updateHighScoreDisplay()

        binding.swipeRefreshLayout.visibility = View.VISIBLE
        binding.splashScreen.visibility = View.VISIBLE
        binding.splashScreen.startAnimation(
            AnimationUtils.loadAnimation(
                this, R.anim.slide_up_fade_in
            )
        )

        // Restore UI immersive mode
        applyImmersiveMode()

        // Restore play button text
        // binding.btnPlayGame.text = "PLAY"
        binding.btnPlayGame.isEnabled = true

        // startShineAnimation()
    }

    /* private fun startShineAnimation() {
         val shineView = binding.root.findViewById<View>(R.id.vShineEffect) ?: return

         // Cancel any existing animation to prevent overlap/crashes
         shineAnimator?.cancel()

         val runnable = object : Runnable {
             override fun run() {
                 if (!isPlaying && binding.splashScreen.visibility == View.VISIBLE) {
                     val parentWidth = (shineView.parent as? View)?.width ?: 0
                     if (parentWidth == 0) {
                         shineView.postDelayed(this, 500)
                         return
                     }

                     // Calculate start and end such that the rotated shine is fully outside
                     // Using a larger margin to accommodate the 25-degree rotation
                     val startX = -shineView.width.toFloat() - 100f
                     val endX = parentWidth.toFloat() + 100f

                     shineAnimator = android.animation.ValueAnimator.ofFloat(startX, endX).apply {
                         duration = 1200 // Slightly slower for a more premium "sweep"
                         interpolator = android.view.animation.AccelerateDecelerateInterpolator()
                         addUpdateListener { animation ->
                             shineView.translationX = animation.animatedValue as Float
                         }
                         start()
                     }

                     // Repeat after 3 seconds
                     shineView.postDelayed(this, 3500)
                 }
             }
         }

         // Small initial delay to ensure layout is ready
         shineView.postDelayed(runnable, 1000)
     }*/

    /**
     * Called INSTANTLY from Javascript via the SetLayerVisible hook.
     */
    private fun handleGameOver(score: Int) {
        if (!isPlaying) return

        runOnUiThread {
            // CRITICAL: Hide WebView immediately to prevent flicker
            binding.gameWebView.visibility = View.INVISIBLE
            // binding.liveHud.visibility = View.GONE
            isPlaying = false

            // Use the tracked currentScore if the passed score is 0
            val finalScore = if (score > 0) score else currentScore

            // Update best score if needed
            val isNewBest = finalScore > bestScore
            if (isNewBest) {
                bestScore = finalScore
                saveHighScore(bestScore)
            }

            // ── Launch GameOverActivity instead of showing inline overlay ──
            val intent = Intent(this, GameOverActivity::class.java).apply {
                putExtra(GameOverActivity.EXTRA_SCORE, finalScore)
                putExtra(GameOverActivity.EXTRA_BEST_SCORE, bestScore)
                putExtra(GameOverActivity.EXTRA_IS_NEW_BEST, isNewBest)
            }
            gameOverLauncher.launch(intent)
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    private fun onRuntimeReady() {
        gameReady = true
        runOnUiThread {
            if (pendingStart) {
                pendingStart = false
                binding.btnPlayGame.isEnabled = true
                // binding.tvPlayLabel.text = "PLAY"
                startGame()
            }
            applySoundToGame()
        }
    }

    private fun toggleSound() {
        isSoundEnabled = !isSoundEnabled
        saveSoundState(isSoundEnabled)
        //updateSoundButtonUI()
        applySoundToGame()
    }

    /*  private fun updateSoundButtonUI() {
          binding.tvSoundIcon.setImageResource(
              if (isSoundEnabled) R.drawable.sound_onn else R.drawable.sound_off
          )
      }*/

    private fun saveSoundState(enabled: Boolean) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SOUND, enabled)
            .apply()
    }

    private fun applySoundToGame() {
        val enabled = isSoundEnabled
        binding.gameWebView.evaluateJavascript(
            "if(typeof _androidSetSound==='function') _androidSetSound($enabled);", null
        )
    }

    private fun saveHighScore(score: Int) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_BEST, score).apply()
    }

    private fun updateHighScoreDisplay() {
        binding.tvHighestScore.text = bestScore.toString()
    }

    inner class GameBridge {
        /**
         * Fired by c2runtime.js hooks (GoToLayout or SetLayerVisible)
         */
        @JavascriptInterface
        fun onGameOver(score: Int) {
            handleGameOver(score)
        }

        @JavascriptInterface
        fun onRuntimeReady() {
            this@MainActivity.onRuntimeReady()
        }

        /**
         * Fired by inject.js once the Construct 3 game layout becomes active.
         * This is the signal to show the WebView and live score HUD.
         */
        @JavascriptInterface
        fun onGameStarted() {
            this@MainActivity.onGameStarted()
        }

        @JavascriptInterface
        fun onScoreUpdate(score: Int) {
            // Persistent score: Only overwrite if the new score is valid (>0) 
            // to prevent the game's death-reset (to 0) from losing your final score.
            if (score > 0) {
                currentScore = score
            }
            runOnUiThread {
                //binding.tvLiveScore.text = score.toString()
            }
        }
    }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val status = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            if (status != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun getMaxOfferProgress(): Int {
        return AppManager.getInstance(this).getMegaOfferSettings()?.required_gems ?: 8
    }

    private fun applyImmersiveMode() {
        // Draw edge-to-edge so the custom app bar UI is visible at the top,
        // but set the status bar color so it doesn't look like an overlap.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor =
            androidx.core.content.ContextCompat.getColor(this, R.color.main_background_color)
        window.navigationBarColor =
            androidx.core.content.ContextCompat.getColor(this, R.color.main_background_color)

        WindowInsetsControllerCompat(window, window.decorView).let { ctrl ->
            // Ensure icons are light since the background is dark
            ctrl.show(WindowInsetsCompat.Type.systemBars())
            ctrl.isAppearanceLightStatusBars = false
            ctrl.isAppearanceLightNavigationBars = false
        }
    }

    @Suppress("DEPRECATION")
    private fun applyGameImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT

        window.decorView.systemUiVisibility =
            (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN)

        WindowInsetsControllerCompat(window, window.decorView).let { ctrl ->
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
            ctrl.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        binding.gameWebView.setPadding(0, 0, 0, 0)
        binding.root.setPadding(0, 0, 0, 0)
    }

    // Re-apply immersive mode whenever the window regains focus (e.g. after dialogs)
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            if (isPlaying) applyGameImmersiveMode() else applyImmersiveMode()
        }
    }

    override fun onResume() {
        super.onResume()
        binding.gameWebView.onResume()
        if (isPlaying) applyGameImmersiveMode() else applyImmersiveMode()
        mainViewModel.fetchHomeData(this, forceRefresh = true)
    }

    override fun onPause() {
        super.onPause()
        binding.gameWebView.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            isPlaying -> showSplashScreen()
            else -> super.onBackPressed()
        }
    }


    private fun showRewardedAd() {
        Log.d(TAG, "showRewardedAd – Launching MegaOfferActivity")
        val intent = Intent(this, MegaOfferActivity::class.java)
        megaOfferLauncher.launch(intent)
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
    }

    /**
     * Observe MainViewModel events that drive reward/gem UI updates.
     */
    private fun observeViewModel() {
        mainViewModel.unlockEvent.observe(this) { event ->
            event ?: return@observe
            when (event) {
                is MainViewModel.UnlockEvent.Success -> {
                    showUnlockSuccessDialog()
                }

                is MainViewModel.UnlockEvent.AlreadyUnlocked -> {
                    Log.d(TAG, "► UnlockEvent.AlreadyUnlocked: Proceeding to claim directly.")
                    showRewardedAd()
                }

                is MainViewModel.UnlockEvent.NotEnoughGems -> {
                    AppDialog.notEnoughGemsDialog(this)
                }

                is MainViewModel.UnlockEvent.DailyLimit -> {
                    AppDialog.dailyLimitDialog(this)
                }

                is MainViewModel.UnlockEvent.RateLimit -> {
                    val message = event.message
                    val time = message.substringAfter("Please wait ", "")
                        .substringBefore(" before next claim", "")
                    val displayTime = if (time.isNotEmpty()) time else message
                    AppDialog.timeMegaLimitDialog(this, displayTime)
                }

                is MainViewModel.UnlockEvent.Error -> {
                    Toast.makeText(this, event.message, Toast.LENGTH_SHORT).show()
                }
            }
            mainViewModel.clearUnlockEvent()
        }

        // Gems counter
        mainViewModel.userGems.observe(this) { gems ->
            Log.d(TAG, "User gems updated → $gems")
            binding.tvGems.text = gems?.toString() ?: "0"
            updateOfferProgressUI()
        }

        // Coins counter
        mainViewModel.userCoins.observe(this) { coins ->
            Log.d(TAG, "User coins updated → $coins")
            binding.tvCoins.text = coins?.toString() ?: "0"
        }

        // Stop swipe-refresh spinner once data load completes
        mainViewModel.homeDataLoading.observe(this) { isLoading ->
            if (!isLoading) binding.swipeRefreshLayout.isRefreshing = false
        }
        // Ad events
        mainViewModel.adEvent.observe(this) { event ->
            event ?: return@observe
            when (event) {
                is MainViewModel.AdEvent.AdCompleted -> {
                    val gems = mainViewModel.userGems.value ?: 0
                    val coins = mainViewModel.userCoins.value ?: 0

                    if (event.isMegaOffer) {
                        // Reward earned – reset offer progress and update UI
                        currentOfferProgress = 0
                        megaOfferClaimCount++
                        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .putInt(KEY_OFFER_PROGRESS, currentOfferProgress)
                            .putInt(KEY_OFFER_CLAIM_COUNT, megaOfferClaimCount).apply()
                        updateOfferProgressUI()

                        Toast.makeText(
                            this, "🎉 Mega Offer Claimed! ${event.coinsEarned} Coins Reward.", Toast.LENGTH_LONG
                        ).show()
                        Log.d(TAG, "AdCompleted (MegaOffer) – offer reset, gems=$gems, coins=$coins")
                    } else {
                        Toast.makeText(
                            this, "🎉 Reward Earned! ${event.coinsEarned} Coins.", Toast.LENGTH_LONG
                        ).show()
                        Log.d(TAG, "AdCompleted (Regular) – gems=$gems, coins=$coins")
                    }
                }

                is MainViewModel.AdEvent.AdSkipped -> {/* Toast.makeText(
                         this,
                         "Watch the full ad to earn your gem!",
                         Toast.LENGTH_SHORT
                     ).show()*/
                }

                is MainViewModel.AdEvent.AdFailedToShow -> {
                    //Toast.makeText(this, "Ad not available.", Toast.LENGTH_SHORT).show()
                    Log.w(TAG, "AdFailedToShow – no reward granted")
                }
            }
            mainViewModel.clearAdEvent()
        }
    }
}