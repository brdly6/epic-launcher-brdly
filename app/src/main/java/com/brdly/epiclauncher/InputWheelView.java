package com.brdly.epiclauncher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import java.util.*;

public final class InputWheelView extends View {
    public static final class InputOption {
        public final String id;
        public final String label;
        public final boolean connected;

        public InputOption(String id, String label, boolean connected) {
            this.id = id;
            this.label = label;
            this.connected = connected;
        }
    }

    private final Paint scrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;

    private List<InputOption> options = Collections.emptyList();
    private int selectedIndex = 0;
    private float animIndex = 0f;
    private ValueAnimator animator;

    public InputWheelView(Context ctx) {
        this(ctx, null);
    }

    public InputWheelView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        density = ctx.getResources().getDisplayMetrics().density;

        scrimPaint.setColor(0xCC000000);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        pointerPaint.setColor(0xFFFFFFFF);
        pointerPaint.setStrokeWidth(3f * density);
        pointerPaint.setStrokeCap(Paint.Cap.ROUND);

        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badgePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badgePaint.setTextSize(11f * density);
        badgePaint.setLetterSpacing(0.14f);
    }

    public void setOptions(List<InputOption> list) {
        this.options = list != null ? list : Collections.emptyList();
        selectedIndex = 0;
        animIndex = 0f;
        invalidate();
    }

    public InputOption getSelected() {
        if (options.isEmpty()) return null;
        return options.get(selectedIndex);
    }

    public void move(int delta) {
        if (options.isEmpty()) return;
        selectedIndex = (selectedIndex + delta + options.size()) % options.size();
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(animIndex, selectedIndex);
        animator.setDuration(240);
        animator.setInterpolator(new OvershootInterpolator(0.75f));
        animator.addUpdateListener(a -> {
            animIndex = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        canvas.drawRect(0, 0, w, h, scrimPaint);

        float cx = -h * 0.14f;
        float cy = h * 0.5f;
        float r = h * 0.44f;

        // Marcas radiales finas de la ruleta
        for (int deg = -72; deg <= 72; deg += 3) {
            double rad = Math.toRadians(deg);
            boolean major = (deg % 15 == 0);
            float distCenter = Math.abs(deg) / 72f;
            int alpha = Math.round((1f - distCenter * 0.72f) * (major ? 165 : 70));
            tickPaint.setColor(Color.argb(alpha, 255, 255, 255));
            tickPaint.setStrokeWidth((major ? 2.2f : 1.2f) * density);
            float inner = r - (major ? 20f : 11f) * density;
            float x1 = cx + (float) Math.cos(rad) * inner;
            float y1 = cy + (float) Math.sin(rad) * inner;
            float x2 = cx + (float) Math.cos(rad) * r;
            float y2 = cy + (float) Math.sin(rad) * r;
            canvas.drawLine(x1, y1, x2, y2, tickPaint);
        }

        // Indicador central brillante
        canvas.drawLine(cx + r - 28f * density, cy, cx + r + 14f * density, cy, pointerPaint);

        // Titulo discreto arriba
        badgePaint.setColor(0x88FFFFFF);
        canvas.drawText("ENTRADAS", 48f * density, 54f * density, badgePaint);

        // Opciones girando sobre el arco
        for (int i = 0; i < options.size(); i++) {
            float offset = i - animIndex;
            float deg = offset * 21f;
            if (Math.abs(deg) > 78f) continue;

            double rad = Math.toRadians(deg);
            float textR = r + 38f * density;
            float x = cx + (float) Math.cos(rad) * textR;
            float y = cy + (float) Math.sin(rad) * textR;
            float abs = Math.abs(offset);
            float alphaF = Math.max(0.15f, 1f - abs * 0.42f);

            InputOption opt = options.get(i);
            boolean active = abs < 0.35f;

            canvas.save();
            canvas.translate(x, y);
            canvas.rotate(deg * 0.55f);

            dotPaint.setColor(opt.connected ? 0xFF2EE59D : 0x55FFFFFF);
            dotPaint.setAlpha(Math.round(alphaF * 255));
            canvas.drawCircle(0f, -4f * density, (active ? 5.5f : 3.5f) * density, dotPaint);

            textPaint.setColor(Color.argb(Math.round(alphaF * 255), 255, 255, 255));
            textPaint.setTextSize((active ? 34f : 22f) * density);
            canvas.drawText(opt.label, 18f * density, 8f * density, textPaint);

            if (active) {
                badgePaint.setColor(opt.connected ? 0xFF2EE59D : 0x99FFFFFF);
                String status = opt.connected ? "CONECTADO  ·  OK PARA CAMBIAR" : "DISPONIBLE  ·  OK PARA CAMBIAR";
                canvas.drawText(status, 18f * density, 30f * density, badgePaint);
            }
            canvas.restore();
        }
    }
}
