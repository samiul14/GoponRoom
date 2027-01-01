package com.samiul.goponroom;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * অটো-আপডেট: সার্ভারের app-version.json দেখে নতুন version থাকলে
 * বাংলায় dialog দেখায়, APK download করে install intent চালায়।
 * ফলে Samiul-কে বারবার সবার কাছে APK পাঠাতে হয় না।
 */
public final class UpdateChecker {

    private static final String VERSION_URL =
            "https://samiul14.de5.net/room/app-version.json";
    private static boolean checked = false;

    private UpdateChecker() { }

    /** Call from HomeActivity/ChatActivity onCreate. Runs once per process. */
    public static synchronized void check(final Activity activity) {
        if (checked) return;
        checked = true;
        new Thread(() -> {
            try {
                JSONObject info = fetchJson(VERSION_URL + "?t=" + System.currentTimeMillis());
                if (info == null) return;
                int remoteCode = info.optInt("versionCode", 0);
                String remoteName = info.optString("versionName", "");
                String apkUrl = info.optString("apkUrl", "");
                String notes = info.optString("notes", "");
                if (remoteCode <= currentVersionCode(activity) || apkUrl.isEmpty()) return;
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    String msg = notes.isEmpty()
                            ? "নতুন version এসেছে। আপডেট করলে নতুন সুবিধা পাবে।"
                            : notes;
                    new AlertDialog.Builder(activity)
                            .setTitle("নতুন আপডেট আছে (v" + remoteName + ")")
                            .setMessage(msg)
                            .setPositiveButton("এখন আপডেট করো",
                                    (d, w) -> downloadAndInstall(activity, apkUrl))
                            .setNegativeButton("পরে", null)
                            .show();
                });
            } catch (Exception ignored) {
                // No network / server down: stay silent, check again next launch.
            }
        }).start();
    }

    private static int currentVersionCode(Activity activity) {
        try {
            PackageInfo pi = activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= 28) return (int) pi.getLongVersionCode();
            return pi.versionCode;
        } catch (Exception e) {
            return Integer.MAX_VALUE; // never prompt if we cannot tell
        }
    }

    private static JSONObject fetchJson(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        conn.setUseCaches(false);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            return new JSONObject(sb.toString());
        } finally {
            conn.disconnect();
        }
    }

    private static void downloadAndInstall(final Activity activity, final String apkUrl) {
        final ProgressDialog progress = new ProgressDialog(activity);
        progress.setMessage("আপডেট ডাউনলোড হচ্ছে…");
        progress.setCancelable(false);
        progress.show();
        new Thread(() -> {
            try {
                File apk = new File(activity.getCacheDir(), "GoponRoom-update.apk");
                HttpURLConnection conn =
                        (HttpURLConnection) new URL(apkUrl).openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(60000);
                conn.setUseCaches(false);
                try (InputStream in = conn.getInputStream();
                     FileOutputStream out = new FileOutputStream(apk)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                } finally {
                    conn.disconnect();
                }
                Uri uri = FileProvider.getUriForFile(activity,
                        activity.getPackageName() + ".fileprovider", apk);
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(uri, "application/vnd.android.package-archive");
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    try {
                        activity.startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(activity,
                                "ইনস্টল শুরু করা যায়নি। আবার চেষ্টা করো।",
                                Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    progress.dismiss();
                    Toast.makeText(activity,
                            "ডাউনলোড হয়নি। ইন্টারনেট দেখে আবার চেষ্টা করো।",
                            Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }
}
