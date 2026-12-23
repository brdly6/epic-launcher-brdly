package com.brdly.epiclauncher;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

public final class VolumeRingView extends View {
    private final Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circleBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint1 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint2 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path maskPath = new Path();
    private final RectF maskRect = new RectF();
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

        maskPaint.setStyle(Paint.Style.FILL);
        maskPaint.setColor(0xFF000000);

        circleBgPaint.setStyle(Paint.Style.FILL);
        circleBgPaint.setColor(0xFF090C12);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(9f * density);
        trackPaint.setColor(0x22FFFFFF);

        glowPaint1.setStyle(Paint.Style.STROKE);
        glowPaint1.setStrokeCap(Paint.Cap.ROUND);
        glowPaint1.setStrokeWidth(19f * density);

        glowPaint2.setStyle(Paint.Style.STROKE);
        glowPaint2.setStrokeCap(Paint.Cap.ROUND);
        glowPaint2.setStrokeWidth(13f * density);

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setStrokeWidth(9f * density);

        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        subPaint.setTextSize(10.5f * density);
        subPaint.setLetterSpacing(0.14f);
    }

    public void setVolume(int pct, boolean isMuted) {
        setVolume(pct, isMuted, true);
    }

    public void setVolume(int pct, boolean isMuted, boolean animate) {
        pct = Math.max(0, Math.min(100, pct));
        this.muted = isMuted || pct == 0;
        int targetColor = colorFor(pct, this.muted);

        if (anim != null) anim.cancel();
        if (!animate) {
            displayPct = pct;
            displayColor = targetColor;
            invalidate();
            return;
        }
        float startPct = displayPct;
        int startCol = displayColor;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(95);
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
        float cx = w * 0.48f;
        float cy = h * 0.50f;

        float rad = 32f * density;
        maskPath.reset();
        maskRect.set(0f, 0f, w, h);
        maskPath.addRoundRect(maskRect, new float[]{rad, rad, 0f, 0f, 0f, 0f, rad, rad}, Path.Direction.CW);
        canvas.drawPath(maskPath, maskPaint);

        float outerR = 66f * density;
        canvas.drawCircle(cx, cy, outerR, circleBgPaint);

        float ringR = 54f * density;
        oval.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR);
        canvas.drawArc(oval, 0f, 360f, false, trackPaint);

        float sweep = (muted ? 0f : displayPct) * 3.6f;
        if (sweep > 0.5f) {
            glowPaint1.setColor(Color.argb(54, Color.red(displayColor), Color.green(displayColor), Color.blue(displayColor)));
            glowPaint2.setColor(Color.argb(110, Color.red(displayColor), Color.green(displayColor), Color.blue(displayColor)));
            arcPaint.setColor(displayColor);
            canvas.drawArc(oval, -90f, sweep, false, glowPaint1);
            canvas.drawArc(oval, -90f, sweep, false, glowPaint2);
            canvas.drawArc(oval, -90f, sweep, false, arcPaint);
        }

        String main = muted ? "MUTE" : String.valueOf(Math.round(displayPct));
        textPaint.setTextSize((muted ? 21f : 33f) * density);
        canvas.drawText(main, cx, cy + (textPaint.getTextSize() * 0.28f), textPaint);

        subPaint.setColor(displayColor);
        canvas.drawText(muted ? "SILENCIO" : "VOLUMEN", cx, cy + 28f * density, subPaint);
    }
}
