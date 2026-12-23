package com.brdly.epiclauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ContentFeedLoader {
    public static final class FeedCard {
        public final String title;
        public final String subtitle;
        public final String imageUrl;
        public final String actionUri;
        public final boolean live;

        public FeedCard(String title, String subtitle, String imageUrl, String actionUri, boolean live) {
            this.title = title;
            this.subtitle = subtitle;
            this.imageUrl = imageUrl;
            this.actionUri = actionUri;
            this.live = live;
        }
    }

    public static final class FeedResult {
        public final String header;
        public final List<FeedCard> cards;

        public FeedResult(String header, List<FeedCard> cards) {
            this.header = header;
            this.cards = cards;
        }
    }

    public interface Callback {
        void onLoaded(String pkg, FeedResult result);
    }

    public interface ImageCallback {
        void onImage(Bitmap bmp);
    }

    private static final Map<String, Integer> TMDB_PROVIDERS = new HashMap<>();
    static {
        TMDB_PROVIDERS.put("com.netflix.ninja", 8);
        TMDB_PROVIDERS.put("com.disney.disneyplus", 337);
        TMDB_PROVIDERS.put("com.wbd.stream", 1899);
        TMDB_PROVIDERS.put("com.amazon.amazonvideo.livingroom", 119);
        TMDB_PROVIDERS.put("com.apple.atve.androidtv.appletv", 350);
        TMDB_PROVIDERS.put("com.univision.prendetv", 457);
        TMDB_PROVIDERS.put("com.tubitv", 73);
    }

    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, FeedResult> feedCache = new HashMap<>();
    private final Map<String, Bitmap> imgCache = new HashMap<>();

    public void clearCache() {
        synchronized (feedCache) {
            feedCache.clear();
        }
    }

    public void loadForPackage(Context ctx, String pkg, String appLabel, Callback cb) {
        synchronized (feedCache) {
            FeedResult cached = feedCache.get(pkg);
            if (cached != null) {
                cb.onLoaded(pkg, cached);
                return;
            }
        }
        executor.execute(() -> {
            FeedResult res = fetchSync(ctx, pkg, appLabel);
            if (res != null && !res.cards.isEmpty()) {
                synchronized (feedCache) {
                    feedCache.put(pkg, res);
                }
            }
            main.post(() -> cb.onLoaded(pkg, res));
        });
    }

    private FeedResult fetchSync(Context ctx, String pkg, String appLabel) {
        JSONObject cfg = readConfig(ctx);
        if (cfg == null) return null;

        if ("com.kick.mobile".equals(pkg)) {
            return fetchKick(cfg.optJSONArray("kick_channels"));
        }
        if ("tv.twitch.android.app".equals(pkg) || "com.fgl27.twitch".equals(pkg)) {
            return fetchTwitch(cfg.optJSONArray("twitch_channels"));
        }
        Integer provider = TMDB_PROVIDERS.get(pkg);
        if (provider != null) {
            String key = cfg.optString("tmdb_api_key", "").trim();
            String region = cfg.optString("region", "GT").trim();
            if (!key.isEmpty()) {
                return fetchTmdb(key, region, provider, appLabel);
            }
        }
        return null;
    }

    private FeedResult fetchTmdb(String key, String region, int providerId, String appLabel) {
        List<FeedCard> cards = new ArrayList<>();
        try {
            String url = "https://api.themoviedb.org/3/discover/movie?api_key=" + key
                    + "&language=es-MX&watch_region=" + region
                    + "&with_watch_providers=" + providerId
                    + "&sort_by=popularity.desc&page=1";
            String body = httpGet(url);
            if (body != null) {
                JSONArray arr = new JSONObject(body).optJSONArray("results");
                if (arr != null) {
                    for (int i = 0; i < arr.length() && cards.size() < 7; i++) {
                        JSONObject o = arr.getJSONObject(i);
                        String title = o.optString("title", "");
                        String backdrop = o.optString("backdrop_path", "");
                        if (backdrop.isEmpty() || "null".equals(backdrop)) backdrop = o.optString("poster_path", "");
                        double vote = o.optDouble("vote_average", 0.0);
                        String img = (!backdrop.isEmpty() && !"null".equals(backdrop))
                                ? "https://image.tmdb.org/t/p/w500" + backdrop : "";
                        String sub = vote > 0 ? String.format(Locale.US, "★ %.1f  ·  Popular", vote) : "Popular hoy";
                        if (!title.isEmpty()) cards.add(new FeedCard(title, sub, img, "", false));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (cards.isEmpty()) return null;
        return new FeedResult("TOP DEL MOMENTO EN " + appLabel.toUpperCase(Locale.US), cards);
    }

    private FeedResult fetchKick(JSONArray channels) {
        if (channels == null || channels.length() == 0) return null;
        List<FeedCard> cards = new ArrayList<>();
        for (int i = 0; i < channels.length() && i < 7; i++) {
            String slug = channels.optString(i, "").trim();
            if (slug.isEmpty()) continue;
            try {
                String body = httpGet("https://kick.com/api/v2/channels/" + slug);
                if (body == null) {
                    cards.add(new FeedCard(slug, "Canal en Kick", "", "https://kick.com/" + slug, false));
                    continue;
                }
                JSONObject o = new JSONObject(body);
                JSONObject user = o.optJSONObject("user");
                JSONObject live = o.optJSONObject("livestream");
                String name = user != null ? user.optString("username", slug) : slug;
                String pic = user != null ? user.optString("profile_pic", "") : "";
                if (live != null && live.optBoolean("is_live", false)) {
                    int viewers = live.optInt("viewer_count", 0);
                    JSONObject thumb = live.optJSONObject("thumbnail");
                    String img = (thumb != null && !thumb.optString("url", "").isEmpty()) ? thumb.optString("url") : pic;
                    cards.add(new FeedCard(name, "EN VIVO · " + viewers + " viendo", img, "https://kick.com/" + slug, true));
                } else {
                    cards.add(new FeedCard(name, "Offline", pic, "https://kick.com/" + slug, false));
                }
            } catch (Exception e) {
                cards.add(new FeedCard(slug, "Canal en Kick", "", "https://kick.com/" + slug, false));
            }
        }
        if (cards.isEmpty()) return null;
        return new FeedResult("TUS CANALES EN KICK", cards);
    }

    private FeedResult fetchTwitch(JSONArray channels) {
        if (channels == null || channels.length() == 0) return null;
        List<FeedCard> cards = new ArrayList<>();
        for (int i = 0; i < channels.length() && i < 7; i++) {
            String user = channels.optString(i, "").trim().toLowerCase(Locale.US);
            if (user.isEmpty()) continue;
            boolean isLive = false;
            String avatar = "";
            try {
                String up = httpGet("https://decapi.me/twitch/uptime/" + user);
                isLive = up != null && !up.toLowerCase(Locale.US).contains("offline") && !up.toLowerCase(Locale.US).contains("error");
                String av = httpGet("https://decapi.me/twitch/avatar/" + user);
                if (av != null && av.startsWith("http")) avatar = av.trim();
            } catch (Exception ignored) {
            }
            String img = isLive ? ("https://static-cdn.jtvnw.net/previews-ttv/live_user_" + user + "-320x180.jpg") : avatar;
            cards.add(new FeedCard(user, isLive ? "EN VIVO" : "Offline", img, "twitch://stream/" + user, isLive));
        }
        if (cards.isEmpty()) return null;
        return new FeedResult("TUS CANALES EN TWITCH", cards);
    }

    private JSONObject readConfig(Context ctx) {
        try {
            File ext = new File(ctx.getExternalFilesDir(null), "epic_config.json");
            if (ext.exists()) {
                try (InputStream is = new FileInputStream(ext)) {
                    return new JSONObject(readAll(is));
                }
            }
            try (InputStream is = ctx.getAssets().open("epic_config.json")) {
                return new JSONObject(readAll(is));
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(4500);
            conn.setReadTimeout(4500);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (conn.getResponseCode() != 200) return null;
            return readAll(conn.getInputStream());
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private String readAll(InputStream is) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    public void loadImage(String urlStr, ImageCallback cb) {
        if (urlStr == null || urlStr.isEmpty()) return;
        synchronized (imgCache) {
            Bitmap cached = imgCache.get(urlStr);
            if (cached != null) {
                cb.onImage(cached);
                return;
            }
        }
        executor.execute(() -> {
            Bitmap bmp = null;
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                if (conn.getResponseCode() == 200) {
                    bmp = BitmapFactory.decodeStream(conn.getInputStream());
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
            if (bmp != null) {
                synchronized (imgCache) {
                    if (imgCache.size() > 36) imgCache.clear();
                    imgCache.put(urlStr, bmp);
                }
                final Bitmap ready = bmp;
                main.post(() -> cb.onImage(ready));
            }
        });
    }
}
