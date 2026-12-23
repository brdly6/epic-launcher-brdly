package com.brdly.epiclauncher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.util.*;

public final class RolodexAppView extends FrameLayout {
    public interface OnSelectionListener {
        void onSelected(int index, AppItem item);
    }

    private static final int HALF_WINDOW = 2;
    private static final int SLOT_COUNT = HALF_WINDOW * 2 + 1;

    private final View glowView;
    private final ImageView[] slots = new ImageView[SLOT_COUNT];
    private final int[] slotItemIdx = new int[SLOT_COUNT];
    private final float density;

    private List<AppItem> items = Collections.emptyList();
    private AppRepository repository;
    private OnSelectionListener listener;

    private int selectedIndex = 0;
    private float animPos = 0f;
    private ValueAnimator animator;
    private boolean focusedState = true;

    public RolodexAppView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        density = ctx.getResources().getDisplayMetrics().density;
        setClipChildren(false);
        setClipToPadding(false);

        glowView = new View(ctx);
        int glowSize = dp(310);
        LayoutParams glp = new LayoutParams(glowSize, glowSize, Gravity.CENTER);
        addView(glowView, glp);

        int cardSize = dp(228);
        for (int i = 0; i < SLOT_COUNT; i++) {
            ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setCameraDistance(14000f * density);
            LayoutParams lp = new LayoutParams(cardSize, cardSize, Gravity.CENTER);
            addView(iv, lp);
            slots[i] = iv;
            slotItemIdx[i] = -1;
        }
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    public void setData(List<AppItem> apps, AppRepository repo, OnSelectionListener cb) {
        this.items = apps != null ? apps : Collections.emptyList();
        this.repository = repo;
        this.listener = cb;
        Arrays.fill(slotItemIdx, -1);
        if (selectedIndex >= items.size()) selectedIndex = Math.max(0, items.size() - 1);
        animPos = selectedIndex;
        updateGlow();
        updateTransforms();
        notifySelection();
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public AppItem getSelectedItem() {
        if (items.isEmpty() || selectedIndex < 0 || selectedIndex >= items.size()) return null;
        return items.get(selectedIndex);
    }

    public void setFocusedVisual(boolean focused) {
        this.focusedState = focused;
        glowView.animate().alpha(focused ? 1f : 0.42f).setDuration(180).start();
        updateTransforms();
    }

    public boolean moveUp() {
        if (items.isEmpty() || selectedIndex <= 0) return false;
        selectIndex(selectedIndex - 1, true);
        return true;
    }

    public boolean moveDown() {
        if (items.isEmpty() || selectedIndex >= items.size() - 1) return false;
        selectIndex(selectedIndex + 1, true);
        return true;
    }

    public void selectIndex(int target, boolean animate) {
        if (items.isEmpty()) return;
        target = Math.max(0, Math.min(items.size() - 1, target));
        selectedIndex = target;
        updateGlow();
        notifySelection();

        if (animator != null) animator.cancel();
        if (!animate) {
            animPos = target;
            updateTransforms();
            return;
        }
        animator = ValueAnimator.ofFloat(animPos, target);
        animator.setDuration(230);
        animator.setInterpolator(new DecelerateInterpolator(2.1f));
        animator.addUpdateListener(a -> {
            animPos = (float) a.getAnimatedValue();
            updateTransforms();
        });
        animator.start();
    }

    private void notifySelection() {
        if (listener != null && !items.isEmpty()) {
            listener.onSelected(selectedIndex, items.get(selectedIndex));
        }
    }

    private void updateGlow() {
        if (items.isEmpty()) return;
        int color = items.get(selectedIndex).accentColor;
        int cCenter = Color.argb(88, Color.red(color), Color.green(color), Color.blue(color));
        int cMid = Color.argb(28, Color.red(color), Color.green(color), Color.blue(color));
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{cCenter, cMid, Color.TRANSPARENT}
        );
        gd.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        gd.setGradientRadius(dp(155));
        glowView.setBackground(gd);
    }

    private void updateTransforms() {
        if (items.isEmpty() || repository == null) return;
        int centerIdx = Math.round(animPos);
        float spacing = dp(148);

        for (int s = 0; s < SLOT_COUNT; s++) {
            int idx = centerIdx + (s - HALF_WINDOW);
            ImageView iv = slots[s];
            if (idx < 0 || idx >= items.size()) {
                iv.setVisibility(View.INVISIBLE);
                slotItemIdx[s] = -1;
                continue;
            }
            iv.setVisibility(View.VISIBLE);
            if (slotItemIdx[s] != idx) {
                slotItemIdx[s] = idx;
                Bitmap bmp = repository.getIcon(getContext(), items.get(idx).packageName);
                iv.setImageBitmap(bmp);
            }
            float offset = idx - animPos;
            float abs = Math.abs(offset);

            float focusBoost = (focusedState && abs < 0.5f) ? (1.0f + (0.5f - abs) * 0.12f) : 1.0f;
            float scale = Math.max(0.42f, (1.0f - abs * 0.27f) * focusBoost);
            float alpha = Math.max(0f, 1.0f - abs * 0.45f) * (focusedState ? 1.0f : 0.72f);
            float ty = offset * spacing - offset * abs * (spacing * 0.16f);
            float rotX = -offset * 30f;

            iv.setScaleX(scale);
            iv.setScaleY(scale);
            iv.setAlpha(alpha);
            iv.setTranslationY(ty);
            iv.setRotationX(rotX);
            iv.setTranslationZ((4f - abs) * 10f * density);
        }
    }
}
