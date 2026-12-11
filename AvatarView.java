package com.myra.ai;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.core.graphics.ColorUtils;

/** Animated AI avatar: glowing orb, pulsing rings, blinking eyes aur awaaz ke saath hilta mooh. */
public class AvatarView extends View {
    private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mouthPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private ValueAnimator animator;
    private float phase;
    private float level;
    private float smooth;
    private AIChatManager.State state = AIChatManager.State.IDLE;

    public AvatarView(Context c) { super(c); init(); }
    public AvatarView(Context c, AttributeSet a) { super(c, a); init(); }
    public AvatarView(Context c, AttributeSet a, int s) { super(c, a, s); init(); }

    private void init() {
        float d = getResources().getDisplayMetrics().density;
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(2f * d);
        eyePaint.setColor(Color.WHITE);
        mouthPaint.setStyle(Paint.Style.STROKE);
        mouthPaint.setStrokeCap(Paint.Cap.ROUND);
        mouthPaint.setStrokeWidth(3f * d);
        mouthPaint.setColor(Color.WHITE);
    }

    public void setState(AIChatManager.State s) {
        state = s;
        invalidate();
    }

    public void setLevel(float l) {
        level = Math.max(level, Math.max(0f, Math.min(1f, l)));
    }

    private int colorFor(AIChatManager.State s) {
        switch (s) {
            case WAKE_WAITING: return 0xFF6366F1;
            case CONNECTING: return 0xFFF59E0B;
            case LISTENING: return 0xFF22D3EE;
            case THINKING: return 0xFFEC4899;
            case SPEAKING: return 0xFFA78BFA;
            default: return 0xFF8B5CF6;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(2600);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            smooth += (level - smooth) * 0.25f;
            level *= 0.9f;
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        super.onDetachedFromWindow();
    }

    private static int alpha(int color, int a) {
        return ColorUtils.setAlphaComponent(color, Math.max(0, Math.min(255, a)));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float base = Math.min(w, h) * 0.26f;
        int c = colorFor(state);
        boolean active = state != AIChatManager.State.IDLE;

        float breathe = 1f + 0.035f * (float) Math.sin(phase * 2 * Math.PI) + 0.14f * smooth;
        float r = base * breathe;

        // glow
        glowPaint.setShader(new RadialGradient(cx, cy, r * 2.3f,
                new int[]{alpha(c, 120), alpha(c, 0)}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r * 2.3f, glowPaint);

        // pulsing rings
        if (active) {
            for (int i = 0; i < 3; i++) {
                float p = (phase + i / 3f) % 1f;
                float rr = r * (1.15f + 0.9f * p * (0.5f + smooth));
                ringPaint.setColor(alpha(c, (int) (160 * (1f - p))));
                canvas.drawCircle(cx, cy, rr, ringPaint);
            }
        }

        // orb
        orbPaint.setShader(new RadialGradient(cx - r * 0.35f, cy - r * 0.35f, r * 1.6f,
                new int[]{ColorUtils.blendARGB(c, Color.WHITE, 0.45f), c, ColorUtils.blendARGB(c, Color.BLACK, 0.45f)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r, orbPaint);

        // eyes (blink)
        boolean blink = (System.currentTimeMillis() % 3600) < 140;
        float ex = r * 0.36f;
        float ey = cy - r * 0.12f;
        float er = r * 0.11f;
        if (blink) {
            rect.set(cx - ex - er, ey - er * 0.2f, cx - ex + er, ey + er * 0.2f);
            canvas.drawRoundRect(rect, er * 0.2f, er * 0.2f, eyePaint);
            rect.set(cx + ex - er, ey - er * 0.2f, cx + ex + er, ey + er * 0.2f);
            canvas.drawRoundRect(rect, er * 0.2f, er * 0.2f, eyePaint);
        } else {
            canvas.drawCircle(cx - ex, ey, er, eyePaint);
            canvas.drawCircle(cx + ex, ey, er, eyePaint);
        }

        // mouth
        float mw = r * 0.34f;
        float my = cy + r * 0.28f;
        if (state == AIChatManager.State.SPEAKING) {
            float open = r * (0.05f + 0.26f * smooth);
            rect.set(cx - mw * 0.7f, my - open, cx + mw * 0.7f, my + open);
            eyePaint.setAlpha(230);
            canvas.drawOval(rect, eyePaint);
            eyePaint.setAlpha(255);
        } else {
            rect.set(cx - mw, my - r * 0.18f, cx + mw, my + r * 0.18f);
            canvas.drawArc(rect, 20f, 140f, false, mouthPaint);
        }
    }
}
