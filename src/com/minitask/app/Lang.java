package com.minitask.app;

import android.content.Context;

/** Переключатель языка RU / US. */
final class Lang {

    static boolean en;

    static void load(Context context) {
        en = context.getSharedPreferences("lang", Context.MODE_PRIVATE).getBoolean("en", false);
    }

    static void toggle(Context context) {
        en = !en;
        context.getSharedPreferences("lang", Context.MODE_PRIVATE).edit().putBoolean("en", en).commit();
    }

    static String t(String ru, String english) {
        return en ? english : ru;
    }
}
