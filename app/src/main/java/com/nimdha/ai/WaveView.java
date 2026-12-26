package com.nimdha.ai;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

public class WaveView extends View {
    public static final int IDLE = 0, LISTENING = 1, THINKING = 2, SPEAKING = 3;
    private static final int BARS = 41;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int state = IDLE;
    private float level = 0f;
    private float phase = 0f;

    public WaveView(Context c) { super(c); init(); }
    public WaveView(Context c, AttributeSet a) { super(c, a); init(); }
    public WaveView(Context c, AttributeSet a, int s) { super(c, a, s); init(); }

    private void init() {
        paint.setStyle(Paint.Style.FILL);
    }

    public void setState(int s) {
        if (state != s) {
            state = s;
            if (s != IDLE) {
                postInvalidateOnAnimation();
            } else {
                level = 0f;
                invalidate();
            }
        }
    }

    public void setLevel(float l) {
        level = Math.max(0f, Math.min(1f, l));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float slot = w / BARS;
        float barW = slot * 0.55f;
        float mid = h / 2f;
        for (int i = 0; i < BARS; i++) {
            float amp;
            switch (state) {
                case LISTENING:
                    amp = 0.08f + Math.max(0.15f, level) * 0.85f * Math.abs((float) Math.sin(phase + i * 0.5f));
                    break;
                case THINKING:
                    amp = 0.15f + 0.25f * (0.5f + 0.5f * (float) Math.sin(phase * 2f - i * 0.35f));
                    break;
                case SPEAKING:
                    amp = 0.15f + 0.65f * Math.abs((float) Math.sin(phase * 1.5f + i * 0.4f))
                            * Math.abs((float) Math.cos(i * 0.17f + phase));
                    break;
                default:
                    amp = 0.06f;
            }
            float bh = Math.max(4f, amp * h);
            float x = i * slot + (slot - barW) / 2f;
            rect.set(x, mid - bh / 2f, x + barW, mid + bh / 2f);
            paint.setColor(blend(i / (float) (BARS - 1)));
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint);
        }
        if (state != IDLE && isAttachedToWindow()) {
            phase += 0.12f;
            postInvalidateOnAnimation();
        }
    }

    private int blend(float t) {
        int r = (int) (0x22 + (0x9B - 0x22) * t);
        int g = (int) (0xE3 + (0x5C - 0xE3) * t);
        int b = 0xFF;
        return Color.rgb(r, g, b);
    }
}
