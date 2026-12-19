package com.squads.app.ui.calling

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/**
 * Compose wrapper around WebRTC [SurfaceViewRenderer] with safe EGL init, sink attach, and release.
 */
@Composable
fun VideoRendererView(
    track: VideoTrack,
    eglContext: EglBase.Context,
    modifier: Modifier = Modifier,
    mirror: Boolean = false,
    zOrderMediaOverlay: Boolean = false,
    scalingType: RendererCommon.ScalingType = RendererCommon.ScalingType.SCALE_ASPECT_FILL,
) {
    val context = LocalContext.current
    val renderer =
        remember(context, eglContext) {
            SurfaceViewRenderer(context).apply {
                init(eglContext, null)
                setEnableHardwareScaler(true)
                setZOrderMediaOverlay(zOrderMediaOverlay)
            }
        }

    DisposableEffect(renderer, track, mirror, scalingType) {
        renderer.setMirror(mirror)
        renderer.setScalingType(scalingType)
        track.addSink(renderer)
        onDispose {
            runCatching { track.removeSink(renderer) }
        }
    }

    DisposableEffect(renderer) {
        onDispose {
            runCatching { renderer.release() }
        }
    }

    AndroidView(
        factory = { renderer },
        modifier = modifier,
    )
}
