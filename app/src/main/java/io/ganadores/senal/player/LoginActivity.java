package io.ganadores.senal.player;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.concurrent.Executors;

public class LoginActivity extends AppCompatActivity {

    private ApiClient api;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);

        // Sesión ya iniciada → directo a los canales
        if (api.isLoggedIn()) {
            startActivity(new Intent(this, HomeActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_login);

        EditText user = findViewById(R.id.input_user);
        EditText pass = findViewById(R.id.input_pass);
        Button btn = findViewById(R.id.btn_login);
        TextView err = findViewById(R.id.txt_error);

        btn.setOnClickListener(v -> {
            String u = user.getText().toString().trim();
            String p = pass.getText().toString().trim();
            if (u.isEmpty() || p.isEmpty()) {
                err.setText("Usuario y contraseña son obligatorios");
                return;
            }
            btn.setEnabled(false);
            btn.setText("Conectando…");
            err.setText("");

            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    api.login(u, p);
                    new Handler(Looper.getMainLooper()).post(() -> {
                        startActivity(new Intent(this, HomeActivity.class));
                        finish();
                    });
                } catch (Exception e) {
                    new Handler(Looper.getMainLooper()).post(() -> {
                        btn.setEnabled(true);
                        btn.setText("Iniciar sesión");
                        err.setText(e.getMessage());
                    });
                }
            });
        });
    }
}
