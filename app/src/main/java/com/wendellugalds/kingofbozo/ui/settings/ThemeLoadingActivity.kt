package com.wendellugalds.kingofbozo.ui.settings

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.android.material.color.MaterialColors
import com.wendellugalds.kingofbozo.MainActivity
import com.wendellugalds.kingofbozo.R
import com.wendellugalds.kingofbozo.databinding.ActivityThemeLoadingBinding
import com.wendellugalds.kingofbozo.util.ThemeStorage

class ThemeLoadingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityThemeLoadingBinding
    private var loadingAnimator: ValueAnimator? = null
    private var isCancelled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeStorage.applySettings(this)
        setTheme(ThemeStorage.getTheme(this))
        super.onCreate(savedInstanceState)
        
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        )

        binding = ActivityThemeLoadingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val themeColor = MaterialColors.getColor(this, R.attr.colorPrimary, Color.BLUE)
        binding.waveView.setWaveColor(themeColor)

        startLoadingAnimation()
    }

    private fun startLoadingAnimation() {
        loadingAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2500
            interpolator = LinearInterpolator()

            addUpdateListener { animation ->
                val progress = animation.animatedValue as Float
                binding.waveView.setProgress(progress)

                val percentage = (progress * 100).toInt()
                binding.textPercentage.text = "$percentage%"

                if (progress > 0.55f) {
                    binding.textPercentage.setTextColor(Color.WHITE)
                }
            }

            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    isCancelled = true
                }

                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (!isCancelled && !isFinishing && !isDestroyed) {
                        goToMainActivity()
                    }
                }
            })

            start()
        }
    }

    private fun goToMainActivity() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    override fun onDestroy() {
        isCancelled = true
        loadingAnimator?.cancel()
        loadingAnimator = null
        super.onDestroy()
    }
}
