package com.payanam.app;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.webkit.*;
import androidx.webkit.WebViewAssetLoader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONArray;

public class MainActivity extends Activity {
    private WebView web;
    private ValueCallback<Uri[]> picker;
    private String backup;
    private boolean riding, ready;
    private final LocationListener idle = new LocationListener() {
        @Override public void onLocationChanged(Location l) { send(new JSONArray().put(RideService.toFix(l))); }
        @Override public void onProviderEnabled(String p) {}
        @Override public void onProviderDisabled(String p) {}
        @Override public void onStatusChanged(String p, int s, Bundle b) {}
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString() + " Payanam/1.0");
        web.addJavascriptInterface(new Bridge(), "Android");
        WebViewAssetLoader assets = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return assets.shouldInterceptRequest(r.getUrl());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if ("appassets.androidplatform.net".equals(r.getUrl().getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (ActivityNotFoundException ignored) {}
                return true;
            }
            @Override public void onPageFinished(WebView v, String url) { ready = true; listen(); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (picker != null) picker.onReceiveValue(null);
                picker = cb;
                Intent i = p.createIntent();
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                if (Arrays.toString(p.getAcceptTypes()).contains("json")) i.setType("*/*");
                try { startActivityForResult(i, 1); } catch (ActivityNotFoundException e) { picker = null; return false; }
                return true;
            }
        });
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html");
        askPermissions();
    }
    private boolean canLocate() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }
    private void askPermissions() {
        List<String> p = new ArrayList<>();
        if (!canLocate()) { p.add(Manifest.permission.ACCESS_FINE_LOCATION); p.add(Manifest.permission.ACCESS_COARSE_LOCATION); }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            p.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!p.isEmpty()) requestPermissions(p.toArray(new String[0]), 2);
    }
    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { listen(); }

    private void send(JSONArray fixes) {
        String js = "window.onFixes&&onFixes(" + fixes + ")";
        runOnUiThread(() -> web.evaluateJavascript(js, null));
    }
    private void say(String text) { android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show(); }
    /** Ride fixes come from the service; otherwise the screen listens itself. */
    private void listen() {
        if (!ready) return;
        LocationManager lm = getSystemService(LocationManager.class);
        lm.removeUpdates(idle);
        RideService.attach(this::send);
        boolean coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (!canLocate() && !coarse) { say("Location permission is off. Allow it in App info, Permissions."); return; }
        if (Build.VERSION.SDK_INT >= 28 && !lm.isLocationEnabled()) { say("Phone location is off. Turn it on."); return; }
        if (riding && canLocate()) { startForegroundService(new Intent(this, RideService.class)); return; }
        for (String provider : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER}) {
            if (!lm.getAllProviders().contains(provider)) continue;
            if (provider.equals(LocationManager.GPS_PROVIDER) && !canLocate()) continue;
            Location known = lm.getLastKnownLocation(provider);
            if (known != null) send(new JSONArray().put(RideService.toFix(known)));
            lm.requestLocationUpdates(provider, 2000, 0, idle);
        }
    }
    @Override protected void onResume() { super.onResume(); listen(); }
    @Override protected void onPause() {
        getSystemService(LocationManager.class).removeUpdates(idle);
        RideService.attach(null);
        super.onPause();
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 1 && picker != null) {
            Uri[] out = null;
            if (res == RESULT_OK && data != null && data.getClipData() != null) {
                out = new Uri[data.getClipData().getItemCount()];
                for (int i = 0; i < out.length; i++) out[i] = data.getClipData().getItemAt(i).getUri();
            } else out = WebChromeClient.FileChooserParams.parseResult(res, data);
            picker.onReceiveValue(out);
            picker = null;
        }
        if (req == 3 && res == RESULT_OK && data != null) {
            try (OutputStream o = getContentResolver().openOutputStream(data.getData())) {
                o.write(backup.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) { android.widget.Toast.makeText(this, "Backup not saved", 1).show(); }
        }
    }
    class Bridge {
        @JavascriptInterface public void locate() { runOnUiThread(() -> { askPermissions(); listen(); }); }
        @JavascriptInterface public void ride(boolean on) {
            runOnUiThread(() -> {
                riding = on;
                if (!on) stopService(new Intent(MainActivity.this, RideService.class));
                else if (!canLocate()) askPermissions();
                listen();
            });
        }
        @JavascriptInterface public void remind(int id, String text, double when) {
            Intent i = new Intent(MainActivity.this, Reminder.class).putExtra("id", id).putExtra("text", text);
            PendingIntent pi = PendingIntent.getBroadcast(MainActivity.this, id, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            AlarmManager am = getSystemService(AlarmManager.class);
            if (when > System.currentTimeMillis()) am.set(AlarmManager.RTC_WAKEUP, (long) when, pi); else am.cancel(pi);
        }
        @JavascriptInterface public void saveBackup(String json) {
            backup = json;
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, "payanam-backup.json"), 3);
        }
    }
}
