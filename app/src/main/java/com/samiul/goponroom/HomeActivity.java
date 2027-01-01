package com.samiul.goponroom;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.messaging.FirebaseMessaging;

/** গোপনরুম home page: entry to rooms + notification switch. */
public class HomeActivity extends Activity {

    private static final int REQ_NOTIFY = 2001;
    private TextView notifyStatus;
    private Button btnNotify;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);
        UpdateChecker.check(this);

        Button btnRooms = findViewById(R.id.btnRooms);
        btnNotify = findViewById(R.id.btnNotify);
        notifyStatus = findViewById(R.id.notifyStatus);

        btnRooms.setOnClickListener(v ->
                startActivity(new Intent(this, ChatActivity.class)));
        btnNotify.setOnClickListener(v -> enableNotifications());

        refreshToken();
        updateStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private boolean notificationsAllowed() {
        if (Build.VERSION.SDK_INT < 33) return true;
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void enableNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !notificationsAllowed()) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
            return;
        }
        refreshToken();
        updateStatus();
        Toast.makeText(this, "🔔 নোটিফিকেশন চালু আছে। রুমে ঢুকলেই এই ফোনটা রুমের সাথে যুক্ত হয়ে যাবে।",
                Toast.LENGTH_LONG).show();
    }

    private void refreshToken() {
        try {
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
                if (task.isSuccessful() && task.getResult() != null) {
                    SharedPreferences prefs = getSharedPreferences("goponroom", MODE_PRIVATE);
                    prefs.edit().putString("fcm_token", task.getResult()).apply();
                }
                updateStatus();
            });
        } catch (Exception ignored) { }
    }

    private void updateStatus() {
        if (notifyStatus == null) return;
        String token = getSharedPreferences("goponroom", MODE_PRIVATE)
                .getString("fcm_token", "");
        if (!notificationsAllowed()) {
            notifyStatus.setText("নোটিফিকেশন এখন বন্ধ আছে। চালু করতে উপরের বাটনে চাপ দাও।");
            btnNotify.setText("🔔  নোটিফিকেশন চালু করো");
        } else if (token == null || token.isEmpty()) {
            notifyStatus.setText("নোটিফিকেশন তৈরি হচ্ছে… একটু অপেক্ষা করো।");
            btnNotify.setText("🔔  নোটিফিকেশন চালু করো");
        } else {
            notifyStatus.setText("✅ নোটিফিকেশন চালু আছে। কেউ মেসেজ পাঠালেই জানান যাবে।");
            btnNotify.setText("🔔  নোটিফিকেশন চালু আছে");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFY) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                refreshToken();
                Toast.makeText(this, "🔔 নোটিফিকেশন চালু হয়েছে!", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "নোটিফিকেশনের অনুমতি দেওয়া হয়নি।", Toast.LENGTH_LONG).show();
            }
            updateStatus();
        }
    }
}
