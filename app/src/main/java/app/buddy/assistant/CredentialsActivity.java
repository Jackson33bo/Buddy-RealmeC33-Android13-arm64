package app.buddy.assistant;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import static app.buddy.assistant.Ui.*;

/** User-managed credentials, scoped to one exact app package or web domain. */
public class CredentialsActivity extends Screen {
    private LinearLayout body;
    private EditText label, scope, username, password;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = column(this);
        root.setBackgroundColor(BG);
        LinearLayout top = row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPaddingRelative(dp(this, 4), dp(this, 4), dp(this, 16), dp(this, 4));
        android.widget.ImageButton back = iconButton(this, R.drawable.ms_arrow_back, "Volver");
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(this, 44), dp(this, 44)));
        back.setOnClickListener(v -> finish());
        top.addView(back);
        top.addView(title(this, "Cuentas y acceso", 18), weight1());
        root.addView(top, full());
        ScrollView scroll = new ScrollView(this);
        body = column(this);
        body.setPaddingRelative(dp(this, 20), dp(this, 8), dp(this, 20), dp(this, 28));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        render();
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        caret(e);
        e.setSingleLine(true);
        e.setTextSize(15);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setHint(hint);
        e.setInputType(type);
        e.setPaddingRelative(dp(this, 12), dp(this, 12), dp(this, 12), dp(this, 12));
        e.setBackground(outlined(this, BG, 12, OUTLINE, 1));
        LinearLayout.LayoutParams p = full();
        p.topMargin = dp(this, 9);
        body.addView(e, p);
        return e;
    }

    private void render() {
        body.removeAllViews();
        TextView warning = text(this,
                "Buddy puede guardar el usuario y la contraseña que introduzcas. Se cifran en este dispositivo con Android Keystore. No se envían al modelo de IA ni se guardan en Linux. El acceso mediante Autorrelleno solo entrega los datos cuando tú eliges la sugerencia de Buddy.",
                13, MUTED);
        warning.setPaddingRelative(dp(this, 14), dp(this, 14), dp(this, 14), dp(this, 14));
        warning.setBackground(rounded(this, CARD, 16));
        body.addView(warning, full());

        body.addView(title(this, "Añadir una cuenta", 17), full());
        label = field("Nombre (por ejemplo, Correo personal)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        username = field("Correo electrónico o nombre de usuario", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password = field("Contraseña", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        scope = field("Dominio (ej. example.com) o paquete Android (ej. com.example.app)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);

        android.widget.Button save = button(this, "Guardar cuenta cifrada", true);
        LinearLayout.LayoutParams sp = full(); sp.topMargin = dp(this, 12);
        body.addView(save, sp);
        save.setOnClickListener(v -> save());

        android.widget.Button enable = button(this, "Activar Autorrelleno de Buddy", false);
        LinearLayout.LayoutParams ep = full(); ep.topMargin = dp(this, 8);
        body.addView(enable, ep);
        enable.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                Toast.makeText(this, "Abre Ajustes de Android → Contraseñas y Autorrelleno y elige Buddy.", Toast.LENGTH_LONG).show();
            }
        });
        TextView note = text(this, "El Autorrelleno lo controla Android. Buddy no inicia sesión en segundo plano ni entrega contraseñas directamente al agente. Algunas apps o páginas pueden no admitirlo; las verificaciones adicionales seguirán siendo tuyas.", 12, MUTED);
        note.setPaddingRelative(0, dp(this, 10), 0, dp(this, 14));
        body.addView(note, full());

        body.addView(title(this, "Cuentas guardadas", 17), full());
        List<CredentialVault.Entry> entries = CredentialVault.entries(this);
        if (entries.isEmpty()) {
            body.addView(text(this, "Todavía no has guardado ninguna cuenta.", 13, MUTED), full());
        } else for (CredentialVault.Entry entry : entries) {
            LinearLayout row = row(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPaddingRelative(dp(this, 12), dp(this, 12), dp(this, 8), dp(this, 12));
            row.setBackground(rounded(this, CARD, 14));
            LinearLayout names = column(this);
            names.addView(title(this, entry.label, 14));
            names.addView(text(this, entry.scope, 12, MUTED));
            row.addView(names, weight1());
            TextView remove = text(this, "Eliminar", 13, ERR);
            remove.setPaddingRelative(dp(this, 12), dp(this, 8), dp(this, 8), dp(this, 8));
            row.addView(remove);
            remove.setOnClickListener(v -> {
                CredentialVault.remove(this, entry.id);
                Toast.makeText(this, "Cuenta eliminada", Toast.LENGTH_SHORT).show();
                render();
            });
            LinearLayout.LayoutParams rp = full(); rp.topMargin = dp(this, 8);
            body.addView(row, rp);
        }
    }

    private void save() {
        String l = label.getText().toString().trim();
        String s = scope.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        String u = username.getText().toString();
        String p = password.getText().toString();
        if (l.isEmpty() || s.isEmpty() || u.isEmpty() || p.isEmpty()) {
            Toast.makeText(this, "Completa todos los campos.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (s.contains("://") || s.contains("/") || s.contains(" ")) {
            Toast.makeText(this, "Indica solo el dominio o el nombre del paquete Android.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            CredentialVault.add(this, l, s, u, p);
            password.setText("");
            Toast.makeText(this, "Cuenta guardada cifrada.", Toast.LENGTH_SHORT).show();
            render();
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo cifrar y guardar la cuenta.", Toast.LENGTH_LONG).show();
        }
    }
}
