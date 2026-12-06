package com.usbscreensaver

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager

class SlideshowActivity : Activity() {
    private lateinit var slideshow: Slideshow

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        setContentView(R.layout.dream_layout)
        slideshow = Slideshow(findViewById(R.id.dreamRoot))
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        slideshow.start()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Consume the release too, so pressing OK cannot activate a menu button.
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled && !isFinishing) finish()
        return true
    }

    override fun onPause() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        slideshow.stop()
        super.onPause()
    }
}


