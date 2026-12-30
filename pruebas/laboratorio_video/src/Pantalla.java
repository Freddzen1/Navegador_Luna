package prueba.video;

import android.annotation.SuppressLint;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.*;
import android.os.*;
import android.util.*;
import android.view.*;
import android.webkit.*;
import java.net.URL;
import java.util.Scanner;
import org.json.*;

/** Laboratorio: una página, su video en ventanita y su música con la pantalla apagada. No es el navegador. */
@SuppressLint("SetJavaScriptEnabled")
public class Pantalla extends Activity {
    static Pantalla yo;
    static MediaSession sesion;
    static JSONObject suena;
    static Bitmap foto; static String deQuien = "";
    private boolean fondo, ventanita;
    WebView web; Marco marco;

    /** Cree que siempre se ve: así la página no se entera de que la escondieron. */
    class Vista extends WebView {
        Vista(Context c) { super(c); }
        @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(fondo ? View.VISIBLE : v); }
    }

    /** En la ventanita la página sigue midiendo lo mismo, para que no se entere, y se acerca hasta que
     *  el video la llena. Si la página se achicara, YouTube pararía su video. */
    class Marco extends android.widget.FrameLayout {
        int ancho, alto; boolean chica;
        Marco(Context c) { super(c); }
        @Override protected void onMeasure(int aw, int ah) {
            int w = MeasureSpec.getSize(aw), h = MeasureSpec.getSize(ah);
            chica = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode() || ancho > 0 && w < ancho * .7 && h < alto * .5;
            if (!chica) { ancho = w; alto = h; }
            web.measure(MeasureSpec.makeMeasureSpec(ancho, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(alto, MeasureSpec.EXACTLY));
            setMeasuredDimension(w, h); acercar(w, h);
        }
        @Override protected void onLayout(boolean c, int l, int t, int r, int b) { web.layout(0, 0, ancho, alto); }
        void acercar(int w, int h) {
            JSONArray c = suena == null ? null : suena.optJSONArray("caja"); float d = getResources().getDisplayMetrics().density, k = 1, x = 0, y = 0;
            if (chica && c != null && c.optDouble(2) > 1) {
                k = (float) Math.min(w / (c.optDouble(2) * d), h / (c.optDouble(3) * d));
                x = (float) (w - c.optDouble(2) * d * k) / 2 - (float) c.optDouble(0) * d * k; y = (float) (h - c.optDouble(3) * d * k) / 2 - (float) c.optDouble(1) * d * k;
            }
            web.setPivotX(0); web.setPivotY(0); web.setScaleX(k); web.setScaleY(k); web.setTranslationX(x); web.setTranslationY(y);
        }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); yo = this;
        fondo = getIntent().getBooleanExtra("fondo", true); ventanita = getIntent().getBooleanExtra("ventanita", false);
        WebView.setWebContentsDebuggingEnabled(true);
        web = new Vista(this); marco = new Marco(this); marco.setBackgroundColor(Color.BLACK); marco.addView(web); setContentView(marco);
        WebSettings s = web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setMediaPlaybackRequiresUserGesture(false);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replaceAll("Version/\\d+\\.\\d+ ", ""));
        web.addJavascriptInterface(new Object() { @JavascriptInterface public void dice(String e) { runOnUiThread(() -> llega(e)); } }, "lunaSuena");
        String vigia = leer("vigia.js");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String u, Bitmap i) { v.evaluateJavascript(vigia, null); }
            @Override public void onPageFinished(WebView v, String u) { v.evaluateJavascript(vigia, null); }
        });
        web.setWebChromeClient(new WebChromeClient() { @Override public boolean onConsoleMessage(ConsoleMessage m) { if (m.message().startsWith("luna-")) Log.i("prueba", m.message()); return true; } });
        if (Build.VERSION.SDK_INT >= 26) { IntentFilter f = new IntentFilter("prueba.video.ORDEN"); BroadcastReceiver r = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { manda(i.getStringExtra("que"), 0); } }; if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(r, f); }
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        sesion = new MediaSession(this, "lab");
        sesion.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { manda("play", 0); }
            @Override public void onPause() { manda("pause", 0); }
            @Override public void onSeekTo(long p) { manda("seekto", p / 1000.0); }
            @Override public void onSkipToNext() { manda("nexttrack", 0); }
            @Override public void onSkipToPrevious() { manda("previoustrack", 0); }
            @Override public void onRewind() { manda("seekbackward", 0); }
            @Override public void onFastForward() { manda("seekforward", 0); }
            @Override public void onCustomAction(String a, Bundle x) { manda(a, 0); }
        });
        web.loadUrl(getIntent().getDataString());
    }

    void manda(String que, double dato) { if (web != null) web.evaluateJavascript("window.__lunaSuena && __lunaSuena.mandar('" + que + "'," + dato + ")", null); }

    private String leer(String n) { try (Scanner x = new Scanner(getAssets().open(n), "UTF-8").useDelimiter("\\A")) { return x.next(); } catch (Exception e) { throw new RuntimeException(e); } }

    private void llega(String e) {
        try { suena = e.equals("null") ? null : new JSONObject(e); } catch (JSONException x) { return; }
        Log.i("prueba", "suena " + e);
        if (suena == null) { stopService(new Intent(this, Sonando.class)); return; }
        boolean va = suena.optBoolean("suena");
        long puede = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SEEK_TO;
        String botones = suena.optString("botones");
        PlaybackState.Builder p = new PlaybackState.Builder();
        if (botones.contains("nexttrack")) puede |= PlaybackState.ACTION_SKIP_TO_NEXT; else p.addCustomAction("seekforward", "Adelantar 10 segundos", android.R.drawable.ic_media_ff);
        if (botones.contains("previoustrack")) puede |= PlaybackState.ACTION_SKIP_TO_PREVIOUS; else p.addCustomAction("seekbackward", "Regresar 10 segundos", android.R.drawable.ic_media_rew);
        sesion.setPlaybackState(p.setActions(puede).setState(va ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, (long) (suena.optDouble("va") * 1000), va ? (float) suena.optDouble("paso", 1) : 0).build());
        ficha(); sesion.setActive(true);
        if (suena.optString("foto").startsWith("http") && !suena.optString("foto").equals(deQuien)) { String u = deQuien = suena.optString("foto"); new Thread(() -> { try { foto = BitmapFactory.decodeStream(new URL(u).openStream()); } catch (Exception x) { foto = null; } runOnUiThread(this::ficha); }).start(); }
        if (va && fondo) { if (Build.VERSION.SDK_INT >= 26) startForegroundService(new Intent(this, Sonando.class)); }
        else if (Sonando.yo != null) Sonando.yo.enPausa();
        if (ventanita && Build.VERSION.SDK_INT >= 26) setPictureInPictureParams(medidas());
        if (marco.chica) marco.requestLayout();
    }

    private void ficha() {
        MediaMetadata.Builder m = new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, suena.optString("titulo"))
            .putString(MediaMetadata.METADATA_KEY_ARTIST, suena.optString("de").isEmpty() ? suena.optString("sitio") : suena.optString("de")).putLong(MediaMetadata.METADATA_KEY_DURATION, (long) (suena.optDouble("dura") * 1000));
        if (foto != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, foto);
        sesion.setMetadata(m.build()); if (Sonando.yo != null) Sonando.yo.avisar();
    }

    PictureInPictureParams medidas() {
        int w = suena.optInt("ancho"), h = suena.optInt("alto"); boolean va = suena.optBoolean("suena") && w > 0;
        PictureInPictureParams.Builder p = new PictureInPictureParams.Builder();
        if (w > 0 && h > 0) { double r = Math.max(1 / 2.3, Math.min(2.3, w / (double) h)); p.setAspectRatio(new Rational((int) (r * 1000), 1000)); }
        JSONArray c = suena.optJSONArray("caja"); float d = getResources().getDisplayMetrics().density;
        if (c != null) { int[] a = new int[2]; web.getLocationInWindow(a); p.setSourceRectHint(new Rect(a[0] + (int) (c.optDouble(0) * d), a[1] + (int) (c.optDouble(1) * d), a[0] + (int) ((c.optDouble(0) + c.optDouble(2)) * d), a[1] + (int) ((c.optDouble(1) + c.optDouble(3)) * d))); }
        p.setActions(java.util.Arrays.asList(boton("seekbackward", "Regresar 10 segundos", android.R.drawable.ic_media_rew, 1), va ? boton("pause", "Pausar", android.R.drawable.ic_media_pause, 2) : boton("play", "Seguir", android.R.drawable.ic_media_play, 3), boton("seekforward", "Adelantar 10 segundos", android.R.drawable.ic_media_ff, 4)));
        if (Build.VERSION.SDK_INT >= 31) p.setAutoEnterEnabled(va).setSeamlessResizeEnabled(true);
        return p.build();
    }

    private RemoteAction boton(String que, String dice, int dibujo, int n) {
        return new RemoteAction(Icon.createWithResource(this, dibujo), dice, dice, PendingIntent.getBroadcast(this, n, new Intent("prueba.video.ORDEN").setPackage(getPackageName()).putExtra("que", que), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    @Override protected void onUserLeaveHint() {
        if (ventanita && Build.VERSION.SDK_INT >= 26 && Build.VERSION.SDK_INT < 31 && suena != null && suena.optBoolean("suena")) enterPictureInPictureMode(medidas());
    }

    @Override public void onPictureInPictureModeChanged(boolean si, Configuration c) { super.onPictureInPictureModeChanged(si, c); Log.i("prueba", "ventanita " + si); marco.requestLayout(); }
    @Override protected void onStop() { super.onStop(); Log.i("prueba", "ya no se ve"); }
    @Override protected void onDestroy() { super.onDestroy(); Log.i("prueba", "se cerró"); stopService(new Intent(this, Sonando.class)); sesion.release(); web.destroy(); }

    /** Lo que le dice a Android que hay música: sin esto, desde Android 17 la calla. */
    public static class Sonando extends Service {
        static Sonando yo;
        @Override public IBinder onBind(Intent i) { return null; }
        @Override public void onCreate() { yo = this; if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("suena", "Video y música", NotificationManager.IMPORTANCE_LOW)); }
        @Override public int onStartCommand(Intent i, int f, int id) { startForeground(7, aviso()); return START_NOT_STICKY; }
        @Override public void onDestroy() { yo = null; }
        void enPausa() { if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_DETACH); avisar(); }
        void avisar() { getSystemService(NotificationManager.class).notify(7, aviso()); }
        private Notification aviso() {
            Notification.Builder n = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "suena") : new Notification.Builder(this);
            return n.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(suena.optString("titulo")).setContentText(suena.optString("sitio")).setLargeIcon(foto).setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, Pantalla.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))
                .setStyle(new Notification.MediaStyle().setMediaSession(sesion.getSessionToken())).setOngoing(suena.optBoolean("suena")).build();
        }
    }
}
