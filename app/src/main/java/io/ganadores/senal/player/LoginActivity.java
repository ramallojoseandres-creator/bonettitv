package io.ganadores.senal.player;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.concurrent.Executors;

public class LoginActivity extends AppCompatActivity {

    private ApiClient api;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);

        if (api.isLoggedIn()) {
            startActivity(new Intent(this, HomeActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_login);

        View logo = findViewById(R.id.login_logo);
        logo.setAlpha(0f);
        logo.setScaleX(0.85f); logo.setScaleY(0.85f);
        logo.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(420).setInterpolator(new DecelerateInterpolator()).start();

        EditText user = findViewById(R.id.input_user);
        EditText pass = findViewById(R.id.input_pass);
        Button btn = findViewById(R.id.btn_login);
        ProgressBar spinner = findViewById(R.id.login_spinner);
        TextView err = findViewById(R.id.txt_error);

        btn.setOnClickListener(v -> {
            String u = user.getText().toString().trim();
            String p = pass.getText().toString().trim();
            if (u.isEmpty() || p.isEmpty()) {
                showError(err, "Usuario y contraseña son obligatorios");
                return;
            }
            btn.setEnabled(false);
            btn.setAlpha(0.5f);
            spinner.setVisibility(View.VISIBLE);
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
                        btn.setAlpha(1f);
                        spinner.setVisibility(View.GONE);
                        showError(err, e.getMessage());
                    });
                }
            });
        });
    }

    private void showError(TextView err, String msg) {
        err.setText(msg);
        err.setAlpha(0f);
        err.animate().alpha(1f).setDuration(220).start();
    }
}
