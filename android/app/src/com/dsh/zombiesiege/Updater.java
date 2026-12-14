package com.dsh.zombiesiege;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 从 GitHub Releases 检查更新、下载 APK，再交给系统安装器。
 * 只用 Android 自带 API，不引入第三方库。
 */
public class Updater {

    public interface Callback { void onChanged(); }

    private static final String API_URL = "https://api.github.com/repos/%s/releases/latest";
    private static final String USER_AGENT = "ZombieSiege-Android";
    private static final String PREF_SKIP = "update_skip";
    private static final String PREF_LAST_CHECK = "update_last_check";
    private static final String PREF_DOWNLOADED = "update_downloaded";
    private static final long CHECK_INTERVAL_MS = 6L * 3600L * 1000L;

    private final Activity act;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private Callback callback;
    private volatile boolean dead;

    private String versionName = "0";

    private volatile boolean checking;
    private volatile boolean downloading;
    private UpdateInfo available;
    private UpdateInfo pendingInstall;
    private AlertDialog progressDialog;
    private ProgressBar progressBar;
    private TextView progressLabel;

    private String status = "检查更新";
    private boolean hasUpdate;

    public static class UpdateInfo {
        public String tag = "";
        public String versionName = "";
        public String notes = "";
        public String apkUrl = "";
        public long size;
    }

    public Updater(Activity act) {
        this.act = act;
        this.prefs = act.getSharedPreferences("zombie_siege", Activity.MODE_PRIVATE);
        loadVersion();
        if (!configured()) status = "未配置更新源";
    }

    public void setCallback(Callback c) { callback = c; }

    private void notifyChanged() {
        Callback cb = callback;
        if (cb != null) cb.onChanged();
    }

    public String statusLabel() { return status; }

    public boolean hasUpdate() { return hasUpdate; }

    public String versionLabel() { return versionName; }

    private void loadVersion() {
        try {
            PackageInfo pi = act.getPackageManager().getPackageInfo(act.getPackageName(), 0);
            versionName = pi.versionName == null ? "0" : pi.versionName;
        } catch (Exception ignored) {
        }
    }

    private boolean configured() {
        String r = UpdateConfig.REPO == null ? "" : UpdateConfig.REPO.trim();
        int slash = r.indexOf('/');
        return slash > 0 && slash < r.length() - 1;
    }

    // ---------- 检查 ----------

    /** 启动时自动检查；成功后 6 小时内不再重复请求 GitHub API。 */
    public void autoCheck() {
        if (!configured() || checking || downloading || dead) return;
        long last = prefs.getLong(PREF_LAST_CHECK, 0L);
        if (System.currentTimeMillis() - last < CHECK_INTERVAL_MS) return;
        check(false);
    }

    public void checkManual() { check(true); }

    /** 画布上的“检查更新”按钮。 */
    public void tap() {
        if (dead || checking || downloading) return;
        if (available != null) {
            if (isApkReady(available)) installApk();
            else showUpdateDialog(available);
            return;
        }
        check(true);
    }

    private void check(final boolean manual) {
        if (!configured()) {
            status = "未配置更新源";
            notifyChanged();
            if (manual) toast("还没配置 GitHub 仓库地址");
            return;
        }
        if (checking || downloading || dead) return;
        checking = true;
        hasUpdate = false;
        status = "检查中…";
        notifyChanged();
        Thread t = new Thread(() -> {
            UpdateInfo info = null;
            String err = null;
            try {
                info = fetchLatest();
            } catch (Exception e) {
                err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final UpdateInfo finfo = info;
            final String ferr = err;
            main.post(() -> {
                if (dead) return;
                checking = false;
                if (ferr != null) {
                    status = "检查失败 · 重试";
                    hasUpdate = false;
                    notifyChanged();
                    if (manual) toast("检查失败：" + ferr);
                    return;
                }
                prefs.edit().putLong(PREF_LAST_CHECK, System.currentTimeMillis()).apply();
                if (VersionUtil.compare(finfo.versionName, versionName) > 0) {
                    available = finfo;
                    hasUpdate = true;
                    status = "发现新版本 v" + finfo.versionName;
                    notifyChanged();
                    String skipped = prefs.getString(PREF_SKIP, "");
                    if (manual || !skipped.equals(finfo.versionName)) showUpdateDialog(finfo);
                } else {
                    available = null;
                    hasUpdate = false;
                    status = "已是最新 v" + versionName;
                    notifyChanged();
                    if (manual) toast("已是最新版本 v" + versionName);
                }
            });
        }, "zombie-update-check");
        t.start();
    }

    private UpdateInfo fetchLatest() throws Exception {
        String repo = UpdateConfig.REPO.trim();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(String.format(API_URL, repo)).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", USER_AGENT);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            int code = c.getResponseCode();
            if (code == 404) throw new IOException("仓库或发行版不存在");
            if (code == 403) throw new IOException("GitHub 限流，稍后再试");
            if (code != 200) throw new IOException("HTTP " + code);
            String body;
            try (InputStream in = c.getInputStream()) {
                body = readAll(in);
            }
            JSONObject root = new JSONObject(body);
            UpdateInfo info = new UpdateInfo();
            info.tag = root.optString("tag_name", "");
            String v = info.tag.trim();
            if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
            info.versionName = v;
            info.notes = root.isNull("body") ? "" : root.optString("body", "");
            JSONArray assets = root.optJSONArray("assets");
            JSONObject pick = null;
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    String name = a.optString("name", "");
                    if (!name.toLowerCase().endsWith(".apk")) continue;
                    if (pick == null || name.equals("zombie-siege.apk")) pick = a;
                }
            }
            if (pick == null) throw new IOException("发行版里没有 APK 附件");
            info.apkUrl = pick.optString("browser_download_url", "");
            info.size = pick.optLong("size", 0);
            return info;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    // ---------- 提示与安装 ----------

    private void showUpdateDialog(final UpdateInfo info) {
        if (dead || act.isFinishing()) return;
        String notes = info.notes == null ? "" : info.notes.trim();
        if (notes.length() > 500) notes = notes.substring(0, 500) + "…";
        String msg = "当前 v" + versionName + " → 新版本 v" + info.versionName
                + (notes.isEmpty() ? "" : "\n\n" + notes);
        new AlertDialog.Builder(act)
                .setTitle("发现新版本")
                .setMessage(msg)
                .setPositiveButton("立即更新", (d, w) -> startInstallFlow(info))
                .setNegativeButton("稍后", (d, w) ->
                        prefs.edit().putString(PREF_SKIP, info.versionName).apply())
                .setCancelable(true)
                .show();
    }

    private boolean needInstallPermission() {
        return Build.VERSION.SDK_INT >= 26 && !act.getPackageManager().canRequestPackageInstalls();
    }

    private void startInstallFlow(final UpdateInfo info) {
        if (dead) return;
        if (needInstallPermission()) {
            pendingInstall = info;
            new AlertDialog.Builder(act)
                    .setTitle("需要安装权限")
                    .setMessage("请在系统设置里允许「僵尸围城」安装未知应用，返回后会自动继续。")
                    .setPositiveButton("去设置", (d, w) -> {
                        try {
                            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + act.getPackageName()));
                            act.startActivity(i);
                        } catch (Exception e) {
                            toast("打不开系统设置，请手动允许「安装未知应用」");
                        }
                    })
                    .setNegativeButton("取消", (d, w) -> pendingInstall = null)
                    .show();
            return;
        }
        if (isApkReady(info)) installApk();
        else download(info);
    }

    private File cachedApk() {
        return new File(act.getCacheDir(), ApkProvider.APK_NAME);
    }

    private boolean isApkReady(UpdateInfo info) {
        if (info == null) return false;
        return cachedApk().exists()
                && info.versionName.equals(prefs.getString(PREF_DOWNLOADED, ""));
    }

    /** 从系统设置页返回后调用：权限给了就继续更新流程。 */
    public void onResume() {
        if (dead) return;
        if (pendingInstall != null && !needInstallPermission()) {
            UpdateInfo info = pendingInstall;
            pendingInstall = null;
            startInstallFlow(info);
        }
    }

    public void destroy() {
        dead = true;
        hideProgressDialog();
    }

    private void download(final UpdateInfo info) {
        if (downloading || dead) return;
        downloading = true;
        hasUpdate = true;
        status = "下载中 0%";
        notifyChanged();
        showProgressDialog();
        Thread t = new Thread(() -> {
            File out = cachedApk();
            File tmp = new File(act.getCacheDir(), ApkProvider.APK_NAME + ".part");
            String err = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(info.apkUrl).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", USER_AGENT);
                c.setRequestProperty("Accept", "application/octet-stream");
                int code = c.getResponseCode();
                if (code != 200) throw new IOException("HTTP " + code);
                long total = c.getContentLength();
                if (total <= 0) total = info.size;
                long done = 0;
                int lastPct = -1;
                long lastPost = 0;
                try (InputStream in = c.getInputStream();
                     FileOutputStream fos = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        fos.write(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            int pct = (int) (done * 100 / total);
                            long now = System.currentTimeMillis();
                            if (pct != lastPct && (pct == 100 || now - lastPost > 80)) {
                                lastPct = pct;
                                lastPost = now;
                                final int fp = pct;
                                main.post(() -> setProgress(fp));
                            }
                        }
                    }
                }
                c.disconnect();
                if (out.exists() && !out.delete()) throw new IOException("无法覆盖旧安装包");
                if (!tmp.renameTo(out)) throw new IOException("写入安装包失败");
                prefs.edit().putString(PREF_DOWNLOADED, info.versionName).apply();
            } catch (Exception e) {
                err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                if (tmp.exists()) tmp.delete();
            }
            final String ferr = err;
            main.post(() -> {
                if (dead) return;
                downloading = false;
                hideProgressDialog();
                if (ferr != null) {
                    status = "下载失败 · 重试";
                    notifyChanged();
                    toast("下载失败：" + ferr);
                } else {
                    status = "下载完成 · 点击安装";
                    notifyChanged();
                    startInstallFlow(info);
                }
            });
        }, "zombie-update-download");
        t.start();
    }

    private void installApk() {
        File f = cachedApk();
        if (!f.exists()) {
            status = "更新包已失效";
            notifyChanged();
            return;
        }
        if (needInstallPermission()) {
            if (available != null) startInstallFlow(available);
            return;
        }
        Uri uri = Uri.parse("content://" + ApkProvider.AUTHORITY + "/" + ApkProvider.APK_NAME);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            act.startActivity(i);
        } catch (Exception e) {
            toast("无法启动安装器：" + e.getMessage());
        }
    }

    private void showProgressDialog() {
        if (progressDialog != null) return;
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * act.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad / 2);
        progressLabel = new TextView(act);
        progressLabel.setText("正在下载新版本…");
        progressBar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = pad / 2;
        box.addView(progressLabel);
        box.addView(progressBar, lp);
        progressDialog = new AlertDialog.Builder(act)
                .setTitle("更新僵尸围城")
                .setView(box)
                .setCancelable(false)
                .create();
        progressDialog.show();
    }

    private void setProgress(int pct) {
        if (progressBar != null) progressBar.setProgress(pct);
        if (progressLabel != null) progressLabel.setText("正在下载新版本 " + pct + "%");
        status = "下载中 " + pct + "%";
        notifyChanged();
    }

    private void hideProgressDialog() {
        if (progressDialog != null) {
            try {
                progressDialog.dismiss();
            } catch (Exception ignored) {
            }
            progressDialog = null;
        }
        progressBar = null;
        progressLabel = null;
    }

    private void toast(String s) {
        if (dead || act.isFinishing()) return;
        Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
    }
}
