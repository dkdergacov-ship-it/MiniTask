package com.minitask.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Лёгкий снегопад: 35 снежинок, около 30 кадров в секунду. */
public class SnowView extends View {

    private static final int COUNT = 35;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] x = new float[COUNT];
    private final float[] y = new float[COUNT];
    private final float[] r = new float[COUNT];

    public SnowView(Context context) {
        super(context);
        paint.setColor(0x88ffffff);
        for (int i = 0; i < COUNT; i++) {
            x[i] = (float) Math.random();
            y[i] = (float) Math.random();
            r[i] = 1f + (float) Math.random() * 2f;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < COUNT; i++) {
            y[i] += r[i] * 0.0012f;
            if (y[i] > 1f) {
                y[i] = 0f;
                x[i] = (float) Math.random();
            }
            canvas.drawCircle(x[i] * getWidth(), y[i] * getHeight(), r[i] * d, paint);
        }
        postInvalidateDelayed(33);
    }
}
