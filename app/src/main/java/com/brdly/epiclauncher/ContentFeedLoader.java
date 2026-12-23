package com.brdly.epiclauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ContentFeedLoader {
    public static final class FeedCard {
        public final String title;
        public final String subtitle;
        public final String imageUrl;
        public final String actionUri;
        public final String targetPkg;
        public final boolean live;

        public FeedCard(String title, String subtitle, String imageUrl, String actionUri, String targetPkg, boolean live) {
            this.title = title;
            this.subtitle = subtitle;
            this.imageUrl = imageUrl;
            this.actionUri = actionUri;
            this.targetPkg = targetPkg;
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

    private static final Map<String, String> TMDB_PROVIDERS = new HashMap<>();
    static {
        TMDB_PROVIDERS.put("com.netflix.ninja", "8");
        TMDB_PROVIDERS.put("com.disney.disneyplus", "337");
        TMDB_PROVIDERS.put("com.wbd.stream", "1899|384");
        TMDB_PROVIDERS.put("com.amazon.amazonvideo.livingroom", "119");
        TMDB_PROVIDERS.put("com.apple.atve.androidtv.appletv", "350|2");
        TMDB_PROVIDERS.put("com.univision.prendetv", "457|619");
        TMDB_PROVIDERS.put("com.tubitv", "73");
    }

    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, FeedResult> feedCache = new HashMap<>();
    private final Map<String, Bitmap> imgCache = new HashMap<>();
    private final Map<String, String> ytIdCache = new HashMap<>();

    private String spotifyToken = "";
    private long spotifyTokenExpiry = 0L;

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
            return fetchTwitch(cfg.optJSONArray("twitch_channels"), pkg);
        }
        if ("com.google.android.youtube.tv".equals(pkg)) {
            return fetchYouTube(cfg.optJSONArray("youtube_channels"));
        }
        if ("com.spotify.tv.android".equals(pkg)) {
            return fetchSpotify(cfg);
        }
        String provider = TMDB_PROVIDERS.get(pkg);
        if (provider != null) {
            String key = cfg.optString("tmdb_api_key", "").trim();
            String region = cfg.optString("region", "GT").trim();
            if (!key.isEmpty()) {
                return fetchTmdb(key, region, provider, pkg, appLabel);
            }
        }
        return null;
    }

    private FeedResult fetchTmdb(String key, String region, String providerIds, String pkg, String appLabel) {
        List<FeedCard> movies = queryTmdbKind(key, region, providerIds, "movie", pkg, 4);
        List<FeedCard> series = queryTmdbKind(key, region, providerIds, "tv", pkg, 4);
        if (movies.isEmpty() && series.isEmpty() && !"US".equalsIgnoreCase(region)) {
            movies = queryTmdbKind(key, "US", providerIds, "movie", pkg, 4);
            series = queryTmdbKind(key, "US", providerIds, "tv", pkg, 4);
        }
        List<FeedCard> merged = new ArrayList<>();
        int max = Math.max(movies.size(), series.size());
        for (int i = 0; i < max && merged.size() < 8; i++) {
            if (i < movies.size()) merged.add(movies.get(i));
            if (i < series.size() && merged.size() < 8) merged.add(series.get(i));
        }
        if (merged.isEmpty()) return null;
        return new FeedResult("TOP EN GUATEMALA · " + appLabel.toUpperCase(Locale.US), merged);
    }

    private List<FeedCard> queryTmdbKind(String key, String region, String providerIds, String kind, String pkg, int limit) {
        List<FeedCard> out = new ArrayList<>();
        try {
            String encodedProv = URLEncoder.encode(providerIds, "UTF-8");
            String url = "https://api.themoviedb.org/3/discover/" + kind
                    + "?api_key=" + key
                    + "&language=es-MX"
                    + "&watch_region=" + region
                    + "&with_watch_providers=" + encodedProv
                    + "&sort_by=popularity.desc&page=1";
            String body = httpGet(url, null);
            if (body == null) return out;
            JSONArray arr = new JSONObject(body).optJSONArray("results");
            if (arr == null) return out;
            boolean isMovie = "movie".equals(kind);
            for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                JSONObject o = arr.getJSONObject(i);
                String title = o.optString(isMovie ? "title" : "name", "");
                String backdrop = o.optString("backdrop_path", "");
                if (backdrop.isEmpty() || "null".equals(backdrop)) backdrop = o.optString("poster_path", "");
                double vote = o.optDouble("vote_average", 0.0);
                String img = (!backdrop.isEmpty() && !"null".equals(backdrop))
                        ? "https://image.tmdb.org/t/p/w500" + backdrop : "";
                String tag = isMovie ? "Película" : "Serie";
                String sub = vote > 0 ? String.format(Locale.US, "%s · ★ %.1f", tag, vote) : tag;
                if (!title.isEmpty()) out.add(new FeedCard(title, sub, img, "", pkg, false));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private FeedResult fetchKick(JSONArray channels) {
        if (channels == null || channels.length() == 0) return null;
        List<FeedCard> cards = new ArrayList<>();
        for (int i = 0; i < channels.length() && i < 8; i++) {
            String slug = channels.optString(i, "").trim().toLowerCase(Locale.US);
            if (slug.isEmpty()) continue;
            try {
                String body = httpGet("https://kick.com/api/v2/channels/" + slug, null);
                if (body == null) body = httpGet("https://kick.com/api/v1/channels/" + slug, null);
                if (body == null) {
                    cards.add(new FeedCard(slug, "Abrir en Kick", "", "", "com.kick.mobile", false));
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
                    cards.add(new FeedCard(name, "EN VIVO · " + viewers + " viendo", img, "", "com.kick.mobile", true));
                } else {
                    cards.add(new FeedCard(name, "Offline", pic, "", "com.kick.mobile", false));
                }
            } catch (Exception e) {
                cards.add(new FeedCard(slug, "Abrir en Kick", "", "", "com.kick.mobile", false));
            }
        }
        if (cards.isEmpty()) return null;
        Collections.sort(cards, (a, b) -> Boolean.compare(b.live, a.live));
        return new FeedResult("TUS CANALES EN KICK", cards);
    }

    private FeedResult fetchTwitch(JSONArray channels, String pkg) {
        if (channels == null || channels.length() == 0) return null;
        boolean isSmartTv = "com.fgl27.twitch".equals(pkg);
        List<FeedCard> cards = new ArrayList<>();
        for (int i = 0; i < channels.length() && i < 8; i++) {
            String user = channels.optString(i, "").trim().toLowerCase(Locale.US);
            if (user.isEmpty()) continue;
            boolean isLive = false;
            String avatar = "";
            try {
                String up = httpGet("https://decapi.me/twitch/uptime/" + user, null);
                isLive = up != null && !up.toLowerCase(Locale.US).contains("offline") && !up.toLowerCase(Locale.US).contains("error");
                String av = httpGet("https://decapi.me/twitch/avatar/" + user, null);
                if (av != null && av.startsWith("http")) avatar = av.trim();
            } catch (Exception ignored) {
            }
            String img = isLive ? ("https://static-cdn.jtvnw.net/previews-ttv/live_user_" + user + "-320x180.jpg") : avatar;
            String uri = isSmartTv ? ("smarttvtwitch://live/" + user) : ("twitch://stream/" + user);
            cards.add(new FeedCard(user, isLive ? "EN VIVO" : "Offline", img, uri, pkg, isLive));
        }
        if (cards.isEmpty()) return null;
        Collections.sort(cards, (a, b) -> Boolean.compare(b.live, a.live));
        return new FeedResult(isSmartTv ? "TUS CANALES EN SMARTTV TWITCH" : "TUS CANALES EN TWITCH", cards);
    }

    private static final class YtEntry {
        final String published;
        final FeedCard card;
        YtEntry(String published, FeedCard card) {
            this.published = published;
            this.card = card;
        }
    }

    private FeedResult fetchYouTube(JSONArray channels) {
        if (channels == null || channels.length() == 0) return null;
        List<YtEntry> entries = new ArrayList<>();
        Set<String> seenVids = new HashSet<>();

        for (int i = 0; i < channels.length(); i++) {
            String raw = channels.optString(i, "").trim();
            if (raw.isEmpty()) continue;
            String cid = resolveYouTubeChannelId(raw);
            if (cid == null || cid.isEmpty()) continue;

            int taken = 0;
            // 1. Playlist UULF: solo videos largos de YouTube (excluye Shorts de raiz)
            if (cid.startsWith("UC") && cid.length() > 4) {
                String xmlLong = httpGet("https://www.youtube.com/feeds/videos.xml?playlist_id=UULF" + cid.substring(2), null);
                taken += parseYouTubeFeed(xmlLong, 2 - taken, false, seenVids, entries);
            }
            // 2. Respaldo si el canal usa transmisiones/estrenos fuera de UULF (con filtro anti-Short)
            if (taken < 2) {
                String xmlAll = httpGet("https://www.youtube.com/feeds/videos.xml?channel_id=" + cid, null);
                parseYouTubeFeed(xmlAll, 2 - taken, true, seenVids, entries);
            }
        }
        if (entries.isEmpty()) return null;
        Collections.sort(entries, (a, b) -> b.published.compareTo(a.published));
        List<FeedCard> cards = new ArrayList<>();
        for (int i = 0; i < entries.size() && i < 8; i++) {
            cards.add(entries.get(i).card);
        }
        return new FeedResult("ÚLTIMOS VIDEOS EN TUS CANALES", cards);
    }

    private int parseYouTubeFeed(String xml, int needed, boolean verifyNotShort, Set<String> seenVids, List<YtEntry> out) {
        if (xml == null || needed <= 0) return 0;
        Pattern entryPat = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL);
        Pattern vidPat = Pattern.compile("<yt:videoId>(.*?)</yt:videoId>");
        Pattern titlePat = Pattern.compile("<title>(.*?)</title>");
        Pattern pubPat = Pattern.compile("<published>(.*?)</published>");
        Pattern authorPat = Pattern.compile("<author>\\s*<name>(.*?)</name>", Pattern.DOTALL);

        int added = 0;
        Matcher em = entryPat.matcher(xml);
        while (em.find() && added < needed) {
            String block = em.group(1);
            if (block.contains("/shorts/") || block.toLowerCase(Locale.US).contains("#short")) continue;
            Matcher vm = vidPat.matcher(block);
            Matcher tm = titlePat.matcher(block);
            if (!vm.find() || !tm.find()) continue;
            String vid = vm.group(1).trim();
            if (seenVids.contains(vid)) continue;
            if (verifyNotShort && isYouTubeShort(vid)) continue;

            Matcher pm = pubPat.matcher(block);
            Matcher am = authorPat.matcher(block);
            String title = unescapeXml(tm.group(1).trim());
            String pub = pm.find() ? pm.group(1).trim() : "";
            String author = am.find() ? unescapeXml(am.group(1).trim()) : "YouTube";
            String thumb = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";

            seenVids.add(vid);
            FeedCard c = new FeedCard(title, author, thumb,
                    "https://www.youtube.com/watch?v=" + vid,
                    "com.google.android.youtube.tv", false);
            out.add(new YtEntry(pub, c));
            added++;
        }
        return added;
    }

    private boolean isYouTubeShort(String videoId) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL("https://www.youtube.com/shorts/" + videoId).openConnection();
            conn.setRequestMethod("HEAD");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(3500);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            return conn.getResponseCode() == 200;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private String resolveYouTubeChannelId(String input) {
        if (input.startsWith("UC") && input.length() >= 20) return input;
        synchronized (ytIdCache) {
            if (ytIdCache.containsKey(input)) return ytIdCache.get(input);
        }
        String handle = input.startsWith("@") ? input : ("@" + input);
        Map<String, String> headers = new HashMap<>();
        headers.put("Cookie", "SOCS=CAI");
        headers.put("Accept-Language", "es-ES,es;q=0.9");
        String html = httpGet("https://www.youtube.com/" + handle, headers);
        if (html == null) return null;

        String[] patterns = new String[]{
                "\"externalId\":\"(UC[a-zA-Z0-9_-]{20,})\"",
                "\"browseId\":\"(UC[a-zA-Z0-9_-]{20,})\"",
                "itemprop=\"identifier\"\\s+content=\"(UC[a-zA-Z0-9_-]{20,})\"",
                "youtube\\.com/channel/(UC[a-zA-Z0-9_-]{20,})",
                "\"channelId\":\"(UC[a-zA-Z0-9_-]{20,})\""
        };
        for (String p : patterns) {
            Matcher m = Pattern.compile(p).matcher(html);
            if (m.find()) {
                String id = m.group(1);
                synchronized (ytIdCache) {
                    ytIdCache.put(input, id);
                }
                return id;
            }
        }
        return null;
    }

    private String unescapeXml(String s) {
        return s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">");
    }

    private FeedResult fetchSpotify(JSONObject cfg) {
        String cid = cfg.optString("spotify_client_id", "").trim();
        String csec = cfg.optString("spotify_client_secret", "").trim();
        String rtok = cfg.optString("spotify_refresh_token", "").trim();
        if (cid.isEmpty() || csec.isEmpty() || rtok.isEmpty()) return null;

        String token = getSpotifyAccessToken(cid, csec, rtok);
        if (token == null || token.isEmpty()) return null;

        Map<String, String> headers = new HashMap<>();
        headers.put("Authorization", "Bearer " + token);
        String body = httpGet("https://api.spotify.com/v1/me/top/artists?time_range=short_term&limit=8", headers);
        List<FeedCard> cards = parseSpotifyArtists(body);
        if (cards.isEmpty()) {
            body = httpGet("https://api.spotify.com/v1/me/top/artists?time_range=medium_term&limit=8", headers);
            cards = parseSpotifyArtists(body);
        }
        if (cards.isEmpty()) return null;
        return new FeedResult("TUS ARTISTAS MÁS ESCUCHADOS", cards);
    }

    private List<FeedCard> parseSpotifyArtists(String body) {
        List<FeedCard> cards = new ArrayList<>();
        if (body == null) return cards;
        try {
            JSONArray items = new JSONObject(body).optJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject a = items.getJSONObject(i);
                    String name = a.optString("name", "");
                    String uri = a.optString("uri", "");
                    String img = "";
                    JSONArray imgs = a.optJSONArray("images");
                    if (imgs != null && imgs.length() > 0) img = imgs.getJSONObject(0).optString("url", "");
                    String sub = "Top artista reciente";
                    JSONArray genres = a.optJSONArray("genres");
                    if (genres != null && genres.length() > 0) sub = genres.optString(0, sub);
                    if (!name.isEmpty()) {
                        cards.add(new FeedCard(name, sub, img, uri, "com.spotify.tv.android", false));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return cards;
    }

    private String getSpotifyAccessToken(String cid, String csec, String rtok) {
        if (!spotifyToken.isEmpty() && System.currentTimeMillis() < spotifyTokenExpiry) {
            return spotifyToken;
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL("https://accounts.spotify.com/api/token").openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            String basic = Base64.encodeToString((cid + ":" + csec).getBytes("UTF-8"), Base64.NO_WRAP);
            conn.setRequestProperty("Authorization", "Basic " + basic);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            String body = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(rtok, "UTF-8");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes("UTF-8"));
            }
            if (conn.getResponseCode() == 200) {
                JSONObject o = new JSONObject(readAll(conn.getInputStream()));
                String tok = o.optString("access_token", "");
                int exp = o.optInt("expires_in", 3600);
                if (!tok.isEmpty()) {
                    spotifyToken = tok;
                    spotifyTokenExpiry = System.currentTimeMillis() + Math.max(60, exp - 120) * 1000L;
                    return spotifyToken;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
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

    private String httpGet(String urlStr, Map<String, String> extraHeaders) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(7000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
            conn.setRequestProperty("Accept", "application/json,text/html,application/xml,*/*");
            if (extraHeaders != null) {
                for (Map.Entry<String, String> e : extraHeaders.entrySet()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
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
                conn.setConnectTimeout(5500);
                conn.setReadTimeout(5500);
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
                    if (imgCache.size() > 44) imgCache.clear();
                    imgCache.put(urlStr, bmp);
                }
                final Bitmap ready = bmp;
                main.post(() -> cb.onImage(ready));
            }
        });
    }
}
