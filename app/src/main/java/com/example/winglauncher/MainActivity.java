package com.example.winglauncher;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {

    private static class App {
        String label;
        Drawable icon;
        ComponentName component;
    }

    private final List<App> allApps = new ArrayList<>();
    private final List<App> shownApps = new ArrayList<>();
    private Set<String> favorites;
    private SharedPreferences prefs;
    private GridView grid;
    private EditText search;
    private AppAdapter adapter;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        favorites = new HashSet<>(prefs.getStringSet("favorites", new HashSet<>()));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0x66000000);
        root.setFitsSystemWindows(true);

        search = new EditText(this);
        search.setHint("アプリを検索");
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0xAAFFFFFF);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { filter(); }
            public void afterTextChanged(Editable s) {}
        });
        root.addView(search, new LinearLayout.LayoutParams(-1, -2));

        grid = new GridView(this);
        grid.setVerticalSpacing(dp(12));
        grid.setPadding(dp(8), dp(8), dp(8), dp(8));
        adapter = new AppAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> launch(shownApps.get(pos), null));
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            showMenu(shownApps.get(pos));
            return true;
        });
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));

        setContentView(root);
        updateColumns(getResources().getConfiguration());
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadApps();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // ホームボタンで検索を消して先頭へ
        search.setText("");
        grid.setSelection(0);
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        updateColumns(config);
    }

    @Override
    public void onBackPressed() {
        // ホーム画面なので閉じない
        search.setText("");
    }

    /** 画面の幅に合わせて列数を変える（縦は約4列、横は7列以上） */
    private void updateColumns(Configuration config) {
        grid.setNumColumns(Math.max(4, config.screenWidthDp / 96));
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        allApps.clear();
        for (ResolveInfo info : pm.queryIntentActivities(main, 0)) {
            if (info.activityInfo.packageName.equals(getPackageName())) continue;
            App app = new App();
            app.label = info.loadLabel(pm).toString();
            app.icon = info.loadIcon(pm);
            app.component = new ComponentName(info.activityInfo.packageName, info.activityInfo.name);
            allApps.add(app);
        }
        Collator collator = Collator.getInstance(Locale.JAPAN);
        allApps.sort((a, b) -> {
            boolean fa = favorites.contains(a.component.flattenToString());
            boolean fb = favorites.contains(b.component.flattenToString());
            if (fa != fb) return fa ? -1 : 1;
            return collator.compare(a.label, b.label);
        });
        filter();
    }

    private void filter() {
        String q = search.getText().toString().toLowerCase(Locale.ROOT);
        shownApps.clear();
        for (App app : allApps) {
            if (app.label.toLowerCase(Locale.ROOT).contains(q)) shownApps.add(app);
        }
        adapter.notifyDataSetChanged();
    }

    private void launch(App app, Bundle options) {
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(app.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(intent, options);
        } catch (Exception e) {
            Toast.makeText(this, "起動できませんでした", Toast.LENGTH_SHORT).show();
        }
    }

    private void launchOnOtherDisplay(App app) {
        DisplayManager dm = getSystemService(DisplayManager.class);
        int current = getWindowManager().getDefaultDisplay().getDisplayId();
        for (Display display : dm.getDisplays()) {
            if (display.getDisplayId() != current) {
                launch(app, ActivityOptions.makeBasic()
                        .setLaunchDisplayId(display.getDisplayId()).toBundle());
                return;
            }
        }
        Toast.makeText(this, "サブ画面が見つかりません", Toast.LENGTH_SHORT).show();
    }

    private void showMenu(App app) {
        String key = app.component.flattenToString();
        String[] items = {
                favorites.contains(key) ? "お気に入りから外す" : "お気に入り（先頭に固定）",
                "サブ画面で開く",
                "アプリ情報",
                "アンインストール",
                "ホームアプリの設定"
        };
        Uri pkg = Uri.parse("package:" + app.component.getPackageName());
        new AlertDialog.Builder(this)
                .setTitle(app.label)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        if (!favorites.remove(key)) favorites.add(key);
                        prefs.edit().putStringSet("favorites", new HashSet<>(favorites)).apply();
                        loadApps();
                    } else if (which == 1) {
                        launchOnOtherDisplay(app);
                    } else if (which == 2) {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
                    } else if (which == 3) {
                        startActivity(new Intent(Intent.ACTION_DELETE, pkg));
                    } else {
                        startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
                    }
                })
                .show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private class AppAdapter extends BaseAdapter {
        public int getCount() { return shownApps.size(); }
        public Object getItem(int pos) { return shownApps.get(pos); }
        public long getItemId(int pos) { return pos; }

        public View getView(int pos, View reuse, ViewGroup parent) {
            LinearLayout cell = (LinearLayout) reuse;
            if (cell == null) {
                cell = new LinearLayout(MainActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);

                ImageView icon = new ImageView(MainActivity.this);
                cell.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));

                TextView label = new TextView(MainActivity.this);
                label.setTextColor(Color.WHITE);
                label.setTextSize(12);
                label.setGravity(Gravity.CENTER);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setShadowLayer(4, 0, 1, Color.BLACK);
                cell.addView(label, new LinearLayout.LayoutParams(-1, -2));
            }
            App app = shownApps.get(pos);
            ((ImageView) cell.getChildAt(0)).setImageDrawable(app.icon);
            ((TextView) cell.getChildAt(1)).setText(app.label);
            return cell;
        }
    }
}
