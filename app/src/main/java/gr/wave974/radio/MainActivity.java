package gr.wave974.radio;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

public class MainActivity extends Activity {

    private TextView loadingStatus;
    private ImageButton playButton;
    private ImageButton stopButton;

    @Nullable
    private ListenableFuture<MediaController> controllerFuture;
    @Nullable
    private MediaController controller;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onEvents(@NonNull Player player, @NonNull Player.Events events) {
            updateUi();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        keepContentClearOfSystemBars();

        loadingStatus = findViewById(R.id.loadingStatus);
        playButton = findViewById(R.id.playButton);
        stopButton = findViewById(R.id.stopButton);

        // --- Playback Control Handlers ---
        playButton.setOnClickListener(v -> {
            if (controller != null) {
                controller.prepare();
                controller.play();
            }
        });
        stopButton.setOnClickListener(v -> {
            if (controller != null) {
                controller.pause(); // The service disconnects from the stream on pause.
            }
        });

        // --- Social Media Button Handlers ---
        findViewById(R.id.instagram).setOnClickListener(v -> openInstagram());
        findViewById(R.id.facebook).setOnClickListener(v -> openFacebook());
        findViewById(R.id.spotify).setOnClickListener(v -> openSpotify());
        findViewById(R.id.youtube).setOnClickListener(v -> openYouTube());
        findViewById(R.id.website).setOnClickListener(v -> openUrl("https://www.wave974.gr/"));

        updateUi();
    }

    /** Connects to the player. The screen then shows its real state, also after a rotation. */
    @Override
    protected void onStart() {
        super.onStart();
        SessionToken token =
                new SessionToken(this, new ComponentName(this, MusicService.class));
        ListenableFuture<MediaController> future =
                new MediaController.Builder(this, token).buildAsync();
        controllerFuture = future;
        future.addListener(() -> {
            if (controllerFuture != future) {
                return; // The screen was closed before the connection was ready.
            }
            try {
                controller = future.get();
                controller.addListener(playerListener);
            } catch (ExecutionException | InterruptedException | CancellationException e) {
                controller = null;
            }
            updateUi();
        }, ContextCompat.getMainExecutor(this));
    }

    /** Disconnects from the player. The music continues in the background. */
    @Override
    protected void onStop() {
        if (controller != null) {
            controller.removeListener(playerListener);
            controller = null;
        }
        if (controllerFuture != null) {
            MediaController.releaseFuture(controllerFuture);
            controllerFuture = null;
        }
        super.onStop();
    }

    private void updateUi() {
        boolean connected = controller != null;
        // True also while connecting or reconnecting, so that the user can cancel.
        boolean active = connected && controller.getPlayWhenReady();
        boolean failed = connected && controller.getPlayerError() != null;

        playButton.setEnabled(connected);
        playButton.setVisibility(active ? View.GONE : View.VISIBLE);
        stopButton.setVisibility(active ? View.VISIBLE : View.GONE);

        int status = 0;
        if (active) {
            if (controller.getPlaybackState() == Player.STATE_READY) {
                status = R.string.now_playing;
            } else if (controller.getPlaybackState() == Player.STATE_IDLE) {
                status = R.string.reconnecting;
            } else {
                status = R.string.connecting;
            }
        } else if (failed) {
            status = R.string.playback_error;
        }
        if (status != 0) {
            loadingStatus.setText(status);
        }
        loadingStatus.setVisibility(status != 0 ? View.VISIBLE : View.INVISIBLE);
    }

    /** Android 15+ draws the app behind the status and navigation bars. */
    private void keepContentClearOfSystemBars() {
        View root = ((ViewGroup) findViewById(android.R.id.content)).getChildAt(0);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void openFacebook() {
        String page = "https://www.facebook.com/Wave97.4";
        openApp("com.facebook.katana", "fb://facewebmodal/f?href=" + page, page);
    }

    private void openSpotify() {
        // The station has a user profile with playlists, not an artist page.
        openApp("com.spotify.music",
                "spotify:user:5sle9af7m5jyf79nde75rvt5p",
                "https://open.spotify.com/user/5sle9af7m5jyf79nde75rvt5p");
    }

    private void openInstagram() {
        openApp("com.instagram.android",
                "https://instagram.com/_u/wave_97.4",
                "https://instagram.com/wave_97.4");
    }

    private void openYouTube() {
        String channel = "https://www.youtube.com/channel/UCEU3Mz0GbUo6r5Ly6NHg7kQ";
        openApp("com.google.android.youtube", channel, channel);
    }

    /** Opens a link in its own app, or in the browser when the app is not installed. */
    private void openApp(String packageName, String appUri, String webUrl) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(appUri))
                    .setPackage(packageName));
        } catch (ActivityNotFoundException | SecurityException e) {
            openUrl(webUrl);
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_app_for_link, Toast.LENGTH_SHORT).show();
        }
    }
}
