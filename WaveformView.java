package com.myra.ai;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Awaaz ka scrolling waveform visualizer (mic aur AI dono ke level ke liye). */
public class WaveformView extends View {
    private static final int BARS = 36;

    private final float[] values = new float[BARS];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float latest;
    private long lastTick;
    private ValueAnimator animator;

    public WaveformView(Context c) { super(c); }
    public WaveformView(Context c, AttributeSet a) { super(c, a); }
    public WaveformView(Context c, AttributeSet a, int s) { super(c, a, s); }

    public void setLevel(float l) {
        latest = Math.max(latest, Math.max(0f, Math.min(1f, l)));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        paint.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{0xFF22D3EE, 0xFF8B5CF6, 0xFFEC4899}, null, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(1000);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            long now = SystemClock.uptimeMillis();
            if (now - lastTick < 40) return;
            lastTick = now;
            latest *= 0.85f;
            System.arraycopy(values, 1, values, 0, BARS - 1);
            values[BARS - 1] = latest;
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float slot = w / BARS;
        float barW = slot * 0.6f;
        float minH = h * 0.06f;
        for (int i = 0; i < BARS; i++) {
            float amp = Math.max(minH, values[i] * h);
            float x = i * slot + (slot - barW) / 2f;
            rect.set(x, (h - amp) / 2f, x + barW, (h + amp) / 2f);
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint);
        }
    }
}
