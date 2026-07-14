package io.ganadores.senal.player;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class SettingsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ApiClient api = new ApiClient(this);
        setContentView(R.layout.activity_settings);

        ((TextView) findViewById(R.id.settings_username)).setText(api.getUsername());
        ((TextView) findViewById(R.id.settings_server)).setText(ApiClient.BASE_URL);

        findViewById(R.id.btn_logout).setOnClickListener(v -> {
            api.logout();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });
    }
}
