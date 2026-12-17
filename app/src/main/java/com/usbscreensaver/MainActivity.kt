package com.usbscreensaver

import android.app.AlertDialog
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Button
import android.widget.SeekBar
import android.view.View
import android.widget.TextView
import android.content.Context
import android.content.SharedPreferences
import kotlin.math.abs

class MainActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    private var screensaverPrompt: AlertDialog? = null
    private var startAfterDownload = false
    private var playbackPending = false
    private var resumed = false
    private lateinit var menuBackground: MenuBackground
    private var restoringLanguageFocus = false
    private lateinit var panel: ScrollView
    private lateinit var content: LinearLayout
    private var opener: Button? = null
    private var returnToParent: (() -> Unit)? = null
    private var galleryRequest: GalleryRequest? = null
    private var updater: AppUpdate? = null
    private val prefs by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }

    companion object {
        const val PREFS_NAME = "usb_screensaver_prefs"
        const val KEY_INTERVAL = "slide_interval"
        private const val USB_SELECTION_PERMISSION = 1
        private const val USB_PLAYBACK_PERMISSION = 2
        const val SOURCE_USB = 0
        const val SOURCE_PHOTOS = 1
        const val SOURCE_VIDEOS = 2
        private const val KEY_SOURCE = "media_source"

        fun selectedSource(context: Context): Int {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.contains(KEY_SOURCE)) return prefs.getInt(KEY_SOURCE, SOURCE_USB)
            val source = when {
                !prefs.contains("internal_gallery") -> SOURCE_VIDEOS
                prefs.getBoolean("internal_gallery", false) -> SOURCE_PHOTOS
                else -> SOURCE_USB
            }
            prefs.edit().putInt(KEY_SOURCE, source).apply()
            return source
        }

        const val KEY_SHUFFLE = "shuffle_enabled"
        private val intervals = listOf(10, 30, 60, 120, 180, 300, 600, 1800)

        fun intervalSeconds(prefs: SharedPreferences): Int {
            val saved = prefs.getInt(KEY_INTERVAL, 10)
            return intervals.minBy { abs(it.toLong() - saved) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        menuBackground = MenuBackground(findViewById(R.id.menuVideo), findViewById(R.id.menuPoster))
        panel = findViewById(R.id.submenuPanel)
        content = findViewById(R.id.submenuContent)
        // Match the source heading's wrapping on narrow screens and at larger font sizes.
        val headingSpace = findViewById<TextView>(R.id.galleryHeadingSpace)
        findViewById<TextView>(R.id.submenuHeading).addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            val width = right - left
            if (width > 0 && headingSpace.layoutParams.width != width) {
                headingSpace.layoutParams = headingSpace.layoutParams.apply { this.width = width }
            }
        }
        val versionName = packageManager.getPackageInfo(packageName, 0).versionName
        findViewById<TextView>(R.id.designerCredit).text =
            getString(R.string.app_name) + "\n" + getString(R.string.designer_credit, versionName)
        findViewById<Button>(R.id.startSlideshow).setOnClickListener {
            closePanel()
            when {
                selectedSource(this) == SOURCE_VIDEOS -> startPlayback()
                selectedSource(this) == SOURCE_USB -> startUsbPlayback()
                FirebaseGallery.photos(this).isNotEmpty() -> startPlayback()
                else -> downloadForPlayback()
            }
        }

        applyMenuBrightness(SlideBrightness.read(prefs))
        findViewById<Button>(R.id.imageSource).setOnClickListener {
            openPanel(it as Button, R.string.image_source)
            addChoices(R.array.image_sources, selectedSource(this)) { index ->
                if (index == 0) {
                    prefs.edit().putInt(KEY_SOURCE, SOURCE_USB).apply()
                    closePanel()
                    requestUsbPermission()
                } else if (index == SOURCE_VIDEOS) {
                    openVideoChoices()
                } else {
                    downloadGallery()
                }
            }
        }
        findViewById<Button>(R.id.exitButton).setOnClickListener {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(home)
            } catch (_: ActivityNotFoundException) {
                // Finishing still exits the menu on devices without a home intent handler.
            } finally {
                finishAndRemoveTask()
            }
        }
        findViewById<Button>(R.id.settingsButton).setOnClickListener {
            openPanel(it as Button, R.string.settings_label)
            option(getString(R.string.effect_label)) { effects ->
                openSubmenu(effects)
                option(getString(R.string.interval_label)) { button ->
                    showChoices(button, R.array.interval_options, intervals.indexOf(intervalSeconds(prefs))) { index ->
                        prefs.edit().putInt(KEY_INTERVAL, intervals[index]).apply()
                    }
                }.requestFocus()
                addBrightnessControls()
                option(getString(R.string.effects_ok)) { returnToParent?.invoke() }
            }.requestFocus()
            option(getString(R.string.check_updates)) {
                findViewById<TextView>(R.id.submenuHeading).setText(R.string.check_updates)
                if (BuildConfig.PLAY_DISTRIBUTION) {
                    val store = android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("market://details?id=" + packageName)).setPackage("com.android.vending")
                    try { startActivity(store); closePanel() }
                    catch (_: android.content.ActivityNotFoundException) { updatePrompt(getString(R.string.play_updates)) }
                    return@option
                }
                val check = AppUpdate(this)
                updater = check
                updatePrompt(getString(R.string.checking_updates))
                check.check()
            }
            val language = option(getString(R.string.language)) { button ->
                val selected = AppLanguage.selected(this)
                showChoices(button, R.array.language_names, selected) { index ->
                    if (index != selected) {
                        prefs.edit().putString(AppLanguage.KEY, AppLanguage.tags[index]).apply()
                        restoringLanguageFocus = true
                        recreate()
                    }
                }
            }
            option(getString(R.string.privacy_policy)) { showPrivacyPolicy() }
            option(getString(R.string.uninstall)) {
                val uri = android.net.Uri.fromParts("package", packageName, null)
                try {
                    startActivity(android.content.Intent(android.content.Intent.ACTION_DELETE, uri))
                } catch (_: android.content.ActivityNotFoundException) {
                    updatePrompt(getString(R.string.uninstall_unavailable))
                } catch (_: SecurityException) {
                    updatePrompt(getString(R.string.action_blocked))
                }
            }
            if (restoringLanguageFocus) {
                restoringLanguageFocus = false
                language.requestFocus()
            }
        }

        if (savedInstanceState?.getBoolean("focus_language") == true) {
            restoringLanguageFocus = true
            findViewById<Button>(R.id.settingsButton).performClick()
        }
        selectedSource(this) // Record the install default before a future app update.
        playbackPending = savedInstanceState?.getBoolean("playback_pending") == true
        if (savedInstanceState?.getBoolean("download_for_playback") == true) downloadForPlayback()
    }

    private fun showPrivacyPolicy() {
        val url = getString(R.string.privacy_policy_url)
        val policy = TextView(this).apply {
            text = resources.openRawResource(R.raw.privacy_policy).bufferedReader().use { it.readText().trim() }
            val padding = (24 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding / 2, padding, padding / 2)
        }
        val scroll = ScrollView(this).apply {
            isFocusable = true
            addView(policy)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.privacy_policy)
            .setView(scroll)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.privacy_online, null)
            .show()
        scroll.requestFocus()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
            } catch (_: ActivityNotFoundException) {
                android.widget.Toast.makeText(this, url, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun startUsbPlayback() {
        if (!requestUsbPermission(USB_PLAYBACK_PERMISSION)) startPlayback()
    }

    private fun startPlayback() {
        playbackPending = true
        if (resumed) {
            playbackPending = false
            startActivity(android.content.Intent(this, SlideshowActivity::class.java))
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        resumed = true
        if (playbackPending) startPlayback() else {
            applyMenuBrightness(SlideBrightness.read(prefs))
            menuBackground.resume()
            if (!startAfterDownload) checkDefaultScreensaver()
        }
    }

    private fun checkDefaultScreensaver() {
        val key = "screensaver_setup_version"
        if (prefs.getInt(key, 0) == BuildConfig.VERSION_CODE || screensaverPrompt?.isShowing == true) return
        fun checked() = prefs.edit().putInt(key, BuildConfig.VERSION_CODE).apply()
        val selected = try {
            val resolver = contentResolver
            val configured = android.provider.Settings.Secure.getString(resolver, "screensaver_components")
                ?.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() }
                ?: android.provider.Settings.Secure.getString(resolver, "screensaver_default_component")
            configured?.let { android.content.ComponentName.unflattenFromString(it) } ==
                android.content.ComponentName(this, UsbDreamService::class.java) &&
                android.provider.Settings.Secure.getInt(resolver, "screensaver_enabled", 1) != 0
        } catch (_: SecurityException) {
            false // Some TVs only expose the current choice inside system settings.
        }
        if (selected) {
            checked()
            return
        }
        screensaverPrompt = AlertDialog.Builder(this)
            .setMessage(R.string.choose_screensaver)
            .setPositiveButton(R.string.open_tv_settings) { _, _ ->
                checked()
                openScreensaverSettings()
            }
            .setNegativeButton(R.string.cancel) { _, _ -> checked() }
            .setOnCancelListener { checked() }
            .show()
    }

    private fun openScreensaverSettings() {
        for (action in listOf(android.provider.Settings.ACTION_DREAM_SETTINGS, android.provider.Settings.ACTION_SETTINGS)) {
            try {
                startActivity(Intent(action))
                return
            } catch (_: ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
        android.widget.Toast.makeText(this, R.string.choose_screensaver, android.widget.Toast.LENGTH_LONG).show()
    }

    override fun onPause() {
        resumed = false
        menuBackground.pause()
        super.onPause()
    }

    private fun downloadForPlayback() {
        openPanel(findViewById(R.id.startSlideshow), R.string.start_slideshow)
        startAfterDownload = true
        downloadGallery()
    }

    private fun downloadGallery() {
        val request = GalleryRequest(this) {
            val play = startAfterDownload
            prefs.edit().putInt(KEY_SOURCE, SOURCE_PHOTOS).apply()
            closePanel()
            if (play) startPlayback()
        }
        galleryRequest = request
        request.start()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("download_for_playback", startAfterDownload)
        outState.putBoolean("playback_pending", playbackPending)
        outState.putBoolean("focus_language", restoringLanguageFocus)
    }

    private fun requestUsbPermission(requestCode: Int = USB_SELECTION_PERMISSION): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            val permission = if (android.os.Build.VERSION.SDK_INT >= 33)
                android.Manifest.permission.READ_MEDIA_IMAGES else android.Manifest.permission.READ_EXTERNAL_STORAGE
            if (checkSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(permission), requestCode)
                return true
            }
        }
        return false
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == USB_PLAYBACK_PERMISSION && grantResults.isNotEmpty()) startPlayback()
    }

    private fun applyMenuBrightness(percent: Int) {
        findViewById<View>(R.id.menuShade).alpha = 1f - percent / 100f
        // Keep the remote focus indicator and controls visible at low brightness.
        findViewById<View>(R.id.menuPanel).alpha = percent.coerceAtLeast(40) / 100f
        panel.alpha = findViewById<View>(R.id.menuPanel).alpha
    }

    private fun openVideoChoices() {
        prefs.edit().putInt(KEY_SOURCE, SOURCE_VIDEOS).apply()
        val labels = resources.getStringArray(R.array.image_sources)
        labels.forEachIndexed { index, label ->
            (content.getChildAt(index + 1) as Button).text =
                if (index == SOURCE_VIDEOS) "\u2713  $label" else label
        }
        val third = findViewById<ScrollView>(R.id.videoPanel)
        val rows = findViewById<LinearLayout>(R.id.videoRows)
        findViewById<TextView>(R.id.videoHeading).text = labels[SOURCE_VIDEOS]
        third.alpha = panel.alpha
        third.visibility = View.VISIBLE
        panel.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        VideoLibrary.clips.forEach { clip ->
            val box = layoutInflater.inflate(R.layout.video_choice, rows, false) as android.widget.CheckBox
            val thumbnail = getDrawable(clip.thumbnail)!!.mutate()
            thumbnail.setBounds(0, 0, resources.getDimensionPixelSize(R.dimen.video_thumbnail_width),
                resources.getDimensionPixelSize(R.dimen.video_thumbnail_height))
            box.setCompoundDrawablesRelative(null, null, thumbnail, null)
            rows.addView(box)
            box.text = clip.title
            box.isChecked = VideoLibrary.checked(this, clip)
            box.setOnCheckedChangeListener { _, checked ->
                VideoLibrary.select(this, clip, checked)
            }
        }
        rows.getChildAt(0).requestFocus()
        returnToParent = {
            hideVideoChoices()
            returnToParent = null
            content.getChildAt(SOURCE_VIDEOS + 1).requestFocus()
        }
    }

    private fun hideVideoChoices() {
        findViewById<View>(R.id.videoPanel).visibility = View.GONE
        findViewById<LinearLayout>(R.id.videoRows).removeAllViews()
        panel.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    }

    private fun clearOptions() {
        content.removeViews(1, content.childCount - 1)
        panel.scrollTo(0, 0)
    }

    private fun openPanel(button: Button, title: Int) {
        closePanel()
        opener = button
        findViewById<ViewGroup>(R.id.menuPanel).descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        panel.visibility = View.VISIBLE
        findViewById<TextView>(R.id.submenuHeading).setText(title)
    }

    internal fun closePanel() {
        val button = opener ?: return
        hideVideoChoices()
        opener = null
        startAfterDownload = false
        returnToParent = null
        galleryRequest?.close()
        galleryRequest = null
        updater?.dismiss()
        updater = null
        panel.visibility = View.GONE
        clearOptions()
        applyMenuBrightness(SlideBrightness.read(prefs))
        findViewById<ViewGroup>(R.id.menuPanel).descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        button.requestFocus()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val slider = currentFocus as? SeekBar
        if (slider?.id == R.id.brightnessSlider &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                slider.incrementProgressBy(if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1)
            }
            return true
        }
        if (opener != null && event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            if (event.action == KeyEvent.ACTION_UP) returnToParent?.invoke() ?: closePanel()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onBackPressed() {
        if (opener != null) returnToParent?.invoke() ?: closePanel() else super.onBackPressed()
    }

    override fun onDestroy() {
        screensaverPrompt?.dismiss()
        galleryRequest?.close()
        galleryRequest = null
        updater?.dismiss()
        super.onDestroy()
    }

    private fun option(label: String, action: (Button) -> Unit): Button {
        val button = layoutInflater.inflate(R.layout.submenu_button, content, false) as Button
        button.text = label
        button.setOnClickListener { action(button) }
        content.addView(button)
        return button
    }

    internal fun isChecking(check: AppUpdate) = updater === check && !isFinishing && !isDestroyed

    internal fun updatePrompt(text: String, actionLabel: String? = null, action: () -> Unit = {}) {
        clearOptions()
        content.addView(TextView(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(android.graphics.Color.WHITE)
        })
        val primary = actionLabel?.let { option(it) { action() } }
        val back = option(getString(R.string.cancel)) { closePanel() }
        (primary ?: back).requestFocus()
    }

    private fun addBrightnessControls() {
        val view = layoutInflater.inflate(R.layout.brightness_slider, content, false)
        content.addView(view)
        val label = view.findViewById<TextView>(R.id.brightnessLabel)
        val slider = view.findViewById<SeekBar>(R.id.brightnessSlider)
        fun selectedPercent() = SlideBrightness.MIN + slider.progress * SlideBrightness.STEP
        fun updatePreview() {
            val percent = selectedPercent()
            label.text = getString(R.string.brightness_value, percent)
            applyMenuBrightness(percent)
        }
        slider.max = (100 - SlideBrightness.MIN) / SlideBrightness.STEP
        slider.keyProgressIncrement = 1
        slider.progress = (SlideBrightness.read(prefs) - SlideBrightness.MIN) / SlideBrightness.STEP
        updatePreview()
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                SlideBrightness.save(prefs, selectedPercent())
                updatePreview()
            }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
    }

    private fun openSubmenu(button: Button) {
        val parentCount = content.childCount
        val previous = returnToParent
        val visible = (1 until parentCount).map(content::getChildAt).filter { it.visibility == View.VISIBLE }
        visible.forEach { it.visibility = View.GONE }
        val heading = findViewById<TextView>(R.id.submenuHeading)
        val parentTitle = heading.text
        heading.text = button.text
        returnToParent = {
            returnToParent = previous
            content.removeViews(parentCount, content.childCount - parentCount)
            visible.forEach { it.visibility = View.VISIBLE }
            heading.text = parentTitle
            button.requestFocus()
        }
    }

    private fun showChoices(button: Button, options: Int, selected: Int, save: (Int) -> Unit) {
        openSubmenu(button)
        addChoices(options, selected) { index ->
            save(index)
            returnToParent?.invoke()
        }
    }

    private fun addChoices(options: Int, selected: Int, save: (Int) -> Unit) {
        resources.getStringArray(options).forEachIndexed { index, label ->
            val choice = option(if (index == selected) "\u2713  $label" else label) { save(index) }
            if (index == selected) choice.requestFocus()
        }
    }
}

