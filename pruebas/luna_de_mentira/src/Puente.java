package prueba;

import android.app.Service;
import android.content.Intent;
import android.graphics.*;
import android.os.*;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.json.*;

/** Contesta con frases sacadas de la página que le mandan, para ver si el navegador las encuentra y las marca. */
public class Puente extends Service {
    private final Handler h = new Handler(Looper.getMainLooper(), m -> { recibir(m); return true; });
    private final Messenger buzon = new Messenger(h);
    private Messenger cliente;
    private int parada = -1;
    private String estado = "dormida";

    @Override public IBinder onBind(Intent i) { return buzon.getBinder(); }

    private void recibir(Message m) {
        cliente = m.replyTo;
        Bundle d = m.getData();
        Log.i("prueba", "recado " + m.what + " de " + Arrays.toString(getPackageManager().getPackagesForUid(m.sendingUid)));
        switch (m.what) {
            case 1: imagen("carita", 256, 256); imagen("saludo", 400, 600); estado(); break;
            case 2: contestar(d.getInt("id"), d.getString("mensajes")); break;
            case 3: parada = d.getInt("id"); break;
            case 4: cargar(() -> {}); break;
        }
    }

    private void cargar(Runnable luego) {
        if (estado.equals("lista")) { luego.run(); return; }
        estado = "cargando"; estado();
        h.postDelayed(() -> { estado = "lista"; estado(); luego.run(); }, 2500 * lenta());
    }

    /** Para grabar las animaciones despacio: adb shell setprop debug.luna.lenta 4. */
    private static int lenta() {
        try (Scanner l = new Scanner(Runtime.getRuntime().exec("getprop debug.luna.lenta").getInputStream())) { return l.hasNextInt() ? l.nextInt() : 1; }
        catch (Exception e) { return 1; }
    }

    private void estado() {
        Bundle b = new Bundle(); b.putString("estado", estado); b.putString("modelo", "Luna E4B"); b.putInt("contexto", 8192);
        mandar(101, b);
    }

    private void contestar(int id, String crudo) {
        cargar(() -> {
            try {
                JSONArray a = new JSONArray(crudo);
                String sistema = "";
                for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getString("role").equals("system")) sistema += a.getJSONObject(i).getString("content");
                Log.i("prueba", "mensajes " + a.length() + ", página " + sistema.length() + " letras: " + sistema.substring(0, Math.min(220, sistema.length())).replace("\n", " / "));
                StringBuilder r = new StringBuilder();
                if (sistema.startsWith("Traduce al ")) traducir(sistema.contains("al inglés"), a.getJSONObject(a.length() - 1).getString("content"), r);
                int p = r.length() > 0 ? 0 : sistema.indexOf("\"\"\"");
                if (r.length() > 0) Log.i("prueba", "traduce " + r.length() + " letras");
                else if (p < 0) r.append("Hola, soy una Luna de mentira. Aquí no hay página, así que solo converso.");
                else {
                    r.append("Esto es lo más importante de la página:\n\n");
                    int n = 0;
                    for (String linea : sistema.substring(p + 3).split("\n")) {
                        if (linea.length() < 90 || n == 3) continue;
                        String[] w = linea.split(" ");
                        String cita = String.join(" ", Arrays.copyOfRange(w, 2, Math.min(10, w.length)));
                        r.append(++n).append(". **Punto ").append(n).append(":** ").append(linea, 0, 80).append("… [[").append(cita).append("]]\n");
                    }
                }
                List<String> trozos = new ArrayList<>();
                for (int i = 0; i < r.length(); i += 7) trozos.add(r.substring(i, Math.min(r.length(), i + 7)));
                long pausa = (crudo.contains("vive\"}") ? 900 : 60) * lenta();
                h.postDelayed(() -> soltar(id, trozos, 0, r.toString(), pausa), 1800L * (lenta() - 1));  // despacio, también piensa un rato
            } catch (JSONException e) { Log.e("prueba", "mal", e); }
        });
    }

    /** De la página de ejemplo se sabe la traducción; de lo demás devuelve las mismas líneas, para ver que no falte ninguna. */
    private static final String[][] SABE = {
        {"The Andean condor", "El cóndor andino"},
        {"The Andean condor is one of the largest flying birds in the world. Its wings can open more than three meters.", "El cóndor andino es una de las aves voladoras más grandes del mundo. Sus alas pueden abrirse más de tres metros."},
        {"It hardly flaps: it rides the warm air that climbs the mountains, and it can glide for hours without spending energy.", "Casi no aletea: se sube al aire tibio que trepa por las montañas y puede planear durante horas sin gastar energía."},
        {"A pair raises a single chick every two years, so every nest counts.", "Una pareja cría un solo pichón cada dos años, así que cada nido cuenta."},
    };

    private static void traducir(boolean alIngles, String texto, StringBuilder r) {
        for (String linea : texto.split("\n")) {
            String va = (alIngles ? "[en inglés] " : "[en español] ") + linea;
            for (String[] s : SABE) if (linea.trim().equals(s[0])) va = s[1];
            r.append(va).append("\n\n");
        }
    }

    private void soltar(int id, List<String> t, int i, String todo, long pausa) {
        if (parada == id) { Log.i("prueba", "parada " + id); return; }
        Bundle b = new Bundle(); b.putInt("id", id);
        if (i == t.size()) { b.putString("texto", todo); mandar(104, b); return; }
        b.putString("texto", t.get(i)); mandar(103, b);
        h.postDelayed(() -> soltar(id, t, i + 1, todo, pausa), pausa);
    }

    private void imagen(String cual, int w, int al) {
        Bitmap o = Bitmap.createBitmap(w, al, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(o); Paint p = new Paint(1);
        p.setColor(0xFF8F6CD0); c.drawRoundRect(0, 0, w, al, w / 2f, w / 2f, p);
        p.setColor(0xFFF3EAFF); c.drawCircle(w / 2f, w / 2f, w / 4f, p);
        ByteArrayOutputStream s = new ByteArrayOutputStream(); o.compress(Bitmap.CompressFormat.PNG, 90, s);
        Bundle b = new Bundle(); b.putString("cual", cual); b.putByteArray("datos", s.toByteArray()); mandar(102, b);
    }

    private void mandar(int que, Bundle b) {
        try { Message m = Message.obtain(null, que); m.setData(b); cliente.send(m); } catch (Exception e) { Log.w("prueba", "no llegó", e); }
    }
}
