package com.brdly.epiclauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.net.URLEncoder;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int REQ_VOICE_SEARCH = 401;

    private static final String[] GREET_DAWN = {
            "¿Todavía despierto, vos?",
            "¿Qué dice Negro? Buena madrugada",
            "A puro insomnio vos"
    };
    private static final String[] GREET_MORNING = {
            "¿Cómo te baila vos? Buenos días",
            "Qué onda Negro, buenos días",
            "Arriba pues vos, buenos días"
    };
    private static final String[] GREET_AFTERNOON = {
            "Qué onda vos, buenas tardes",
            "¿Cómo va el día Negro? Buenas tardes",
            "Qué tal vos, buenas tardes"
    };
    private static final String[] GREET_NIGHT = {
            "¿Qué dice Negro? Buenas noches",
            "Qué onda vos, buenas noches",
            "A relajarse vos, buenas noches"
    };

    private AppRepository repository;
    private ContentFeedLoader feedLoader;
    private AmbientBackgroundView ambientBg;
    private RolodexAppView rolodex;
    private View accentBar;
    private TextView txtGreeting;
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
    private final Random rng = new Random();
    private EditText activeSearchInput;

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

        ambientBg = findViewById(R.id.ambientBg);
        rolodex = findViewById(R.id.rolodexView);
        accentBar = findViewById(R.id.accentBar);
        txtGreeting = findViewById(R.id.txtGreeting);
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
        updateGreeting();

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
        updateGreeting();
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
        if (!rolodex.hasFocus()) {
            rolodex.requestFocus();
        }
    }

    private void updateGreeting() {
        if (txtGreeting == null) return;
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String[] pool;
        if (hour < 5) pool = GREET_DAWN;
        else if (hour < 12) pool = GREET_MORNING;
        else if (hour < 19) pool = GREET_AFTERNOON;
        else pool = GREET_NIGHT;
        txtGreeting.setText(pool[rng.nextInt(pool.length)]);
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
        btnSearch.setOnClickListener(v -> openOnyxSearchDialog());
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
        ambientBg.setAccentColor(item.accentColor, true);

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
        recScroll.scrollTo(0, 0);
        txtRecHeader.setVisibility(View.GONE);
        recScroll.setVisibility(View.GONE);

        feedLoader.loadForPackage(this, item.packageName, item.label, (pkg, res) -> {
            if (!pkg.equals(currentFeedPkg)) return;
            renderFeed(item, res);
        });
    }

    private void renderFeed(AppItem app, ContentFeedLoader.FeedResult res) {
        recContainer.removeAllViews();
        recScroll.scrollTo(0, 0);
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
                    Math.round(178 * d), LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(Math.round(14 * d));
            card.setLayoutParams(clp);

            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackgroundColor(0xFF14161D);
            img.setLayoutParams(new LinearLayout.LayoutParams(Math.round(164 * d), Math.round(94 * d)));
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
                v.animate().scaleX(focused ? 1.04f : 1f).scaleY(focused ? 1.04f : 1f).setDuration(140).start();
                if (focused) {
                    rolodex.setFocusedVisual(false);
                    int targetX = v.getLeft() - Math.max(0, (recScroll.getWidth() - v.getWidth()) / 2);
                    recScroll.smoothScrollTo(Math.max(0, targetX), 0);
                }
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
                        if (item.targetPkg != null && !item.targetPkg.isEmpty()) {
                            i.setPackage(item.targetPkg);
                        }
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

    // Buscador propio estilo Onyx (funciona 100% aun con Google TV desactivado)
    private void openOnyxSearchDialog() {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(22 * d);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF0B0E14);
        bg.setCornerRadius(18f * d);
        bg.setStroke(Math.round(1.2f * d), 0x33FFFFFF);
        box.setBackground(bg);

        TextView heading = new TextView(this);
        heading.setText("BUSCAR EN TU EPIC");
        heading.setTextColor(0x99FFFFFF);
        heading.setTextSize(12f);
        heading.setLetterSpacing(0.14f);
        box.addView(heading);

        EditText input = new EditText(this);
        input.setHint("Escribe película, canal, canción o app...");
        input.setHintTextColor(0x66FFFFFF);
        input.setTextColor(Color.WHITE);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setPadding(Math.round(14 * d), Math.round(12 * d), Math.round(14 * d), Math.round(12 * d));
        GradientDrawable inBg = new GradientDrawable();
        inBg.setColor(0x18FFFFFF);
        inBg.setCornerRadius(12f * d);
        input.setBackground(inBg);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Math.round(12 * d);
        ilp.bottomMargin = Math.round(16 * d);
        input.setLayoutParams(ilp);
        box.addView(input);
        activeSearchInput = input;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(row);

        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_NoActionBar)
                .setView(box)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        row.addView(makeSearchBtn("YouTube", d, () -> {
            String q = input.getText().toString().trim();
            if (!q.isEmpty()) {
                dialog.dismiss();
                searchInYouTube(q);
            }
        }));
        row.addView(makeSearchBtn("Play Store", d, () -> {
            String q = input.getText().toString().trim();
            if (!q.isEmpty()) {
                dialog.dismiss();
                searchInPlayStore(q);
            }
        }));
        row.addView(makeSearchBtn("Spotify", d, () -> {
            String q = input.getText().toString().trim();
            if (!q.isEmpty()) {
                dialog.dismiss();
                searchInSpotify(q);
            }
        }));
        row.addView(makeSearchBtn("Voz", d, () -> startVoiceRecognition()));

        input.setOnEditorActionListener((v, actionId, event) -> {
            String q = input.getText().toString().trim();
            if (!q.isEmpty()) {
                dialog.dismiss();
                searchInYouTube(q);
                return true;
            }
            return false;
        });

        dialog.setOnDismissListener(di -> activeSearchInput = null);
        dialog.show();
        input.requestFocus();
    }

    private Button makeSearchBtn(String text, float d, Runnable onClick) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13f);
        b.setFocusable(true);
        b.setBackgroundResource(R.drawable.bg_onyx_btn);
        b.setPadding(Math.round(14 * d), Math.round(6 * d), Math.round(14 * d), Math.round(6 * d));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Math.round(38 * d));
        lp.setMarginEnd(Math.round(10 * d));
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private void startVoiceRecognition() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-GT");
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Decí qué querés buscar");
            startActivityForResult(i, REQ_VOICE_SEARCH);
        } catch (Exception e) {
            Toast.makeText(this, "Usa el micrófono del control o escribe arriba", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VOICE_SEARCH && resultCode == RESULT_OK && data != null) {
            ArrayList<String> res = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (res != null && !res.isEmpty() && activeSearchInput != null) {
                activeSearchInput.setText(res.get(0));
                activeSearchInput.setSelection(res.get(0).length());
            }
        }
    }

    private void searchInYouTube(String query) {
        try {
            String enc = URLEncoder.encode(query, "UTF-8");
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + enc));
            i.setPackage("com.google.android.youtube.tv");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            launchPackage("com.google.android.youtube.tv");
        }
    }

    private void searchInPlayStore(String query) {
        try {
            String enc = URLEncoder.encode(query, "UTF-8");
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + enc));
            i.setPackage("com.android.vending");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            launchPackage("com.android.vending");
        }
    }

    private void searchInSpotify(String query) {
        try {
            String enc = URLEncoder.encode(query, "UTF-8");
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + enc));
            i.setPackage("com.spotify.tv.android");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            launchPackage("com.spotify.tv.android");
        }
    }

    private void triggerScreensaver() {
        Intent[] tries = new Intent[]{
                // 1. Dispara el salvapantallas directo (accion de voz nativa de Android TV Settings)
                new Intent().setComponent(new ComponentName(
                        "com.android.tv.settings",
                        "com.android.tv.settings.device.display.daydream.DaydreamVoiceAction"
                )),
                // 2. Abre Modo Ambiente directo (accion exportada confirmada en tu Epic)
                new Intent("com.google.android.tv.settings.ambient"),
                new Intent().setComponent(new ComponentName(
                        "com.android.tv.settings",
                        "com.google.android.tv.settings.AmbientActivity"
                )),
                // 3. Ajustes de fotos / Modo Ambiente de dreamx
                new Intent().setComponent(new ComponentName(
                        "com.google.android.apps.tv.dreamx",
                        "com.google.android.apps.tv.dreamx.settingsv2.TwoPanelActivity"
                )),
                new Intent(Settings.ACTION_DREAM_SETTINGS)
        };
        for (Intent i : tries) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
        Toast.makeText(this, "No se pudo abrir Salvapantallas", Toast.LENGTH_SHORT).show();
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
