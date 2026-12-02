package com.yuns.play.android

import android.app.PictureInPictureParams
import android.app.UiModeManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

class MainActivity : AppCompatActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var connecting by mutableStateOf(true)
    private var inPip by mutableStateOf(false)
    private lateinit var connection: ListenableFuture<MediaController>
    private var active = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val television = getSystemService(UiModeManager::class.java)?.currentModeType ==
            Configuration.UI_MODE_TYPE_TELEVISION
        val pipAvailable = Build.VERSION.SDK_INT >= 26 && !television &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        connection = MediaController.Builder(this, token).buildAsync()
        connection.addListener({
            if (active) {
                controller = runCatching { connection.get() }.getOrNull()
                connecting = false
            }
        }, ContextCompat.getMainExecutor(this))
        setContent {
            YunsApp(this, controller, connecting, television, inPip, pipAvailable) {
                if (Build.VERSION.SDK_INT >= 26) {
                    enterPictureInPictureMode(
                        PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
                    )
                }
            }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    override fun onDestroy() {
        active = false
        controller = null
        MediaController.releaseFuture(connection)
        super.onDestroy()
    }
}
