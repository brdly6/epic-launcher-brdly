package com.brdly.epiclauncher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.*;

public final class MainActivity extends Activity {
    private AppRepository repository;
    private ContentFeedLoader feedLoader;
    private RolodexAppView rolodex;
    private View accentBar;
    private TextView txtAppTitle;
    private TextView txtAppMeta;
    private TextView txtRecHeader;
    private HorizontalScrollView recScroll;
    private LinearLayout recContainer;

    private View btnProfile, btnSearch, btnStore, btnScreensaver, btnNetwork, btnSettings;
    private View netDot;
    private ImageView netIcon;
    private TextView netLabel;
    private List<View> topButtons;

    private String currentFeedPkg = "";
    private boolean longPressHandled = false;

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
        feedLoader = new ContentFeedLoader();

        rolodex = findViewById(R.id.rolodexView);
        accentBar = findViewById(R.id.accentBar);
        txtAppTitle = findViewById(R.id.txtAppTitle);
        txtAppMeta = findViewById(R.id.txtAppMeta);
        txtRecHeader = findViewById(R.id.txtRecHeader);
        recScroll = findViewById(R.id.recScroll);
        recContainer = findViewById(R.id.recContainer);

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
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(pkgReceiver, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(pkgReceiver, f);
        }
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

    @Override
    public void onBackPressed() {
        // Nunca cerrar el launcher con el boton Atras
        if (!rolodex.hasFocus()) {
            rolodex.requestFocus();
        }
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
        btnSearch.setOnClickListener(v -> launchSearch());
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

        currentFeedPkg = item.packageName;
        recContainer.removeAllViews();
        txtRecHeader.setVisibility(View.GONE);
        recScroll.setVisibility(View.GONE);

        feedLoader.loadForPackage(this, item.packageName, item.label, (pkg, res) -> {
            if (!pkg.equals(currentFeedPkg)) return;
            renderFeed(item, res);
        });
    }

    private void renderFeed(AppItem app, ContentFeedLoader.FeedResult res) {
        recContainer.removeAllViews();
        if (res == null || res.cards == null || res.cards.isEmpty()) {
            txtRecHeader.setVisibility(View.GONE);
            recScroll.setVisibility(View.GONE);
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        txtRecHeader.setText(res.header);
        txtRecHeader.setVisibility(View.VISIBLE);
        recScroll.setVisibility(View.VISIBLE);

        for (ContentFeedLoader.FeedCard item : res.cards) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setFocusable(true);
            card.setClickable(true);
            card.setBackgroundResource(R.drawable.bg_rec_card);
            int pad = Math.round(7 * d);
            card.setPadding(pad, pad, pad, pad);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    Math.round(182 * d), LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(Math.round(14 * d));
            card.setLayoutParams(clp);

            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackgroundColor(0xFF14161D);
            img.setLayoutParams(new LinearLayout.LayoutParams(Math.round(168 * d), Math.round(96 * d)));
            feedLoader.loadImage(item.imageUrl, img::setImageBitmap);

            TextView t1 = new TextView(this);
            t1.setText(item.title);
            t1.setTextColor(Color.WHITE);
            t1.setTextSize(13f);
            t1.setMaxLines(1);
            t1.setEllipsize(TextUtils.TruncateAt.END);
            t1.setPadding(Math.round(4 * d), Math.round(7 * d), Math.round(4 * d), 0);

            TextView t2 = new TextView(this);
            t2.setText(item.live ? "● " + item.subtitle : item.subtitle);
            t2.setTextColor(item.live ? 0xFF2EE59D : 0x88FFFFFF);
            t2.setTextSize(11f);
            t2.setMaxLines(1);
            t2.setEllipsize(TextUtils.TruncateAt.END);
            t2.setPadding(Math.round(4 * d), Math.round(2 * d), Math.round(4 * d), Math.round(2 * d));

            card.addView(img);
            card.addView(t1);
            card.addView(t2);

            card.setOnFocusChangeListener((v, focused) -> {
                v.animate().scaleX(focused ? 1.05f : 1f).scaleY(focused ? 1.05f : 1f).setDuration(140).start();
                if (focused) rolodex.setFocusedVisual(false);
            });
            card.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && recContainer.indexOfChild(v) == 0) {
                    rolodex.requestFocus();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    btnProfile.requestFocus();
                    return true;
                }
                return false;
            });
            card.setOnClickListener(v -> {
                if (item.actionUri != null && !item.actionUri.isEmpty()) {
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(item.actionUri));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                        return;
                    } catch (Exception ignored) {
                    }
                }
                launchPackage(app.packageName);
            });
            recContainer.addView(card);
        }
    }

    private void launchSearch() {
        Intent[] tries = new Intent[]{
                new Intent(Intent.ACTION_ASSIST).setComponent(new ComponentName(
                        "com.google.android.katniss",
                        "com.google.android.apps.tvsearch.app.launch.trampoline.SearchActivityTrampoline"
                )),
                new Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.katniss"),
                new Intent(Intent.ACTION_ASSIST)
        };
        for (Intent i : tries) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
        Toast.makeText(this, "Buscador no disponible", Toast.LENGTH_SHORT).show();
    }

    private void triggerScreensaver() {
        // 1. Buscar actividad exportada en dreamx (Modo Ambiente con fotos) o SystemUI
        if (tryExportedActivity("com.google.android.apps.tv.dreamx", "ambient", "backdrop", "dream", "screen")) return;
        if (tryExportedActivity("com.android.systemui", "somnambulator", "dream")) return;

        // 2. Respaldo directo al submenu de Salvapantallas (no a Ajustes generales)
        Intent[] tries = new Intent[]{
                new Intent().setComponent(new ComponentName(
                        "com.android.tv.settings",
                        "com.android.tv.settings.device.display.daydream.DaydreamActivity"
                )),
                new Intent("android.settings.DREAM_SETTINGS")
        };
        for (Intent i : tries) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
        safeLaunch(new Intent(Settings.ACTION_SETTINGS), null);
    }

    private boolean tryExportedActivity(String pkg, String... keywords) {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(pkg, PackageManager.GET_ACTIVITIES);
            if (pi.activities == null) return false;
            for (ActivityInfo ai : pi.activities) {
                if (!ai.exported || !ai.enabled) continue;
                String lower = ai.name.toLowerCase(Locale.US);
                for (String k : keywords) {
                    if (lower.contains(k)) {
                        Intent i = new Intent(Intent.ACTION_MAIN);
                        i.setComponent(new ComponentName(pkg, ai.name));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                        return true;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return false;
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

        if (code == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && !rolodex.hasFocus()) {
                rolodex.requestFocus();
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_TV_INPUT || code == KeyEvent.KEYCODE_TV || event.getScanCode() == 378) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (!EpicOverlayService.triggerWheelIfRunning()) {
                    startActivity(new Intent(this, InputWheelActivity.class).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
                }
            }
            return true;
        }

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
        }
        return super.dispatchKeyEvent(event);
    }
}
