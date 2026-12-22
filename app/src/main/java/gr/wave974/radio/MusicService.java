package gr.wave974.radio;

import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.session.DefaultMediaNotificationProvider;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

/**
 * Plays the live stream. MediaSessionService runs it in the foreground only while it is needed and
 * provides the notification, lock screen, headset and Bluetooth controls.
 */
@OptIn(markerClass = UnstableApi.class)
public class MusicService extends MediaSessionService {

    private static final String STREAM_URL = "https://sp1.32bit.gr/8018/;";

    /** Waiting time before each reconnection attempt. After the last one we give up. */
    private static final long[] RETRY_DELAYS_MS = {1_000, 2_000, 5_000, 10_000, 20_000, 30_000};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable reconnect = this::reconnectNow;

    private ExoPlayer player;
    private MediaSession mediaSession;
    private int retryCount = 0;

    @Override
    public void onCreate() {
        super.onCreate();

        DefaultHttpDataSource.Factory dataSourceFactory = new DefaultHttpDataSource.Factory()
                .setUserAgent("Mozilla/5.0")
                .setAllowCrossProtocolRedirects(true);

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();

        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new ProgressiveMediaSource.Factory(dataSourceFactory))
                // Pause for calls and for other apps that play audio.
                .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ true)
                // Pause when headphones are unplugged.
                .setHandleAudioBecomingNoisy(true)
                // Keep CPU and Wi-Fi awake while streaming with the screen off.
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        player.addListener(new StreamListener());
        player.setMediaItem(createStreamItem());

        PendingIntent openApp = PendingIntent.getActivity(
                this,
                0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        mediaSession = new MediaSession.Builder(this, player)
                .setSessionActivity(openApp)
                .build();

        DefaultMediaNotificationProvider notificationProvider =
                new DefaultMediaNotificationProvider.Builder(this).build();
        notificationProvider.setSmallIcon(R.drawable.ic_notification);
        setMediaNotificationProvider(notificationProvider);
    }

    private MediaItem createStreamItem() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .setTitle(getString(R.string.app_name))
                .setStation(getString(R.string.app_name))
                .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                .setArtworkUri(Uri.parse(
                        "android.resource://" + getPackageName() + "/" + R.drawable.artwork))
                .build();
        return new MediaItem.Builder()
                .setMediaId("wave974")
                .setUri(STREAM_URL)
                .setMediaMetadata(metadata)
                .build();
    }

    @Nullable
    @Override
    public MediaSession onGetSession(@NonNull MediaSession.ControllerInfo controllerInfo) {
        return mediaSession;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(reconnect);
        mediaSession.release();
        player.release();
        super.onDestroy();
    }

    private void scheduleReconnect() {
        handler.removeCallbacks(reconnect);
        if (!player.getPlayWhenReady()) {
            return;
        }
        if (retryCount < RETRY_DELAYS_MS.length) {
            handler.postDelayed(reconnect, RETRY_DELAYS_MS[retryCount]);
            retryCount++;
        } else {
            // Give up. The error stays on the player, so the screen can show a message.
            player.pause();
        }
    }

    private void reconnectNow() {
        if (player.getPlayWhenReady()) {
            player.seekToDefaultPosition();
            player.prepare();
        }
    }

    private final class StreamListener implements Player.Listener {

        @Override
        public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
            retryCount = 0;
            handler.removeCallbacks(reconnect);
            // Live radio: drop the buffer on pause, so that Play continues live and not from the
            // moment of the pause. An idle player is left alone to keep its error.
            if (!playWhenReady && player.getPlaybackState() != Player.STATE_IDLE) {
                player.stop();
                player.seekToDefaultPosition();
            }
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            if (isPlaying) {
                retryCount = 0;
            }
        }

        @Override
        public void onPlaybackStateChanged(int state) {
            // A live stream has no end: "ended" means that the server closed the connection.
            if (state == Player.STATE_ENDED && player.getPlayWhenReady()) {
                player.stop();
                scheduleReconnect();
            }
        }

        @Override
        public void onPlayerError(@NonNull PlaybackException error) {
            scheduleReconnect();
        }
    }
}
