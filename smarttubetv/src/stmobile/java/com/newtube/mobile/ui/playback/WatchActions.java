package com.newtube.mobile.ui.playback;

import android.content.Intent;
import android.text.TextUtils;
import android.util.SparseIntArray;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;
import com.newtube.mobile.ui.browse.ChannelBellSheet;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.common.SubscribedChannels;

/**
 * The watch page's action buttons: Like, Dislike, Subscribe (and its bell), Share, Save - what a tap
 * does, and the state every player button has (some of those are rows of the gear menu).
 */
final class WatchActions {
    private final MobilePlaybackActivity mActivity;
    private View mWatchLike;
    private ImageView mWatchLikeIcon;
    private View mWatchDislike;
    private ImageView mWatchDislikeIcon;
    private View mWatchShare;
    private View mWatchSave;
    private ImageView mWatchSaveIcon;
    private TextView mWatchSaveLabel;
    private View mWatchSubscribe;
    private TextView mWatchSubscribeLabel;
    private ImageView mWatchBell;
    private View mWatchBellChevron;
    private ChannelBellSheet mBellSheet;

    // Like/Dislike/Subscribe visual state, keyed by R.id.action_*.
    private final SparseIntArray mButtonStates = new SparseIntArray();

    WatchActions(MobilePlaybackActivity activity) {
        mActivity = activity;
    }

    void bindViews() {
        mWatchLike = mActivity.findViewById(R.id.mobile_watch_like);
        ((View) mWatchLike.getParent()).setClipToOutline(true); // the halves' ripples, to the pill
        mWatchLikeIcon = mActivity.findViewById(R.id.mobile_watch_like_icon);
        mWatchDislike = mActivity.findViewById(R.id.mobile_watch_dislike);
        mWatchDislikeIcon = mActivity.findViewById(R.id.mobile_watch_dislike_icon);
        mWatchShare = mActivity.findViewById(R.id.mobile_watch_share);
        mWatchSave = mActivity.findViewById(R.id.mobile_watch_save);
        mWatchSaveIcon = mActivity.findViewById(R.id.mobile_watch_save_icon);
        mWatchSaveLabel = mActivity.findViewById(R.id.mobile_watch_save_label);
        mWatchSubscribe = mActivity.findViewById(R.id.mobile_watch_subscribe);
        mWatchSubscribeLabel = mActivity.findViewById(R.id.mobile_watch_subscribe_label);
        mWatchBell = mActivity.findViewById(R.id.mobile_watch_bell);
        mWatchBellChevron = mActivity.findViewById(R.id.mobile_watch_bell_chevron);
    }

    void setup() {
        // Actions row. Like/Dislike/Subscribe go through the presenter's onButtonClicked vocabulary
        // (R.id.action_*); the controller flips the visual state back via setButtonState. Share fires
        // a plain ACTION_SEND of the video url (per brief), independent of the presenter.
        // NEWTUBE(snackbar): signed out, Like/Dislike/Save explain themselves with a Sign in action
        // (WatchActionFeedback); Subscribe confirms with the channel's name and Undo.
        mWatchLike.setOnClickListener(v -> {
            if (!WatchActionFeedback.blockIfSignedOut(mActivity, R.string.mobile_sign_in_to_rate)) {
                onRateTapped(R.id.action_thumbs_up);
            }
        });
        mWatchDislike.setOnClickListener(v -> {
            if (!WatchActionFeedback.blockIfSignedOut(mActivity, R.string.mobile_sign_in_to_rate)) {
                onRateTapped(R.id.action_thumbs_down);
            }
        });
        mWatchSubscribe.setOnClickListener(v -> onSubscribeTapped());
        SubscribedChannels.init(mActivity);
        mBellSheet = new ChannelBellSheet(mActivity, new ChannelBellSheet.Listener() {
            @Override
            public void onBellChanged(SubscribedChannels.Channel channel) {
                updateButtonVisual(R.id.action_subscribe, getButtonState(R.id.action_subscribe));
            }

            @Override
            public void onUnsubscribe(SubscribedChannels.Channel channel) {
                if (Helpers.equals(channel.id, mActivity.mWatchHeader.channelId())
                        && getButtonState(R.id.action_subscribe) == PlayerUI.BUTTON_ON) {
                    toggleSubscription();
                }
            }
        });
        mWatchShare.setOnClickListener(v -> shareCurrentVideo());
        // Save opens the same add/remove-from-playlist sheet as gear -> More -> Save to playlist.
        mWatchSave.setOnClickListener(v -> {
            if (!WatchActionFeedback.blockIfSignedOut(mActivity, R.string.msg_sign_in_to_save)) {
                mActivity.openPlayerOption(R.id.action_playlist_add, false);
            }
        });
    }

    void dismissBellSheet() {
        if (mBellSheet != null) {
            mBellSheet.dismiss();
        }
    }

    int getButtonState(int buttonId) {
        if (buttonId == R.id.action_thumbs_up
                || buttonId == R.id.action_thumbs_down
                || buttonId == R.id.action_subscribe
                || buttonId == R.id.action_chat
                // Overflow-menu toggles: track state so the reused controllers can flip them and
                // the menu can reflect On/Off. setButtonState() already stores every id it receives.
                || buttonId == R.id.action_repeat
                || buttonId == R.id.action_video_stats
                || buttonId == R.id.action_playlist_add
                || buttonId == R.id.action_rotate
                || buttonId == R.id.action_sound_off
                // CC toggle state: kept in sync by the controller (onMetadata ->
                // setSubtitleButtonState) and by applyCaptionFormat(); rendered as the overlay
                // CC button's tint.
                || buttonId == R.id.lb_control_closed_captioning) {
            return mButtonStates.get(buttonId, PlayerUI.BUTTON_OFF);
        }
        return PlayerUI.BUTTON_DISABLED;
    }

    void setButtonState(int buttonId, int buttonState) {
        mButtonStates.put(buttonId, buttonState);
        mActivity.runOnUiThread(() -> updateButtonVisual(buttonId, buttonState));
    }

    /** Route Like / Dislike / Subscribe through the presenter's onButtonClicked vocabulary. */
    private void onActionButtonClicked(int actionId) {
        if (mActivity.mPresenter == null) {
            return;
        }

        int currentState = getButtonState(actionId);
        if (currentState == PlayerUI.BUTTON_DISABLED) {
            currentState = PlayerUI.BUTTON_OFF;
        }

        // The controller performs the toggle and calls setButtonState() back with the new state.
        mActivity.mPresenter.onButtonClicked(actionId, currentState);
    }

    /**
     * Like/Dislike (signed in), confirmed like every other watch-page action. The controller flips
     * the state synchronously when it sends the rating; an unchanged state means it didn't (the
     * video's data isn't in yet), which the phone says instead of a silent tap.
     */
    private void onRateTapped(int actionId) {
        int stateBefore = getButtonState(actionId);
        int ratingBefore = currentRating();
        onActionButtonClicked(actionId);
        int stateAfter = getButtonState(actionId);
        if (stateAfter == stateBefore) {
            WatchActionFeedback.rateNotReady(mActivity);
            return;
        }
        int ratingAfter = currentRating();
        // NEWTUBE(haptics): the tap took effect - a click and a pop of the thumb, like YouTube's.
        boolean like = actionId == R.id.action_thumbs_up;
        Haptics.click(like ? mWatchLike : mWatchDislike);
        Motion.pop(like ? mWatchLikeIcon : mWatchDislikeIcon);
        WatchActionFeedback.confirmRating(mActivity, like, stateAfter == PlayerUI.BUTTON_ON,
                undoRating(ratingBefore, ratingAfter));
    }

    private int currentRating() {
        return RatingUndo.rating(getButtonState(R.id.action_thumbs_up) == PlayerUI.BUTTON_ON,
                getButtonState(R.id.action_thumbs_down) == PlayerUI.BUTTON_ON);
    }

    /**
     * Undo puts back the rating from before the tap (liked -> Dislike -> Undo is liked again, not
     * unrated), only on the video it confirmed - the Snackbar outlives a switch to an Up next video
     * on this same screen - and only while the thumbs still show what the tap left.
     */
    private Runnable undoRating(int ratingBefore, int ratingAfter) {
        String videoId = currentVideoId();
        return () -> {
            if (videoId == null || !videoId.equals(currentVideoId()) || currentRating() != ratingAfter) {
                return;
            }
            int tap = RatingUndo.tapFor(ratingAfter, ratingBefore, R.id.action_thumbs_up, R.id.action_thumbs_down);
            if (tap != 0) {
                onActionButtonClicked(tap);
            }
        };
    }

    /** Subscribe's Undo: re-tap it, on the same video and while it still shows {@code stateAfter}. */
    private Runnable undoOnThisVideo(int actionId, int stateAfter) {
        String videoId = currentVideoId();
        return () -> {
            if (videoId != null && videoId.equals(currentVideoId()) && getButtonState(actionId) == stateAfter) {
                onActionButtonClicked(actionId);
            }
        };
    }

    @Nullable
    private String currentVideoId() {
        Video video = mActivity.getVideo();
        return video != null ? video.videoId : null;
    }

    /** Subscribed: the bell's sheet, which also unsubscribes. Signed out a subscription has no bell. */
    private void onSubscribeTapped() {
        SubscribedChannels.Channel channel = mActivity.mWatchHeader.watchChannel();
        if (getButtonState(R.id.action_subscribe) == PlayerUI.BUTTON_ON && channel != null
                && YouTubeSignInService.instance().isSigned()) {
            mBellSheet.open(channel);
        } else {
            toggleSubscription();
        }
    }

    /** Subscribe/Unsubscribe, confirmed only when the controller actually flipped the state. */
    private void toggleSubscription() {
        int before = getButtonState(R.id.action_subscribe);
        onActionButtonClicked(R.id.action_subscribe);
        int after = getButtonState(R.id.action_subscribe); // set synchronously by the controller
        if (after != before) {
            mBellSheet.forgetStates();
            Haptics.click(mWatchSubscribe);
            Video video = mActivity.getVideo();
            WatchActionFeedback.confirmSubscription(mActivity, after == PlayerUI.BUTTON_ON,
                    video != null ? video.getAuthor() : null,
                    undoOnThisVideo(R.id.action_subscribe, after));
        }
    }

    void updateButtonVisual(int buttonId, int buttonState) {
        boolean on = buttonState == PlayerUI.BUTTON_ON;

        if (buttonId == R.id.action_thumbs_up && mWatchLikeIcon != null) {
            // NEWTUBE(icons): filled while on, outlined while off, both in the text colour - the
            // CC button's language. A red tint on the active thumb broke the no-tints rule.
            mWatchLikeIcon.setImageResource(on ? R.drawable.ic_watch_thumb_up : R.drawable.ic_watch_thumb_up_outline);
            if (mWatchLike != null) {
                mWatchLike.setSelected(on);
            }
        } else if (buttonId == R.id.action_thumbs_down && mWatchDislikeIcon != null) {
            mWatchDislikeIcon.setImageResource(on ? R.drawable.ic_watch_thumb_down : R.drawable.ic_watch_thumb_down_outline);
            if (mWatchDislike != null) {
                mWatchDislike.setSelected(on);
            }
        } else if (buttonId == R.id.lb_control_closed_captioning && mActivity.mSubtitlesButton != null) {
            // YouTube-style: filled CC glyph while captions are on, outlined while off.
            mActivity.mSubtitlesButton.setImageResource(on ? R.drawable.ic_player_cc : R.drawable.ic_player_cc_off);
        } else if (buttonId == R.id.action_playlist_add && mWatchSaveIcon != null) {
            // In at least one playlist -> check glyph + "Saved", like YouTube's filled Save.
            mWatchSaveIcon.setImageResource(on ? R.drawable.ic_mobile_check : R.drawable.ic_player_playlist_add);
            if (mWatchSaveLabel != null) {
                mWatchSaveLabel.setText(on ? R.string.mobile_watch_saved : R.string.mobile_watch_save);
            }
        } else if (buttonId == R.id.action_subscribe && mWatchSubscribe != null) {
            // NEWTUBE(theme): the main-action pill while not subscribed (white on the dark page,
            // near-black on the light one), a quiet one with the bell once subscribed.
            mWatchSubscribe.setActivated(on);
            mWatchSubscribe.setContentDescription(mActivity.getString(on
                    ? R.string.mobile_watch_subscribed : R.string.mobile_watch_subscribe));
            mWatchSubscribeLabel.setVisibility(on ? View.GONE : View.VISIBLE);
            mWatchBell.setVisibility(on ? View.VISIBLE : View.GONE);
            mWatchBellChevron.setVisibility(on ? View.VISIBLE : View.GONE);
            SubscribedChannels.Channel channel = mActivity.mWatchHeader.watchChannel();
            mWatchBell.setImageResource(channel != null
                    ? ChannelBellSheet.icon(channel) : R.drawable.ic_channel_bell);
        }
    }

    private void shareCurrentVideo() {
        Video video = mActivity.getVideo();
        if (video == null || TextUtils.isEmpty(video.videoId)) {
            return;
        }

        String url = "https://youtu.be/" + video.videoId;
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_SUBJECT, mActivity.getString(R.string.mobile_watch_share_subject));
        intent.putExtra(Intent.EXTRA_TEXT, url);
        mActivity.startActivity(Intent.createChooser(intent, mActivity.getString(R.string.mobile_watch_share)));
    }
}
