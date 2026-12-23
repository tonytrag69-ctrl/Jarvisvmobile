package com.jarvis.mobil;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Scanner;

public class MainActivity extends Activity {
    private WebView web;
    private TextToSpeech tts;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.setBackgroundColor(0xFF02060B);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(new Kopru(), "Android");
        web.setWebChromeClient(new WebChromeClient()); // prompt() icin gerekli
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                baslat(new Intent(Intent.ACTION_VIEW, r.getUrl()));
                return true;
            }
        });
        setContentView(web);
        tts = new TextToSpeech(this, s -> {
            if (s == TextToSpeech.SUCCESS) {
                tts.setLanguage(new Locale("tr", "TR"));
                tts.setSpeechRate(1.08f);
            }
        });
        try (InputStream in = getAssets().open("index.html");
             Scanner sc = new Scanner(in, StandardCharsets.UTF_8.name()).useDelimiter("\\A")) {
            web.loadDataWithBaseURL("https://jarvis.local/", sc.next(), "text/html", "utf-8", null);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private boolean baslat(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void js(String kod) {
        runOnUiThread(() -> web.evaluateJavascript(kod, null));
    }

    @Override
    protected void onActivityResult(int istek, int sonuc, Intent veri) {
        if (istek == 1 && sonuc == RESULT_OK && veri != null) {
            ArrayList<String> l = veri.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (l != null && !l.isEmpty()) js("sesGeldi(" + JSONObject.quote(l.get(0)) + ")");
        }
    }

    @Override
    protected void onDestroy() {
        if (tts != null) tts.shutdown();
        super.onDestroy();
    }

    class Kopru {
        @JavascriptInterface
        public void konus(String metin) {
            tts.speak(metin, TextToSpeech.QUEUE_FLUSH, null, "j");
        }

        @JavascriptInterface
        public void sus() {
            tts.stop();
        }

        @JavascriptInterface
        public boolean konusuyor() {
            return tts.isSpeaking();
        }

        @JavascriptInterface
        public void dinle() {
            tts.stop();
            runOnUiThread(() -> {
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
                try {
                    startActivityForResult(i, 1);
                } catch (Exception e) {
                    js("addMsg('jarvis','Ses tanıma bulunamadı efendim. Google uygulaması gerekli.')");
                }
            });
        }

        @JavascriptInterface
        public String uygulamalar() {
            JSONArray a = new JSONArray();
            PackageManager pm = getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
                try {
                    a.put(new JSONObject().put("ad", r.loadLabel(pm).toString())
                            .put("paket", r.activityInfo.packageName));
                } catch (Exception ignored) { }
            }
            return a.toString();
        }

        @JavascriptInterface
        public boolean uygulamaAc(String paket) {
            Intent i = getPackageManager().getLaunchIntentForPackage(paket);
            return i != null && baslat(i);
        }

        @JavascriptInterface
        public boolean adresAc(String adres) {
            return baslat(new Intent(Intent.ACTION_VIEW, Uri.parse(adres)));
        }

        @JavascriptInterface
        public boolean whatsapp(String numara, String mesaj) {
            Uri u = Uri.parse("https://wa.me/" + numara + "?text=" + Uri.encode(mesaj));
            return baslat(new Intent(Intent.ACTION_VIEW, u).setPackage("com.whatsapp"))
                    || baslat(new Intent(Intent.ACTION_VIEW, u));
        }

        /** Rehber izni yoksa ister ve "IZIN" dondurur. */
        @JavascriptInterface
        public String kisiler() {
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 2);
                return "IZIN";
            }
            JSONArray a = new JSONArray();
            String[] alan = {ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER};
            try (Cursor c = getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI, alan, null, null, null)) {
                while (c != null && c.moveToNext()) {
                    a.put(new JSONObject().put("ad", c.getString(0)).put("numara", c.getString(1)));
                }
            } catch (Exception ignored) { }
            return a.toString();
        }

        @JavascriptInterface
        public void ses(String islem) {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (islem.equals("yukselt") || islem.equals("azalt")) {
                int yon = islem.equals("yukselt") ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
                for (int i = 0; i < 2; i++)
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, yon, AudioManager.FLAG_SHOW_UI);
            } else if (islem.equals("sustur")) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE,
                        AudioManager.FLAG_SHOW_UI);
            } else {
                int tus = islem.equals("sonraki") ? KeyEvent.KEYCODE_MEDIA_NEXT
                        : islem.equals("onceki") ? KeyEvent.KEYCODE_MEDIA_PREVIOUS
                        : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, tus));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, tus));
            }
        }

        @JavascriptInterface
        public boolean fener(boolean acik) {
            try {
                CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                cm.setTorchMode(cm.getCameraIdList()[0], acik);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean zamanlayici(int saniye, String metin) {
            return baslat(new Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, saniye)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, metin)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true));
        }

        @JavascriptInterface
        public int pil() {
            Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i == null) return 0;
            return i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100
                    / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
        }
    }
}
