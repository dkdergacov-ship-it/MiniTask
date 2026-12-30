package com.minitask.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.res.ColorStateList;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public class FloatingService extends Service {

    static boolean running;
    static Runnable listener;

    private WindowManager wm;
    private LinearLayout bar;
    private WindowManager.LayoutParams params;

    /** Одно касание или свайп. */
    private static class Gesture {
        long delay;
        long duration;
        final ArrayList<float[]> points = new ArrayList<float[]>();
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<Gesture> macro = new ArrayList<Gesture>();
    private View capture;
    private WindowManager.LayoutParams captureParams;
    private Gesture current;
    private long downTime;
    private long lastEnd;
    private long tail = 1000; // пауза после последнего касания до ■
    private boolean playing;
    private boolean loop;
    private int session; // меняется при STOP и отменяет старые задачи
    private Button recButton;
    private Button playButton;
    private Button loopButton;
    private ScrollView list;
    private float rate = 1f; // скорость повтора
    private int left;        // сколько повторов осталось, 0 = без конца
    private static final float[] SPEEDS = {0.5f, 1f, 2f, 4f};
    private static final int[] REPEATS = {0, 2, 5, 10, 50, 100};
    private ObjectAnimator glow;
    private static final long PASS_DELAY = 60; // задержка передачи касания в приложение
    private boolean passing;   // касание ещё передаётся
    private boolean moved;     // панель временно отодвинута
    private LinearLayout buttons;
    private TextView title;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startInForeground();
        if (bar != null) {
            // панель уже есть (или закрывалась): вернуть её на место
            bar.animate().cancel();
            bar.setAlpha(1f);
            return START_STICKY;
        }
        showPanel();
        running = true;
        notifyScreen();

        SharedPreferences state = getSharedPreferences("state", MODE_PRIVATE);
        if (state.getBoolean("alive", false)) {
            log("Прошлый раз MiniTask завершился без предупреждения (сбой или выгрузка системой)");
        }
        if (intent == null) log("Система перезапустила панель");
        state.edit().putBoolean("alive", true).commit();
        if (state.getBoolean("recording", false)) {
            state.edit().putBoolean("recording", false).commit();
            if (!macro.isEmpty() && saveMacro()) log("Незаконченная запись сохранена в список");
        }
        log("Панель запущена");
        return START_STICKY;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Lang.load(this);
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        if (previous instanceof CrashLogger) return;
        Thread.setDefaultUncaughtExceptionHandler(new CrashLogger(previous));
    }

    private class CrashLogger implements Thread.UncaughtExceptionHandler {
        private final Thread.UncaughtExceptionHandler previous;

        CrashLogger(Thread.UncaughtExceptionHandler previous) {
            this.previous = previous;
        }

        public void uncaughtException(Thread thread, Throwable error) {
            try {
                log("СБОЙ: " + Log.getStackTraceString(error));
            } catch (Throwable ignored) {
                // не мешать системе обработать сбой
            }
            if (previous != null) previous.uncaughtException(thread, error);
        }
    }

    /** Журнал в Загрузки/MiniTask-log.txt. */
    private void log(String what) {
        SharedPreferences prefs = getSharedPreferences("state", MODE_PRIVATE);
        String text = prefs.getString("log", "")
                + new SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(new Date())
                + "  " + what + "\n";
        if (text.length() > 6000) text = text.substring(text.length() - 6000);
        prefs.edit().putString("log", text).commit();
        if (Build.VERSION.SDK_INT < 29) return;
        String saved = prefs.getString("uri", "");
        if (saved.length() > 0 && writeTo(Uri.parse(saved), text)) return;
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, "MiniTask-log.txt");
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri != null && writeTo(uri, text)) prefs.edit().putString("uri", uri.toString()).commit();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (bar != null) log("Телефону не хватает памяти, уровень " + level);
    }

    private void startInForeground() {
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    "panel", Lang.t("Панель MiniTask", "MiniTask panel"), NotificationManager.IMPORTANCE_LOW);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                    .createNotificationChannel(channel);
            builder = new Notification.Builder(this, "panel");
        } else {
            builder = new Notification.Builder(this);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class),
                Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        startForeground(1, builder
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("MiniTask")
                .setContentText(Lang.t("Панель включена", "Panel is on"))
                .setContentIntent(open)
                .build());
    }

    private void showPanel() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);

        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(dp(6), dp(4), dp(6), dp(6));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xee262233);
        background.setCornerRadius(dp(20));
        bar.setBackground(background);

        TextView handle = new TextView(this);
        handle.setText("≡  BY: Vix1_28");
        handle.setTextColor(0xffbbbbcc);
        handle.setTextSize(11);
        handle.setGravity(Gravity.CENTER);
        handle.setPadding(0, dp(4), 0, dp(6));
        bar.addView(handle, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        bar.addView(row);
        buttons = row;
        title = handle;

        String[] icons = {"●", "■", "▶", "↻", "⚙", "×"};
        for (final String icon : icons) {
            Button button = new Button(this);
            button.setText(icon);
            button.setTextColor(0xffffffff);
            button.setTextSize(16);
            button.setPadding(0, 0, 0, 0);
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            button.setMinHeight(0);
            button.setMinimumHeight(0);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(0xff4b3f72);
            button.setBackground(circle);
            if (icon.equals("●")) {
                recButton = button;
                button.setTextColor(0xffff6b7a);
            }
            if (icon.equals("▶")) playButton = button;
            if (icon.equals("↻")) loopButton = button;

            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(44), dp(44));
            size.setMargins(dp(3), 0, dp(3), 0);
            row.addView(button, size);

            button.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (icon.equals("×")) {
                        stopAll();
                        closePanel();
                    } else if (icon.equals("●")) {
                        startRecording();
                    } else if (icon.equals("■")) {
                        stopAll();
                    } else if (icon.equals("▶")) {
                        startPlaying();
                    } else if (icon.equals("⚙")) {
                        if (list != null) {
                            hideList();
                        } else {
                            showSettings();
                        }
                    } else {
                        if (playing && loop) {
                            stopAll();
                        } else if (list != null) {
                            hideList();
                        } else {
                            showList();
                        }
                    }
                }
            });
        }

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;

        final SharedPreferences prefs = getSharedPreferences("panel", MODE_PRIVATE);
        params.x = prefs.getInt("x", dp(40));
        params.y = prefs.getInt("y", dp(80));

        handle.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;

            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = params.x;
                        startY = params.y;
                        touchX = e.getRawX();
                        touchY = e.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = startX + (int) (e.getRawX() - touchX);
                        params.y = startY + (int) (e.getRawY() - touchY);
                        wm.updateViewLayout(bar, params);
                        return true;
                    case MotionEvent.ACTION_UP:
                        prefs.edit().putInt("x", params.x).putInt("y", params.y).apply();
                        return true;
                }
                return false;
            }
        });

        loadMacro();
        bar.setAlpha(0f);
        wm.addView(bar, params);
        bar.animate().alpha(1f).setDuration(180);
    }

    private boolean ready() {
        if (Build.VERSION.SDK_INT < 24) {
            toast(Lang.t("Нужен Android 7 или новее", "Android 7 or newer is required"));
            return false;
        }
        if (TouchService.instance == null) {
            toast(Lang.t("Нажмите «Разрешить касания» и включите MiniTask", "Tap “Allow touches” and turn on MiniTask"));
            return false;
        }
        return true;
    }

    private void startRecording() {
        if (!ready() || capture != null) return;
        stopAll();
        macro.clear();
        tail = 1000;
        current = null;
        lastEnd = SystemClock.uptimeMillis();

        capture = new View(this);
        captureParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                params.type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        // ниже 0.8, иначе Android 12+ блокирует касания сквозь слой
        captureParams.alpha = 0.5f;
        capture.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                record(e);
                return true;
            }
        });
        wm.addView(capture, captureParams);
        // панель должна остаться поверх слоя записи
        wm.removeViewImmediate(bar);
        wm.addView(bar, params);

        glow = ObjectAnimator.ofFloat(recButton, "alpha", 1f, 0.35f);
        glow.setDuration(600);
        glow.setRepeatMode(ValueAnimator.REVERSE);
        glow.setRepeatCount(ValueAnimator.INFINITE);
        glow.start();
        getSharedPreferences("state", MODE_PRIVATE).edit().putBoolean("recording", true).commit();
        toast(Lang.t("Запись началась", "Recording started"));
    }

    private void record(MotionEvent e) {
        long now = SystemClock.uptimeMillis();
        float[] point = {Math.max(0, e.getRawX()), Math.max(0, e.getRawY())};
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            current = new Gesture();
            downTime = now;
            current.points.add(point);
        } else if (current != null && e.getAction() == MotionEvent.ACTION_MOVE) {
            current.points.add(point);
        } else if (current != null && e.getAction() == MotionEvent.ACTION_UP) {
            current.points.add(point);
            current.duration = Math.max(1, Math.min(59000, now - downTime));
            // приложение получит касание только после отпускания пальца
            current.delay = Math.max(0, now + PASS_DELAY - lastEnd);
            macro.add(current);
            getSharedPreferences("macro", MODE_PRIVATE).edit().putString("last", toText()).apply();
            passThrough(current);
            current = null;
        }
    }

    /** Передаёт только что записанное касание приложению под слоем. */
    private void passThrough(final Gesture g) {
        final int mine = session;
        passing = true;
        setCaptureTouchable(false);
        handler.postDelayed(new Runnable() {
            public void run() {
                if (mine != session) return;
                Runnable done = new Runnable() {
                    public void run() {
                        if (mine != session) return;
                        lastEnd = SystemClock.uptimeMillis();
                        passing = false;
                        setCaptureTouchable(true);
                    }
                };
                if (!send(g, done, done)) done.run();
            }
        }, PASS_DELAY);
    }

    private void setCaptureTouchable(boolean touchable) {
        if (capture == null) return;
        if (touchable) {
            captureParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        } else {
            captureParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        wm.updateViewLayout(capture, captureParams);
    }

    private boolean send(Gesture g, final Runnable done, final Runnable cancelled) {
        if (Build.VERSION.SDK_INT < 24 || TouchService.instance == null) return false;
        Path path = new Path();
        path.moveTo(g.points.get(0)[0], g.points.get(0)[1]);
        for (int i = 1; i < g.points.size(); i++) {
            float[] a = g.points.get(i - 1);
            float[] b = g.points.get(i);
            if (a[0] != b[0] || a[1] != b[1]) path.lineTo(b[0], b[1]);
        }
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0,
                        Math.max(1, Math.min(59000, (long) (g.duration / rate)))))
                .build();
        return TouchService.instance.dispatchGesture(gesture,
                new AccessibilityService.GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription d) {
                        done.run();
                    }

                    @Override
                    public void onCancelled(GestureDescription d) {
                        cancelled.run();
                    }
                }, null);
    }

    private void startPlaying() {
        if (!ready()) return;
        stopAll();
        if (macro.isEmpty()) {
            toast(Lang.t("Сначала запишите касания кнопкой ●", "Record some touches with ● first"));
            return;
        }
        rate = SPEEDS[setting("speed", 1, SPEEDS.length)];
        playing = true;
        playButton.setTextColor(0xff7ee0a1);
        compact(true);
        play(0, session);
    }

    private void play(final int index, final int mine) {
        final Gesture g = macro.get(index);
        final Runnable done = new Runnable() {
            public void run() {
                if (mine != session) return;
                if (index + 1 < macro.size()) {
                    play(index + 1, mine);
                } else if (loop && (left == 0 || --left > 0)) {
                    handler.postDelayed(new Runnable() {
                        public void run() {
                            if (mine == session) play(0, mine);
                        }
                    }, (long) (tail / rate));
                } else {
                    stopAll();
                }
            }
        };
        final Runnable cancelled = new Runnable() {
            public void run() {
                if (mine != session) return;
                log("Действие " + (index + 1) + " прервано, повтор остановлен");
                stopAll();
                toast(Lang.t("Остановлено: действие ", "Stopped: action ") + (index + 1) + Lang.t(" прервано", " was interrupted"));
            }
        };
        final Runnable touch = new Runnable() {
            public void run() {
                if (mine != session) return;
                if (!send(g, done, cancelled)) {
                    stopAll();
                    toast(Lang.t("Не удалось выполнить касание", "Could not perform the touch"));
                }
            }
        };
        handler.postDelayed(new Runnable() {
            public void run() {
                if (mine != session) return;
                if (dodge(g.points.get(0))) {
                    handler.postDelayed(touch, 100);
                } else {
                    touch.run();
                }
            }
        }, (long) (g.delay / rate));
    }

    /** Отодвигает панель, если следующее касание попало бы в неё. */
    private boolean dodge(float[] point) {
        int[] at = new int[2];
        bar.getLocationOnScreen(at);
        int gap = dp(12);
        boolean hit = point[0] >= at[0] - gap && point[0] <= at[0] + bar.getWidth() + gap
                && point[1] >= at[1] - gap && point[1] <= at[1] + bar.getHeight() + gap;
        if (!hit) return false;
        int height = getResources().getDisplayMetrics().heightPixels;
        params.y = at[1] < height / 2 ? height * 3 / 4 : dp(40);
        moved = true;
        wm.updateViewLayout(bar, params);
        return true;
    }

    /** Во время повтора остаётся только ■. */
    private void compact(boolean small) {
        title.setVisibility(small ? View.GONE : View.VISIBLE);
        for (int i = 0; i < buttons.getChildCount(); i++) {
            Button b = (Button) buttons.getChildAt(i);
            if (i == 1) {
                b.setTextColor(small ? 0xff7ee0a1 : 0xffffffff);
            } else {
                b.setVisibility(small ? View.GONE : View.VISIBLE);
            }
        }
    }

    /** Выпадающий список макросов под панелью. */
    private void showList() {
        if (!ready()) return;
        stopAll();
        if (Build.VERSION.SDK_INT < 29) {
            repeat();
            return;
        }
        ArrayList<String[]> entries = entries();
        if (entries.isEmpty()) {
            toast(Lang.t("Макросов пока нет. Запишите ● и нажмите ■", "No macros yet. Record with ● and press ■"));
            return;
        }
        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        for (final String[] entry : entries) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);

            Button name = item(entry[1], 0xff4b3f72, 0xff35456f);
            name.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    hideList();
                    if (!loadFile(entry[0])) {
                        toast(Lang.t("Файл не найден или повреждён", "File is missing or damaged"));
                        return;
                    }
                    repeat();
                }
            });
            line.addView(name, new LinearLayout.LayoutParams(0, dp(52), 1f));

            final Button delete = item("×", 0xff5c3550, 0xff4b3048);
            delete.setOnClickListener(new View.OnClickListener() {
                private boolean confirm;

                public void onClick(View v) {
                    if (!confirm) {
                        confirm = true;
                        delete.setText("?");
                        toast(Lang.t("Нажмите ещё раз, чтобы удалить", "Tap again to delete"));
                        return;
                    }
                    remove(entry[0]);
                    hideList();
                    showList();
                }
            });
            LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(dp(48), dp(52));
            small.setMargins(dp(6), 0, 0, 0);
            line.addView(delete, small);

            LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            row.setMargins(0, dp(6), 0, 0);
            items.addView(line, row);
        }
        list = new ScrollView(this);
        list.addView(items);
        bar.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                entries.size() > 4 ? dp(240) : LinearLayout.LayoutParams.WRAP_CONTENT));
        list.setAlpha(0f);
        list.animate().alpha(1f).setDuration(150);
    }

    private int setting(String key, int fallback, int size) {
        int i = getSharedPreferences("cfg", MODE_PRIVATE).getInt(key, fallback);
        return i >= 0 && i < size ? i : fallback;
    }

    private String speedLabel() {
        return Lang.t("Скорость: ", "Speed: ") + SPEEDS[setting("speed", 1, SPEEDS.length)] + "×";
    }

    private String repeatLabel() {
        int n = REPEATS[setting("repeats", 0, REPEATS.length)];
        return Lang.t("Повторы ↻: ", "Repeats ↻: ") + (n == 0 ? "∞" : String.valueOf(n));
    }

    private void showSettings() {
        stopAll();
        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        final Button speed = item(speedLabel(), 0xff4b3f72, 0xff35456f);
        final Button repeats = item(repeatLabel(), 0xff4b3f72, 0xff35456f);
        speed.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                next("speed", 1, SPEEDS.length);
                speed.setText(speedLabel());
            }
        });
        repeats.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                next("repeats", 0, REPEATS.length);
                repeats.setText(repeatLabel());
            }
        });
        for (Button b : new Button[] {speed, repeats}) {
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
            size.setMargins(0, dp(6), 0, 0);
            items.addView(b, size);
        }
        list = new ScrollView(this);
        list.addView(items);
        bar.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private void next(String key, int fallback, int size) {
        int i = (setting(key, fallback, size) + 1) % size;
        getSharedPreferences("cfg", MODE_PRIVATE).edit().putInt(key, i).apply();
    }

    private Button item(String label, int from, int to) {
        Button b = new SnowButton(this);
        b.setText(label);
        b.setTextColor(0xffffffff);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setPadding(0, dp(10), 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        GradientDrawable shape = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[] {from, to});
        shape.setCornerRadius(dp(20));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66aab8ff), shape, null));
        b.setStateListAnimator(null);
        return b;
    }

    private void hideList() {
        if (list != null) {
            bar.removeView(list);
            list = null;
        }
    }

    private void repeat() {
        startPlaying();
        if (playing) {
            loop = true;
            left = REPEATS[setting("repeats", 0, REPEATS.length)];
            loopButton.setTextColor(0xff7ee0a1);
            toast((left == 0 ? Lang.t("Бесконечный повтор", "Endless repeat") : Lang.t("Повторов: ", "Repeats: ") + left) + Lang.t(". Стоп: ■", ". Stop: ■"));
        }
    }

    /** Пары {uri, название}, новые сверху. */
    private ArrayList<String[]> entries() {
        SharedPreferences prefs = getSharedPreferences("macro", MODE_PRIVATE);
        String text = prefs.getString("list", "");
        String old = prefs.getString("uri", "");
        if (old.length() > 0 && !prefs.getString("moved", "").equals("yes")) {
            text = text + old + "\t" + Lang.t("Прежняя запись", "Earlier recording") + "\n";
            prefs.edit().putString("list", text).putString("moved", "yes").apply();
        }
        ArrayList<String[]> result = new ArrayList<String[]>();
        for (String line : text.split("\n")) {
            String[] parts = line.split("\t");
            if (parts.length == 2) result.add(parts);
        }
        return result;
    }

    private void remove(String uri) {
        StringBuilder out = new StringBuilder();
        for (String[] entry : entries()) {
            if (!entry[0].equals(uri)) out.append(entry[0]).append('\t').append(entry[1]).append('\n');
        }
        getSharedPreferences("macro", MODE_PRIVATE).edit().putString("list", out.toString()).apply();
        try {
            getContentResolver().delete(Uri.parse(uri), null, null);
        } catch (Exception e) {
            toast(Lang.t("Убрано из списка, файл остался в Загрузках", "Removed from the list; the file is still in Downloads"));
        }
    }

    /** Останавливает запись и повтор. */
    private void stopAll() {
        hideList();
        session++;
        handler.removeCallbacksAndMessages(null);
        rate = 1f; // при записи касания передаются с обычной скоростью
        loop = false;
        loopButton.setTextColor(0xffffffff);
        if (playing) {
            playing = false;
            playButton.setTextColor(0xffffffff);
            compact(false);
        }
        if (moved) {
            moved = false;
            SharedPreferences place = getSharedPreferences("panel", MODE_PRIVATE);
            params.x = place.getInt("x", params.x);
            params.y = place.getInt("y", params.y);
            wm.updateViewLayout(bar, params);
        }
        if (capture != null) {
            wm.removeViewImmediate(capture);
            capture = null;
            current = null;
            getSharedPreferences("state", MODE_PRIVATE).edit().putBoolean("recording", false).commit();
            glow.cancel();
            recButton.setAlpha(1f);
            if (macro.isEmpty()) {
                loadMacro();
                toast(Lang.t("Ничего не записано, старая запись сохранена", "Nothing recorded, the previous recording is kept"));
            } else if (keepTail() && saveMacro()) {
                toast(Lang.t("Действий: ", "Actions: ") + macro.size() + Lang.t(". Сохранено в Загрузки", ". Saved to Downloads"));
            } else {
                toast(Lang.t("Действий: ", "Actions: ") + macro.size() + Lang.t(". Файл в Загрузках не создан", ". File was not created in Downloads"));
            }
        }
        passing = false;
    }

    private boolean keepTail() {
        // если ■ нажат, пока касание ещё передаётся, lastEnd пока старый
        tail = passing ? 500 : Math.max(0, SystemClock.uptimeMillis() - lastEnd);
        return true;
    }

    private boolean saveMacro() {
        String text = toText();
        getSharedPreferences("macro", MODE_PRIVATE).edit().putString("last", text).apply();
        return writeFile(text);
    }

    private String toText() {
        StringBuilder out = new StringBuilder();
        for (Gesture g : macro) {
            out.append(g.delay).append(',').append(g.duration);
            for (float[] p : g.points) out.append(',').append(p[0]).append(',').append(p[1]);
            out.append(';');
        }
        out.append("T,").append(tail).append(';');
        return out.toString();
    }

    /** Новый файл в Загрузках на каждую запись (Android 10+). */
    private boolean writeFile(String text) {
        if (Build.VERSION.SDK_INT < 29) return false;
        Date now = new Date();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, "MiniTask-macro-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now) + ".txt");
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null || !writeTo(uri, text)) return false;
        entries(); // перенести прежнюю запись, если ещё не перенесена
        String label = new SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(now)
                + "  •  " + macro.size() + Lang.t(" д.", " act.");
        SharedPreferences prefs = getSharedPreferences("macro", MODE_PRIVATE);
        prefs.edit().putString("list",
                uri.toString() + "\t" + label + "\n" + prefs.getString("list", "")).apply();
        return true;
    }

    private boolean writeTo(Uri uri, String text) {
        try {
            OutputStream out = getContentResolver().openOutputStream(uri, "wt");
            out.write(text.getBytes("UTF-8"));
            out.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean loadFile(String saved) {
        try {
            InputStream in = getContentResolver().openInputStream(Uri.parse(saved));
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) > 0) bytes.write(buffer, 0, count);
            in.close();
            parse(bytes.toString("UTF-8").trim());
            return !macro.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    private void loadMacro() {
        parse(getSharedPreferences("macro", MODE_PRIVATE).getString("last", ""));
    }

    private void parse(String saved) {
        macro.clear();
        tail = 1000;
        for (String line : saved.split(";")) {
            String[] n = line.split(",");
            if (n.length == 2 && n[0].equals("T")) tail = Long.parseLong(n[1]);
            if (n.length < 4) continue;
            Gesture g = new Gesture();
            g.delay = Long.parseLong(n[0]);
            g.duration = Long.parseLong(n[1]);
            for (int i = 2; i + 1 < n.length; i += 2) {
                g.points.add(new float[] {Float.parseFloat(n[i]), Float.parseFloat(n[i + 1])});
            }
            macro.add(g);
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void closePanel() {
        log("Закрытие кнопкой ×");
        bar.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() {
            public void run() {
                stopSelf();
            }
        });
    }

    // смахнули из недавних: панель закрывают только × и «Выход»
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        log("Приложение убрали из недавних, панель остаётся");
    }

    @Override
    public void onDestroy() {
        if (bar != null) {
            stopAll();
            log("Панель остановлена обычным образом");
        }
        getSharedPreferences("state", MODE_PRIVATE).edit().putBoolean("alive", false).commit();
        if (bar != null) {
            bar.animate().cancel();
            wm.removeViewImmediate(bar);
            bar = null;
        }
        running = false;
        notifyScreen();
        super.onDestroy();
    }

    private void notifyScreen() {
        if (listener != null) listener.run();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
