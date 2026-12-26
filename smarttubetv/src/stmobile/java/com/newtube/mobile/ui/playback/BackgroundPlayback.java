package com.newtube.mobile.ui.playback;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.IBinder;

/**
 * The player's binding to the background-playback foreground service (media session +
 * notification; reuses THE ACTIVITY's player, see {@link MobilePlaybackService}).
 */
final class BackgroundPlayback {
    private final MobilePlaybackActivity mActivity;
    private MobilePlaybackService mPlaybackService;
    private boolean mServiceBound;

    BackgroundPlayback(MobilePlaybackActivity activity) {
        mActivity = activity;
    }

    void attachPlayer() {
        if (mServiceBound && mPlaybackService != null) {
            mPlaybackService.attachPlayer(mActivity.mPlayer, mActivity.mPresenter, buildContentIntent());
        } else {
            bind();
        }
    }

    void detachPlayer() {
        if (mPlaybackService != null) {
            mPlaybackService.detachPlayer();
        }
    }

    void ensureForeground() {
        if (mPlaybackService != null) {
            mPlaybackService.ensureForeground();
        }
    }

    private final ServiceConnection mServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            mPlaybackService = ((MobilePlaybackService.LocalBinder) binder).getService();
            mServiceBound = true;
            if (mActivity.mPlayer != null) {
                mPlaybackService.attachPlayer(mActivity.mPlayer, mActivity.mPresenter, buildContentIntent());
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mPlaybackService = null;
            mServiceBound = false;
        }
    };

    private void bind() {
        Intent intent = new Intent(mActivity, MobilePlaybackService.class);
        // startService keeps it alive independently of the binding so audio survives backgrounding;
        // safe to call here because the player is created while this Activity is in the foreground.
        try {
            mActivity.startService(intent);
        } catch (Exception e) {
            // Background start restrictions - fall back to bind-only (audio still survives while bound).
        }
        mActivity.bindService(intent, mServiceConnection, Context.BIND_AUTO_CREATE);
    }

    void unbind() {
        if (mServiceBound) {
            try {
                mActivity.unbindService(mServiceConnection);
            } catch (Exception e) {
                // not bound
            }
            mServiceBound = false;
        }
        try {
            mActivity.stopService(new Intent(mActivity, MobilePlaybackService.class));
        } catch (Exception e) {
            // ignore
        }
        mPlaybackService = null;
    }

    private PendingIntent buildContentIntent() {
        Intent intent = new Intent(mActivity, MobilePlaybackActivity.class);
        // REORDER_TO_FRONT: the player may sit BELOW Browse in the shared task (mini-player);
        // a notification tap must surface the existing instance, not stack a duplicate.
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getActivity(mActivity, 0, intent, piFlags);
    }
}
