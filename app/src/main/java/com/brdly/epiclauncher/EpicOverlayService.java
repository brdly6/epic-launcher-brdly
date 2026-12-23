package com.brdly.epiclauncher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

public final class EpicOverlayService extends AccessibilityService {
    public static volatile boolean running = false;

    private AudioManager audioManager;
    private WindowManager windowManager;
    private VolumeRingView volumeView;
    private boolean attached = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideTask = this::hideVolumeOverlay;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        running = true;
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        running = false;
        hideVolumeOverlay();
        super.onDestroy();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int scan = event.getScanCode();

        // Interceptar volumen globalmente (sobre Netflix, YouTube, Kick, etc.)
        if (code == KeyEvent.KEYCODE_VOLUME_UP
                || code == KeyEvent.KEYCODE_VOLUME_DOWN
                || code == KeyEvent.KEYCODE_VOLUME_MUTE) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && audioManager != null) {
                int dir = code == KeyEvent.KEYCODE_VOLUME_UP ? AudioManager.ADJUST_RAISE
                        : (code == KeyEvent.KEYCODE_VOLUME_DOWN ? AudioManager.ADJUST_LOWER : AudioManager.ADJUST_TOGGLE_MUTE);
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0);
                int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                boolean muted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC);
                int pct = Math.round(cur * 100f / max);
                handler.post(() -> showVolumeOverlay(pct, muted));
            }
            return true;
        }

        // Interceptar boton fisico de Entradas (KEY_TV2 = scanCode 378 / KEYCODE_TV_INPUT)
        if (code == KeyEvent.KEYCODE_TV_INPUT || code == KeyEvent.KEYCODE_TV || scan == 378) {
            if (InputWheelActivity.isOpen) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                Intent i = new Intent(this, InputWheelActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(i);
            }
            return true;
        }
        return super.onKeyEvent(event);
    }

    private void showVolumeOverlay(int pct, boolean muted) {
        if (windowManager == null) return;
        if (volumeView == null) volumeView = new VolumeRingView(this);
        if (!attached) {
            float d = getResources().getDisplayMetrics().density;
            int size = Math.round(156 * d);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    size, size,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            lp.x = Math.round(38 * d);
            try {
                windowManager.addView(volumeView, lp);
                attached = true;
                volumeView.setAlpha(0f);
                volumeView.setScaleX(0.88f);
                volumeView.setScaleY(0.88f);
                volumeView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140).start();
            } catch (Exception ignored) {
                return;
            }
        }
        volumeView.setVolume(pct, muted);
        handler.removeCallbacks(hideTask);
        handler.postDelayed(hideTask, 2100);
    }

    private void hideVolumeOverlay() {
        handler.removeCallbacks(hideTask);
        if (attached && volumeView != null && windowManager != null) {
            volumeView.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(180).withEndAction(() -> {
                if (attached && windowManager != null) {
                    try {
                        windowManager.removeView(volumeView);
                    } catch (Exception ignored) {
                    }
                    attached = false;
                }
            }).start();
        }
    }
}
