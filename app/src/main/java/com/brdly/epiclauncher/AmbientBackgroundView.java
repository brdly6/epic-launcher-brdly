package com.brdly.epiclauncher;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

public final class AmbientBackgroundView extends View {
    private final Paint glowRightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowLeftPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArgbEvaluator argb = new ArgbEvaluator();
    private int currentColor = 0xFFFF2A2A;
    private ValueAnimator anim;

    public AmbientBackgroundView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
    }

    public void setAccentColor(int targetColor, boolean animate) {
        if (targetColor == currentColor) return;
        if (anim != null) anim.cancel();
        if (!animate) {
            currentColor = targetColor;
            invalidate();
            return;
        }
        int startColor = currentColor;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(420);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            currentColor = (int) argb.evaluate(f, startColor, targetColor);
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        canvas.drawColor(0xFF020305);

        int r = Color.red(currentColor);
        int g = Color.green(currentColor);
        int b = Color.blue(currentColor);

        float rx = w * 0.78f;
        float ry = h * 0.22f;
        float rRadius = Math.max(w, h) * 0.68f;
        glowRightPaint.setShader(new RadialGradient(
                rx, ry, rRadius,
                new int[]{Color.argb(46, r, g, b), Color.argb(16, r, g, b), Color.TRANSPARENT},
                new float[]{0f, 0.46f, 1f},
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0, 0, w, h, glowRightPaint);

        float lx = w * 0.15f;
        float ly = h * 0.88f;
        float lRadius = Math.max(w, h) * 0.54f;
        glowLeftPaint.setShader(new RadialGradient(
                lx, ly, lRadius,
                new int[]{Color.argb(28, r, g, b), Color.argb(10, r, g, b), Color.TRANSPARENT},
                new float[]{0f, 0.50f, 1f},
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0, 0, w, h, glowLeftPaint);
    }
}
