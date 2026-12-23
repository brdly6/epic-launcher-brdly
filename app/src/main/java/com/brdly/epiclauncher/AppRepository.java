package com.brdly.epiclauncher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.*;

public final class AppRepository {
    private static final String PREFS = "epic_launcher_prefs";
    private static final String KEY_PINNED = "pinned_pkgs";
    private static final String PREFIX_OPENED = "opened_";

    private static final Set<String> EXCLUDED = new HashSet<>(Arrays.asList(
            "com.brdly.epiclauncher",
            "com.android.vending",
            "com.android.tv.settings",
            "com.mediatek.wwtv.tvcenter",
            "com.expressluck.tvhelpmanual",
            "com.mediatek.androidbox",
            "com.mstar.android.tv.disclaimercustomization",
            "com.mediatek.hotkey.dispatcher"
    ));

    private static final List<String> DEFAULT_ORDER = Arrays.asList(
            "com.google.android.youtube.tv",
            "com.netflix.ninja",
            "com.disney.disneyplus",
            "com.wbd.stream",
            "com.amazon.amazonvideo.livingroom",
            "com.apple.atve.androidtv.appletv",
            "com.univision.prendetv",
            "gt.tv.tigosports",
            "com.kick.mobile",
            "com.spotify.tv.android",
            "com.dazn",
            "com.tubitv",
            "tv.twitch.android.app",
            "com.fgl27.twitch",
            "ch.protonvpn.android",
            "com.google.android.youtube.tvmusic",
            "com.google.android.play.games",
            "com.mediatek.wwtv.mediaplayer"
    );

    private static final Map<String, Integer> ACCENTS = new HashMap<>();
    static {
        ACCENTS.put("com.google.android.youtube.tv", 0xFFFF2A2A);
        ACCENTS.put("com.netflix.ninja", 0xFFE50914);
        ACCENTS.put("com.disney.disneyplus", 0xFF1EC8FF);
        ACCENTS.put("com.wbd.stream", 0xFF8E44FF);
        ACCENTS.put("com.amazon.amazonvideo.livingroom", 0xFF00A8E1);
        ACCENTS.put("com.apple.atve.androidtv.appletv", 0xFFE5E7EB);
        ACCENTS.put("com.univision.prendetv", 0xFFFF6A1A);
        ACCENTS.put("gt.tv.tigosports", 0xFF38BDF8);
        ACCENTS.put("com.kick.mobile", 0xFF53FC18);
        ACCENTS.put("com.spotify.tv.android", 0xFF1ED760);
        ACCENTS.put("com.dazn", 0xFFC8F71F);
        ACCENTS.put("com.tubitv", 0xFFE3F224);
        ACCENTS.put("tv.twitch.android.app", 0xFF9146FF);
        ACCENTS.put("com.fgl27.twitch", 0xFFA855F7);
        ACCENTS.put("ch.protonvpn.android", 0xFF6D4AFF);
        ACCENTS.put("com.google.android.youtube.tvmusic", 0xFFFF1F3D);
        ACCENTS.put("com.google.android.play.games", 0xFF22C55E);
        ACCENTS.put("com.mediatek.wwtv.mediaplayer", 0xFF38BDF8);
    }

    private final Map<String, Bitmap> iconCache = new HashMap<>();

    public List<AppItem> loadApps(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> pinned = new HashSet<>(prefs.getStringSet(KEY_PINNED, Collections.emptySet()));

        Map<String, ResolveInfo> map = new LinkedHashMap<>();
        queryInto(pm, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), map);
        queryInto(pm, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), map);

        List<AppItem> list = new ArrayList<>();
        for (Map.Entry<String, ResolveInfo> entry : map.entrySet()) {
            String pkg = entry.getKey();
            if (EXCLUDED.contains(pkg)) continue;
            ResolveInfo ri = entry.getValue();
            CharSequence rawLabel = ri.loadLabel(pm);
            String label = rawLabel != null ? rawLabel.toString().trim() : pkg;
            if ("gt.tv.tigosports".equals(pkg)) label = "Guate Sports";
            int accent = ACCENTS.containsKey(pkg) ? ACCENTS.get(pkg) : 0xFF00D4FF;
            long opened = prefs.getLong(PREFIX_OPENED + pkg, 0L);
            list.add(new AppItem(pkg, label, ri.activityInfo.name, accent, opened, pinned.contains(pkg)));
        }

        Collections.sort(list, (a, b) -> {
            if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
            int ia = DEFAULT_ORDER.indexOf(a.packageName);
            int ib = DEFAULT_ORDER.indexOf(b.packageName);
            if (ia >= 0 && ib >= 0) return Integer.compare(ia, ib);
            if (ia >= 0) return -1;
            if (ib >= 0) return 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        return list;
    }

    private void queryInto(PackageManager pm, Intent intent, Map<String, ResolveInfo> out) {
        List<ResolveInfo> results = pm.queryIntentActivities(intent, 0);
        if (results == null) return;
        for (ResolveInfo ri : results) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (!out.containsKey(pkg)) out.put(pkg, ri);
        }
    }

    public Bitmap getIcon(Context ctx, String pkg) {
        Bitmap cached = iconCache.get(pkg);
        if (cached != null) return cached;
        try (InputStream is = ctx.getAssets().open("icons/" + pkg + ".png")) {
            Bitmap bmp = BitmapFactory.decodeStream(is);
            if (bmp != null) {
                iconCache.put(pkg, bmp);
                return bmp;
            }
        } catch (Exception ignored) {
        }
        try {
            Drawable d = ctx.getPackageManager().getApplicationIcon(pkg);
            int size = 256;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(16, 16, size - 16, size - 16);
            d.draw(c);
            iconCache.put(pkg, bmp);
            return bmp;
        } catch (Exception ignored) {
            return null;
        }
    }

    public void markOpened(Context ctx, String pkg) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong(PREFIX_OPENED + pkg, System.currentTimeMillis())
                .apply();
    }

    public boolean togglePinned(Context ctx, String pkg) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> set = new HashSet<>(prefs.getStringSet(KEY_PINNED, Collections.emptySet()));
        boolean nowPinned;
        if (set.contains(pkg)) {
            set.remove(pkg);
            nowPinned = false;
        } else {
            set.add(pkg);
            nowPinned = true;
        }
        prefs.edit().putStringSet(KEY_PINNED, set).apply();
        return nowPinned;
    }

    public static String formatLastOpened(long ts) {
        if (ts <= 0L) return "Lista para abrir";
        long diffMin = (System.currentTimeMillis() - ts) / 60000L;
        if (diffMin < 1) return "Abierta hace un momento";
        if (diffMin < 60) return "Abierta hace " + diffMin + " min";
        SimpleDateFormat fmt = new SimpleDateFormat("dd MMM · HH:mm", new Locale("es", "GT"));
        return "Última vez: " + fmt.format(new Date(ts));
    }
}
