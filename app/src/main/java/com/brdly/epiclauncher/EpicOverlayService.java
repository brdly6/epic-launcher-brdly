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
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

public final class EpicOverlayService extends AccessibilityService {
    public static volatile EpicOverlayService instance;

    private AudioManager audioManager;
    private WindowManager windowManager;
    private VolumeRingView volumeView;
    private InputWheelView wheelView;
    private boolean volAttached = false;
    private boolean wheelAttached = false;
    private boolean swallowingBack = false;
    private int lastVol = -1;
    private boolean lastMute = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideVolTask = this::hideVolumeOverlay;
    private final Runnable resetBackSwallowTask = () -> swallowingBack = false;

    private final Runnable volPollTask = new Runnable() {
        @Override
        public void run() {
            if (!volAttached || audioManager == null) return;
            int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            boolean muted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC);
            if (cur != lastVol || muted != lastMute) {
                lastVol = cur;
                lastMute = muted;
                showVolumeOverlay(Math.round(cur * 100f / max), muted);
            }
            handler.postDelayed(this, 65);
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

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        instance = null;
        handler.removeCallbacks(volPollTask);
        handler.removeCallbacks(resetBackSwallowTask);
        try {
            unregisterReceiver(volumeReceiver);
        } catch (Exception ignored) {
        }
        try {
            getContentResolver().unregisterContentObserver(volumeObserver);
        } catch (Exception ignored) {
        }
        hideVolumeOverlay();
        hideWheelOverlay();
        super.onDestroy();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int scan = event.getScanCode();
        int action = event.getAction();

        // Consumir BACK completo (DOWN y UP) al cerrar la ruleta para no sacar de YouTube ni de ninguna app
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

        // Dejar pasar volumen (return false) para mantener apachado continuo, pero mostrar mascara en 0 ms
        if (code == KeyEvent.KEYCODE_VOLUME_UP
                || code == KeyEvent.KEYCODE_VOLUME_DOWN
                || code == KeyEvent.KEYCODE_VOLUME_MUTE) {
            if (action == KeyEvent.ACTION_DOWN) {
                handler.post(this::refreshAndShowVolume);
                handler.postDelayed(this::refreshAndShowVolume, 45);
            }
            return false;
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
        if (windowManager == null) return;
        if (volumeView == null) volumeView = new VolumeRingView(this);
        if (!volAttached) {
            float d = getResources().getDisplayMetrics().density;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    Math.round(176 * d),
                    Math.round(370 * d),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            lp.x = 0;
            try {
                volumeView.animate().cancel();
                volumeView.setAlpha(1f);
                windowManager.addView(volumeView, lp);
                volAttached = true;
            } catch (Exception ignored) {
                return;
            }
            handler.removeCallbacks(volPollTask);
            handler.postDelayed(volPollTask, 65);
        } else {
            volumeView.animate().cancel();
            volumeView.setAlpha(1f);
        }
        volumeView.setVolume(pct, muted);
        handler.removeCallbacks(hideVolTask);
        handler.postDelayed(hideVolTask, 4200);
    }

    private void hideVolumeOverlay() {
        handler.removeCallbacks(hideVolTask);
        handler.removeCallbacks(volPollTask);
        if (volAttached && volumeView != null && windowManager != null) {
            volumeView.animate().alpha(0f).setDuration(180).withEndAction(() -> {
                if (volAttached && windowManager != null) {
                    try {
                        windowManager.removeView(volumeView);
                    } catch (Exception ignored) {
                    }
                    volAttached = false;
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
