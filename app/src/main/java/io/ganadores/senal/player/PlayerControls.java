package io.ganadores.senal.player;

import android.app.Activity;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.List;

/**
 * Selección de audio/subtítulos/calidad, relación de aspecto y velocidad,
 * compartido entre el reproductor de VOD y el de TV en vivo.
 */
public class PlayerControls {

    private static final int[] ASPECT_MODES = {
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
    };
    private static final String[] ASPECT_LABELS = {"Ajustar", "Rellenar (zoom)", "Estirar"};

    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};

    public static String cycleAspect(PlayerView view, int currentMode) {
        int idx = 0;
        for (int i = 0; i < ASPECT_MODES.length; i++) if (ASPECT_MODES[i] == currentMode) idx = i;
        int next = (idx + 1) % ASPECT_MODES.length;
        view.setResizeMode(ASPECT_MODES[next]);
        return ASPECT_LABELS[next] + " · " + ASPECT_MODES[next];
    }

    public static float cycleSpeed(ExoPlayer player, float current) {
        int idx = 0;
        for (int i = 0; i < SPEEDS.length; i++) if (SPEEDS[i] == current) idx = i;
        float next = SPEEDS[(idx + 1) % SPEEDS.length];
        player.setPlaybackParameters(new PlaybackParameters(next, 1f));
        return next;
    }

    private static class Option {
        String label;
        Runnable action;
        Option(String label, Runnable action) { this.label = label; this.action = action; }
        @Override public String toString() { return label; }
    }

    public static void showAudioPicker(Activity act, ExoPlayer player, DefaultTrackSelector selector) {
        showTrackPicker(act, "Audio", player, selector, C.TRACK_TYPE_AUDIO, true);
    }

    public static void showSubtitlePicker(Activity act, ExoPlayer player, DefaultTrackSelector selector) {
        showTrackPicker(act, "Subtítulos", player, selector, C.TRACK_TYPE_TEXT, true);
    }

    public static void showQualityPicker(Activity act, ExoPlayer player, DefaultTrackSelector selector) {
        showTrackPicker(act, "Calidad", player, selector, C.TRACK_TYPE_VIDEO, false);
    }

    private static void showTrackPicker(Activity act, String title, ExoPlayer player,
                                         DefaultTrackSelector selector, int trackType, boolean allowOff) {
        Tracks tracks = player.getCurrentTracks();
        List<Option> options = new ArrayList<>();

        if (allowOff) {
            options.add(new Option("Desactivado", () -> selector.setParameters(
                    selector.getParameters().buildUpon()
                            .setTrackTypeDisabled(trackType, true)
                            .clearOverridesOfType(trackType)
                            .build())));
        }

        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != trackType) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                Format f = group.getTrackFormat(i);
                String label = describeFormat(trackType, f);
                final androidx.media3.common.TrackGroup mediaGroup = group.getMediaTrackGroup();
                final int trackIndex = i;
                options.add(new Option(label, () -> selector.setParameters(
                        selector.getParameters().buildUpon()
                                .setTrackTypeDisabled(trackType, false)
                                .setOverrideForType(new TrackSelectionOverride(mediaGroup, trackIndex))
                                .build())));
            }
        }

        if (options.isEmpty()) {
            Toast.makeText(act, "No hay opciones de " + title.toLowerCase() + " disponibles", Toast.LENGTH_SHORT).show();
            return;
        }

        CharSequence[] labels = new CharSequence[options.size()];
        for (int i = 0; i < options.size(); i++) labels[i] = options.get(i).label;

        new AlertDialog.Builder(act)
                .setTitle(title)
                .setItems(labels, (dialog, which) -> options.get(which).action.run())
                .show();
    }

    private static String describeFormat(int trackType, Format f) {
        if (trackType == C.TRACK_TYPE_VIDEO) {
            if (f.height > 0) return f.height + "p" + (f.bitrate > 0 ? " · " + (f.bitrate / 1000) + " kbps" : "");
            return f.bitrate > 0 ? (f.bitrate / 1000) + " kbps" : "Automático";
        }
        String lang = f.language != null ? f.language.toUpperCase() : "Desconocido";
        String name = f.label != null ? f.label : lang;
        return name;
    }
}
