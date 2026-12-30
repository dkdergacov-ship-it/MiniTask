package com.minitask.app;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Lang.load(this);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 96, 48, 48);

        float density = getResources().getDisplayMetrics().density;
        Button language = new Button(this);
        language.setText(Lang.en ? "US" : "RU");
        language.setTextColor(0xffffffff);
        android.graphics.drawable.GradientDrawable pill =
                new android.graphics.drawable.GradientDrawable();
        pill.setColor(0xff4b3f72);
        pill.setCornerRadius(20 * density);
        language.setBackground(pill);
        language.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Lang.toggle(MainActivity.this);
                recreate();
            }
        });
        LinearLayout.LayoutParams corner = new LinearLayout.LayoutParams(
                (int) (64 * density), (int) (40 * density));
        corner.gravity = android.view.Gravity.RIGHT;
        layout.addView(language, corner);

        layout.addView(text("MiniTask", 28, 0xffffffff));
        layout.addView(text("BY: Vix1_28", 12, 0xff9d8cd8));
        status = text("", 16, 0xffbbbbcc);
        layout.addView(status);

        add(layout, Lang.t("Разрешить поверх окон", "Allow display over apps"), new View.OnClickListener() {
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23) {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                }
            }
        });

        add(layout, Lang.t("Разрешить касания", "Allow touches"), new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });

        add(layout, Lang.t("Запустить панель", "Start panel"), new View.OnClickListener() {
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(MainActivity.this)) {
                    toast(Lang.t("Сначала разрешите показ поверх окон", "First allow display over other apps"));
                    return;
                }
                Intent intent = new Intent(MainActivity.this, FloatingService.class);
                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(intent);
                } else {
                    startService(intent);
                }
            }
        });

        add(layout, Lang.t("Свернуть", "Minimize"), new View.OnClickListener() {
            public void onClick(View v) {
                moveTaskToBack(true);
            }
        });

        add(layout, Lang.t("Закрыть панель", "Close panel"), new View.OnClickListener() {
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, FloatingService.class));
            }
        });

        add(layout, Lang.t("Выход", "Exit"), new View.OnClickListener() {
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, FloatingService.class));
                finishAndRemoveTask();
            }
        });

        add(layout, Lang.t("ⓘ  Как это работает", "ⓘ  How it works"), new View.OnClickListener() {
            public void onClick(View v) {
                HelpDialog.show(MainActivity.this);
            }
        });

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xff17141f);
        root.addView(new SnowView(this));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(layout);
        root.addView(scroll);
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        FloatingService.listener = new Runnable() {
            public void run() {
                showStatus();
            }
        };
        showStatus();
    }

    @Override
    protected void onPause() {
        FloatingService.listener = null;
        super.onPause();
    }

    private void showStatus() {
        status.setText(FloatingService.running ? Lang.t("● Панель включена", "● Panel is on") : Lang.t("○ Панель выключена", "○ Panel is off"));
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, 0, 0, 16);
        return t;
    }

    private void add(LinearLayout layout, String label, View.OnClickListener action) {
        Button b = new SnowButton(this);
        b.setText(label);
        b.setOnClickListener(action);
        float d = getResources().getDisplayMetrics().density;
        GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {0xff4b3f72, 0xff35456f});
        shape.setCornerRadius(20 * d);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66aab8ff), shape, null));
        b.setStateListAnimator(null);
        b.setTextColor(0xffffffff);
        b.setAllCaps(false);
        b.setTextSize(16);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (60 * d));
        size.setMargins(0, 0, 0, (int) (12 * d));
        layout.addView(b, size);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
