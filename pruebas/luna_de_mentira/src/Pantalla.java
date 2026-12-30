package prueba;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.security.keystore.KeyGenParameterSpec;
import java.io.*;
import java.security.KeyStore;
import java.util.Random;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Guarda lo mismo que guarda la Luna de verdad (charlas, ajustes, una clave en el llavero de Android
 *  y un modelo pesado) la primera vez que se abre, y después solo enseña qué queda. */
public class Pantalla extends android.app.Activity {
    @Override public void onCreate(android.os.Bundle b) {
        super.onCreate(b);
        android.widget.TextView t = new android.widget.TextView(this); t.setPadding(40, 300, 40, 40); t.setTextSize(20); t.setText("contando"); setContentView(t);
        new Thread(() -> {
            String r;
            try { r = cuenta(); } catch (Throwable e) { r = "falla " + e; }
            String x = r; runOnUiThread(() -> t.setText(x)); android.util.Log.i("LunaDeMentira", x);
        }).start();
    }

    private String cuenta() throws Exception {
        File modelo = new File(getFilesDir(), "models/modelo.gguf"), llavero = new File(getFilesDir(), "llavero");
        SQLiteDatabase db = openOrCreateDatabase("charlas.db", 0, null);
        db.execSQL("create table if not exists mensajes (texto text)");
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        boolean nueva = !modelo.exists();
        if (nueva) {
            for (int i = 0; i < 400; i++) db.execSQL("insert into mensajes values ('mensaje " + i + "')");
            getSharedPreferences("ajustes", Context.MODE_PRIVATE).edit().putString("tema", "oscuro").commit();
            KeyGenerator g = KeyGenerator.getInstance("AES", "AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder("luna", 3).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build()); g.generateKey();
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, ks.getKey("luna", null));
            try (FileOutputStream o = new FileOutputStream(llavero)) { o.write(c.getIV()); o.write(c.doFinal("secreto de prueba".getBytes())); }
            modelo.getParentFile().mkdirs(); byte[] m = new byte[1 << 20]; new Random(7).nextBytes(m);
            try (FileOutputStream o = new FileOutputStream(modelo)) { for (int i = 0; i < 300; i++) { m[0] = (byte) i; o.write(m); } }
        }
        String clave;
        try (DataInputStream i = new DataInputStream(new FileInputStream(llavero))) {
            byte[] iv = new byte[12], x = new byte[(int) llavero.length() - 12]; i.readFully(iv); i.readFully(x);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, ks.getKey("luna", null), new GCMParameterSpec(128, iv)); clave = new String(c.doFinal(x));
        }
        java.util.zip.CRC32 crc = new java.util.zip.CRC32(); byte[] m = new byte[1 << 20]; int n;
        try (FileInputStream i = new FileInputStream(modelo)) { while ((n = i.read(m)) > 0) crc.update(m, 0, n); }
        long charlas = android.database.DatabaseUtils.queryNumEntries(db, "mensajes"); db.close();
        return (nueva ? "recién hecha" : "ya estaba") + " · charlas " + charlas + " · tema " + getSharedPreferences("ajustes", 0).getString("tema", "se perdió") + " · llavero " + clave + " · modelo " + (modelo.length() >> 20) + " MB " + Long.toHexString(crc.getValue());
    }
}
