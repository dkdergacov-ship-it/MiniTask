package com.minitask.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Окно «Как это работает» в стиле приложения. */
final class HelpDialog {

    static void show(final Activity activity) {
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(activity, 16), dp(activity, 18), dp(activity, 16), dp(activity, 16));

        title(activity, box, Lang.t("Как это работает", "How it works"));
        card(activity, box, Lang.t("●  Начинает запись.", "●  Starts recording."));
        card(activity, box, Lang.t("■  Останавливает и сохраняет новый макрос в Загрузки. Если идёт повтор, останавливает его.", "■  Stops and saves a new macro to Downloads. Also stops playback."));
        card(activity, box, Lang.t("▶  Воспроизводит последнюю запись один раз.", "▶  Plays the last recording once."));
        card(activity, box, Lang.t("↻  Открывает список макросов и повторяет выбранный. Во время повтора остаётся только ■.", "↻  Opens the macro list and repeats the chosen one. Only ■ stays visible during playback."));
        card(activity, box, Lang.t("⚙  Скорость повтора и число повторов для ↻.", "⚙  Playback speed and number of repeats for ↻."));
        card(activity, box, Lang.t("×  Закрывает панель.", "×  Closes the panel."));

        title(activity, box, Lang.t("Не разрешаются касания?", "Can’t allow touches?"));
        card(activity, box, Lang.t("1. Нажмите «Разрешить касания» и выберите MiniTask. Если появится «Настройки с ограниченным доступом», нажмите ОК.", "1. Tap “Allow touches” and choose MiniTask. If “Restricted setting” appears, tap OK."));
        card(activity, box, Lang.t("2. Нажмите «Настройки приложения», затем ⋮ справа вверху и «Разрешить ограниченные настройки».", "2. Tap “App settings”, then ⋮ at the top right and “Allow restricted settings”."));
        card(activity, box, Lang.t("3. Снова нажмите «Разрешить касания» и включите MiniTask.", "3. Tap “Allow touches” again and turn on MiniTask."));

        button(activity, box, Lang.t("Разрешить касания", "Allow touches"), new View.OnClickListener() {
            public void onClick(View v) {
                activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        button(activity, box, Lang.t("Настройки приложения", "App settings"), new View.OnClickListener() {
            public void onClick(View v) {
                activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + activity.getPackageName())));
            }
        });
        button(activity, box, Lang.t("Понятно", "Got it"), new View.OnClickListener() {
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        ScrollView scroll = new ScrollView(activity);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xff1d192a);
        background.setCornerRadius(dp(activity, 28));
        scroll.setBackground(background);
        scroll.setClipToOutline(true);
        scroll.addView(box);

        dialog.setContentView(scroll);
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(0));
        dialog.show();
        dialog.getWindow().setLayout(
                (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.92f),
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private static void title(Activity a, LinearLayout box, String value) {
        TextView t = new TextView(a);
        t.setText(value);
        t.setTextSize(20);
        t.setTextColor(0xffffffff);
        t.setPadding(dp(a, 4), dp(a, 4), 0, dp(a, 10));
        box.addView(t);
    }

    private static void card(Activity a, LinearLayout box, String value) {
        TextView t = new TextView(a);
        t.setText(value);
        t.setTextSize(14);
        t.setTextColor(0xffd9d5ea);
        t.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0xff2b2540);
        shape.setCornerRadius(dp(a, 16));
        t.setBackground(shape);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        size.setMargins(0, 0, 0, dp(a, 8));
        box.addView(t, size);
    }

    private static void button(Activity a, LinearLayout box, String label, View.OnClickListener action) {
        Button b = new SnowButton(a);
        b.setText(label);
        b.setTextColor(0xffffffff);
        b.setTextSize(15);
        b.setAllCaps(false);
        GradientDrawable shape = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[] {0xff4b3f72, 0xff35456f});
        shape.setCornerRadius(dp(a, 20));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66aab8ff), shape, null));
        b.setStateListAnimator(null);
        b.setOnClickListener(action);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 56));
        size.setMargins(0, dp(a, 6), 0, 0);
        box.addView(b, size);
    }

    private static int dp(Activity a, int value) {
        return Math.round(value * a.getResources().getDisplayMetrics().density);
    }
}
