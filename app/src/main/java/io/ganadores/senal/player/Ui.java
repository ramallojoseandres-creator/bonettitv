package io.ganadores.senal.player;

import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

/** Componentes de UI compartidos (filas y tarjetas). */
public class Ui {

    /** Fila simple (categorias, episodios, canales). */
    public static class Row extends RecyclerView.ViewHolder {
        public final TextView text;
        Row(LinearLayout root, TextView t) { super(root); text = t; }

        public static Row create(ViewGroup parent) {
            LinearLayout root = new LinearLayout(parent.getContext());
            root.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            root.setFocusable(true);
            root.setPadding(30, 26, 30, 26);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setBackgroundResource(R.drawable.row_focus);
            TextView t = new TextView(parent.getContext());
            t.setTextColor(Color.parseColor("#EAF1FF"));
            t.setTextSize(16);
            t.setMaxLines(1);
            root.addView(t);
            return new Row(root, t);
        }
    }

    /** Tarjeta con imagen + titulo + estrella de favorito. */
    public static class Card extends RecyclerView.ViewHolder {
        public final ImageView img;
        public final TextView title, fav;

        Card(LinearLayout root, ImageView i, TextView t, TextView f) {
            super(root); img = i; title = t; fav = f;
        }

        public static Card create(ViewGroup parent, boolean poster) {
            return create(parent, poster, 0);
        }

        /** widthDp > 0 = tarjeta de ancho fijo (para filas horizontales). */
        public static Card create(ViewGroup parent, boolean poster, int widthDp) {
            float d = parent.getResources().getDisplayMetrics().density;

            LinearLayout root = new LinearLayout(parent.getContext());
            root.setOrientation(LinearLayout.VERTICAL);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    widthDp > 0 ? (int)(widthDp * d) : ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            int m = (int) (6 * d);
            lp.setMargins(m, m, m, m);
            root.setLayoutParams(lp);
            root.setFocusable(true);
            root.setBackgroundResource(R.drawable.card_focus);
            int pad = (int) (6 * d);
            root.setPadding(pad, pad, pad, pad);

            FrameLayout imgWrap = new FrameLayout(parent.getContext());
            int imgH = (int) ((poster ? 210 : 90) * d);
            imgWrap.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, imgH));

            ImageView img = new ImageView(parent.getContext());
            img.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            img.setScaleType(poster ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
            imgWrap.addView(img);

            TextView fav = new TextView(parent.getContext());
            fav.setText("★");
            fav.setTextColor(Color.parseColor("#F97316"));
            fav.setTextSize(20);
            FrameLayout.LayoutParams favLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            favLp.gravity = Gravity.TOP | Gravity.END;
            favLp.setMargins(0, (int)(2*d), (int)(6*d), 0);
            fav.setLayoutParams(favLp);
            fav.setVisibility(View.GONE);
            imgWrap.addView(fav);

            root.addView(imgWrap);

            TextView title = new TextView(parent.getContext());
            title.setTextColor(Color.parseColor("#EAF1FF"));
            title.setTextSize(13);
            title.setMaxLines(1);
            title.setGravity(Gravity.CENTER_HORIZONTAL);
            title.setPadding(0, (int)(6*d), 0, (int)(2*d));
            root.addView(title);

            return new Card(root, img, title, fav);
        }
    }
}
