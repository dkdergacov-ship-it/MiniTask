package com.minitask.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.widget.Button;

/** Кнопка с неподвижной снежной шапкой. */
public class SnowButton extends Button {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cap = new Path();

    public SnowButton(Context context) {
        super(context);
        paint.setColor(0xddeef3ff);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        float d = getResources().getDisplayMetrics().density;
        float r = 20 * d;
        cap.reset();
        cap.moveTo(0, r);
        cap.quadTo(0, 0, r, 0);
        cap.lineTo(w - r, 0);
        cap.quadTo(w, 0, w, r);
        int waves = 7;
        float step = w / (float) waves;
        for (int i = 0; i < waves; i++) {
            float x = w - step * i;
            float depth = (i % 2 == 0 ? 14 : 10) * d;
            cap.quadTo(x - step / 2, depth, x - step, i == waves - 1 ? r : 6 * d);
        }
        cap.close();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawPath(cap, paint);
        super.onDraw(canvas);
    }
}
