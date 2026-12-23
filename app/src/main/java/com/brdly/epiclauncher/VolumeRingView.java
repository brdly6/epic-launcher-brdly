package com.brdly.epiclauncher;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

public final class VolumeRingView extends View {
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint1 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint2 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final ArgbEvaluator argb = new ArgbEvaluator();
    private final float density;

    private float displayPct = 0f;
    private int displayColor = 0xFF00D4FF;
    private boolean muted = false;
    private ValueAnimator anim;

    public VolumeRingView(Context ctx) {
        this(ctx, null);
    }

    public VolumeRingView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        density = ctx.getResources().getDisplayMetrics().density;

        bgPaint.setStyle(Paint.Style.FILL);
        bgPaint.setColor(0xDC080A10);

        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(1.2f * density);
        borderPaint.setColor(0x28FFFFFF);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(9f * density);
        trackPaint.setColor(0x20FFFFFF);

        glowPaint1.setStyle(Paint.Style.STROKE);
        glowPaint1.setStrokeCap(Paint.Cap.ROUND);
        glowPaint1.setStrokeWidth(18f * density);

        glowPaint2.setStyle(Paint.Style.STROKE);
        glowPaint2.setStrokeCap(Paint.Cap.ROUND);
        glowPaint2.setStrokeWidth(13f * density);

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setStrokeWidth(9f * density);

        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textPaint.setTextSize(34f * density);

        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        subPaint.setTextSize(11f * density);
        subPaint.setLetterSpacing(0.14f);
    }

    public void setVolume(int pct, boolean isMuted) {
        pct = Math.max(0, Math.min(100, pct));
        this.muted = isMuted || pct == 0;
        int targetColor = colorFor(pct, this.muted);

        float startPct = displayPct;
        int startCol = displayColor;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(170);
        anim.setInterpolator(new DecelerateInterpolator());
        final int finalPct = pct;
        anim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            displayPct = startPct + (finalPct - startPct) * f;
            displayColor = (int) argb.evaluate(f, startCol, targetColor);
            invalidate();
        });
        anim.start();
    }

    private int colorFor(int pct, boolean isMuted) {
        if (isMuted || pct <= 0) return 0xFF7A7F8A;
        if (pct <= 35) return 0xFF00D4FF;
        if (pct <= 70) return (int) argb.evaluate((pct - 35f) / 35f, 0xFF00D4FF, 0xFF9D4EDD);
        return (int) argb.evaluate((pct - 70f) / 30f, 0xFFFF7B00, 0xFFFF2442);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float outerR = Math.min(w, h) / 2f - 4f * density;

        canvas.drawCircle(cx, cy, outerR, bgPaint);
        canvas.drawCircle(cx, cy, outerR, borderPaint);

        float pad = 18f * density;
        oval.set(cx - outerR + pad, cy - outerR + pad, cx + outerR - pad, cy + outerR - pad);
        canvas.drawArc(oval, 0f, 360f, false, trackPaint);

        float sweep = (muted ? 0f : displayPct) * 3.6f;
        if (sweep > 0.5f) {
            glowPaint1.setColor(Color.argb(46, Color.red(displayColor), Color.green(displayColor), Color.blue(displayColor)));
            glowPaint2.setColor(Color.argb(96, Color.red(displayColor), Color.green(displayColor), Color.blue(displayColor)));
            arcPaint.setColor(displayColor);
            canvas.drawArc(oval, -90f, sweep, false, glowPaint1);
            canvas.drawArc(oval, -90f, sweep, false, glowPaint2);
            canvas.drawArc(oval, -90f, sweep, false, arcPaint);
        }

        String main = muted ? "MUTE" : String.valueOf(Math.round(displayPct));
        textPaint.setTextSize((muted ? 22f : 34f) * density);
        float textY = cy + (textPaint.getTextSize() * 0.28f);
        canvas.drawText(main, cx, textY, textPaint);

        subPaint.setColor(displayColor);
        canvas.drawText(muted ? "SILENCIO" : "VOLUMEN", cx, cy + 28f * density, subPaint);
    }
}
