package io.ganadores.senal.player;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

/**
 * Detalle de serie: poster + lista de episodios por temporada.
 * OK sobre un episodio = reproducir (con "continuar viendo" automatico).
 */
public class SeriesActivity extends AppCompatActivity {

    public static ApiClient.Item series;

    private ApiClient api;
    private final List<ApiClient.Episode> episodes = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        api = new ApiClient(this);
        setContentView(R.layout.activity_series);

        if (series == null) { finish(); return; }

        TextView title = findViewById(R.id.series_title);
        ImageView poster = findViewById(R.id.series_poster);
        ProgressBar loading = findViewById(R.id.series_loading);
        RecyclerView list = findViewById(R.id.series_episodes);

        title.setText(series.name);
        if (series.icon != null && !series.icon.isEmpty()) {
            Glide.with(this).load(series.icon)
                    .placeholder(R.drawable.card_placeholder).into(poster);
        }

        list.setLayoutManager(new LinearLayoutManager(this));

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                List<ApiClient.Episode> eps = api.getEpisodes(series);
                new Handler(Looper.getMainLooper()).post(() -> {
                    loading.setVisibility(View.GONE);
                    episodes.clear();
                    episodes.addAll(eps);
                    list.setAdapter(new EpAdapter());
                    list.requestFocus();
                });
            } catch (Exception e) {
                new Handler(Looper.getMainLooper()).post(() -> {
                    loading.setVisibility(View.GONE);
                    title.setText(series.name + " — Error: " + e.getMessage());
                });
            }
        });
    }

    private class EpAdapter extends RecyclerView.Adapter<Ui.Row> {
        @NonNull @Override
        public Ui.Row onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return Ui.Row.create(p);
        }
        @Override
        public void onBindViewHolder(@NonNull Ui.Row h, int pos) {
            ApiClient.Episode ep = episodes.get(pos);
            String resume = api.getPosition("ep:" + ep.token) > 0 ? "  · ⏸ continuar" : "";
            h.text.setText("T" + ep.season + " E" + ep.num + " — " + ep.title + resume);
            h.itemView.setOnClickListener(v -> {
                PlayerActivity.episodePlaylist = episodes;
                Intent i = new Intent(SeriesActivity.this, PlayerActivity.class);
                i.putExtra("episodeIndex", pos);
                startActivity(i);
            });
        }
        @Override
        public int getItemCount() { return episodes.size(); }
    }
}
