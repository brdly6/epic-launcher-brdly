package com.brdly.epiclauncher;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.InputStream;
import java.net.URL;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RecommendationsLoader {
    public static final class RecItem {
        public final String title;
        public final String posterUri;
        public final String intentUri;

        public RecItem(String title, String posterUri, String intentUri) {
            this.title = title;
            this.posterUri = posterUri;
            this.intentUri = intentUri;
        }
    }

    public interface Callback {
        void onLoaded(String pkg, List<RecItem> items);
    }

    public interface ImageCallback {
        void onImage(Bitmap bmp);
    }

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Bitmap> posterCache = new HashMap<>();

    public void loadForPackage(Context ctx, String pkg, Callback cb) {
        executor.execute(() -> {
            List<RecItem> out = new ArrayList<>();
            try {
                ContentResolver cr = ctx.getContentResolver();
                Uri uri = Uri.parse("content://android.media.tv/preview_program");
                String[] cols = {"title", "poster_art_uri", "intent_uri", "package_name"};
                try (Cursor c = cr.query(uri, cols, "package_name = ?", new String[]{pkg}, "_id DESC")) {
                    if (c != null) {
                        while (c.moveToNext() && out.size() < 6) {
                            String title = c.getString(0);
                            String poster = c.getString(1);
                            String intent = c.getString(2);
                            if (title != null && !title.trim().isEmpty()) {
                                out.add(new RecItem(title.trim(), poster, intent));
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            main.post(() -> cb.onLoaded(pkg, out));
        });
    }

    public void loadPoster(Context ctx, String uriStr, ImageCallback cb) {
        if (uriStr == null || uriStr.isEmpty()) return;
        Bitmap cached = posterCache.get(uriStr);
        if (cached != null) {
            cb.onImage(cached);
            return;
        }
        executor.execute(() -> {
            Bitmap bmp = null;
            try {
                InputStream is;
                if (uriStr.startsWith("http")) {
                    is = new URL(uriStr).openStream();
                } else {
                    is = ctx.getContentResolver().openInputStream(Uri.parse(uriStr));
                }
                if (is != null) {
                    bmp = BitmapFactory.decodeStream(is);
                    is.close();
                }
            } catch (Exception ignored) {
            }
            if (bmp != null) {
                synchronized (posterCache) {
                    if (posterCache.size() > 30) posterCache.clear();
                    posterCache.put(uriStr, bmp);
                }
                final Bitmap ready = bmp;
                main.post(() -> cb.onImage(ready));
            }
        });
    }
}
