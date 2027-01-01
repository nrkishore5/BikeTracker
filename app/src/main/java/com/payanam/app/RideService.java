package com.payanam.app;
import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import org.json.JSONArray;

/** Collects GPS fixes during a ride; holds them while the screen is away. */
public class RideService extends Service implements LocationListener {
    interface Sink { void send(JSONArray fixes); }
    private static JSONArray buffer = new JSONArray();
    private static Sink sink;

    static synchronized void attach(Sink s) {
        sink = s;
        if (s != null && buffer.length() > 0) { s.send(buffer); buffer = new JSONArray(); }
    }
    private static synchronized void add(JSONArray fix) {
        if (sink != null) sink.send(new JSONArray().put(fix)); else buffer.put(fix);
    }
    static JSONArray toFix(Location l) {
        try {
            return new JSONArray().put(l.getLatitude()).put(l.getLongitude()).put((double) l.getAccuracy())
                    .put(l.hasSpeed() ? (double) l.getSpeed() : -1).put(l.getTime());
        } catch (org.json.JSONException e) { return new JSONArray(); }
    }
    @Override public int onStartCommand(Intent i, int flags, int id) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("ride", "Ride tracking", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "ride").setSmallIcon(R.drawable.ic_bike).setContentTitle("Payanam")
                .setContentText("Ride tracking is on. Tap to open.").setContentIntent(open).setOngoing(true).build();
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(1, n);
            LocationManager lm = getSystemService(LocationManager.class);
            lm.removeUpdates(this);
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
        } catch (SecurityException e) { stopSelf(); }
        return START_STICKY;
    }
    @Override public void onLocationChanged(Location l) { add(toFix(l)); }
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}
    @Override public void onStatusChanged(String p, int s, Bundle b) {}
    @Override public void onDestroy() { getSystemService(LocationManager.class).removeUpdates(this); }
    @Override public IBinder onBind(Intent i) { return null; }
}
