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

/** Componentes de UI compartidos (filas, tarjetas, canales) con la marca SEÑAL. */
public class Ui {

    public static final int COLOR_BG_CARD = Color.parseColor("#1C1B24");
    public static final int COLOR_TEXT = Color.parseColor("#FFFFFF");
    public static final int COLOR_TEXT_SECONDARY = Color.parseColor("#A1A1AA");
    public static final int COLOR_PURPLE = Color.parseColor("#7C3AED");
    public static final int COLOR_TURQUOISE = Color.parseColor("#14B8A6");

    /** Fila simple (categorías). */
    public static class Row extends RecyclerView.ViewHolder {
        public final TextView text;
        Row(LinearLayout root, TextView t) { super(root); text = t; }

        public static Row create(ViewGroup parent) {
            float d = parent.getResources().getDisplayMetrics().density;
            LinearLayout root = new LinearLayout(parent.getContext());
            root.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            root.setFocusable(true);
            root.setPadding((int) (18 * d), (int) (16 * d), (int) (18 * d), (int) (16 * d));
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setBackgroundResource(R.drawable.row_focus);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, (int) (4 * d));
            root.setLayoutParams(lp);
            TextView t = new TextView(parent.getContext());
            t.setTextColor(COLOR_TEXT);
            t.setTextSize(16);
            t.setMaxLines(1);
            root.addView(t);
            return new Row(root, t);
        }
    }

    /** Tarjeta con imagen + título + estrella de favorito + barra de progreso. */
    public static class Card extends RecyclerView.ViewHolder {
        public final ImageView img;
        public final TextView title, fav, badge;
        public final View progress;

        Card(LinearLayout root, ImageView i, TextView t, TextView f, TextView b, View p) {
            super(root); img = i; title = t; fav = f; badge = b; progress = p;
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
                    widthDp > 0 ? (int) (widthDp * d) : ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            int m = (int) (8 * d);
            lp.setMargins(m, m, m, m);
            root.setLayoutParams(lp);
            root.setFocusable(true);
            root.setBackgroundResource(R.drawable.card_focus);
            int pad = (int) (8 * d);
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
            fav.setTextColor(COLOR_TURQUOISE);
            fav.setTextSize(20);
            FrameLayout.LayoutParams favLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            favLp.gravity = Gravity.TOP | Gravity.END;
            favLp.setMargins(0, (int) (2 * d), (int) (6 * d), 0);
            fav.setLayoutParams(favLp);
            fav.setVisibility(View.GONE);
            imgWrap.addView(fav);

            TextView badge = new TextView(parent.getContext());
            badge.setTextColor(COLOR_TEXT);
            badge.setTextSize(11);
            badge.setBackgroundColor(Color.parseColor("#B37C3AED"));
            badge.setPadding((int) (6 * d), (int) (2 * d), (int) (6 * d), (int) (2 * d));
            FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            badgeLp.gravity = Gravity.TOP | Gravity.START;
            badgeLp.setMargins((int) (4 * d), (int) (4 * d), 0, 0);
            badge.setLayoutParams(badgeLp);
            badge.setVisibility(View.GONE);
            imgWrap.addView(badge);

            View progress = new View(parent.getContext());
            progress.setBackgroundColor(COLOR_TURQUOISE);
            FrameLayout.LayoutParams progLp = new FrameLayout.LayoutParams(0, (int) (3 * d));
            progLp.gravity = Gravity.BOTTOM | Gravity.START;
            progress.setLayoutParams(progLp);
            progress.setVisibility(View.GONE);
            imgWrap.addView(progress);

            root.addView(imgWrap);

            TextView title = new TextView(parent.getContext());
            title.setTextColor(COLOR_TEXT);
            title.setTextSize(13);
            title.setMaxLines(1);
            title.setGravity(Gravity.CENTER_HORIZONTAL);
            title.setPadding(0, (int) (8 * d), 0, (int) (2 * d));
            root.addView(title);

            return new Card(root, img, title, fav, badge, progress);
        }
    }

    /** Fila de canal en vivo: logo + número + nombre + EPG ahora/después. */
    public static class ChannelRow extends RecyclerView.ViewHolder {
        public final ImageView logo;
        public final TextView number, name, epgNow, epgNext;
        public final View nowProgress;

        ChannelRow(LinearLayout root, ImageView logo, TextView number, TextView name,
                   TextView epgNow, TextView epgNext, View nowProgress) {
            super(root);
            this.logo = logo; this.number = number; this.name = name;
            this.epgNow = epgNow; this.epgNext = epgNext; this.nowProgress = nowProgress;
        }

        public static ChannelRow create(ViewGroup parent) {
            float d = parent.getResources().getDisplayMetrics().density;

            LinearLayout root = new LinearLayout(parent.getContext());
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setFocusable(true);
            root.setBackgroundResource(R.drawable.row_focus);
            int pad = (int) (10 * d);
            root.setPadding(pad, pad, pad, pad);
            RecyclerView.LayoutParams rootLp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rootLp.setMargins(0, 0, 0, (int) (6 * d));
            root.setLayoutParams(rootLp);

            TextView number = new TextView(parent.getContext());
            number.setTextColor(COLOR_TEXT_SECONDARY);
            number.setTextSize(15);
            number.setMinWidth((int) (28 * d));
            number.setGravity(Gravity.CENTER);
            root.addView(number);

            FrameLayout logoWrap = new FrameLayout(parent.getContext());
            int logoSize = (int) (52 * d);
            LinearLayout.LayoutParams logoWrapLp = new LinearLayout.LayoutParams(logoSize, logoSize);
            logoWrapLp.setMargins((int) (8 * d), 0, (int) (12 * d), 0);
            logoWrap.setLayoutParams(logoWrapLp);
            ImageView logo = new ImageView(parent.getContext());
            logo.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logoWrap.addView(logo);
            root.addView(logoWrap);

            LinearLayout textCol = new LinearLayout(parent.getContext());
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView name = new TextView(parent.getContext());
            name.setTextColor(COLOR_TEXT);
            name.setTextSize(16);
            name.setMaxLines(1);
            textCol.addView(name);

            TextView epgNow = new TextView(parent.getContext());
            epgNow.setTextColor(COLOR_TURQUOISE);
            epgNow.setTextSize(12);
            epgNow.setMaxLines(1);
            epgNow.setPadding(0, (int) (2 * d), 0, 0);
            textCol.addView(epgNow);

            View nowProgress = new View(parent.getContext());
            LinearLayout.LayoutParams progLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, (int) (2 * d));
            progLp.topMargin = (int) (3 * d);
            nowProgress.setLayoutParams(progLp);
            nowProgress.setBackgroundColor(Color.parseColor("#33FFFFFF"));
            nowProgress.setVisibility(View.GONE);
            textCol.addView(nowProgress);

            TextView epgNext = new TextView(parent.getContext());
            epgNext.setTextColor(COLOR_TEXT_SECONDARY);
            epgNext.setTextSize(12);
            epgNext.setMaxLines(1);
            epgNext.setPadding(0, (int) (2 * d), 0, 0);
            textCol.addView(epgNext);

            root.addView(textCol);

            return new ChannelRow(root, logo, number, name, epgNow, epgNext, nowProgress);
        }
    }
}
