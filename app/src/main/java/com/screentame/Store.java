package com.screentame;

import android.content.Context;
import android.content.SharedPreferences;
import android.telecom.TelecomManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/** All settings and today's usage, kept in SharedPreferences. */
public final class Store {
    public static final int EXT_SECONDS = 5 * 60;
    public static final int DEFAULT_EXT = 3;

    public static final int NONE = 0;
    public static final int APP = 1;
    public static final int TOTAL = 2;

    public static final String K_TOTAL_LIMIT = "total_limit";
    public static final String K_TOTAL_EXT = "total_ext";
    private static final String TOTAL_ID = "*total*";

    /** After a limit is first created, it can be freely corrected for this long. */
    private static final long GRACE_MS = 10 * 60 * 1000L;

    private Store() {}

    static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences("screentame", Context.MODE_PRIVATE);
    }

    private static String today() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    /** At the start of a new day: clear usage and apply settings that were waiting for tomorrow. */
    public static synchronized void rollover(Context c) {
        SharedPreferences sp = p(c);
        String t = today();
        if (t.equals(sp.getString("day", ""))) return;
        SharedPreferences.Editor e = sp.edit();
        for (Map.Entry<String, ?> en : sp.getAll().entrySet()) {
            String k = en.getKey();
            if (k.startsWith("used:") || k.startsWith("extused:")) {
                e.remove(k);
            } else if (k.startsWith("pending:")) {
                if (en.getValue() instanceof Integer) {
                    e.putInt(k.substring("pending:".length()), (Integer) en.getValue());
                }
                e.remove(k);
            }
        }
        e.putString("day", t).apply();
    }

    // ---- settings ----

    public static int limit(Context c, String pkg) {
        return p(c).getInt("limit:" + pkg, 0);
    }

    public static int maxExt(Context c, String pkg) {
        return p(c).getInt("ext:" + pkg, DEFAULT_EXT);
    }

    public static boolean allowed(Context c, String pkg) {
        SharedPreferences sp = p(c);
        String k = "allow:" + pkg;
        if (sp.contains(k)) return sp.getInt(k, 0) == 1;
        return pkg.equals(dialer(c)); // the phone app is allowed unless you change it
    }

    private static String dialer(Context c) {
        try {
            TelecomManager tm = c.getSystemService(TelecomManager.class);
            return tm == null ? null : tm.getDefaultDialerPackage();
        } catch (Exception e) {
            return null;
        }
    }

    public static int totalLimit(Context c) {
        return p(c).getInt(K_TOTAL_LIMIT, 0);
    }

    public static int totalExt(Context c) {
        return p(c).getInt(K_TOTAL_EXT, DEFAULT_EXT);
    }

    public static boolean hasPending(Context c, String key) {
        return p(c).contains("pending:" + key);
    }

    public static int pending(Context c, String key) {
        return p(c).getInt("pending:" + key, 0);
    }

    public static void clearPending(Context c, String key) {
        p(c).edit().remove("pending:" + key).apply();
    }

    /** Save a setting now, or hold it until tomorrow when defer is true. */
    public static void put(Context c, String key, int value, boolean defer) {
        SharedPreferences.Editor e = p(c).edit();
        if (defer) e.putInt("pending:" + key, value);
        else e.putInt(key, value).remove("pending:" + key);
        e.apply();
    }

    public static void markStart(Context c, String limitKey) {
        p(c).edit().putLong("settime:" + limitKey, System.currentTimeMillis()).apply();
    }

    public static boolean inGrace(Context c, String limitKey) {
        long t = p(c).getLong("settime:" + limitKey, 0);
        long d = System.currentTimeMillis() - t;
        return d >= 0 && d < GRACE_MS;
    }

    // ---- usage ----

    public static int used(Context c, String pkg) {
        return p(c).getInt("used:" + pkg, 0);
    }

    public static void addUsed(Context c, String pkg, int secs) {
        SharedPreferences sp = p(c);
        String k = "used:" + pkg;
        sp.edit().putInt(k, sp.getInt(k, 0) + secs).apply();
    }

    /** Seconds used today across all apps that are not "always allowed". */
    public static int totalUsed(Context c) {
        int sum = 0;
        for (Map.Entry<String, ?> en : p(c).getAll().entrySet()) {
            String k = en.getKey();
            if (k.startsWith("used:") && en.getValue() instanceof Integer) {
                if (!allowed(c, k.substring("used:".length()))) sum += (Integer) en.getValue();
            }
        }
        return sum;
    }

    private static int extUsedId(Context c, String id) {
        return p(c).getInt("extused:" + id, 0);
    }

    public static int extLeft(Context c, String pkg, int reason) {
        int left = reason == TOTAL
                ? totalExt(c) - extUsedId(c, TOTAL_ID)
                : maxExt(c, pkg) - extUsedId(c, pkg);
        return Math.max(0, left);
    }

    public static boolean grantExt(Context c, String pkg, int reason) {
        if (extLeft(c, pkg, reason) <= 0) return false;
        String k = "extused:" + (reason == TOTAL ? TOTAL_ID : pkg);
        SharedPreferences sp = p(c);
        sp.edit().putInt(k, sp.getInt(k, 0) + 1).apply();
        return true;
    }

    /** Is this app blocked right now? extra = seconds counted but not saved yet. */
    public static int status(Context c, String pkg, int extra) {
        if (pkg.equals(c.getPackageName()) || allowed(c, pkg)) return NONE;
        int lim = limit(c, pkg);
        if (lim > 0 && used(c, pkg) + extra >= lim * 60 + extUsedId(c, pkg) * EXT_SECONDS) {
            return APP;
        }
        int tl = totalLimit(c);
        if (tl > 0 && totalUsed(c) + extra >= tl * 60 + extUsedId(c, TOTAL_ID) * EXT_SECONDS) {
            return TOTAL;
        }
        return NONE;
    }

    public static String fmt(int secs) {
        int h = secs / 3600, m = (secs % 3600) / 60;
        return h > 0 ? h + "h " + m + "m" : m + "m";
    }
}
