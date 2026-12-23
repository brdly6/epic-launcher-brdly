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

        // Base negro profundo (no plano gracias a los dos difuminados)
        canvas.drawColor(0xFF040508);

        int r = Color.red(currentColor);
        int g = Color.green(currentColor);
        int b = Color.blue(currentColor);

        // Difuminado principal suave hacia la derecha/arriba
        float rx = w * 0.78f;
        float ry = h * 0.24f;
        float rRadius = Math.max(w, h) * 0.68f;
        glowRightPaint.setShader(new RadialGradient(
                rx, ry, rRadius,
                new int[]{Color.argb(54, r, g, b), Color.argb(18, r, g, b), Color.TRANSPARENT},
                new float[]{0f, 0.48f, 1f},
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0, 0, w, h, glowRightPaint);

        // Contraluz sutil abajo a la izquierda para dar profundidad
        float lx = w * 0.16f;
        float ly = h * 0.88f;
        float lRadius = Math.max(w, h) * 0.55f;
        glowLeftPaint.setShader(new RadialGradient(
                lx, ly, lRadius,
                new int[]{Color.argb(34, r, g, b), Color.argb(14, 30, 48, 86), Color.TRANSPARENT},
                new float[]{0f, 0.52f, 1f},
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0, 0, w, h, glowLeftPaint);
    }
}
