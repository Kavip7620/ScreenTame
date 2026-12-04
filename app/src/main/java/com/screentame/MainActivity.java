package com.screentame;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** Home screen: today's total, the daily limit, and a per-app limit list. */
public class MainActivity extends Activity {

    static class AppItem {
        String pkg;
        String label;
        Drawable icon;
    }

    private final ArrayList<AppItem> all = new ArrayList<>();
    private final ArrayList<AppItem> shown = new ArrayList<>();
    private final AppAdapter adapter = new AppAdapter();
    private String filter = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);

        ListView list = findViewById(R.id.list);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, v, pos, id) -> editApp(shown.get(pos)));

        findViewById(R.id.enableBtn).setOnClickListener(
                v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        findViewById(R.id.totalBtn).setOnClickListener(v -> editTotal());

        ((EditText) findViewById(R.id.search)).addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void afterTextChanged(Editable s) {
                filter = s.toString().trim().toLowerCase(Locale.getDefault());
                rebuild();
            }
        });

        loadApps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Store.rollover(this);
        refresh();
    }

    // ---- data ----

    private void loadApps() {
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> found = pm.queryIntentActivities(q, 0);
            ArrayList<AppItem> items = new ArrayList<>();
            HashSet<String> seen = new HashSet<>();
            seen.add(getPackageName());
            for (ResolveInfo ri : found) {
                if (ri.activityInfo == null || !seen.add(ri.activityInfo.packageName)) continue;
                AppItem it = new AppItem();
                it.pkg = ri.activityInfo.packageName;
                it.label = String.valueOf(ri.loadLabel(pm));
                it.icon = ri.loadIcon(pm);
                items.add(it);
            }
            runOnUiThread(() -> {
                all.clear();
                all.addAll(items);
                rebuild();
            });
        }).start();
    }

    private void rebuild() {
        shown.clear();
        for (AppItem it : all) {
            if (filter.isEmpty() || it.label.toLowerCase(Locale.getDefault()).contains(filter)) {
                shown.add(it);
            }
        }
        // Apps with a limit first, then most-used today, then by name.
        shown.sort((a, c) -> {
            boolean la = Store.limit(this, a.pkg) > 0, lc = Store.limit(this, c.pkg) > 0;
            if (la != lc) return la ? -1 : 1;
            int ua = Store.used(this, a.pkg), uc = Store.used(this, c.pkg);
            if (ua != uc) return Integer.compare(uc, ua);
            return a.label.compareToIgnoreCase(c.label);
        });
        adapter.notifyDataSetChanged();
    }

    private void refresh() {
        findViewById(R.id.banner).setVisibility(serviceOn() ? View.GONE : View.VISIBLE);

        int used = Store.totalUsed(this);
        int limit = Store.totalLimit(this) * 60;
        TextView text = findViewById(R.id.totalText);
        TextView sub = findViewById(R.id.totalSub);
        ProgressBar bar = findViewById(R.id.totalBar);
        text.setText(Store.fmt(used) + " today");
        if (limit > 0) {
            String s = "Daily limit " + Store.fmt(limit);
            if (Store.hasPending(this, Store.K_TOTAL_LIMIT)) {
                int pl = Store.pending(this, Store.K_TOTAL_LIMIT);
                s += pl > 0 ? " · " + Store.fmt(pl * 60) + " from tomorrow" : " · removed from tomorrow";
            }
            sub.setText(s);
            bar.setVisibility(View.VISIBLE);
            bar.setProgress(Math.min(100, used * 100 / limit));
        } else {
            sub.setText("No daily limit set");
            bar.setVisibility(View.GONE);
        }
        rebuild();
    }

    private boolean serviceOn() {
        String on = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (on == null) return false;
        ComponentName me = new ComponentName(this, TrackerService.class);
        return on.contains(me.flattenToString()) || on.contains(me.flattenToShortString());
    }

    // ---- editing ----

    private static int num(EditText e) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /** Saves one setting. Returns true if it was held until tomorrow. */
    private boolean change(String key, int oldV, int newV, boolean loosen, String graceKey) {
        if (oldV == newV) {
            Store.clearPending(this, key);
            return false;
        }
        boolean defer = loosen && !Store.inGrace(this, graceKey);
        Store.put(this, key, newV, defer);
        return defer;
    }

    private void done(boolean deferred) {
        Toast.makeText(this,
                deferred ? "Saved. Looser settings start tomorrow." : "Saved",
                Toast.LENGTH_SHORT).show();
        refresh();
    }

    private void editApp(AppItem it) {
        View v = getLayoutInflater().inflate(R.layout.dialog_limit, null);
        EditText hours = v.findViewById(R.id.hours), mins = v.findViewById(R.id.minutes);
        EditText ext = v.findViewById(R.id.ext);
        CheckBox allow = v.findViewById(R.id.allow);

        int lim = Store.limit(this, it.pkg);
        if (lim > 0) {
            hours.setText(String.valueOf(lim / 60));
            mins.setText(String.valueOf(lim % 60));
        }
        ext.setText(String.valueOf(Store.maxExt(this, it.pkg)));
        allow.setChecked(Store.allowed(this, it.pkg));

        new AlertDialog.Builder(this)
                .setTitle(it.label)
                .setView(v)
                .setPositiveButton("Save", (d, w) -> saveApp(it,
                        Math.min(num(hours) * 60 + num(mins), 24 * 60),
                        Math.min(num(ext), 20), allow.isChecked()))
                .setNeutralButton("Remove limit", (d, w) -> saveApp(it, 0,
                        Store.maxExt(this, it.pkg), allow.isChecked()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveApp(AppItem it, int newLim, int newExt, boolean newAllow) {
        String limKey = "limit:" + it.pkg;
        int oldLim = Store.limit(this, it.pkg);
        int oldExt = Store.maxExt(this, it.pkg);
        boolean oldAllow = Store.allowed(this, it.pkg);
        boolean totalOn = Store.totalLimit(this) > 0;

        if (oldLim == 0 && newLim > 0) Store.markStart(this, limKey);

        boolean deferred = change(limKey, oldLim, newLim,
                oldLim > 0 && (newLim == 0 || newLim > oldLim), limKey);
        deferred |= change("ext:" + it.pkg, oldExt, newExt,
                oldLim > 0 && newExt > oldExt, limKey);
        deferred |= change("allow:" + it.pkg, oldAllow ? 1 : 0, newAllow ? 1 : 0,
                newAllow && (oldLim > 0 || totalOn),
                oldLim > 0 ? limKey : Store.K_TOTAL_LIMIT);
        done(deferred);
    }

    private void editTotal() {
        View v = getLayoutInflater().inflate(R.layout.dialog_limit, null);
        EditText hours = v.findViewById(R.id.hours), mins = v.findViewById(R.id.minutes);
        EditText ext = v.findViewById(R.id.ext);
        v.findViewById(R.id.allow).setVisibility(View.GONE);

        int lim = Store.totalLimit(this);
        if (lim > 0) {
            hours.setText(String.valueOf(lim / 60));
            mins.setText(String.valueOf(lim % 60));
        }
        ext.setText(String.valueOf(Store.totalExt(this)));

        new AlertDialog.Builder(this)
                .setTitle("Daily limit for all apps")
                .setView(v)
                .setPositiveButton("Save", (d, w) -> saveTotal(
                        Math.min(num(hours) * 60 + num(mins), 24 * 60), Math.min(num(ext), 20)))
                .setNeutralButton("Remove limit", (d, w) -> saveTotal(0, Store.totalExt(this)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveTotal(int newLim, int newExt) {
        int oldLim = Store.totalLimit(this);
        int oldExt = Store.totalExt(this);
        if (oldLim == 0 && newLim > 0) Store.markStart(this, Store.K_TOTAL_LIMIT);

        boolean deferred = change(Store.K_TOTAL_LIMIT, oldLim, newLim,
                oldLim > 0 && (newLim == 0 || newLim > oldLim), Store.K_TOTAL_LIMIT);
        deferred |= change(Store.K_TOTAL_EXT, oldExt, newExt,
                oldLim > 0 && newExt > oldExt, Store.K_TOTAL_LIMIT);
        done(deferred);
    }

    // ---- list ----

    private String subtitle(AppItem it) {
        int used = Store.used(this, it.pkg);
        int lim = Store.limit(this, it.pkg);
        String s;
        if (Store.allowed(this, it.pkg)) {
            s = "Always allowed · " + Store.fmt(used) + " today";
        } else if (lim > 0) {
            s = Store.fmt(used) + " of " + Store.fmt(lim * 60) + " · "
                    + Store.extLeft(this, it.pkg, Store.APP) + " extensions left";
        } else {
            s = "No limit · " + Store.fmt(used) + " today";
        }
        if (Store.hasPending(this, "limit:" + it.pkg) || Store.hasPending(this, "ext:" + it.pkg)
                || Store.hasPending(this, "allow:" + it.pkg)) {
            s += " · changes tomorrow";
        }
        return s;
    }

    private class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = getLayoutInflater().inflate(R.layout.row_app, parent, false);
            AppItem it = shown.get(i);
            ((ImageView) v.findViewById(R.id.icon)).setImageDrawable(it.icon);
            ((TextView) v.findViewById(R.id.name)).setText(it.label);
            ((TextView) v.findViewById(R.id.sub)).setText(subtitle(it));
            return v;
        }
    }
}
