package com.newtube.mobile.ui.playback;

import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.List;

/** Simple Quality and Audio track sheets (the gear sheet's everyday pickers). */
final class QualityAndAudioSheets {

    private final MobilePlaybackActivity mActivity;
    private final PlayerSheets mSheets;

    QualityAndAudioSheets(MobilePlaybackActivity activity, PlayerSheets sheets) {
        mActivity = activity;
        mSheets = sheets;
    }

    /** Distinct resolution rung of the current video: "1080p" / "1080p60" style. */
    private static String qualityLabel(FormatItem item) {
        return qualityLabel(item.getWidth(), item.getHeight(), item.getFrameRate());
    }

    /**
     * YouTube's name for the rung: its class, not its height (a vertical video's 1080x1920 is
     * "1080p" and its 608x1080 is "480p", see VideoRung). A frame rate the stream does not state
     * ({@code Format.NO_VALUE}) reads as a plain rung.
     */
    private static String qualityLabel(int width, int height, float frameRate) {
        boolean highFps = frameRate > 40;
        return com.newtube.mobile.player.VideoRung.classHeight(width, height) + "p" + (highFps ? "60" : "");
    }

    /**
     * "Auto" = a ceiling preset, not a concrete stream format. The DEFAULT format constants ship
     * with the isPreset flag unset but a null format id - the selector's own "preset by id
     * presence" rule (VideoTrack.inBounds) - so both must count, or a fresh install never shows
     * Auto as active and explicit rungs persist instead of being per-session.
     */
    private static boolean isAutoFormat(FormatItem item) {
        if (item == null || item.isPreset()) {
            return true;
        }

        com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.track.MediaTrack track = item.getTrack();
        return track == null || track.format == null || track.format.id == null;
    }

    void showQualitySheet() {
        List<FormatItem> videoFormats = mActivity.getVideoFormats();
        if (videoFormats == null) {
            videoFormats = new ArrayList<>();
        }

        BottomSheetDialog dialog = new BottomSheetDialog(mActivity);
        View content = mActivity.getLayoutInflater().inflate(R.layout.sheet_mobile_quality, null);
        dialog.setContentView(content);

        LinearLayout qualityList = content.findViewById(R.id.quality_sheet_quality_list);

        // ---- Quality: Auto + one row per distinct resolution rung (best track of each rung). ----
        // The ACTIVE choice is the per-session override when one is set (explicit rung picked
        // while the persisted default stays Auto), else the persisted format - otherwise the
        // sheet would keep check-marking Auto right after the user picked a rung.
        PlayerData playerData = PlayerData.instance(mActivity);
        FormatItem tempOverride = playerData.getTempVideoFormat();
        FormatItem persisted = tempOverride != null ? tempOverride : playerData.getFormat(FormatItem.TYPE_VIDEO);
        boolean autoActive = isAutoFormat(persisted);

        // Rung -> representative track. Formats arrive quality-descending; the first of each rung
        // is its best variant. An explicitly selected non-preset track marks its rung instead.
        java.util.LinkedHashMap<String, FormatItem> rungs = new java.util.LinkedHashMap<>();
        String selectedRung = null;
        for (FormatItem item : videoFormats) {
            if (item.getHeight() <= 0) {
                continue;
            }
            String label = qualityLabel(item);
            if (!rungs.containsKey(label)) {
                rungs.put(label, item);
            }
            if (!autoActive && item.isSelected()) {
                selectedRung = label;
            }
        }

        mSheets.addQualityRow(qualityList, mActivity.getString(R.string.mobile_quality_auto), autoActive, () -> {
            // Back to the smart default: ABR under the mobile 1080p ceiling. The session override
            // must also go - VideoStateController restores tempVideoFormat FIRST on every new
            // video, so a stale explicit rung would silently out-vote Auto from the next video on.
            playerData.setTempVideoFormat(null);
            FormatItem auto = playerData.getDefaultVideoFormat();
            mActivity.setFormat(auto);
            playerData.setFormat(auto);
            dialog.dismiss();
        });
        for (java.util.Map.Entry<String, FormatItem> rung : rungs.entrySet()) {
            FormatItem item = rung.getValue();
            mSheets.addQualityRow(qualityList, rung.getKey(), rung.getKey().equals(selectedRung), () -> {
                // Mirrors HQDialogController.selectFormatOption: while the preset (Auto) is the
                // persisted default, an explicit rung is a per-session override, like YouTube.
                mActivity.setFormat(item);
                if (isAutoFormat(playerData.getFormat(FormatItem.TYPE_VIDEO))) {
                    playerData.setTempVideoFormat(item);
                } else {
                    playerData.setFormat(item);
                }
                dialog.dismiss();
            });
        }

        mSheets.showPlayerSheet(dialog);
    }

    /** The current video's audio language variants, one per row ({@link AudioTrackChoices}). */
    List<AudioTrackChoices.Choice> audioTrackChoices() {
        List<FormatItem> audioFormats = mActivity.mExoPlayerController != null ? mActivity.getAudioFormats() : null;
        return AudioTrackChoices.from(audioFormats, this::audioTrackLabel,
                mActivity.getResources().getConfiguration().getLocales().get(0));
    }

    /** "English (original)"; an untagged track (no language at all) reads "Default". */
    private String audioTrackLabel(@Nullable String language) {
        return TextUtils.isEmpty(language)
                ? mActivity.getString(R.string.mobile_audio_default) : AudioTrackLabel.format(mActivity, language);
    }

    /**
     * The Audio track picker (gear sheet -> Audio track), same anatomy as the Quality sheet: one
     * row per language, the check on the one playing. A pick applies at once to THIS video only
     * (PlayerData.setVideoAudioFormat, kept across its reloads, never persisted): the next video
     * starts on its original track again (Media3TrackAdapter.applyOriginalAudioDefault), like
     * YouTube. Issues #52/#53: a stored pick used to drag every later dubbed video onto it.
     */
    void showAudioTrackSheet() {
        List<AudioTrackChoices.Choice> choices = audioTrackChoices();
        if (choices.size() < 2) {
            return; // the video changed under the gear sheet
        }

        mActivity.cancelAutoHide();

        BottomSheetDialog dialog = new BottomSheetDialog(mActivity);
        View content = mActivity.getLayoutInflater().inflate(R.layout.sheet_mobile_quality, null);
        dialog.setContentView(content);
        ((TextView) content.findViewById(R.id.quality_sheet_quality_title))
                .setText(R.string.mobile_player_audio_track);
        LinearLayout list = content.findViewById(R.id.quality_sheet_quality_list);

        PlayerData playerData = PlayerData.instance(mActivity);
        Video openedFor = mActivity.getVideo();
        String openedForId = openedFor != null ? openedFor.videoId : null;
        for (AudioTrackChoices.Choice choice : choices) {
            mSheets.addQualityRow(list, choice.label, choice.selected, () -> {
                dialog.dismiss();
                Video now = mActivity.getVideo();
                if (!TextUtils.equals(openedForId, now != null ? now.videoId : null)) {
                    return; // autoplay moved on under the open sheet: these rows are another video's
                }
                mActivity.setFormat(choice.item);
                // Issues #52/#53: this video only. Never PlayerData.setFormat - a stored pick used
                // to carry the language to every later video. Reloads of this video keep it.
                playerData.setVideoAudioFormat(openedForId, choice.item);
                // An explicit pick outranks the error fixer's per-video audio fallback, which
                // restoreAudioFormat would otherwise re-apply on a reload of this video.
                playerData.setTempAudioFormat(null);
                com.google.android.material.snackbar.Snackbar.make(
                                mActivity.findViewById(android.R.id.content),
                                mActivity.getString(R.string.mobile_audio_track_toast, choice.label),
                                com.google.android.material.snackbar.Snackbar.LENGTH_SHORT)
                        .show();
            });
        }

        mSheets.showPlayerSheet(dialog);
    }

    /**
     * Trailing value for the Quality row, official-app style: "Auto (720p)" while adaptive
     * (the rung actually playing right now), the pinned rung's label otherwise.
     *
     * <p>The rung playing is the player's own video format. The controller's
     * {@code getVideoFormat()} answers with the format the app asked for, and in Auto that is the
     * ceiling preset: every video read "Auto (1080p60)", a 30 fps one whose list stops at 720p
     * too.</p>
     */
    String currentQualityLabel() {
        PlayerData playerData = PlayerData.instance(mActivity);
        FormatItem tempOverride = playerData.getTempVideoFormat();
        FormatItem chosen = tempOverride != null ? tempOverride : playerData.getFormat(FormatItem.TYPE_VIDEO);

        if (!isAutoFormat(chosen) && chosen.getHeight() > 0) {
            return qualityLabel(chosen);
        }

        androidx.media3.common.Format playing = mActivity.mPlayer != null ? mActivity.mPlayer.getVideoFormat() : null;
        return playing != null && playing.height > 0
                ? mActivity.getString(R.string.mobile_quality_auto_current, qualityLabel(playing.width, playing.height, playing.frameRate))
                : mActivity.getString(R.string.mobile_quality_auto_short);
    }
}
