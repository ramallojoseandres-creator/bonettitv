package io.ganadores.senal.player;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Splash: las letras de SEÑAL emergen desde el fondo (escala grande +
 * transparente -> se asientan una a una), luego pasa al login o directo
 * al home si ya hay sesión.
 */
public class SplashActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        LinearLayout row1 = findViewById(R.id.splash_row1);
        TextView tagline = findViewById(R.id.splash_tagline);

        long delay = animateWord(row1, "SEÑAL", Color.parseColor("#FFFFFF"), 0);

        tagline.animate().alpha(1f).setStartDelay(delay + 100).setDuration(320).start();

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            ApiClient api = new ApiClient(this);
            startActivity(new Intent(this,
                    api.isLoggedIn() ? HomeActivity.class : LoginActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        }, delay + 900);
    }

    /** Crea un TextView por letra y lo anima emergiendo desde el fondo. */
    private long animateWord(LinearLayout row, String word, int color, long startDelay) {
        long d = startDelay;
        for (char ch : word.toCharArray()) {
            TextView t = new TextView(this);
            t.setText(String.valueOf(ch));
            t.setTextColor(color);
            t.setTextSize(48);
            t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
            t.setGravity(Gravity.CENTER);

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
            d += 60;
        }
        return d;
    }
}
