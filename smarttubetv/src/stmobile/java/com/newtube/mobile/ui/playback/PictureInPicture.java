package com.newtube.mobile.ui.playback;

import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.graphics.Rect;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.util.Rational;

import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.tv.BuildConfig;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * What the player asks of the system for its Picture-in-Picture window: the params (auto-enter,
 * aspect ratio, source rect, the play/pause action and its receiver), and the orientation request
 * dropped for the length of a PiP stint.
 *
 * <p>Entering and leaving PiP - the state flags the whole player reads, the video-only layout and
 * the mode callback - stays in {@link MobilePlaybackActivity}.</p>
 */
final class PictureInPicture {
    // Picture-in-Picture play/pause RemoteAction wiring.
    private static final String ACTION_PIP_TOGGLE = "com.newtube.mobile.action.PIP_TOGGLE";
    private static final int PIP_REQUEST_TOGGLE = 700;
    /** Sentinel for {@link #mPrePipOrientation}: no orientation was captured. */
    private static final int ORIENTATION_NONE = Integer.MIN_VALUE;
    private BroadcastReceiver mPipReceiver;

    /**
     * Requested orientation captured when a PiP stint began, restored when it ends;
     * {@link #ORIENTATION_NONE} when there was nothing to restore.
     *
     * <p>A landscape lock must never ride into the pinned task.
     * {@link MobilePlaybackActivity#toggleFullscreen()} sets
     * SCREEN_ORIENTATION_SENSOR_LANDSCAPE and nothing used to clear it, so going fullscreen and then
     * leaving the app produced a pinned task whose activity still demanded landscape. The expand
     * transition then could not complete at all: the window stayed {@code mode=pinned} with
     * {@code requestedOrientation=SCREEN_ORIENTATION_SENSOR_LANDSCAPE} forever, ignoring both taps
     * and an explicit relaunch, while rendering sideways against a portrait display. Reproduced on a
     * Pixel 9 (Android 16) as: fullscreen -&gt; home -&gt; the PiP window can no longer be opened.</p>
     */
    private int mPrePipOrientation = ORIENTATION_NONE;

    private final MobilePlaybackActivity mActivity;

    PictureInPicture(MobilePlaybackActivity activity) {
        mActivity = activity;
    }

    @RequiresApi(Build.VERSION_CODES.O)
    PictureInPictureParams buildPipParams() {
        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();

        builder.setAspectRatio(getVideoAspectRatio());

        // Smooth expand/collapse animation anchored on the current video box. Skip while already
        // pinned: the video area's global rect is then in PiP-window coordinates (observed pushing
        // an off-screen hint mid-PiP), and the entry hint the system captured stays valid anyway.
        if (mActivity.mVideoArea != null && !mActivity.mIsInPip) {
            Rect sourceRect = new Rect();
            mActivity.mVideoArea.getGlobalVisibleRect(sourceRect);
            if (!sourceRect.isEmpty()) {
                builder.setSourceRectHint(sourceRect);
            }
        }

        builder.setActions(java.util.Collections.singletonList(buildPlayPauseAction()));

        // Android 12+ gesture navigation does NOT deliver onUserLeaveHint in time for the home
        // gesture, so the manual enterPipMode() path never fires there (observed on the emulator:
        // KEYCODE_HOME entered PiP, the swipe-home gesture didn't). The modern mechanism - and the
        // one the official YouTube app uses for its seamless shrink-into-PiP - is auto-enter: the
        // params carry a standing "PiP me when the user leaves" flag, kept in sync with the play
        // state by updatePipActions() so a paused/ended video doesn't PiP (matches YouTube).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(shouldAutoEnterPip());
        }

        return builder.build();
    }

    /**
     * Auto-enter PiP is armed only while something is actually playing (or about to resume after a
     * rebuffer: playWhenReady covers both, so a home-press during buffering still PiPs, like
     * YouTube) and we're not mid-hand-off to the in-app mini-player.
     *
     * <p>{@link MobilePlaybackActivity#mIsResumed} is what keeps auto-enter tied to a real user
     * departure. The standing flag is refreshed whenever the play state changes, so without it a video that reaches
     * playWhenReady while this Activity sits in the background arms auto-enter from the background
     * - and the system, seeing an already-departed activity, drops it straight into PiP. Observed on
     * a Pixel 9 as: open a video by intent while a PiP session is up, and ~7s later (the moment the
     * new video became ready) the freshly expanded player bounced back into a PiP window on its own,
     * which reads as "the video opened in a corner of the screen".</p>
     */
    private boolean shouldAutoEnterPip() {
        return !mActivity.mSuppressAutoPip
                && !mActivity.mDismissDragActive
                && mActivity.mIsResumed
                && !mActivity.isFinishing()
                && !mActivity.mIsEnded
                && mActivity.mExoPlayerController != null
                && mActivity.mExoPlayerController.getPlayWhenReady()
                // NEWTUBE(background-mode): never armed while the user's choice is "Only audio".
                && BackgroundModePolicy.autoEnterPip(mActivity.getBackgroundMode());
    }

    /** Video aspect ratio for the PiP window, clamped to the range Android accepts (~0.42..2.39). */
    private Rational getVideoAspectRatio() {
        int width = 16;
        int height = 9;

        if (mActivity.mPlayer != null && mActivity.mPlayer.getVideoFormat() != null
                && mActivity.mPlayer.getVideoFormat().height > 0) {
            width = mActivity.mPlayer.getVideoFormat().width;
            height = mActivity.mPlayer.getVideoFormat().height;
        }

        float ratio = (float) width / height;
        if (ratio < 0.5f) {
            return new Rational(1, 2);
        }
        if (ratio > 2.3f) {
            return new Rational(23, 10);
        }
        return new Rational(width, height);
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private RemoteAction buildPlayPauseAction() {
        boolean playing = mActivity.mExoPlayerController != null
                && mActivity.mExoPlayerController.getPlayWhenReady() && !mActivity.mIsEnded;

        int iconRes = playing ? R.drawable.ic_player_pause : R.drawable.ic_player_play;
        int labelRes = playing ? R.string.mobile_player_pause : R.string.mobile_player_play;

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);

        PendingIntent intent = PendingIntent.getBroadcast(
                mActivity,
                PIP_REQUEST_TOGGLE,
                new Intent(ACTION_PIP_TOGGLE).setPackage(mActivity.getPackageName()),
                piFlags);

        Icon icon = Icon.createWithResource(mActivity, iconRes);
        return new RemoteAction(icon, mActivity.getString(labelRes), mActivity.getString(labelRes), intent);
    }

    /**
     * Push fresh PiP params to the system. In PiP this updates the play/pause action icon; OUTSIDE
     * PiP it keeps the standing auto-enter flag + aspect ratio + source rect current, which is what
     * makes the Android 12+ home-gesture auto-PiP fire (the system reads these params at leave time
     * - they must already be set, there is no callback to set them in).
     */
    void updatePipActions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !Helpers.isPictureInPictureSupported(mActivity)) {
            return;
        }
        // A closed PiP finishes the player while play-state changes still arrive; the system
        // refuses params for a finishing activity (IllegalStateException), and there is nothing
        // left to arm.
        if (mActivity.isFinishing() || mActivity.isDestroyed()) {
            return;
        }
        try {
            if (BuildConfig.DEBUG) {
                // Fires on every play-state change - debug only. This is the line that showed the
                // auto-enter flag being disarmed ~120ms AFTER the home gesture had already latched
                // it, which is what made the whole app render inside the PiP window.
                mActivity.logPip("params autoEnter=" + (shouldAutoEnterPip() ? "y" : "n")
                        + " suppress=" + mActivity.mSuppressAutoPip + " drag=" + mActivity.mDismissDragActive
                        + " resumed=" + mActivity.mIsResumed + " miniActive=" + MiniPlayerBridge.isActive());
            }
            mActivity.setPictureInPictureParams(buildPipParams());
        } catch (Exception e) {
            mActivity.logPip("params-error error=" + e.getClass().getSimpleName());
        }
    }

    void registerPipReceiver() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || mPipReceiver != null) {
            return;
        }

        mPipReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent != null && ACTION_PIP_TOGGLE.equals(intent.getAction())) {
                    mActivity.togglePlayPause();
                    updatePipActions();
                }
            }
        };

        // Internal-only broadcast; must be flagged not-exported on API 34+.
        ContextCompat.registerReceiver(mActivity, mPipReceiver,
                new IntentFilter(ACTION_PIP_TOGGLE), ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    void unregisterPipReceiver() {
        if (mPipReceiver != null) {
            try {
                mActivity.unregisterReceiver(mPipReceiver);
            } catch (Exception e) {
                // not registered
            }
            mPipReceiver = null;
        }
    }

    /**
     * Drop any forced orientation for the duration of a PiP stint. A PiP window is sized by its
     * aspect ratio, never by the activity's orientation request, so nothing is lost while pinned -
     * but leaving the request in place wedges the task in {@code mode=pinned} (see
     * {@link #mPrePipOrientation}). The resting {@code FREE_ORIENTATION} is dropped and put back
     * too, which keeps the pinned task exactly as it was when the rest state was UNSPECIFIED.
     */
    void releaseOrientationLockForPip() {
        int requested = mActivity.getRequestedOrientation();
        if (requested == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
            mPrePipOrientation = ORIENTATION_NONE;
            return;
        }

        mPrePipOrientation = requested;
        mActivity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        mActivity.logPip("orientation-released requested=" + requested);
    }

    void forgetOrientationLock() {
        mPrePipOrientation = ORIENTATION_NONE;
    }

    /**
     * Put the pre-PiP orientation back once the watch UI returns, so expanding a video that was
     * left in fullscreen lands back in fullscreen. Deliberately posted: re-asserting the lock while
     * the PiP-to-fullscreen transition is still running makes the window rotate mid-animation.
     */
    void restoreOrientationLockAfterPip() {
        if (mPrePipOrientation == ORIENTATION_NONE) {
            return;
        }

        final int restore = mPrePipOrientation;
        mPrePipOrientation = ORIENTATION_NONE;

        if (mActivity.mVideoArea == null) {
            mActivity.setRequestedOrientation(restore);
            return;
        }
        mActivity.mVideoArea.post(() -> {
            // A second PiP entry (or a finish) may have overtaken this post.
            if (mActivity.mIsInPip || mActivity.isFinishing()) {
                return;
            }
            mActivity.setRequestedOrientation(restore);
            mActivity.logPip("orientation-restored requested=" + restore);
        });
    }
}
