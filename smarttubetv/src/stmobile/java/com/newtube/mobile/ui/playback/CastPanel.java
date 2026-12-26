package com.newtube.mobile.ui.playback;

import android.util.TypedValue;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.casting.CastPickerLauncher;
import com.newtube.mobile.casting.CastSessionManager;
import com.newtube.mobile.casting.CastTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Casting from the player (Route B scaffolding, CASTING.md): picker entry point + "Playing on TV"
 * panel.
 *
 * <p>The integration is deliberately tiny: the CastSessionManager singleton owns the session
 * (it outlives the activity - the phone is a remote); the player only (1) opens the
 * picker, (2) pauses local playback while a session is active (never tears it down),
 * (3) mirrors CastEvents into the self-contained overlay panel, and (4) routes newly
 * selected videos to the TV (see the hooks in the activity's setVideo/handleUiStateChange).</p>
 */
final class CastPanel {
    private final MobilePlaybackActivity mActivity;

    // Casting (Route B scaffolding): cast button + the "Playing on TV" remote panel. The panel is
    // self-contained (own seek bar driven by CastEvents) so the local transport stays untouched.
    private ImageButton mCastButton;
    private View mCastOverlay;
    private TextView mCastOverlayTitle;
    private ImageButton mCastPlayPause;
    private TextView mCastLiveChip;
    private View mCastTimeline;
    private TextView mCastPosition;
    private TextView mCastDuration;
    private SeekBar mCastSeekBar;
    /** Null until {@link #attach}: the views are wired before the session is known. */
    @Nullable
    private CastSessionManager mCastSessionManager;
    private boolean mCastScrubbing;
    /** Optimistic receiver-caption selection; Lounge doesn't echo full track metadata. */
    @Nullable
    private String mCastSubtitleVssId;
    @Nullable
    private String mCastSubtitleLabel;

    CastPanel(MobilePlaybackActivity activity) {
        mActivity = activity;
    }

    void bindViews() {
        mCastButton = mActivity.findViewById(R.id.mobile_player_cast);
        mCastOverlay = mActivity.findViewById(R.id.mobile_cast_overlay);
        mCastOverlayTitle = mActivity.findViewById(R.id.mobile_cast_overlay_title);
        mCastPlayPause = mActivity.findViewById(R.id.mobile_cast_play_pause);
        mCastLiveChip = mActivity.findViewById(R.id.mobile_cast_live);
        mCastTimeline = mActivity.findViewById(R.id.mobile_cast_timeline);
        mCastPosition = mActivity.findViewById(R.id.mobile_cast_position);
        mCastDuration = mActivity.findViewById(R.id.mobile_cast_duration);
        mCastSeekBar = mActivity.findViewById(R.id.mobile_cast_seekbar);
    }

    void setup() {
        // Cast picker (Route B). The button stays visible even while the sender implementation is
        // pending in the submodule - the picker degrades to browse-only with a toast on connect.
        if (mCastButton != null) {
            mCastButton.setOnClickListener(v -> openCastPicker());
        }
        setupCastOverlay();
    }

    void attach(CastSessionManager manager) {
        mCastSessionManager = manager;
        mCastSessionManager.addListener(mCastListener);
        if (mCastSessionManager.isConnected()) {
            showCastOverlay();
        }
        updateCastIconTint();
    }

    void detach() {
        if (mCastSessionManager != null) {
            mCastSessionManager.removeListener(mCastListener);
        }
        Utils.removeCallbacks(mCastProgressRunnable);
    }

    boolean isOverlayShown() {
        return mCastOverlay != null && mCastOverlay.getVisibility() == View.VISIBLE;
    }

    private void openCastPicker() {
        mActivity.cancelAutoHide();
        // Permission gate + picker open live in CastPickerLauncher (shared with Browse);
        // presentation stays ours - showPlayerSheet is the immersive-safe presenter.
        CastPickerLauncher.open(mActivity, mActivity::showPlayerSheet);
    }

    private void setupCastOverlay() {
        if (mCastOverlay == null) {
            return;
        }

        if (mCastPlayPause != null) {
            mCastPlayPause.setOnClickListener(v -> {
                if (mCastSessionManager != null) {
                    if (mCastSessionManager.isPlayingOnTv()) {
                        mCastSessionManager.pause();
                    } else {
                        mCastSessionManager.play();
                    }
                    updateCastOverlay();
                }
            });
        }

        View disconnect = mActivity.findViewById(R.id.mobile_cast_disconnect);
        if (disconnect != null) {
            disconnect.setOnClickListener(v -> {
                if (mCastSessionManager != null) {
                    mCastSessionManager.disconnect(); // onCastSessionEnded resumes local playback
                }
            });
        }

        View options = mActivity.findViewById(R.id.mobile_cast_options);
        if (options != null) {
            // These are playback capabilities, not generic device settings: Direct gets a real
            // quality cap; Lounge gets receiver subtitles and an honest TV-remote quality row.
            options.setOnClickListener(v -> showCastPlaybackOptions());
        }

        if (mCastSeekBar != null) {
            // Seconds-granularity bar (int progress can't overflow on any real duration).
            mCastSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser && mCastPosition != null) {
                        mCastPosition.setText(mActivity.formatTime(progress * 1_000L));
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                    mCastScrubbing = true;
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    mCastScrubbing = false;
                    if (mCastSessionManager != null && mCastSessionManager.isConnected()) {
                        mCastSessionManager.seekTo(seekBar.getProgress() * 1_000L);
                    }
                }
            });
        }
    }

    private final CastSessionManager.Listener mCastListener = new CastSessionManager.Listener() {
        @Override
        public void onCastSessionStarted(CastTarget target) {
            // Hand playback to the TV: pause the LOCAL player (keep it loaded so disconnect can
            // resume seamlessly), send the current video at the current position, show the panel.
            long resumeMs = Math.max(mActivity.getPositionMs(), 0);
            if (mActivity.mPlayer != null) {
                mActivity.mPlayer.setPlayWhenReady(false);
            }
            Video video = mActivity.getVideo();
            mCastSubtitleVssId = null;
            mCastSubtitleLabel = null;
            if (video != null && video.videoId != null) {
                mCastSessionManager.loadVideo(video.videoId, resumeMs);
            }
            showCastOverlay();
            updateCastIconTint();
        }

        @Override
        public void onCastSessionState(String videoId, long positionMs, long durationMs, boolean playing) {
            updateCastOverlay();
        }

        @Override
        public void onCastSessionEnded(String reason) {
            // Resume locally where the TV left off. Listeners fire before the manager resets its
            // state, so the last cast position is still readable here.
            long castPositionMs = mCastSessionManager != null ? mCastSessionManager.getPositionMs() : -1;
            hideCastOverlay();
            mCastSubtitleVssId = null;
            mCastSubtitleLabel = null;
            updateCastIconTint();
            if (castPositionMs > 0) {
                mActivity.setPositionMs(castPositionMs);
            }
            mActivity.setPlayWhenReady(true);
        }
    };

    /**
     * Connected-state affordance on the top-bar cast icon: tinted while a session is live,
     * stock white otherwise (matches the official app's colored connected icon). This is the
     * ONE coloured icon state left in the app - everything else states itself with a filled vs
     * outlined glyph - so it gets its own colour name rather than riding on the theme accent,
     * which is monochrome. Distinct from the playback red of the progress bar.
     */
    private void updateCastIconTint() {
        if (mCastButton == null) {
            return;
        }
        if (mCastSessionManager != null && mCastSessionManager.isConnected()) {
            // The player's own (fixed) blue: this icon is over the video in both themes.
            mCastButton.setColorFilter(mActivity.getColorInt(R.color.mobile_player_cast_active));
        } else {
            mCastButton.clearColorFilter();
        }
    }

    private void showCastOverlay() {
        if (mCastOverlay == null) {
            return;
        }
        CastTarget target = mCastSessionManager != null ? mCastSessionManager.getTarget() : null;
        if (mCastOverlayTitle != null) {
            mCastOverlayTitle.setText(mActivity.getString(R.string.mobile_cast_playing_on,
                    target != null ? target.getName() : ""));
        }
        mCastOverlay.setVisibility(View.VISIBLE);
        mActivity.cancelHoldSpeed();
        mActivity.updateSeekBarLine(); // the TV plays it now: no local progress line under the overlay
        mActivity.hideControls();
        updateCastOverlay();
        // 1s remote ticker: CastEvents only arrive on changes; the position interpolates between
        // them (CastSessionManager.getPositionMs) so the bar moves like a normal player's.
        Utils.removeCallbacks(mCastProgressRunnable);
        Utils.postDelayed(mCastProgressRunnable, 1_000);
    }

    private void hideCastOverlay() {
        Utils.removeCallbacks(mCastProgressRunnable);
        if (mCastOverlay != null) {
            mCastOverlay.setVisibility(View.GONE);
        }
        mActivity.updateSeekBarLine();
    }

    private void updateCastOverlay() {
        if (mCastOverlay == null || mCastOverlay.getVisibility() != View.VISIBLE
                || mCastSessionManager == null) {
            return;
        }

        long positionMs = Math.max(mCastSessionManager.getPositionMs(), 0);
        long durationMs = Math.max(mCastSessionManager.getDurationMs(), 0);
        Video currentVideo = mActivity.getVideo();
        boolean isLive = currentVideo != null && currentVideo.isLive
                && Helpers.equals(currentVideo.videoId, mCastSessionManager.getVideoId());

        if (mCastPlayPause != null) {
            boolean playing = mCastSessionManager.isPlayingOnTv();
            mCastPlayPause.setImageResource(playing ? R.drawable.ic_player_pause : R.drawable.ic_player_play);
            mCastPlayPause.setContentDescription(
                    mActivity.getString(playing ? R.string.mobile_player_pause : R.string.mobile_player_play));
        }
        // Lounge reports long-running livestream position/duration as timestamps from the stream's
        // original start (for example 1121:36:52), not a useful DVR window. Present the semantic
        // state instead and disable seeking; VOD keeps the normal elapsed/total timeline.
        if (mCastLiveChip != null) {
            mCastLiveChip.setVisibility(isLive ? View.VISIBLE : View.GONE);
        }
        if (mCastTimeline != null) {
            mCastTimeline.setVisibility(isLive ? View.GONE : View.VISIBLE);
        }
        if (isLive) {
            mCastScrubbing = false;
            return;
        }
        if (mCastDuration != null) {
            mCastDuration.setText(mActivity.formatTime(durationMs));
        }
        if (mCastSeekBar != null) {
            mCastSeekBar.setMax((int) (durationMs / 1_000));
            if (!mCastScrubbing) {
                mCastSeekBar.setProgress((int) (positionMs / 1_000));
            }
        }
        if (mCastPosition != null && !mCastScrubbing) {
            mCastPosition.setText(mActivity.formatTime(positionMs));
        }
    }

    private final Runnable mCastProgressRunnable = new Runnable() {
        @Override
        public void run() {
            if (mCastOverlay != null && mCastOverlay.getVisibility() == View.VISIBLE) {
                updateCastOverlay();
                Utils.postDelayed(this, 1_000);
            }
        }
    };

    /**
     * Casting has two intentionally different capability sets. Put the real controls in one
     * obvious sheet instead of sending users back through the device picker:
     * Direct = phone-side adaptive quality cap; Lounge = receiver-side subtitles, with quality
     * honestly delegated to the TV player UI.
     */
    private void showCastPlaybackOptions() {
        if (mCastSessionManager == null || !mCastSessionManager.isConnected()) {
            return;
        }

        BottomSheetDialog sheet = new BottomSheetDialog(mActivity);
        LinearLayout content = mActivity.createSheetContent();
        addCastSheetHeader(content, R.string.mobile_cast_controls_title,
                mCastSessionManager.isDirectRoute()
                        ? R.string.mobile_cast_direct_summary : R.string.mobile_cast_app_summary);

        if (mCastSessionManager.isDirectRoute()) {
            mActivity.addMenuRow(content, sheet, R.drawable.ic_player_quality,
                    R.string.mobile_player_quality, currentDirectCastQualityLabel(), true,
                    this::showDirectCastQualitySheet);
            mActivity.addMenuRow(content, sheet, R.drawable.ic_player_cc_off,
                    R.string.mobile_player_subtitles,
                    mActivity.getString(R.string.mobile_cast_subtitles_need_tv_app), true,
                    this::confirmSwitchDirectCastForSubtitles);
        } else {
            mActivity.addMenuRow(content, sheet, R.drawable.ic_player_quality,
                    R.string.mobile_player_quality,
                    mActivity.getString(R.string.mobile_cast_quality_tv_remote), false,
                    () -> showCastSnackbar(R.string.mobile_cast_quality_receiver_help));
            mActivity.addMenuRow(content, sheet, R.drawable.ic_player_cc_off,
                    R.string.mobile_player_subtitles, currentReceiverCaptionsLabel(), true,
                    this::showReceiverCaptionsSheet);
        }

        sheet.setContentView(MobilePlaybackActivity.sheetRoot(content));
        mActivity.showPlayerSheet(sheet);
    }

    private void addCastSheetHeader(LinearLayout content, int titleRes, int summaryRes) {
        TextView title = new TextView(mActivity);
        title.setText(titleRes);
        title.setTextColor(mActivity.getColorInt(R.color.mobile_color_on_surface));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setPadding(mActivity.dp(20), mActivity.dp(2), mActivity.dp(20), mActivity.dp(4));
        content.addView(title);

        TextView summary = new TextView(mActivity);
        summary.setText(summaryRes);
        summary.setTextColor(mActivity.getColorInt(R.color.mobile_color_on_surface_secondary));
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        summary.setPadding(mActivity.dp(20), 0, mActivity.dp(20), mActivity.dp(12));
        content.addView(summary);

        View divider = new View(mActivity);
        divider.setBackgroundColor(mActivity.getColorInt(R.color.mobile_color_divider));
        content.addView(divider, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, mActivity.dp(1)));
    }

    private String currentDirectCastQualityLabel() {
        int height = mCastSessionManager != null
                ? mCastSessionManager.getDirectQualityHeight() : 0;
        return height > 0
                ? mActivity.getString(R.string.mobile_cast_quality_cap, height)
                : mActivity.getString(R.string.mobile_cast_quality_auto_1080);
    }

    /** Direct Cast keeps every compatible rung up to this ceiling, preserving adaptive fallback. */
    private void showDirectCastQualitySheet() {
        if (mCastSessionManager == null || !mCastSessionManager.isDirectRoute()) {
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(mActivity);
        View content = mActivity.getLayoutInflater().inflate(R.layout.sheet_mobile_quality, null);
        dialog.setContentView(content);
        LinearLayout qualityList = content.findViewById(R.id.quality_sheet_quality_list);

        int selectedHeight = mCastSessionManager.getDirectQualityHeight();
        mActivity.addQualityRow(qualityList, mActivity.getString(R.string.mobile_cast_quality_auto_1080),
                selectedHeight == 0, () -> {
                    if (mCastSessionManager != null) {
                        mCastSessionManager.setDirectQualityHeight(0);
                    }
                    dialog.dismiss();
                });

        java.util.TreeSet<Integer> heights = new java.util.TreeSet<>(java.util.Collections.reverseOrder());
        List<FormatItem> formats = mActivity.getVideoFormats();
        if (formats != null) {
            for (FormatItem item : formats) {
                if (item != null && item.getHeight() > 0
                        && item.getHeight() <= com.newtube.mobile.casting.proxy.MpdRewriter.MAX_VIDEO_HEIGHT) {
                    heights.add(item.getHeight());
                }
            }
        }
        for (int height : heights) {
            mActivity.addQualityRow(qualityList,
                    mActivity.getString(R.string.mobile_cast_quality_cap, height),
                    selectedHeight == height, () -> {
                        if (mCastSessionManager != null) {
                            mCastSessionManager.setDirectQualityHeight(height);
                        }
                        dialog.dismiss();
                    });
        }
        mActivity.showPlayerSheet(dialog);
    }

    private String currentReceiverCaptionsLabel() {
        return mCastSubtitleLabel != null
                ? mCastSubtitleLabel : mActivity.getString(R.string.mobile_menu_off);
    }

    /** Actual Lounge setSubtitlesTrack commands, backed by the current video's loaded track list. */
    private void showReceiverCaptionsSheet() {
        if (mCastSessionManager == null || mCastSessionManager.isDirectRoute()) {
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(mActivity);
        View content = mActivity.getLayoutInflater().inflate(R.layout.sheet_mobile_captions, null);
        dialog.setContentView(content);
        content.findViewById(R.id.captions_sheet_style_divider).setVisibility(View.GONE);
        content.findViewById(R.id.captions_sheet_style).setVisibility(View.GONE);
        LinearLayout trackList = content.findViewById(R.id.captions_sheet_track_list);

        mActivity.addQualityRow(trackList, mActivity.getString(R.string.mobile_captions_off),
                mCastSubtitleVssId == null, () -> {
                    applyReceiverCaption(null);
                    dialog.dismiss();
                });

        List<FormatItem> tracks = new ArrayList<>();
        List<FormatItem> formats = mActivity.getSubtitleFormats();
        if (formats != null) {
            for (FormatItem item : formats) {
                if (MobilePlaybackActivity.isCaptionTrack(item)) {
                    tracks.add(item);
                }
            }
        }
        mActivity.moveLastUsedCaptionsFirst(tracks);
        for (FormatItem item : tracks) {
            String vssId = item.getFormatId();
            mActivity.addQualityRow(trackList, MobilePlaybackActivity.captionLabel(item),
                    Helpers.equals(vssId, mCastSubtitleVssId), () -> {
                        applyReceiverCaption(item);
                        dialog.dismiss();
                    });
        }
        if (tracks.isEmpty()) {
            content.findViewById(R.id.captions_sheet_empty).setVisibility(View.VISIBLE);
        }
        mActivity.showPlayerSheet(dialog);
    }

    private void applyReceiverCaption(@Nullable FormatItem item) {
        String vssId = item != null ? item.getFormatId() : null;
        String languageCode = item != null
                ? castCaptionLanguageCode(item.getFormatId(), item.getLanguage()) : null;
        if (mCastSessionManager == null
                || !mCastSessionManager.setReceiverSubtitle(vssId, languageCode)) {
            showCastSnackbar(R.string.mobile_cast_subtitles_failed);
            return;
        }
        mCastSubtitleVssId = vssId;
        mCastSubtitleLabel = item != null ? MobilePlaybackActivity.captionLabel(item) : null;
        showCastSnackbar(item != null
                ? R.string.mobile_cast_subtitles_sent : R.string.mobile_captions_off_toast);
    }

    /** Extract BCP-47 from YouTube vss ids (.en / a.en); keep a code-shaped fallback only. */
    @Nullable
    static String castCaptionLanguageCode(@Nullable String vssId, @Nullable String fallback) {
        if (vssId != null && !vssId.isEmpty()) {
            int dot = vssId.lastIndexOf('.');
            String candidate = dot >= 0 && dot + 1 < vssId.length()
                    ? vssId.substring(dot + 1) : vssId;
            if (candidate.matches("(?i)[a-z]{2,3}([_-][a-z0-9]{2,8})*")) {
                return candidate.replace('_', '-');
            }
        }
        if (fallback != null && !fallback.isEmpty()
                && fallback.matches("(?i)[a-z]{2,3}([_-][a-z0-9]{2,8})*")) {
            return fallback.replace('_', '-');
        }
        return null;
    }

    private void confirmSwitchDirectCastForSubtitles() {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                mActivity, R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_cast_switch_subtitles_title)
                .setMessage(R.string.mobile_cast_switch_subtitles_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.mobile_cast_switch_subtitles_positive,
                        (dialog, which) -> switchDirectCastToTvApp())
                .show();
    }

    private void switchDirectCastToTvApp() {
        if (mCastSessionManager == null || !mCastSessionManager.switchDirectSessionToTvApp()) {
            showCastSnackbar(R.string.mobile_cast_launch_failed);
        }
    }

    private void showCastSnackbar(int messageRes) {
        com.google.android.material.snackbar.Snackbar.make(
                mActivity.findViewById(android.R.id.content), messageRes,
                com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show();
    }

    /**
     * setVideo hook: while a session is active a newly selected video (related tap, queue,
     * auto-advance) routes to the TV instead of playing locally. The local engine still loads it
     * paused underneath, so state/controllers stay consistent and disconnect resumes instantly.
     */
    void maybeRouteVideoToCast(String videoId) {
        if (mCastSessionManager == null || !mCastSessionManager.isConnected() || videoId == null) {
            return;
        }
        if (!Helpers.equals(videoId, mCastSessionManager.getVideoId())) {
            mCastSubtitleVssId = null;
            mCastSubtitleLabel = null;
            mCastSessionManager.loadVideo(videoId, 0);
        }
        if (mActivity.mPlayer != null) {
            mActivity.mPlayer.setPlayWhenReady(false);
        }
        showCastOverlay(); // refresh the "Playing on <TV>" panel over the new video
    }
}
