package com.brdly.epiclauncher;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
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
    private int holdingDir = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideVolTask = this::hideVolumeOverlay;

    private final Runnable volRepeatTask = new Runnable() {
        @Override
        public void run() {
            if (holdingDir == 0 || audioManager == null) return;
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, holdingDir, 0);
            refreshAndShowVolume();
            handler.postDelayed(this, 75);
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

        IntentFilter filter = new IntentFilter();
        filter.addAction("android.media.VOLUME_CHANGED_ACTION");
        filter.addAction("android.media.STREAM_MUTE_CHANGED_ACTION");
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(volumeReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(volumeReceiver, filter);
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
        try {
            unregisterReceiver(volumeReceiver);
        } catch (Exception ignored) {
        }
        hideVolumeOverlay();
        hideWheelOverlay(false);
        super.onDestroy();
    }

    private void stopHoldingVolume() {
        holdingDir = 0;
        handler.removeCallbacks(volRepeatTask);
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int scan = event.getScanCode();
        int action = event.getAction();

        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            int dir = (code == KeyEvent.KEYCODE_VOLUME_UP) ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
            if (action == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0 && audioManager != null) {
                    audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0);
                    handler.post(this::refreshAndShowVolume);
                    holdingDir = dir;
                    handler.removeCallbacks(volRepeatTask);
                    handler.postDelayed(volRepeatTask, 320);
                }
            } else if (action == KeyEvent.ACTION_UP) {
                stopHoldingVolume();
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_VOLUME_MUTE) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && audioManager != null) {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0);
                handler.post(this::refreshAndShowVolume);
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

    private void refreshAndShowVolume() {
        if (audioManager == null) return;
        int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        boolean muted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC);
        int pct = Math.round(cur * 100f / max);
        showVolumeOverlay(pct, muted);
    }

    private void showVolumeOverlay(int pct, boolean muted) {
        if (windowManager == null) return;
        if (volumeView == null) volumeView = new VolumeRingView(this);
        if (!volAttached) {
            float d = getResources().getDisplayMetrics().density;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    Math.round(176 * d),
                    Math.round(360 * d),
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
                volAttached = true;
                volumeView.setAlpha(0f);
                volumeView.animate().alpha(1f).setDuration(110).start();
            } catch (Exception ignored) {
                return;
            }
        }
        volumeView.setVolume(pct, muted);
        handler.removeCallbacks(hideVolTask);
        // 4.2s para asegurarnos que la barra azul de Android TV desaparezca primero
        handler.postDelayed(hideVolTask, 4200);
    }

    private void hideVolumeOverlay() {
        handler.removeCallbacks(hideVolTask);
        if (volAttached && volumeView != null && windowManager != null) {
            volumeView.animate().alpha(0f).setDuration(190).withEndAction(() -> {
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
                hideWheelOverlay(false);
                InputHelper.switchTo(EpicOverlayService.this, opt);
            }

            @Override
            public void onDismiss() {
                hideWheelOverlay(true);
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

    private void hideWheelOverlay(boolean alsoDismissUnderlying) {
        if (wheelAttached && wheelView != null && windowManager != null) {
            try {
                windowManager.removeView(wheelView);
            } catch (Exception ignored) {
            }
            wheelAttached = false;
            wheelView = null;
            if (alsoDismissUnderlying) {
                handler.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_BACK), 90);
            }
        }
    }
}
