package io.ganadores.senal.player;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Splash: las letras de SEÑAL TV emergen desde el fondo
 * (escala grande + transparente -> se asientan una a una), luego aparece
 * el lema y pasa al login o directo al home si ya hay sesion.
 */
public class SplashActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        LinearLayout row1 = findViewById(R.id.splash_row1);
        LinearLayout row2 = findViewById(R.id.splash_row2);
        View tagline = findViewById(R.id.splash_tagline);

        long delay = animateWord(row1, "SEÑAL", Color.parseColor("#EAF1FF"), 0);
        delay = animateWord(row2, "TV", Color.parseColor("#2E9BFF"), delay + 120);

        tagline.animate().alpha(1f).setStartDelay(delay + 150).setDuration(400).start();

        // Al terminar la animacion, continuar
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            ApiClient api = new ApiClient(this);
            startActivity(new Intent(this,
                    api.isLoggedIn() ? HomeActivity.class : LoginActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        }, delay + 1300);
    }

    /** Crea un TextView por letra y lo anima emergiendo desde el fondo. */
    private long animateWord(LinearLayout row, String word, int color, long startDelay) {
        long d = startDelay;
        for (char ch : word.toCharArray()) {
            TextView t = new TextView(this);
            t.setText(String.valueOf(ch));
            t.setTextColor(color);
            t.setTextSize(row.getId() == R.id.splash_row2 ? 58 : 34);
            t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
            t.setGravity(Gravity.CENTER);
            if (ch == ' ') t.setPadding(14, 0, 14, 0);

            // Estado inicial: grande, lejano y transparente ("desde el fondo")
            t.setAlpha(0f);
            t.setScaleX(3.2f);
            t.setScaleY(3.2f);
            t.setTranslationY(-30f);

            row.addView(t);

            t.animate()
                    .alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setStartDelay(d)
                    .setDuration(420)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f))
                    .start();
            d += 55; // efecto cascada letra a letra
        }
        return d;
    }
}
