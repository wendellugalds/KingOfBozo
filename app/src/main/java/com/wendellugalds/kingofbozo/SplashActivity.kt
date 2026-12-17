package com.wendellugalds.kingofbozo

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import androidx.core.util.Pair
import androidx.core.view.WindowCompat
import com.wendellugalds.kingofbozo.databinding.ActivitySplashBinding
import com.wendellugalds.kingofbozo.util.ThemeStorage
import com.wendellugalds.kingofbozo.util.SystemBarUtil

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val mainHandler = Handler(Looper.getMainLooper())
    private var navigateRunnable: Runnable? = null
    private var finishRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeStorage.applySettings(this)
        setTheme(ThemeStorage.getTheme(this))
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        configurarCoresDaBarra()
        iniciarAnimacaoLogo()
    }

    private fun iniciarAnimacaoLogo() {
        binding.imageLogoFundo.alpha = 0f
        binding.imageLogoFundo.animate()
            .alpha(1f)
            .setDuration(1000L)
            .setInterpolator(DecelerateInterpolator())
            .start()

        val allElements = listOf(
            binding.letterR, binding.letterE, binding.letterI,
            binding.letterD, binding.letterODo,
            binding.letterB, binding.logoDice, binding.letterZ, binding.letterOBzo
        )
        
        val duration = 600L
        val delayBetweenLetters = 70L

        allElements.forEachIndexed { index, view ->
            view.scaleX = 0.7f
            view.scaleY = 0.7f
            view.alpha = 0f
            view.visibility = View.VISIBLE

            view.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(duration)
                .setStartDelay(index * delayBetweenLetters)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }

        binding.crown.apply {
            alpha = 0f
            translationY = -80f
            visibility = View.VISIBLE

            animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(800L)
                .setStartDelay(allElements.size * delayBetweenLetters + 150L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    if (!isFinishing && !isDestroyed) {
                        irParaMain()
                    }
                }
                .start()
        }
    }

    private fun irParaMain() {
        val navRun = Runnable {
            if (isFinishing || isDestroyed) return@Runnable
            val intent = Intent(this, MainActivity::class.java)

            val options = ActivityOptionsCompat.makeSceneTransitionAnimation(
                this,
                Pair(binding.logoContainer, "logo_main"),
                Pair(binding.imageLogoFundo, "logo_fundo_main")
            )

            startActivity(intent, options.toBundle())

            val finRun = Runnable {
                if (!isFinishing && !isDestroyed) {
                    finish()
                }
            }
            finishRunnable = finRun
            mainHandler.postDelayed(finRun, 1000)
        }
        navigateRunnable = navRun
        mainHandler.postDelayed(navRun, 800)
    }

    override fun onDestroy() {
        navigateRunnable?.let { mainHandler.removeCallbacks(it) }
        finishRunnable?.let { mainHandler.removeCallbacks(it) }
        if (::binding.isInitialized) {
            binding.crown.animate().cancel()
            binding.imageLogoFundo.animate().cancel()
        }
        super.onDestroy()
    }

    private fun configurarCoresDaBarra() {
        SystemBarUtil.applySystemBarColors(window, binding.root, statusBarAttr = R.attr.colorPrimary, navBarAttr = R.attr.colorPrimary)
    }
}