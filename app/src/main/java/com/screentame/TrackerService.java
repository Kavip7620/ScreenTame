package com.screentame;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

import java.util.HashSet;
import java.util.Objects;

/**
 * Watches which app is on screen, counts the time it is used,
 * and opens the block screen when a limit is reached.
 */
public class TrackerService extends AccessibilityService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final HashSet<String> launchable = new HashSet<>();

    private PowerManager power;
    private KeyguardManager keyguard;

    private String current;      // tracked app on screen, or null
    private long lastTick;
    private long unsavedMs;      // time counted for `current` but not yet saved
    private long lastBlock;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            onTick();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onServiceConnected() {
        power = getSystemService(PowerManager.class);
        keyguard = getSystemService(KeyguardManager.class);
        lastTick = SystemClock.elapsedRealtime();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence p = e.getPackageName(), cls = e.getClassName();
        if (p == null || cls == null) return;
        String pkg = p.toString();
        // Only a real activity counts as an app switch (not keyboards, dialogs, pop-ups).
        if (!isActivity(pkg, cls.toString())) return;

        String next = pkg.equals(getPackageName()) || pkg.equals(homePackage()) || !isLaunchable(pkg)
                ? null : pkg;
        if (!Objects.equals(next, current)) {
            account();
            flush();
            unsavedMs = 0;
            current = next;
        }
        if (current != null) enforce();
    }

    @Override
    public void onInterrupt() {}

    @Override
    public boolean onUnbind(Intent intent) {
        handler.removeCallbacks(tick);
        account();
        flush();
        current = null;
        return super.onUnbind(intent);
    }

    private boolean screenInUse() {
        return power != null && power.isInteractive()
                && (keyguard == null || !keyguard.isKeyguardLocked());
    }

    private void onTick() {
        Store.rollover(this);
        account();
        if (unsavedMs >= 10_000) flush();
        if (current != null && screenInUse()) enforce();
    }

    /** Add the time since the last tick to the app on screen. */
    private void account() {
        long now = SystemClock.elapsedRealtime();
        long d = now - lastTick;
        lastTick = now;
        if (current == null || d <= 0 || !screenInUse()) return;
        unsavedMs += Math.min(d, 3000); // ignore gaps while the phone was asleep
    }

    private void flush() {
        int secs = (int) (unsavedMs / 1000);
        if (current != null && secs > 0) {
            Store.addUsed(this, current, secs);
            unsavedMs -= secs * 1000L;
        }
    }

    private void enforce() {
        int reason = Store.status(this, current, (int) (unsavedMs / 1000));
        if (reason == Store.NONE) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastBlock < 1500) return;
        lastBlock = now;
        flush();
        Intent i = new Intent(this, BlockActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("pkg", current)
                .putExtra("reason", reason);
        try {
            startActivity(i);
        } catch (Exception ex) {
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
    }

    private boolean isActivity(String pkg, String cls) {
        try {
            getPackageManager().getActivityInfo(new ComponentName(pkg, cls), 0);
            return true;
        } catch (PackageManager.NameNotFoundException ex) {
            return false;
        }
    }

    private boolean isLaunchable(String pkg) {
        if (launchable.contains(pkg)) return true;
        boolean ok = getPackageManager().getLaunchIntentForPackage(pkg) != null;
        if (ok) launchable.add(pkg);
        return ok;
    }

    private String homePackage() {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo ri = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        return ri == null || ri.activityInfo == null ? "" : ri.activityInfo.packageName;
    }
}
