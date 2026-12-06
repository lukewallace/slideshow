package com.usbscreensaver

import android.content.Intent
import android.service.dreams.DreamService
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager

class UsbDreamService : DreamService() {
    private var slideshow: Slideshow? = null

    private var openingMenu = false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        window?.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD)
        setContentView(R.layout.dream_layout)
        slideshow = Slideshow(requireNotNull(findViewById(R.id.dreamRoot)))
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        openingMenu = false
        slideshow?.start()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) openMenu()
        return true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) openMenu()
        return true
    }

    private fun openMenu() {
        if (openingMenu) return
        openingMenu = true
        try {
            startActivity(Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            ))
        } catch (_: SecurityException) {
            // Some TVs restrict launching an activity from an idle screensaver.
        } finally {
            finish()
        }
    }

    override fun onDreamingStopped() {
        slideshow?.stop()
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        slideshow?.stop()
        slideshow = null
        super.onDetachedFromWindow()
    }
}
