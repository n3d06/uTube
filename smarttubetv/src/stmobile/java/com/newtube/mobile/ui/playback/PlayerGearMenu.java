package com.newtube.mobile.ui.playback;

import android.widget.LinearLayout;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.QueuePlaybackMode;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.VideoDownloads;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.liskovsoft.smartyoutubetv2.common.utils.AppDialogUtil;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.List;

/**
 * Gear menu: every player option beyond the overlay's YouTube-style trio (cast/CC/gear)
 * + transport + fullscreen.
 *
 * <p>The everyday actions (Quality / Speed / PiP) head the sheet; the long tail follows. Each
 * row dispatches an R.id.action_* through PlaybackPresenter (same vocabulary the TV
 * VideoPlayerGlue used) so the reused PlayerUIController does the real work: dialog-opening
 * actions (repeat/zoom/playlist/queue) show their AppDialog via the touch
 * MobileAppDialogActivity; simple toggles (stats/screen-off) flip and are reflected here.
 * Actions with no mobile meaning (AFR) are omitted. There is no rotate lock: rotation follows
 * the phone; the fullscreen button forces an orientation until the phone is held that way
 * ({@code toggleFullscreen} / {@link OrientationHandBack}).</p>
 */
final class PlayerGearMenu {

    private final MobilePlaybackActivity mActivity;
    private final PlayerSheets mSheets;
    private final QualityAndAudioSheets mQualityAndAudio;
    private final CaptionsControl mCaptions;
    private final SpeedSheet mSpeed;

    PlayerGearMenu(MobilePlaybackActivity activity, PlayerSheets sheets, QualityAndAudioSheets qualityAndAudio,
                   CaptionsControl captions, SpeedSheet speed) {
        mActivity = activity;
        mSheets = sheets;
        mQualityAndAudio = qualityAndAudio;
        mCaptions = captions;
        mSpeed = speed;
    }

    void openPlayerMenu() {
        if (mActivity.mPresenter == null) {
            return;
        }

        mActivity.cancelAutoHide();

        BottomSheetDialog sheet = new BottomSheetDialog(mActivity);
        LinearLayout content = mSheets.createSheetContent();

        // Mirrors the official app's gear sheet: no title, a handful of everyday rows, icon +
        // current value on every everyday action; the long tail nests behind "More". Quality opens
        // the simple YouTube-style picker (Auto + resolutions) - the exhaustive TV HQ dialog stays
        // reachable for power users deeper in that sheet.
        mSheets.addMenuRow(content, sheet, R.drawable.ic_player_quality, R.string.mobile_player_quality,
                mQualityAndAudio.currentQualityLabel(), true, mQualityAndAudio::showQualitySheet);
        // Audio track, like YouTube: only on videos that ship more than one language (dubs).
        List<AudioTrackChoices.Choice> audioChoices = mQualityAndAudio.audioTrackChoices();
        if (audioChoices.size() > 1) {
            AudioTrackChoices.Choice playing = AudioTrackChoices.selected(audioChoices);
            mSheets.addMenuRow(content, sheet, R.drawable.ic_player_audio_track,
                    R.string.mobile_player_audio_track, playing != null ? playing.label : null,
                    true, mQualityAndAudio::showAudioTrackSheet);
        }
        // Captions: the native captions sheet (same target as long-pressing the overlay CC button).
        mSheets.addMenuRow(content, sheet, R.drawable.ic_player_cc_off, R.string.mobile_player_subtitles,
                mCaptions.currentCaptionsLabel(), true, mCaptions::showCaptionsSheet);
        // Speed: the native preset sheet; the exhaustive TV dialog nests behind its "More speeds".
        mSheets.addMenuRow(content, sheet, R.drawable.ic_player_speed, R.string.mobile_player_speed,
                mSpeed.currentSpeedLabel(), true, mSpeed::showSpeedSheet);
        if (Helpers.isPictureInPictureSupported(mActivity)) {
            mSheets.addMenuRow(content, sheet, R.drawable.ic_player_pip, R.string.mobile_player_pip,
                    null, false, mActivity::enterPipFromMenu);
        }
        mSheets.addMenuRow(content, sheet, R.drawable.ic_mobile_settings, R.string.mobile_menu_more,
                null, true, this::openPlayerMoreMenu);

        sheet.setContentView(PlayerSheets.sheetRoot(content));
        mSheets.showPlayerSheet(sheet);
    }

    /** The gear sheet's "More" level: the long tail of SmartTube player actions. */
    private void openPlayerMoreMenu() {
        if (mActivity.mPresenter == null) {
            return;
        }

        mActivity.cancelAutoHide();

        BottomSheetDialog sheet = new BottomSheetDialog(mActivity);
        LinearLayout content = mSheets.createSheetContent();

        // Effective, not stored: a Shuffle started from the playlist page is scoped to that queue
        // (QueuePlaybackMode) and never reaches PlayerData, so reading the stored mode alone would
        // show "Off" while the queue is visibly shuffling.
        boolean shuffleOn = isShuffling();
        boolean statsOn = mActivity.getButtonState(R.id.action_video_stats) == PlayerUI.BUTTON_ON;

        // Repeat mode -> playback-mode dialog (long-click path always opens the picker; the plain
        // click just cycles). The dialog includes Shuffle among its radio options too.
        mSheets.addMenuRow(content, sheet, R.drawable.ic_player_repeat, R.string.mobile_menu_repeat,
                null, true, () -> mActivity.openPlayerOption(R.id.action_repeat, true));
        // Dedicated Shuffle toggle (SHUFFLE <-> ALL) for quick access.
        mSheets.addMenuRow(content, sheet, R.drawable.ic_player_shuffle, R.string.mobile_menu_shuffle,
                stateLabel(shuffleOn), false, this::toggleShuffleMode);
        // Video zoom: how the picture fills the player (PlayerUIController.onVideoZoom).
        mSheets.addMenuRow(content, sheet, R.drawable.ic_player_zoom, R.string.mobile_menu_zoom,
                null, true, () -> mActivity.openPlayerOption(R.id.action_video_zoom, false));
        // Play as audio / background mode (PiP-on-home etc.).
        mSheets.addMenuRow(content, sheet, R.drawable.ic_player_background, R.string.mobile_menu_background,
                null, true, this::openBackgroundModeDialog);
        // (No screen-off/dimming row: the TV screensaver doesn't exist on mobile - power button +
        // background playback cover that use case.)
        // Add to playlist.
        mSheets.addMenuRow(content, sheet, R.drawable.ic_player_playlist_add, R.string.mobile_menu_playlist_add,
                null, true, () -> mActivity.openPlayerOption(R.id.action_playlist_add, false));
        // Download (same target as the watch-page pill), with its state as the trailing value.
        if (VideoDownloads.canDownload(mActivity.getVideo()) || mActivity.currentDownload() != null) {
            mSheets.addMenuRow(content, sheet, R.drawable.ic_watch_download, R.string.dialog_download,
                    mActivity.downloadStateLabel(), true, mActivity::onDownloadTapped);
        }
        // Playback queue.
        mSheets.addMenuRow(content, sheet, R.drawable.ic_player_queue, R.string.mobile_menu_queue,
                null, true, () -> mActivity.openPlayerOption(R.id.action_playback_queue, false));
        // Stats for nerds (debug overlay) toggle.
        mSheets.addMenuRow(content, sheet, R.drawable.ic_player_stats, R.string.mobile_menu_stats,
                stateLabel(statsOn), false, () -> mActivity.openPlayerOption(R.id.action_video_stats, false));

        sheet.setContentView(PlayerSheets.sheetRoot(content));
        mSheets.showPlayerSheet(sheet);
    }

    private String stateLabel(boolean on) {
        return mActivity.getString(on ? R.string.mobile_menu_on : R.string.mobile_menu_off);
    }

    /** Shuffling right now, whether that came from the stored mode or from this queue. */
    private boolean isShuffling() {
        return PlayerData.instance(mActivity).getPlaybackMode() == PlayerConstants.PLAYBACK_MODE_SHUFFLE
                || QueuePlaybackMode.coversQueueOf(mActivity.getVideo());
    }

    /** Toggle the SmartTube playback mode between Shuffle and All (default). Persisted in PlayerData. */
    private void toggleShuffleMode() {
        // Off when anything is shuffling - including a queue-scoped shuffle, which the write below
        // clears (PlayerData.setPlaybackMode drops the override). Reading only the stored mode
        // would turn a "stop shuffling" tap into "shuffle everything from now on".
        int mode = isShuffling() ? PlayerConstants.PLAYBACK_MODE_ALL : PlayerConstants.PLAYBACK_MODE_SHUFFLE;
        PlayerData.instance(mActivity).setPlaybackMode(mode);
        // Reflect on the (hidden) repeat button state so the menu shows the right On/Off next time.
        mActivity.setButtonState(R.id.action_repeat, mode);
    }

    /** Open the Play-in-background / audio-mode option dialog via the reused AppDialog path. */
    private void openBackgroundModeDialog() {
        mActivity.cancelAutoHide();
        AppDialogPresenter dialog = AppDialogPresenter.instance(mActivity);
        OptionCategory category = AppDialogUtil.createBackgroundPlaybackCategory(
                mActivity, PlayerData.instance(mActivity), GeneralData.instance(mActivity));
        dialog.appendRadioCategory(category.title, category.options);
        dialog.showDialog(mActivity.getString(R.string.mobile_menu_background));
    }
}
