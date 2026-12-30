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
        Bundle d = m.getData();
        if (m.what == 5) {  // las de cuando una página no abre; con «vieja», como las versiones que todavía no las tienen
            Log.i("prueba", "pide " + d.getString("cual"));
            if (!vieja()) { if (d.getString("cual").equals("carita")) { Messenger antes = cliente; cliente = m.replyTo; imagen("carita", 256, 256); cliente = antes; } else estampa(d.getString("cual"), m.replyTo); }
            return;
        }
        cliente = m.replyTo;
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

    private static boolean vieja() {
        try (Scanner l = new Scanner(Runtime.getRuntime().exec("getprop debug.luna.vieja").getInputStream())) { return l.hasNextInt() && l.nextInt() == 1; }
        catch (Exception e) { return false; }
    }

    /** Un dibujo de relleno del mismo tamaño que las de verdad, que no viven en este repo. */
    private void estampa(String cual, Messenger para) {
        Bitmap o = Bitmap.createBitmap(1124, 644, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(o); Paint p = new Paint(1);
        p.setColor(0xFFFF8A3C); c.drawOval(20, 120, 540, 630, p);
        p.setColor(0xFF3A3240); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(46);
        if (cual.equals("sin_internet")) for (int r = 90; r <= 230; r += 70) c.drawArc(280 - r, 520 - r, 280 + r, 520 + r, 215, 110, false, p);
        else { c.drawCircle(280, 420, 130, p); c.drawLine(150, 420, 410, 420, p); c.drawLine(280, 290, 280, 550, p); }
        p.setStyle(Paint.Style.FILL); p.setColor(0xFFB79AF0); c.drawRoundRect(580, 20, 1104, 630, 250, 250, p);
        p.setColor(0xFFF3EAFF); c.drawCircle(842, 270, 130, p);
        ByteArrayOutputStream s = new ByteArrayOutputStream(); o.compress(Bitmap.CompressFormat.PNG, 90, s);
        Bundle b = new Bundle(); b.putString("cual", cual); b.putByteArray("datos", s.toByteArray());
        try { Message r = Message.obtain(null, 102); r.setData(b); para.send(r); } catch (Exception e) { Log.w("prueba", "no llegó", e); }
    }

    /** Para grabar las animaciones despacio: adb shell setprop debug.luna.lenta 4. */
    private static int lenta() { return puesto("lenta", 1); }

    private static int puesto(String cual, int si_no) {
        try (Scanner l = new Scanner(Runtime.getRuntime().exec("getprop debug.luna." + cual).getInputStream())) { return l.hasNextInt() ? l.nextInt() : si_no; }
        catch (Exception e) { return si_no; }
    }

    private void estado() {
        Bundle b = new Bundle(); b.putString("estado", estado); b.putString("modelo", "Luna E4B"); b.putInt("contexto", puesto("contexto", 8192));
        mandar(101, b);
    }

    private void contestar(int id, String crudo) {
        cargar(() -> {
            try {
                JSONArray a = new JSONArray(crudo);
                String sistema = "";
                for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getString("role").equals("system")) sistema += a.getJSONObject(i).getString("content");
                Log.i("prueba", "mensajes " + a.length() + ", página " + sistema.length() + " letras, charla " + charla(a) + ": " + sistema.substring(0, Math.min(220, sistema.length())).replace("\n", " / "));
                Log.i("prueba", "comillas " + (sistema.split("\"\"\"", -1).length - 1) + ", renglones antes " + sistema.split("\"\"\"", -1)[0].split("\n").length);
                Log.i("prueba", "pregunta: " + a.getJSONObject(a.length() - 1).getString("content"));
                Log.i("prueba", "al final: " + (sistema.contains("\"\"\"") ? sistema.substring(sistema.lastIndexOf("\"\"\"") + 3).trim() : "").replace("\n", " / "));
                StringBuilder r = new StringBuilder();
                if (sistema.startsWith("Traduce al ")) traducir(sistema.contains("al inglés"), a.getJSONObject(a.length() - 1).getString("content"), r);
                int p = r.length() > 0 ? 0 : sistema.indexOf("\"\"\"");
                if (r.length() > 0) Log.i("prueba", "traduce " + r.length() + " letras");
                else if (p >= 0 && sistema.contains("Cometa Quinde")) {
                    for (String l : sistema.substring(p + 3).split("\n")) if (l.length() < 90) Log.i("prueba", "renglón: " + l);
                    r.append(a.getJSONObject(a.length() - 1).getString("content").contains("max") ? COMO_LUNA_MAX : COMO_LUNA);
                }
                else if (p >= 0 && a.getJSONObject(a.length() - 1).getString("content").contains("alimenta")) {
                    // Solo sabe lo que le llegó: si el párrafo se pierde por el camino, no lo encuentra.
                    String dice = "La página no lo dice.";
                    for (String l : sistema.substring(p + 3).split("\n")) if (l.contains("escarabajos")) dice = l;
                    Log.i("prueba", "comida: " + dice); r.append(dice);
                }
                else if (p >= 0 && sistema.contains("Tororoí de las quebradas")) {
                    for (String l : sistema.substring(p + 3).split("\n")) Log.i("prueba", "renglón: " + l);
                    r.append(COMO_LUNA_VINETAS);
                }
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
                // Para llenar la charla: contesta largo.
                if (a.getJSONObject(a.length() - 1).getString("content").contains("que mas")) for (int i = 0; i < 28; i++) r.append(" Y todavía hay más cosas que contar de esta página.");
                List<String> trozos = new ArrayList<>();
                for (int i = 0; i < r.length(); i += 7) trozos.add(r.substring(i, Math.min(r.length(), i + 7)));
                long pausa = (crudo.contains("vive\"}") ? 900 : 60) * lenta();
                h.postDelayed(() -> soltar(id, trozos, 0, r.toString(), pausa), 1800L * (lenta() - 1));  // despacio, también piensa un rato
            } catch (JSONException e) { Log.e("prueba", "mal", e); }
        });
    }

    private static int charla(JSONArray a) throws JSONException { int n = 0; for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).getString("role").equals("system")) n += a.getJSONObject(i).getString("content").length(); return n; }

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

    /** Las dos formas en que los modelos de verdad se enredan con las citas: el dato adentro, o la cita antes que la frase. */
    private static final String COMO_LUNA_MAX = "El cometa Quinde da la vuelta al Sol cada 31 años en promedio. [[da la vuelta al Sol cada 31 años en promedio]]. Pesa $3.1 \\times 10^{15} \\text{ kg}$.\n\nDatos clave:\n\n"
        + "1. **Descubrimiento:** [[Lo vio por primera vez una maestra de escuela en 1902]].\n2. **Masa:** [[3.1 × 10¹⁵ kg]].\n3. **Última y próxima vuelta:** [[4 de marzo de 1995]], [[12 de abril de 2026]].\n4. Su cola casi no se nota [[Su cola mide menos de un grado, así que casi nunca se nota]].\n5. **Nombre:** [[el nombre del quinde que comía en su ventana](https://example.org/wiki/Quinde_(cometa))].";
    private static final String COMO_LUNA_VINETAS = "Es un ave chica que camina por el suelo del bosque.\n\n* Vive en los Andes del sur, entre los 2300 y los 2680 metros. [[en un pedazo muy chico de los Andes del sur]]\n"
        + "* Mide 22 centímetros, tiene la corona negra y un bigote blanco.\n* Come insectos, larvas y lombrices. [[escarabajos, hormigas, otros insectos y sus larvas]]\n\n[[Tororoí de las quebradas, Pérez, Agila, Salinas & Ortiz, 1999 en Avilista]].";
    private static final String COMO_LUNA = "Es un cometa pequeño.\n\n1. [[una maestra de escuela en 1902]]. En 1902, una maestra de escuela lo vio desde el páramo.\n2.. Tiene una masa de 3.1 × 10¹⁵ kg. [[3.1 × 10¹⁵ kg]]\n**3.** Vuelve el 12 de abril de 2026 [[12 de abril de 2026]].";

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
