package com.brdly.epiclauncher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.*;

public final class MainActivity extends Activity {
    private AppRepository repository;
    private RecommendationsLoader recLoader;
    private RolodexAppView rolodex;
    private View accentBar;
    private TextView txtAppTitle;
    private TextView txtAppMeta;
    private TextView txtRecHeader;
    private LinearLayout recContainer;
    private VolumeRingView localVolumeRing;

    private View btnProfile, btnSearch, btnStore, btnScreensaver, btnNetwork, btnSettings;
    private View netDot;
    private ImageView netIcon;
    private TextView netLabel;
    private List<View> topButtons;

    private String currentRecPkg = "";
    private boolean longPressHandled = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideLocalVol = () -> {
        if (localVolumeRing != null) {
            localVolumeRing.animate().alpha(0f).setDuration(180)
                    .withEndAction(() -> localVolumeRing.setVisibility(View.GONE)).start();
        }
    };

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            reloadApps();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        repository = new AppRepository();
        recLoader = new RecommendationsLoader();

        rolodex = findViewById(R.id.rolodexView);
        accentBar = findViewById(R.id.accentBar);
        txtAppTitle = findViewById(R.id.txtAppTitle);
        txtAppMeta = findViewById(R.id.txtAppMeta);
        txtRecHeader = findViewById(R.id.txtRecHeader);
        recContainer = findViewById(R.id.recContainer);
        localVolumeRing = findViewById(R.id.localVolumeRing);

        btnProfile = findViewById(R.id.btnProfile);
        btnSearch = findViewById(R.id.btnSearch);
        btnStore = findViewById(R.id.btnStore);
        btnScreensaver = findViewById(R.id.btnScreensaver);
        btnNetwork = findViewById(R.id.btnNetwork);
        btnSettings = findViewById(R.id.btnSettings);
        netDot = findViewById(R.id.netDot);
        netIcon = findViewById(R.id.netIcon);
        netLabel = findViewById(R.id.netLabel);
        topButtons = Arrays.asList(btnProfile, btnSearch, btnStore, btnScreensaver, btnNetwork, btnSettings);

        setupTopBar();
        setupRolodex();
        reloadApps();
        updateNetworkPill();

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateNetworkPill();
        AppItem item = rolodex.getSelectedItem();
        if (item != null) updateRightPanel(item);
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(pkgReceiver);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    private void setupTopBar() {
        for (View b : topButtons) {
            b.setOnFocusChangeListener((v, focused) -> {
                float targetScale = focused ? 1.08f : 1.0f;
                float targetAlpha = (v == btnSearch && !focused) ? 0.55f : 1.0f;
                v.animate().scaleX(targetScale).scaleY(targetScale).alpha(targetAlpha).setDuration(140).start();
                if (focused) rolodex.setFocusedVisual(false);
            });
            b.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) return true;
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    rolodex.requestFocus();
                    return true;
                }
                return false;
            });
        }

        btnProfile.setOnClickListener(v -> safeLaunch(new Intent(Settings.ACTION_SYNC_SETTINGS), Settings.ACTION_SETTINGS));
        btnSearch.setOnClickListener(v -> safeLaunch(new Intent(Intent.ACTION_ASSIST), "android.intent.action.VOICE_ASSIST"));
        btnStore.setOnClickListener(v -> launchPackage("com.android.vending"));
        btnScreensaver.setOnClickListener(v -> triggerScreensaver());
        btnNetwork.setOnClickListener(v -> safeLaunch(new Intent(Settings.ACTION_WIFI_SETTINGS), Settings.ACTION_SETTINGS));
        btnSettings.setOnClickListener(v -> safeLaunch(new Intent(Settings.ACTION_SETTINGS), null));
    }

    private void setupRolodex() {
        rolodex.setOnFocusChangeListener((v, hasFocus) -> rolodex.setFocusedVisual(hasFocus));
        rolodex.requestFocus();
    }

    private void reloadApps() {
        List<AppItem> apps = repository.loadApps(this);
        rolodex.setData(apps, repository, (index, item) -> updateRightPanel(item));
    }

    private void updateRightPanel(AppItem item) {
        if (item == null) return;
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(item.accentColor);
        bar.setCornerRadius(10f);
        accentBar.setBackground(bar);

        txtAppTitle.setText(item.label);
        String meta = AppRepository.formatLastOpened(item.lastOpened);
        if (item.pinned) meta = "★ Fijada  ·  " + meta;
        txtAppMeta.setText(meta);

        currentRecPkg = item.packageName;
        recContainer.removeAllViews();
        txtRecHeader.setText("RECIENTE Y RECOMENDADO");
        recLoader.loadForPackage(this, item.packageName, (pkg, recs) -> {
            if (!pkg.equals(currentRecPkg)) return;
            renderRecommendations(item, recs);
        });
    }

    private void renderRecommendations(AppItem app, List<RecommendationsLoader.RecItem> recs) {
        recContainer.removeAllViews();
        float d = getResources().getDisplayMetrics().density;

        if (recs == null || recs.isEmpty()) {
            txtRecHeader.setText("ACCESO RÁPIDO");
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_rec_card);
            card.setPadding(Math.round(20 * d), Math.round(16 * d), Math.round(20 * d), Math.round(16 * d));

            TextView t1 = new TextView(this);
            t1.setText("Abrir " + app.label);
            t1.setTextColor(Color.WHITE);
            t1.setTextSize(16f);

            TextView t2 = new TextView(this);
            t2.setText("Sin vista previa pública en Google TV · Pulsa OK para entrar directo");
            t2.setTextColor(0x88FFFFFF);
            t2.setTextSize(12.5f);
            t2.setPadding(0, Math.round(4 * d), 0, 0);

            card.addView(t1);
            card.addView(t2);
            recContainer.addView(card);
            return;
        }

        txtRecHeader.setText("RECIENTE Y RECOMENDADO");
        for (RecommendationsLoader.RecItem rec : recs) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setFocusable(true);
            card.setClickable(true);
            card.setBackgroundResource(R.drawable.bg_rec_card);
            int pad = Math.round(8 * d);
            card.setPadding(pad, pad, pad, pad);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Math.round(176 * d), LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(Math.round(14 * d));
            card.setLayoutParams(clp);

            ImageView poster = new ImageView(this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackgroundColor(0xFF14161D);
            poster.setLayoutParams(new LinearLayout.LayoutParams(Math.round(160 * d), Math.round(92 * d)));
            recLoader.loadPoster(this, rec.posterUri, poster::setImageBitmap);

            TextView title = new TextView(this);
            title.setText(rec.title);
            title.setTextColor(Color.WHITE);
            title.setTextSize(12.5f);
            title.setMaxLines(1);
            title.setPadding(Math.round(4 * d), Math.round(8 * d), Math.round(4 * d), Math.round(2 * d));

            card.addView(poster);
            card.addView(title);
            card.setOnFocusChangeListener((v, focused) -> {
                v.animate().scaleX(focused ? 1.05f : 1f).scaleY(focused ? 1.05f : 1f).setDuration(140).start();
                if (focused) rolodex.setFocusedVisual(false);
            });
            card.setOnClickListener(v -> {
                try {
                    if (rec.intentUri != null && !rec.intentUri.isEmpty()) {
                        Intent i = Intent.parseUri(rec.intentUri, Intent.URI_INTENT_SCHEME);
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                        return;
                    }
                } catch (Exception ignored) {
                }
                launchPackage(app.packageName);
            });
            recContainer.addView(card);
        }
    }

    private void updateNetworkPill() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        boolean connected = false;
        boolean eth = false;
        if (cm != null) {
            Network active = cm.getActiveNetwork();
            NetworkCapabilities nc = active != null ? cm.getNetworkCapabilities(active) : null;
            if (nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                connected = true;
                eth = nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
            }
        }
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(connected ? 0xFF2EE59D : 0xFFFF4D4F);
        netDot.setBackground(dot);

        netIcon.setImageResource(eth ? R.drawable.ic_onyx_eth : R.drawable.ic_onyx_wifi);
        netLabel.setText(connected ? (eth ? "Ethernet" : "Wi-Fi") : "Sin red");
    }

    private void triggerScreensaver() {
        try {
            Intent dream = new Intent(Intent.ACTION_MAIN);
            dream.setComponent(new ComponentName("com.android.systemui", "com.android.systemui.Somnambulator"));
            dream.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(dream);
        } catch (Exception e) {
            safeLaunch(new Intent(Settings.ACTION_DREAM_SETTINGS), Settings.ACTION_SETTINGS);
        }
    }

    private void launchPackage(String pkg) {
        Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        if (launch == null) launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) {
            repository.markOpened(this, pkg);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
        } else {
            Toast.makeText(this, "No se encontró la app", Toast.LENGTH_SHORT).show();
        }
    }

    private void safeLaunch(Intent primary, String fallbackAction) {
        try {
            primary.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(primary);
        } catch (Exception e) {
            if (fallbackAction != null) {
                try {
                    startActivity(new Intent(fallbackAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception ignored) {
                }
            }
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();

        // Respaldo de ruleta de entradas si Accesibilidad aun no esta activa
        if (code == KeyEvent.KEYCODE_TV_INPUT || code == KeyEvent.KEYCODE_TV || event.getScanCode() == 378) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                startActivity(new Intent(this, InputWheelActivity.class).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
            }
            return true;
        }

        // Respaldo de volumen dentro del launcher si Accesibilidad aun no esta activa
        if (!EpicOverlayService.running && (code == KeyEvent.KEYCODE_VOLUME_UP
                || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) {
                    int dir = code == KeyEvent.KEYCODE_VOLUME_UP ? AudioManager.ADJUST_RAISE
                            : (code == KeyEvent.KEYCODE_VOLUME_DOWN ? AudioManager.ADJUST_LOWER : AudioManager.ADJUST_TOGGLE_MUTE);
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0);
                    int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                    int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                    showLocalVolume(Math.round(cur * 100f / max), am.isStreamMute(AudioManager.STREAM_MUSIC));
                }
            }
            return true;
        }

        // Navegacion fluida del Tarjetero 3D
        if (rolodex.hasFocus()) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (code == KeyEvent.KEYCODE_DPAD_UP) {
                    if (!rolodex.moveUp()) btnProfile.requestFocus();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    rolodex.moveDown();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                    btnProfile.requestFocus();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (recContainer.getChildCount() > 0 && recContainer.getChildAt(0).isFocusable()) {
                        recContainer.getChildAt(0).requestFocus();
                    }
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                    if (event.getRepeatCount() == 0) longPressHandled = false;
                    else if (event.getRepeatCount() == 7 && !longPressHandled) {
                        longPressHandled = true;
                        AppItem cur = rolodex.getSelectedItem();
                        if (cur != null) {
                            boolean p = repository.togglePinned(this, cur.packageName);
                            Toast.makeText(this, p ? "Fijada arriba: " + cur.label : "Quitada de fijadas", Toast.LENGTH_SHORT).show();
                            reloadApps();
                        }
                    }
                    return true;
                }
            } else if (event.getAction() == KeyEvent.ACTION_UP) {
                if ((code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) && !longPressHandled) {
                    AppItem cur = rolodex.getSelectedItem();
                    if (cur != null) launchPackage(cur.packageName);
                    return true;
                }
            }
        } else if (event.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_BACK) {
            rolodex.requestFocus();
            return true;
        }

        return super.dispatchKeyEvent(event);
    }

    private void showLocalVolume(int pct, boolean muted) {
        if (localVolumeRing.getVisibility() != View.VISIBLE) {
            localVolumeRing.setVisibility(View.VISIBLE);
            localVolumeRing.setAlpha(0f);
            localVolumeRing.animate().alpha(1f).setDuration(140).start();
        }
        localVolumeRing.setVolume(pct, muted);
        handler.removeCallbacks(hideLocalVol);
        handler.postDelayed(hideLocalVol, 2100);
    }
}
