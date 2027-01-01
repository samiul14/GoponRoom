package com.samiul.goponroom;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient.FileChooserParams;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.messaging.FirebaseMessaging;

import java.util.ArrayList;
import java.util.List;

/**
 * গোপনরুম (GoponRoom) — wrapper for
 * https://samiul14.de5.net/room/
 */
public class ChatActivity extends Activity {

    private static final String HOME_URL = "https://samiul14.de5.net/room/?app=30";
    private static final String HOST = "samiul14.de5.net";
    private static final int REQ_AUDIO = 1001;
    private static final int REQ_NOTIFY = 2001;
    private static final int REQ_FILE = 3001;
    private ValueCallback<Uri[]> filePathCallback;

    private WebView webView;
    private LinearLayout errorBox;
    private PermissionRequest pendingPermission;
    private String[] pendingResources;
    private volatile boolean inChat = false;
    private Ringtone ringtone;
    private AudioFocusRequest focusRequest;
    private boolean speakerOn = true;
    private long lastBackAt = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Android 13+ predictive/gesture back goes through this dispatcher,
        // not onBackPressed, when targeting recent SDKs.
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    this::handleBack);
        }

        Toast.makeText(this, "wsamiul", Toast.LENGTH_SHORT).show();
        UpdateChecker.check(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#F8F7F4"));

        webView = new WebView(this);
        webView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setUserAgentString(s.getUserAgentString() + " GoponRoomApp/2.0");
        webView.clearCache(true);
        webView.addJavascriptInterface(new AppBridge(), "AndroidApp");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (HOST.equals(url.getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, url));
                } catch (Exception ignored) { }
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) errorBox.setVisibility(android.view.View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                errorBox.setVisibility(android.view.View.GONE);
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                // Profile-photo picker from the web page.
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                try {
                    startActivityForResult(
                            Intent.createChooser(intent, "ফাইল বেছে নাও"), REQ_FILE);
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                // Voice/video calls and voice messages need mic (+ camera).
                List<String> wanted = new ArrayList<>();
                List<String> needed = new ArrayList<>();
                for (String r : request.getResources()) {
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) {
                        wanted.add(r);
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                                != PackageManager.PERMISSION_GRANTED) {
                            needed.add(Manifest.permission.RECORD_AUDIO);
                        }
                    }
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) {
                        wanted.add(r);
                        if (checkSelfPermission(Manifest.permission.CAMERA)
                                != PackageManager.PERMISSION_GRANTED) {
                            needed.add(Manifest.permission.CAMERA);
                        }
                    }
                }
                if (wanted.isEmpty()) {
                    request.deny();
                    return;
                }
                if (needed.isEmpty()) {
                    request.grant(wanted.toArray(new String[0]));
                } else {
                    pendingPermission = request;
                    pendingResources = wanted.toArray(new String[0]);
                    requestPermissions(needed.toArray(new String[0]), REQ_AUDIO);
                }
            }
        });

        // Offline / load-error box with retry.
        errorBox = new LinearLayout(this);
        errorBox.setOrientation(LinearLayout.VERTICAL);
        errorBox.setGravity(Gravity.CENTER);
        errorBox.setBackgroundColor(Color.parseColor("#F8F7F4"));
        errorBox.setVisibility(android.view.View.GONE);
        TextView msg = new TextView(this);
        msg.setText("🔒\nইন্টারনেট সংযোগ পাওয়া যাচ্ছে না।\nসংযোগ ঠিক করে আবার চেষ্টা করো।");
        msg.setTextSize(17);
        msg.setGravity(Gravity.CENTER);
        msg.setTextColor(Color.parseColor("#202020"));
        Button retry = new Button(this);
        retry.setText("আবার চেষ্টা করো");
        retry.setOnClickListener(v -> {
            errorBox.setVisibility(android.view.View.GONE);
            webView.reload();
        });
        errorBox.addView(msg);
        errorBox.addView(retry);
        errorBox.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(webView);
        root.addView(errorBox);
        setContentView(root);

        String url = urlFromIntent(getIntent());
        webView.loadUrl(url != null ? url : HOME_URL);
    }

    private String urlFromIntent(Intent intent) {
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction())
                && intent.getData() != null && HOST.equals(intent.getData().getHost())) {
            return intent.getData().toString();
        }
        return null;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String url = urlFromIntent(intent);
        if (url != null && webView != null) webView.loadUrl(url);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO && pendingPermission != null) {
            boolean granted = grantResults.length > 0;
            for (int r : grantResults) {
                if (r != PackageManager.PERMISSION_GRANTED) granted = false;
            }
            if (granted && pendingResources != null) {
                pendingPermission.grant(pendingResources);
            } else {
                pendingPermission.deny();
                Toast.makeText(this, "মাইক/ক্যামেরার অনুমতি ছাড়া কল বা ভয়েস যাবে না।",
                        Toast.LENGTH_LONG).show();
            }
            pendingPermission = null;
            pendingResources = null;
        }
        if (requestCode == REQ_NOTIFY) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                fetchTokenAndNotifyPage();
            } else {
                Toast.makeText(this, "নোটিফিকেশনের অনুমতি দেওয়া হয়নি।",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private boolean notificationsAllowed() {
        if (Build.VERSION.SDK_INT < 33) return true;
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void fetchTokenAndNotifyPage() {
        try {
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
                if (task.isSuccessful() && task.getResult() != null) {
                    String token = task.getResult();
                    getSharedPreferences("goponroom", MODE_PRIVATE)
                            .edit().putString("fcm_token", token).apply();
                    if (webView != null) {
                        webView.evaluateJavascript(
                                "window.onFcmToken && window.onFcmToken("
                                        + org.json.JSONObject.quote(token) + ")", null);
                    }
                }
            });
        } catch (Exception ignored) { }
    }

    private void stopRingtoneInternal() {
        try { if (ringtone != null && ringtone.isPlaying()) ringtone.stop(); }
        catch (Exception ignored) { }
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.cancel();
        } catch (Exception ignored) { }
    }

    private void applyCallAudio(boolean on) {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            if (on) {
                speakerOn = true;
                am.setMode(AudioManager.MODE_IN_COMMUNICATION);
                am.setSpeakerphoneOn(true);
                if (Build.VERSION.SDK_INT >= 26) {
                    if (focusRequest == null) {
                        focusRequest = new AudioFocusRequest.Builder(
                                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                                .setAudioAttributes(new AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                        .build())
                                .build();
                    }
                    am.requestAudioFocus(focusRequest);
                } else {
                    am.requestAudioFocus(null, AudioManager.STREAM_VOICE_CALL,
                            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
                }
            } else {
                am.setSpeakerphoneOn(false);
                am.setMode(AudioManager.MODE_NORMAL);
                if (Build.VERSION.SDK_INT >= 26 && focusRequest != null) {
                    am.abandonAudioFocusRequest(focusRequest);
                } else {
                    am.abandonAudioFocus(null);
                }
            }
        } catch (Exception ignored) { }
    }

    /** Bridge used by the web page: window.AndroidApp */
    public class AppBridge {
        @JavascriptInterface
        public boolean isGoponRoomApp() { return true; }

        @JavascriptInterface
        public void setInChat(boolean value) { inChat = value; }

        /** Call audio routing: speaker on during calls, normal after. */
        @JavascriptInterface
        public void setCallAudio(final boolean on) {
            runOnUiThread(() -> applyCallAudio(on));
        }

        @JavascriptInterface
        public void startCallService(final String peerName) {
            runOnUiThread(() -> {
                applyCallAudio(true);
                CallService.start(ChatActivity.this, peerName);
                CallService.setProximity(!speakerOn);
            });
        }

        @JavascriptInterface
        public void stopCallService() {
            runOnUiThread(() -> {
                stopRingtoneInternal();
                CallService.setProximity(false);
                CallService.stop(ChatActivity.this);
                applyCallAudio(false);
            });
        }

        /** WhatsApp-style speaker toggle: true = loudspeaker, false = earpiece. */
        @JavascriptInterface
        public void setSpeaker(final boolean on) {
            runOnUiThread(() -> {
                speakerOn = on;
                try {
                    AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                    if (am != null) {
                        am.setMode(AudioManager.MODE_IN_COMMUNICATION);
                        am.setSpeakerphoneOn(on);
                    }
                } catch (Exception ignored) { }
                CallService.setProximity(!on);
            });
        }

        @JavascriptInterface
        public void startRingtone() {
            runOnUiThread(() -> {
                try {
                    if (ringtone == null) {
                        android.net.Uri uri = RingtoneManager.getDefaultUri(
                                RingtoneManager.TYPE_RINGTONE);
                        if (uri != null) ringtone = RingtoneManager.getRingtone(
                                ChatActivity.this, uri);
                    }
                    if (ringtone != null && !ringtone.isPlaying()) {
                        if (Build.VERSION.SDK_INT >= 28) ringtone.setLooping(true);
                        ringtone.play();
                    }
                } catch (Exception ignored) { }
                try {
                    Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                    if (v != null) {
                        long[] pattern = {0, 600, 400, 600, 1000};
                        if (Build.VERSION.SDK_INT >= 26) {
                            v.vibrate(VibrationEffect.createWaveform(pattern, 0));
                        } else {
                            v.vibrate(pattern, 0);
                        }
                    }
                } catch (Exception ignored) { }
            });
        }

        @JavascriptInterface
        public void stopRingtone() {
            runOnUiThread(() -> stopRingtoneInternal());
        }

        @JavascriptInterface
        public void setIdentity(String uid) {
            getSharedPreferences("goponroom", MODE_PRIVATE)
                    .edit().putString("uid", uid == null ? "" : uid).apply();
        }

        @JavascriptInterface
        public String getFcmToken() {
            String token = getSharedPreferences("goponroom", MODE_PRIVATE)
                    .getString("fcm_token", "");
            if (token == null || token.isEmpty()) fetchTokenAndNotifyPage();
            return token == null ? "" : token;
        }

        @JavascriptInterface
        public boolean notificationsEnabled() {
            return notificationsAllowed()
                    && !getFcmToken().isEmpty();
        }

        @JavascriptInterface
        public void requestNotifications() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33 && !notificationsAllowed()) {
                    requestPermissions(
                            new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
                } else {
                    fetchTokenAndNotifyPage();
                }
            });
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE && filePathCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                result = new Uri[]{data.getData()};
            }
            filePathCallback.onReceiveValue(result);
            filePathCallback = null;
        }
    }

    @Override
    public void onBackPressed() { handleBack(); }

    private void handleBack() {
        if (webView == null) { finishAffinity(); return; }
        // Ask the page itself; it knows whether a chat is open.
        webView.evaluateJavascript(
                "(window.__goponroomBack && window.__goponroomBack()) ? 'handled' : 'exit'",
                value -> {
                    if (value != null && value.contains("handled")) return;
                    long now = System.currentTimeMillis();
                    if (now - lastBackAt < 2000) finishAffinity();
                    else {
                        lastBackAt = now;
                        Toast.makeText(this, "বের হতে আবার ব্যাক চাপো",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    @Override
    protected void onDestroy() {
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}
