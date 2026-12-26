package com.nimdha.ai;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Futuristic JARVIS-style concentric HUD core with radial audio spectrum. */
public class HudCoreView extends View {
    public static final int IDLE = 0, LISTENING = 1, THINKING = 2, SPEAKING = 3;

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    private int state = IDLE;
    private float level = 0f;
    private float angle = 0f;
    private float phase = 0f;

    public HudCoreView(Context c) { super(c); init(); }
    public HudCoreView(Context c, AttributeSet a) { super(c, a); init(); }
    public HudCoreView(Context c, AttributeSet a, int s) { super(c, a, s); init(); }

    private void init() {
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setState(int s) {
        if (state != s) {
            state = s;
            if (s == IDLE) level = 0f;
            postInvalidateOnAnimation();
        }
    }

    public void setLevel(float l) {
        level = Math.max(0f, Math.min(1f, l));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = w / 2f;
        float cy = h / 2f;
        float rOuter = Math.min(w, h) * 0.44f;
        float rMid = rOuter * 0.84f;
        float rInner = rOuter * 0.68f;

        // 1. Outer segmented rotating cyan ring
        ringPaint.setColor(state == THINKING ? Color.parseColor("#A855F7") : Color.parseColor("#00F0FF"));
        ringPaint.setStrokeWidth(4.5f);
        oval.set(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter);
        for (int i = 0; i < 4; i++) {
            canvas.drawArc(oval, angle + i * 90f, 58f, false, ringPaint);
        }

        // 2. Middle counter-rotating dashed arc ring
        ringPaint.setColor(Color.parseColor("#88A855F7"));
        ringPaint.setStrokeWidth(3f);
        oval.set(cx - rMid, cy - rMid, cx + rMid, cy + rMid);
        for (int i = 0; i < 6; i++) {
            canvas.drawArc(oval, -angle * 1.4f + i * 60f, 34f, false, ringPaint);
        }

        // 3. Inner subtle glow ring
        ringPaint.setColor(state == IDLE ? Color.parseColor("#3300F0FF") : Color.parseColor("#9900F0FF"));
        ringPaint.setStrokeWidth(2f);
        canvas.drawCircle(cx, cy, rInner, ringPaint);

        // 4. Radial HUD audio ticks
        int ticks = 48;
        tickPaint.setStrokeWidth(3f);
        for (int i = 0; i < ticks; i++) {
            double rad = Math.toRadians(i * (360.0 / ticks));
            float amp;
            switch (state) {
                case LISTENING:
                    amp = 0.2f + Math.max(0.2f, level) * 0.8f * Math.abs((float) Math.sin(phase + i * 0.45f));
                    tickPaint.setColor(Color.parseColor("#00F0FF"));
                    break;
                case THINKING:
                    amp = 0.25f + 0.55f * (0.5f + 0.5f * (float) Math.sin(phase * 2.2f - i * 0.3f));
                    tickPaint.setColor(Color.parseColor("#A855F7"));
                    break;
                case SPEAKING:
                    amp = 0.2f + 0.75f * Math.abs((float) Math.sin(phase * 1.6f + i * 0.35f))
                            * Math.abs((float) Math.cos(i * 0.2f + phase));
                    tickPaint.setColor(Color.parseColor("#10B981"));
                    break;
                default:
                    amp = 0.12f;
                    tickPaint.setColor(Color.parseColor("#4400F0FF"));
            }
            float len = 4f + amp * (rOuter - rMid) * 1.3f;
            float rStart = rMid - 3f;
            float rEnd = rStart + len;
            float x1 = cx + (float) Math.cos(rad) * rStart;
            float y1 = cy + (float) Math.sin(rad) * rStart;
            float x2 = cx + (float) Math.cos(rad) * rEnd;
            float y2 = cy + (float) Math.sin(rad) * rEnd;
            canvas.drawLine(x1, y1, x2, y2, tickPaint);
        }

        if (isAttachedToWindow()) {
            float speed = (state == IDLE) ? 0.35f : (state == THINKING ? 2.4f : 1.4f);
            angle = (angle + speed) % 360f;
            phase += 0.14f;
            if (state != IDLE) {
                postInvalidateOnAnimation();
            } else {
                postInvalidateDelayed(60);
            }
        }
    }
}
