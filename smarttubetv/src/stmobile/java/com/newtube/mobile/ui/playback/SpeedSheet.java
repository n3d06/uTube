package com.newtube.mobile.ui.playback;

import android.view.View;
import android.widget.LinearLayout;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService.State;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Playback speed: native preset sheet, classic official-app anatomy (0.25x..2x flat
 * list, "Normal" for 1x, leading check). The exhaustive TV dialog (0.25-4x list +
 * remember-speed options) stays reachable behind "More speeds".
 */
final class SpeedSheet {

    private final MobilePlaybackActivity mActivity;
    private final PlayerSheets mSheets;

    private static final float[] SPEED_PRESETS = {0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f};

    SpeedSheet(MobilePlaybackActivity activity, PlayerSheets sheets) {
        mActivity = activity;
        mSheets = sheets;
    }

    /** "Normal" for 1x (official-app wording), "0.5x"/"1.5x"/"2x" otherwise. */
    private String speedLabel(float speed) {
        if (Helpers.floatEquals(speed, 1.0f)) {
            return mActivity.getString(R.string.mobile_speed_normal);
        }
        String number = speed == Math.floor(speed)
                ? String.valueOf((int) speed) : String.valueOf(speed);
        return number + "x";
    }

    void showSpeedSheet() {
        mActivity.cancelAutoHide();

        float current = mActivity.mExoPlayerController != null ? mActivity.mExoPlayerController.getSpeed() : -1;
        if (current <= 0) {
            current = 1f;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(mActivity);
        View content = mActivity.getLayoutInflater().inflate(R.layout.sheet_mobile_speed, null);
        dialog.setContentView(content);

        LinearLayout list = content.findViewById(R.id.speed_sheet_list);
        for (float speed : SPEED_PRESETS) {
            mSheets.addQualityRow(list, speedLabel(speed), Helpers.floatEquals(speed, current), () -> {
                applySpeed(speed);
                dialog.dismiss();
            });
        }

        // Full TV speed dialog: extended 0.25-4x list (long-click path always opens the list).
        content.findViewById(R.id.speed_sheet_more).setOnClickListener(v -> {
            if (!mSheets.isHandingOff(dialog)) {
                mActivity.openPlayerOption(R.id.action_video_speed, true);
                mSheets.handOffSheet(dialog);
            }
        });

        mSheets.showPlayerSheet(dialog);
    }

    /**
     * Apply a speed pick. The engine change fires onSpeedChanged, which VideoStateController
     * already persists (global/per-channel memory); only the per-video State save - the TV
     * dialog's close hook - needs mirroring here. Confirms via snackbar, same as captions.
     */
    private void applySpeed(float speed) {
        mActivity.setSpeed(speed);

        Video video = mActivity.getVideo();
        if (video != null && PlayerData.instance(mActivity).isSpeedPerVideoEnabled()) {
            VideoStateService stateService = VideoStateService.instance(mActivity);
            State state = stateService.getByVideoId(video.videoId);
            if (state != null) {
                stateService.save(new State(state.video, state.positionMs, state.durationMs, speed));
            }
        }

        com.google.android.material.snackbar.Snackbar.make(
                        mActivity.findViewById(android.R.id.content),
                        mActivity.getString(R.string.mobile_speed_toast, speedLabel(speed)),
                        com.google.android.material.snackbar.Snackbar.LENGTH_SHORT)
                .show();
    }

    /** Trailing value for the Speed row: "Normal", "1.5x", ... */
    String currentSpeedLabel() {
        float speed = mActivity.mExoPlayerController != null ? mActivity.mExoPlayerController.getSpeed() : -1;
        return speedLabel(speed <= 0 ? 1f : speed);
    }
}
