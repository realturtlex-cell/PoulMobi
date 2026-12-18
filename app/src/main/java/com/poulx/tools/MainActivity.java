package com.poulx.tools;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.*;
import android.widget.Toast;

public class MainActivity extends Activity {
    private ValueCallback<Uri[]> picker;
    private WebView view;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        WebView web = new WebView(this);
        view = web;
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (picker != null) picker.onReceiveValue(null);
                picker = cb;
                try { startActivityForResult(p.createIntent(), 1); }
                catch (Exception e) { picker = null; return false; }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "PoulXNative");
        // Layar penuh sungguhan: sembunyikan bilah status & navigasi, isi area poni/notch
        getWindow().setDecorFitsSystemWindows(false);
        android.view.WindowManager.LayoutParams wp = getWindow().getAttributes();
        wp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(wp);
        // Tanpa ini keyboard layar menutupi isi saat mengetik
        web.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets ime = ins.getInsets(android.view.WindowInsets.Type.ime());
            v.setPadding(0, 0, 0, ime.bottom);
            return ins;
        });
        setContentView(web);
        hideBars();
        web.loadUrl("file:///android_asset/index.html");
    }

    private void hideBars() {
        android.view.WindowInsetsController c = getWindow().getInsetsController();
        if (c == null) return;
        c.hide(android.view.WindowInsets.Type.systemBars());
        c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) hideBars();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 1 && picker != null) {
            picker.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            picker = null;
        }
    }

    private void open(Intent i) {
        runOnUiThread(() -> {
            try { startActivity(i); }
            catch (Exception e) { Toast.makeText(this, "Tidak bisa dibuka di HP ini", Toast.LENGTH_SHORT).show(); }
        });
    }

    private void js(String json) {
        runOnUiThread(() -> view.evaluateJavascript("window.onOpt(" + json + ")", null));
    }

    private long freeMb() {
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
        return mi.availMem / 1048576;
    }

    private long delete(java.io.File f) {
        long n = 0;
        if (f == null || !f.exists()) return 0;
        java.io.File[] kids = f.listFiles();
        if (kids != null) for (java.io.File k : kids) n += delete(k);
        n += f.length();
        f.delete();
        return n;
    }

    class Bridge {
        @JavascriptInterface public String optInfo() {
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
            android.os.StatFs st = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
            Intent b = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int lvl = b == null ? -1 : b.getIntExtra("level", -1) * 100 / Math.max(1, b.getIntExtra("scale", 100));
            double temp = b == null ? -1 : b.getIntExtra("temperature", -10) / 10.0;
            return "{\"ramTotal\":" + mi.totalMem / 1048576 + ",\"ramFree\":" + mi.availMem / 1048576
                    + ",\"stoTotal\":" + st.getTotalBytes() / 1048576 + ",\"stoFree\":" + st.getAvailableBytes() / 1048576
                    + ",\"bat\":" + lvl + ",\"temp\":" + temp + "}";
        }
        @JavascriptInterface public void boost() {
            new Thread(() -> {
                long before = freeMb();
                int count = 0;
                android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
                for (android.content.pm.ApplicationInfo ai : getPackageManager().getInstalledApplications(0)) {
                    if ((ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0) continue;
                    if (ai.packageName.equals(getPackageName())) continue;
                    am.killBackgroundProcesses(ai.packageName);
                    count++;
                }
                try { Thread.sleep(1200); } catch (InterruptedException e) { }
                js("{\"type\":\"boost\",\"count\":" + count + ",\"freed\":" + (freeMb() - before) + "}");
            }).start();
        }
        @JavascriptInterface public void clearCache() {
            new Thread(() -> {
                long n = delete(getCacheDir()) + delete(getCodeCacheDir());
                js("{\"type\":\"cache\",\"mb\":" + Math.round(n / 104857.6) / 10.0 + "}");
            }).start();
        }
        @JavascriptInterface public void openSettings(String which) {
            open(new Intent(which.equals("battery") ? Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
                    : Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        }
        @JavascriptInterface public void rootOptimize(boolean enable) {
            new Thread(() -> {
                String scale = enable ? "0.5" : "1.0";
                String cmd = (enable ? "pm trim-caches 999999999999; " : "")
                        + "settings put global window_animation_scale " + scale
                        + "; settings put global transition_animation_scale " + scale
                        + "; settings put global animator_duration_scale " + scale;
                boolean ok;
                try { ok = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start().waitFor() == 0; }
                catch (Exception e) { ok = false; }
                js("{\"type\":\"root\",\"ok\":" + ok + "}");
            }).start();
        }
        @JavascriptInterface public boolean canOverlay() { return Settings.canDrawOverlays(MainActivity.this); }
        @JavascriptInterface public void overlay(boolean on, int size, int x, int y, int op, boolean lock) {
            runOnUiThread(() -> {
                Intent i = new Intent(MainActivity.this, OverlayService.class);
                if (!on) { stopService(i); return; }
                if (!Settings.canDrawOverlays(MainActivity.this)) {
                    Toast.makeText(MainActivity.this, "Izinkan PoulXTools, lalu nyalakan overlay lagi", Toast.LENGTH_LONG).show();
                    open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    return;
                }
                i.putExtra("size", size).putExtra("x", x).putExtra("y", y).putExtra("op", op).putExtra("lock", lock);
                startForegroundService(i);
            });
        }
        @JavascriptInterface public String overlayPosition() {
            return getSharedPreferences("ov", MODE_PRIVATE).getString("pos", "");
        }
        @JavascriptInterface public void keyboardAccess() { open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
        // Alias yang dipakai oleh antarmuka HTML.
        @JavascriptInterface public void keyboardSettings() { keyboardAccess(); }
        @JavascriptInterface public boolean openNebula() {
            Intent i = getPackageManager().getLaunchIntentForPackage("com.nebulamouse");
            if (i == null) i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/search?q=Nebula%20Mouse%20Pro&c=apps"));
            try { startActivity(i); return true; } catch (Exception e) { return false; }
        }
        @JavascriptInterface public String shizukuStatus() {
            boolean installed;
            try { getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0); installed = true; }
            catch (Exception e) { installed = false; }
            return installed ? "Shizuku terpasang. Jalankan Shizuku dan aktifkan layanan yang diperlukan."
                    : "Shizuku belum terpasang. Instal dari situs resminya terlebih dahulu.";
        }
        @JavascriptInterface public String screenInfo() {
            android.util.DisplayMetrics d = new android.util.DisplayMetrics();
            getWindowManager().getDefaultDisplay().getRealMetrics(d);
            return "{\"w\":" + d.widthPixels + ",\"h\":" + d.heightPixels + ",\"dpi\":" + d.densityDpi
                    + ",\"base\":" + android.util.DisplayMetrics.DENSITY_DEVICE_STABLE
                    + ",\"ppi\":" + Math.round((d.xdpi + d.ydpi) / 2) + "}";
        }
        @JavascriptInterface public void checkRoot() {
            new Thread(() -> {
                boolean ok;
                try { ok = new ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start().waitFor() == 0; }
                catch (Exception e) { ok = false; }
                final boolean result = ok;
                runOnUiThread(() -> view.evaluateJavascript("window.onRootResult(" + result + ")", null));
            }).start();
        }
        @JavascriptInterface public void setSaturation(double value) {
            double v = Math.max(0.0, Math.min(2.0, value));
            new Thread(() -> {
                boolean ok;
                try {
                    ok = new ProcessBuilder("su", "-c", "service call SurfaceFlinger 1022 f " + v)
                            .redirectErrorStream(true).start().waitFor() == 0;
                } catch (Exception e) { ok = false; }
                if (!ok) runOnUiThread(() -> Toast.makeText(MainActivity.this, "Gagal mengubah warna layar", Toast.LENGTH_SHORT).show());
            }).start();
        }
        @JavascriptInterface public void openApp(String pkg) {
            if (!pkg.equals("com.dts.freefireth") && !pkg.equals("com.dts.freefiremax")) return;
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + pkg));
            open(i);
        }
        @JavascriptInterface public void requestShizuku() {
            Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (i == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"));
            open(i);
        }
        @JavascriptInterface public void openWirelessDebugging() {
            open(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        }
    }
}
