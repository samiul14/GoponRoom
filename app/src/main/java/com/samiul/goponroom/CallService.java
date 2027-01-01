package com.samiul.goponroom;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/** Foreground service that keeps a GoponRoom call alive like WhatsApp:
 *  ongoing "call in progress" notification + proximity screen-off in
 *  earpiece mode. Started/stopped from the web page via ChatActivity. */
public class CallService extends Service {

    public static final String EXTRA_PEER = "peer";
    private static final String CHANNEL_ID = "goponroom_call";
    private static final int NOTIF_ID = 4201;

    private static CallService instance;
    private PowerManager.WakeLock proximityLock;
    private boolean proximityWanted = false;

    public static void start(Context ctx, String peerName) {
        try {
            Intent i = new Intent(ctx, CallService.class);
            i.putExtra(EXTRA_PEER, peerName == null ? "" : peerName);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Exception ignored) { }
    }

    public static void stop(Context ctx) {
        try { ctx.stopService(new Intent(ctx, CallService.class)); }
        catch (Exception ignored) { }
    }

    /** Earpiece mode: screen off near the ear. Speaker mode: never. */
    public static void setProximity(boolean earpiece) {
        CallService s = instance;
        if (s != null) s.applyProximity(earpiece);
    }

    private void applyProximity(boolean earpiece) {
        proximityWanted = earpiece;
        try {
            if (earpiece) {
                if (proximityLock == null) {
                    PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                    if (pm == null || !pm.isWakeLockLevelSupported(
                            PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return;
                    proximityLock = pm.newWakeLock(
                            PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "goponroom:call");
                    proximityLock.setReferenceCounted(false);
                }
                if (!proximityLock.isHeld()) proximityLock.acquire();
            } else if (proximityLock != null && proximityLock.isHeld()) {
                proximityLock.release();
            }
        } catch (Exception ignored) { }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        instance = this;
        String peer = intent != null ? intent.getStringExtra(EXTRA_PEER) : "";
        Notification notif = buildNotification(peer);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(NOTIF_ID, notif);
            }
        } catch (Exception e) {
            try { startForeground(NOTIF_ID, notif); } catch (Exception ignored) { }
        }
        if (proximityWanted) applyProximity(true);
        return START_STICKY;
    }

    private Notification buildNotification(String peer) {
        NotificationManager nm = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null
                && nm.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                    "গোপনরুম কল", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("কল চলাকালে দেখায়");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, ChatActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, piFlags);
        String text = (peer != null && !peer.isEmpty())
                ? peer + "-এর সঙ্গে কল চলছে" : "কল চলছে";
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return b.setContentTitle("📞 গোপনরুম কল চলছে")
                .setContentText(text)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setOngoing(true)
                .setContentIntent(pi)
                .build();
    }

    @Override
    public void onDestroy() {
        try {
            if (proximityLock != null && proximityLock.isHeld()) proximityLock.release();
        } catch (Exception ignored) { }
        proximityLock = null;
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
