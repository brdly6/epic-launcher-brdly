package com.brdly.epiclauncher;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

public final class EpicOverlayService extends AccessibilityService {
    public static volatile EpicOverlayService instance;

    private AudioManager audioManager;
    private WindowManager windowManager;
    private VolumeRingView volumeView;
    private InputWheelView wheelView;
    private boolean volWindowReady = false;
    private boolean volVisible = false;
    private boolean wheelAttached = false;
    private boolean swallowingBack = false;

    private int lastVol = -1;
    private boolean lastMute = false;
    private int holdingDir = 0;
    private int holdTicks = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideVolTask = this::hideVolumeOverlay;
    private final Runnable resetBackSwallowTask = () -> swallowingBack = false;

    private final Runnable volRepeatTask = new Runnable() {
        @Override
        public void run() {
            if (holdingDir == 0 || audioManager == null) return;
            holdTicks++;
            if (holdTicks > 70) {
                stopHoldingVolume();
                return;
            }
            int step = (holdTicks >= 6) ? 2 : 1;
            stepVolume(holdingDir, step);
            handler.postDelayed(this, 55);
        }
    };

    private final ContentObserver volumeObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean selfChange) {
            checkAndShowIfChanged();
        }
    };

    private final BroadcastReceiver volumeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshAndShowVolume();
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (audioManager != null) {
            lastVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            lastMute = audioManager.isStreamMute(AudioManager.STREAM_MUSIC);
        }

        // Pre-cargar la ventana de volumen una sola vez para que aparezca en <16ms sobre videos
        preAttachVolumeWindow();

        IntentFilter filter = new IntentFilter();
        filter.addAction("android.media.VOLUME_CHANGED_ACTION");
        filter.addAction("android.media.STREAM_MUTE_CHANGED_ACTION");
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(volumeReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(volumeReceiver, filter);
        }

        try {
            getContentResolver().registerContentObserver(Settings.System.CONTENT_URI, true, volumeObserver);
        } catch (Exception ignored) {
        }
    }

    private void preAttachVolumeWindow() {
        if (windowManager == null || volWindowReady) return;
        volumeView = new VolumeRingView(this);
        volumeView.setVisibility(View.INVISIBLE);
        volumeView.setAlpha(0f);

        float d = getResources().getDisplayMetrics().density;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                Math.round(184 * d),
                Math.round(390 * d),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        lp.x = 0;
        try {
            windowManager.addView(volumeView, lp);
            volWindowReady = true;
        } catch (Exception ignored) {
            volWindowReady = false;
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        instance = null;
        stopHoldingVolume();
        handler.removeCallbacks(hideVolTask);
        handler.removeCallbacks(resetBackSwallowTask);
        try {
            unregisterReceiver(volumeReceiver);
        } catch (Exception ignored) {
        }
        try {
            getContentResolver().unregisterContentObserver(volumeObserver);
        } catch (Exception ignored) {
        }
        if (volWindowReady && volumeView != null && windowManager != null) {
            try {
                windowManager.removeView(volumeView);
            } catch (Exception ignored) {
            }
            volWindowReady = false;
            volVisible = false;
        }
        hideWheelOverlay();
        super.onDestroy();
    }

    private void stopHoldingVolume() {
        holdingDir = 0;
        holdTicks = 0;
        handler.removeCallbacks(volRepeatTask);
    }

    private void stepVolume(int dir, int delta) {
        if (audioManager == null) return;
        int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        int target = Math.max(0, Math.min(max, cur + dir * delta));
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
        } catch (Exception ignored) {
        }
        int after = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (after == cur && target != cur) {
            audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    dir > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                    0
            );
            after = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        }
        boolean muted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC);
        lastVol = after;
        lastMute = muted;
        showVolumeOverlay(Math.round(after * 100f / max), muted);
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int scan = event.getScanCode();
        int action = event.getAction();

        // Consumir BACK completo al cerrar la ruleta para no sacar de YouTube ni de ninguna app
        if (code == KeyEvent.KEYCODE_BACK) {
            if (wheelAttached) {
                if (action == KeyEvent.ACTION_DOWN) {
                    swallowingBack = true;
                    handler.removeCallbacks(resetBackSwallowTask);
                    handler.postDelayed(resetBackSwallowTask, 900);
                    handler.post(this::hideWheelOverlay);
                }
                return true;
            }
            if (swallowingBack) {
                handler.removeCallbacks(resetBackSwallowTask);
                if (action == KeyEvent.ACTION_UP) {
                    swallowingBack = false;
                } else {
                    handler.postDelayed(resetBackSwallowTask, 900);
                }
                return true;
            }
        }

        // Interceptar Vol+/Vol- para bloquear barra azul y controlar subida/bajada continua
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            int dir = (code == KeyEvent.KEYCODE_VOLUME_UP) ? 1 : -1;
            if (action == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    holdingDir = dir;
                    holdTicks = 0;
                    stepVolume(dir, 1);
                    handler.removeCallbacks(volRepeatTask);
                    handler.postDelayed(volRepeatTask, 230);
                } else if (holdingDir == 0) {
                    stepVolume(dir, 2);
                }
            } else if (action == KeyEvent.ACTION_UP) {
                stopHoldingVolume();
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_VOLUME_MUTE) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && audioManager != null) {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0);
                refreshAndShowVolume();
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_TV_INPUT || code == KeyEvent.KEYCODE_TV || scan == 378) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (wheelAttached && wheelView != null) {
                    handler.post(() -> wheelView.move(1));
                } else {
                    handler.post(this::showWheelOverlay);
                }
            }
            return true;
        }
        return super.onKeyEvent(event);
    }

    public static boolean triggerWheelIfRunning() {
        EpicOverlayService s = instance;
        if (s == null) return false;
        s.handler.post(s::showWheelOverlay);
        return true;
    }

    private void checkAndShowIfChanged() {
        if (audioManager == null) return;
        int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        boolean muted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC);
        if (cur != lastVol || muted != lastMute) {
            lastVol = cur;
            lastMute = muted;
            int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            showVolumeOverlay(Math.round(cur * 100f / max), muted);
        }
    }

    private void refreshAndShowVolume() {
        if (audioManager == null) return;
        int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        boolean muted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC);
        lastVol = cur;
        lastMute = muted;
        showVolumeOverlay(Math.round(cur * 100f / max), muted);
    }

    private void showVolumeOverlay(int pct, boolean muted) {
        if (!volWindowReady) preAttachVolumeWindow();
        if (!volWindowReady || volumeView == null) return;

        volumeView.animate().cancel();
        if (!volVisible) {
            volumeView.setVisibility(View.VISIBLE);
            volVisible = true;
        }
        volumeView.setAlpha(1f);
        volumeView.setVolume(pct, muted);

        handler.removeCallbacks(hideVolTask);
        handler.postDelayed(hideVolTask, 4200);
    }

    private void hideVolumeOverlay() {
        handler.removeCallbacks(hideVolTask);
        if (volVisible && volumeView != null) {
            volumeView.animate().alpha(0f).setDuration(180).withEndAction(() -> {
                if (volumeView != null) {
                    volumeView.setVisibility(View.INVISIBLE);
                    volVisible = false;
                }
            }).start();
        }
    }

    private void showWheelOverlay() {
        if (windowManager == null || wheelAttached) return;
        wheelView = new InputWheelView(this);
        wheelView.setOptions(InputHelper.loadInputs(this));
        wheelView.setListener(new InputWheelView.Listener() {
            @Override
            public void onSelect(InputHelper.InputOption opt) {
                hideWheelOverlay();
                InputHelper.switchTo(EpicOverlayService.this, opt);
            }

            @Override
            public void onDismiss() {
                hideWheelOverlay();
            }
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        try {
            windowManager.addView(wheelView, lp);
            wheelAttached = true;
            wheelView.requestFocus();
        } catch (Exception ignored) {
        }
    }

    private void hideWheelOverlay() {
        if (wheelAttached && wheelView != null && windowManager != null) {
            try {
                windowManager.removeView(wheelView);
            } catch (Exception ignored) {
            }
            wheelAttached = false;
            wheelView = null;
        }
    }
}
