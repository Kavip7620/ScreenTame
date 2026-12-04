package com.screentame;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

/** Full-screen "Time's up" screen shown over an app whose limit is reached. */
public class BlockActivity extends Activity {
    private String pkg = "";
    private int reason = Store.APP;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_block);
        findViewById(R.id.homeBtn).setOnClickListener(v -> goHome());
        findViewById(R.id.extBtn).setOnClickListener(v -> extend());
        show(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        show(intent);
    }

    private void show(Intent in) {
        String p = in.getStringExtra("pkg");
        pkg = p == null ? "" : p;
        reason = in.getIntExtra("reason", Store.APP);

        PackageManager pm = getPackageManager();
        CharSequence label = pkg;
        try {
            label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            ((ImageView) findViewById(R.id.blockIcon)).setImageDrawable(pm.getApplicationIcon(pkg));
        } catch (PackageManager.NameNotFoundException ignored) {
        }

        String msg = reason == Store.TOTAL
                ? "You've reached your daily phone limit of "
                        + Store.fmt(Store.totalLimit(this) * 60) + "."
                : "You've used your " + Store.fmt(Store.limit(this, pkg) * 60)
                        + " of " + label + " for today.";
        ((TextView) findViewById(R.id.blockMsg)).setText(msg);

        int left = Store.extLeft(this, pkg, reason);
        Button ext = findViewById(R.id.extBtn);
        ext.setEnabled(left > 0);
        ext.setText(left > 0
                ? "5 more minutes (" + left + " left today)"
                : "No extensions left today");
    }

    private void extend() {
        if (!Store.grantExt(this, pkg, reason)) {
            show(getIntent());
            return;
        }
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) startActivity(launch);
        finish();
    }

    private void goHome() {
        startActivity(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    @Override
    public void onBackPressed() {
        goHome();
    }
}
