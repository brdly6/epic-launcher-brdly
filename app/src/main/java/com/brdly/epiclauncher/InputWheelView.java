package com.brdly.epiclauncher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import java.util.*;

public final class InputWheelView extends View {
    public interface Listener {
        void onSelect(InputHelper.InputOption opt);
        void onDismiss();
    }

    private final Paint scrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint devPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;

    private List<InputHelper.InputOption> options = Collections.emptyList();
    private Listener listener;
    private int selectedIndex = 0;
    private float animIndex = 0f;
    private ValueAnimator animator;

    public InputWheelView(Context ctx) {
        super(ctx);
        density = ctx.getResources().getDisplayMetrics().density;
        setFocusable(true);
        setFocusableInTouchMode(true);

        scrimPaint.setColor(0xF5000000);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        pointerPaint.setColor(0xFFFFFFFF);
        pointerPaint.setStrokeWidth(3f * density);
        pointerPaint.setStrokeCap(Paint.Cap.ROUND);

        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        devPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badgePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badgePaint.setTextSize(11f * density);
        badgePaint.setLetterSpacing(0.14f);
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public void setOptions(List<InputHelper.InputOption> list) {
        this.options = list != null ? list : Collections.emptyList();
        selectedIndex = 0;
        animIndex = 0f;
        invalidate();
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
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_LEFT) {
                move(-1);
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || code == KeyEvent.KEYCODE_TV_INPUT || code == KeyEvent.KEYCODE_TV
                    || event.getScanCode() == 378) {
                move(1);
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                if (listener != null && !options.isEmpty()) listener.onSelect(options.get(selectedIndex));
                return true;
            }
            if (code == KeyEvent.KEYCODE_BACK) {
                if (listener != null) listener.onDismiss();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        canvas.drawRect(0, 0, w, h, scrimPaint);

        float cx = -h * 0.14f;
        float cy = h * 0.5f;
        float r = h * 0.44f;

        for (int deg = -72; deg <= 72; deg += 3) {
            double rad = Math.toRadians(deg);
            boolean major = (deg % 15 == 0);
            float distCenter = Math.abs(deg) / 72f;
            int alpha = Math.round((1f - distCenter * 0.72f) * (major ? 165 : 70));
            tickPaint.setColor(Color.argb(alpha, 255, 255, 255));
            tickPaint.setStrokeWidth((major ? 2.2f : 1.2f) * density);
            float inner = r - (major ? 20f : 11f) * density;
            canvas.drawLine(
                    cx + (float) Math.cos(rad) * inner,
                    cy + (float) Math.sin(rad) * inner,
                    cx + (float) Math.cos(rad) * r,
                    cy + (float) Math.sin(rad) * r,
                    tickPaint
            );
        }

        canvas.drawLine(cx + r - 28f * density, cy, cx + r + 14f * density, cy, pointerPaint);

        badgePaint.setColor(0x88FFFFFF);
        canvas.drawText("ENTRADAS", 48f * density, 54f * density, badgePaint);

        for (int i = 0; i < options.size(); i++) {
            float offset = i - animIndex;
            float deg = offset * 22f;
            if (Math.abs(deg) > 78f) continue;

            double rad = Math.toRadians(deg);
            float textR = r + 40f * density;
            float x = cx + (float) Math.cos(rad) * textR;
            float y = cy + (float) Math.sin(rad) * textR;
            float abs = Math.abs(offset);
            float alphaF = Math.max(0.16f, 1f - abs * 0.42f);

            InputHelper.InputOption opt = options.get(i);
            boolean active = abs < 0.35f;

            canvas.save();
            canvas.translate(x, y);
            canvas.rotate(deg * 0.52f);

            dotPaint.setColor(opt.connected ? 0xFF2EE59D : 0x55FFFFFF);
            dotPaint.setAlpha(Math.round(alphaF * 255));
            canvas.drawCircle(0f, -4f * density, (active ? 5.5f : 3.5f) * density, dotPaint);

            String title = opt.label;
            textPaint.setColor(Color.argb(Math.round(alphaF * 255), 255, 255, 255));
            textPaint.setTextSize((active ? 34f : 22f) * density);
            canvas.drawText(title, 18f * density, 8f * density, textPaint);

            if (!opt.deviceName.isEmpty()) {
                float titleW = textPaint.measureText(title);
                devPaint.setColor(Color.argb(Math.round(alphaF * 255), 56, 189, 248));
                devPaint.setTextSize((active ? 24f : 16f) * density);
                canvas.drawText("  ·  " + opt.deviceName, 18f * density + titleW, 6f * density, devPaint);
            }

            if (active) {
                badgePaint.setColor(opt.connected ? 0xFF2EE59D : 0x88FFFFFF);
                String status = !opt.deviceName.isEmpty()
                        ? "CONECTADO (" + opt.deviceName.toUpperCase(Locale.US) + ")"
                        : (opt.connected ? "SEÑAL DETECTADA" : "SIN SEÑAL");
                canvas.drawText(status, 18f * density, 30f * density, badgePaint);
            }
            canvas.restore();
        }
    }
}
