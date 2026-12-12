package com.karthik.os

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.view.WindowCompat

class KarthikHomeActivity : ComponentActivity() {

    private val vm: KarthikHomeViewModel by viewModels()
    private lateinit var parallax: KarthikParallax
    private lateinit var widgets: KarthikWidgetController

    private val wallpaperPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            vm.reloadWallpaperIfNeeded(true)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
        }
        parallax = KarthikParallax(this)
        widgets = KarthikWidgetController(this) { id -> vm.addWidgetId(id) }
        addOnNewIntentListener { intent ->
            if (intent.action == Intent.ACTION_MAIN) vm.handleHomePress()
        }
        setContent {
            KarthikHomeScreen(
                vm = vm,
                widgets = widgets,
                parallax = parallax,
                lifecycle = lifecycle,
                onRequestWallpaperAccess = {
                    val perm = if (Build.VERSION.SDK_INT >= 33) {
                        Manifest.permission.READ_MEDIA_IMAGES
                    } else {
                        Manifest.permission.READ_EXTERNAL_STORAGE
                    }
                    wallpaperPermission.launch(perm)
                }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        widgets.start()
    }

    override fun onResume() {
        super.onResume()
        vm.launching = false
        vm.onPrefsChangedExternally()
        parallax.start()
        vm.reloadWallpaperIfNeeded(false)
    }

    override fun onPause() {
        super.onPause()
        parallax.stop()
    }

    override fun onStop() {
        super.onStop()
        widgets.stop()
        vm.commit()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        widgets.onResult(requestCode, resultCode)
    }
}
