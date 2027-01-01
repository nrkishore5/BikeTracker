package com.payanam.app;
import android.app.*;
import android.content.*;

public class Reminder extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("service", "Service reminders", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        nm.notify(100 + i.getIntExtra("id", 0), new Notification.Builder(c, "service").setSmallIcon(R.drawable.ic_bike)
                .setContentTitle("Service due").setContentText(i.getStringExtra("text")).setContentIntent(open).setAutoCancel(true).build());
    }
}
