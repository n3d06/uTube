package com.newtube.mobile.ui.playback;

import android.text.TextUtils;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.mediaserviceinterfaces.data.NotificationState;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.ChannelHandles;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.common.SubscribedChannels;

import java.util.List;

/**
 * The watch page's header: which video it is about, its title and meta line, the channel, the like and
 * dislike counts, and the description sheet - bound from the {@link Video} first and from its metadata
 * once the first frame is up.
 */
final class WatchHeader {
    private final MobilePlaybackActivity mActivity;
    private TextView mWatchTitle;
    private TextView mWatchMeta;
    private View mWatchMetaRow;
    private TextView mWatchLikeCount;
    private TextView mWatchDislikeCount;
    private ImageView mWatchAvatar;
    /** The avatar, subscribe, like... line, which scrolls sideways. */
    private HorizontalScrollView mActionsScroll;
    private TextView mWatchChannelName;
    /** The channel as the page knows it: its line shows the handle, the description sheet the rest. */
    private String mWatchAuthor;
    private String mWatchSubscribers;
    private String mWatchChannelId;
    private String mWatchChannelIcon;
    /** Over the actions row until this video's own avatar, subscription and counts are bound. */
    private com.newtube.mobile.ui.common.SkeletonView mActionsSkeleton;

    // NEWTUBE(mobile-ttff): the watch header binds from the SINGLE metadata document that
    // SuggestionsController already loads (delivered via PlaybackView.onWatchMetadata), instead of a
    // 2nd getMetadataObserve. Header binding is deferred until the first frame has rendered so it never
    // competes with first-frame render: metadata arriving early is stashed here and applied when
    // the selected video's loading still lifts. Accessed on the UI thread only.
    private final WatchMetadataGate mWatchMetadataGate = new WatchMetadataGate();
    // Separate from the image hold: onStop and sheet openings cancel that hold, but must not strand
    // metadata when an unavailable stream never renders a frame. This one-shot survives onStop.
    private static final long WATCH_METADATA_TIMEOUT_MS = 6_000;
    private final Runnable mReleaseWatchMetadata = this::releaseWatchMetadata;

    private Video mWatchVideo;
    private String mWatchVideoId;
    private String mWatchDescription;
    /** The open description, closed when the video changes (autoplay). */
    @Nullable private BottomSheetDialog mDescriptionSheet;

    WatchHeader(MobilePlaybackActivity activity) {
        mActivity = activity;
    }

    void bindViews() {
        mWatchTitle = mActivity.findViewById(R.id.mobile_watch_title);
        mWatchMeta = mActivity.findViewById(R.id.mobile_watch_meta);
        mWatchMetaRow = mActivity.findViewById(R.id.mobile_watch_meta_row);
        mWatchLikeCount = mActivity.findViewById(R.id.mobile_watch_like_count);
        mWatchDislikeCount = mActivity.findViewById(R.id.mobile_watch_dislike_count);
        mWatchAvatar = mActivity.findViewById(R.id.mobile_watch_avatar);
        mActionsScroll = mActivity.findViewById(R.id.mobile_watch_actions_scroll);
        mWatchChannelName = mActivity.findViewById(R.id.mobile_watch_channel_name);
        mActionsSkeleton = mActivity.findViewById(R.id.mobile_watch_actions_skeleton);
    }

    void setup() {
        // Description sheet (tap the title or the line under it).
        mWatchMetaRow.setOnClickListener(v -> showDescriptionSheet());

        // The avatar opens the channel page. ChannelPresenter resolves the channelId from metadata
        // when the Video doesn't carry one yet, so this works right after a cold open too.
        mWatchAvatar.setOnClickListener(v -> openCurrentChannel());
    }

    void release() {
        Utils.removeCallbacks(mReleaseWatchMetadata);
        Utils.removeCallbacks(mRevealActions);
    }

    /** The video the page is about; null before the first one. */
    @Nullable
    String videoId() {
        return mWatchVideoId;
    }

    @Nullable
    String channelId() {
        return mWatchChannelId;
    }

    /** Offline, nothing will fill them in: no "-" that looks like a broken page. */
    void hideUnsetCounts() {
        if (isCountUnset(mWatchLikeCount)) {
            mWatchLikeCount.setVisibility(View.GONE);
        }
        if (isCountUnset(mWatchDislikeCount)) {
            mWatchDislikeCount.setVisibility(View.GONE);
        }
    }

    /**
     * Bind the watch-page header from the current {@link Video}. Called from
     * {@link MobilePlaybackActivity#setVideo} on every update: the presenter/SuggestionsController
     * calls setVideo() again after folding the loaded metadata (and again after the real
     * Return-YouTube-Dislike counts) into the Video, so the like/dislike/subscriber counts and
     * description fill in as they arrive. A fresh video id additionally resets the header, scrolls
     * back to the top and kicks off a metadata load for the bits not stored on the Video (channel
     * avatar, clean view-count / date line).
     */
    void bindWatchVideo(Video item) {
        if (item == null || mWatchTitle == null) {
            return;
        }

        mWatchVideo = item;
        boolean isNewVideo = !Helpers.equals(item.videoId, mWatchVideoId);

        if (isNewVideo) {
            mWatchVideoId = item.videoId;
            mWatchMetadataGate.open(item.videoId);
            mActivity.mWatchSuggestions.resetRender();
            Utils.removeCallbacks(mReleaseWatchMetadata);
            Utils.postDelayed(mReleaseWatchMetadata, WATCH_METADATA_TIMEOUT_MS);
            mActivity.clearSuggestions();
            resetWatchHeader();
            showActionsSkeleton();
            // A new video closes the comments panel and forgets the old video's comments.
            mActivity.onCommentsVideoChanged(item.videoId);
            if (mActivity.mWatchScroll != null) {
                mActivity.mWatchScroll.scrollTo(0, 0);
            }
            mActionsScroll.scrollTo(0, 0);
            mActionsScroll.fling(0); // a swipe still gliding would pull it away again
        }

        // Never blank a previously shown title on a SAME-video rebind: error-reloads re-enter with
        // a bare Video (title lost) and the fetch that would repopulate it may die on a bad
        // network - keep the last-known-good text. A genuinely new video may reset to empty.
        if (isNewVideo || !TextUtils.isEmpty(item.getTitleFull())) {
            mWatchTitle.setText(item.getTitleFull());
        }
        mActivity.mWatchDownloads.updateDownloadPill();
        // Channel name has the same bare-reload-Video blanking problem as the title above.
        if (isNewVideo || !TextUtils.isEmpty(item.getAuthor())) {
            mWatchAuthor = item.getAuthor();
        }
        if (isNewVideo || item.channelId != null) {
            mWatchChannelId = item.channelId;
        }
        mWatchChannelName.setText(watchChannelLine());
        updateWatchAvatarLabel();

        // Fallback meta line until the metadata load returns a clean "views • date". The
        // second-title leads with the channel name, which stands right before it on the line -
        // strip it so the line reads "1.4M views • 10 months ago" like YouTube's.
        CharSequence second = item.getSecondTitleFull();
        if (mWatchMeta.length() == 0 && !TextUtils.isEmpty(second)) {
            String line = second.toString();
            String author = item.getAuthor();
            if (!TextUtils.isEmpty(author) && line.startsWith(author)) {
                String stripped = line.substring(author.length()).replaceFirst("^\\s*[•·]\\s*", "");
                if (!stripped.isEmpty()) {
                    line = stripped;
                }
            }
            mWatchMeta.setText(line.replaceFirst("(?i)(published|premiered|streamed live) on ", ""));
        }

        if (!TextUtils.isEmpty(item.likeCount)) {
            mWatchLikeCount.setText(item.likeCount);
        }
        // NEWTUBE(ryd-opt-in): also on a same-video bind, so switching the option off hides the count
        // it showed, and a live /next refresh can't paint its estimate.
        if (!showsDislikeCount()) {
            mWatchDislikeCount.setVisibility(View.GONE);
        } else if (!TextUtils.isEmpty(item.dislikeCount)) {
            mWatchDislikeCount.setText(item.dislikeCount);
        }
        if (!TextUtils.isEmpty(item.subscriberCount)) {
            mWatchSubscribers = item.subscriberCount;
        }
        if (!TextUtils.isEmpty(item.description)) {
            mWatchDescription = item.description;
        }
    }

    private void showActionsSkeleton() {
        Utils.removeCallbacks(mRevealActions);
        if (!com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure.hasValidatedNetwork(mActivity)) {
            mActionsSkeleton.reveal(); // a download played offline: no details will come
            return;
        }
        mActionsSkeleton.show();
        Utils.postDelayed(mRevealActions, WATCH_METADATA_TIMEOUT_MS);
    }

    private final Runnable mRevealActions = () -> mActionsSkeleton.reveal();

    private void resetWatchHeader() {
        mWatchDescription = null;
        mWatchSubscribers = null;
        mWatchChannelIcon = null;
        mActivity.mWatchActions.dismissBellSheet(); // it is the old video's channel
        if (mDescriptionSheet != null) {
            mDescriptionSheet.dismiss();
            mDescriptionSheet = null;
        }
        mWatchMeta.setText(null);
        mWatchLikeCount.setText(R.string.mobile_watch_count_placeholder);
        mWatchDislikeCount.setText(R.string.mobile_watch_count_placeholder);
        // NEWTUBE(watch-jump): shown from the start - the Comments card and the
        // "Up next" label used to pop in as metadata/related landed, pushing the page down ~180dp
        // under the person's thumb. Their space is held from the start; only the rare video that
        // turns out to have neither collapses (bindWatchMetadata / onRelatedSkeletonTimeout).
        mWatchAvatar.setImageResource(R.drawable.ic_watch_channel_placeholder);
        mWatchLikeCount.setVisibility(View.VISIBLE);
        // NEWTUBE(ryd-opt-in): no Return YouTube Dislike, no dislike number - just the thumb, as on YouTube.
        mWatchDislikeCount.setVisibility(showsDislikeCount() ? View.VISIBLE : View.GONE);

        mActivity.resetCommentsAndChat();
    }

    void onWatchMetadata(MediaItemMetadata metadata) {
        if (metadata == null) {
            return;
        }

        // NEWTUBE(mobile-ttff): delivered on the metadata load thread by SuggestionsController. Marshal
        // to the UI thread, then either bind now (first frame already rendered) or stash and bind on
        // the new stream's first texture frame. Reset for EVERY new video, including related taps
        // on the reused activity; a session-wide ready flag allowed all later opens to bind early.
        mActivity.runOnUiThread(() -> {
            bindWatchMetadata(mWatchMetadataGate.offer(metadata));
        });
    }

    void releaseWatchMetadata() {
        Utils.removeCallbacks(mReleaseWatchMetadata);
        bindWatchMetadata(mWatchMetadataGate.release());
        // NEWTUBE(motion): the Up-next rows wait until the new video's first frame has come through
        // (STILL_REVEAL_MS). Laying out a dozen fresh rows is a ~15 ms frame on a Pixel 9, and landing
        // in the same frames as the still's fade it stuttered the very first frames of the video.
        // They sit under the video; a tenth of a second later is not something anyone sees.
        final String videoId = mWatchVideoId;
        Utils.removeCallbacks(mReleaseRelatedRender);
        mReleaseRelatedRender = () -> {
            if (Helpers.equals(videoId, mWatchVideoId)) {
                mActivity.mWatchSuggestions.releaseRender();
            }
        };
        Utils.postDelayed(mReleaseRelatedRender, MobilePlaybackActivity.STILL_REVEAL_MS + 20);
    }

    @Nullable
    private Runnable mReleaseRelatedRender;

    private void bindWatchMetadata(MediaItemMetadata metadata) {
        if (metadata == null) {
            return;
        }

        {
            // Clean "views • date" line. YouTube's raw date string arrives as "Published on
            // Jan 14, 2024" / "Premiered ..." - drop the wordy prefix, keep just the date.
            // The title otherwise binds only from setVideo (Video.getTitleFull) - which is empty on
            // bare error-reload Videos. Metadata carries the real title: use it to (re)populate,
            // and fill the controls title too if nothing is showing there.
            if (!TextUtils.isEmpty(metadata.getTitle())) {
                setWatchTextFaded(mWatchTitle, metadata.getTitle());
                if (mActivity.mTitleView != null && TextUtils.isEmpty(mActivity.mTitleView.getText())) {
                    mActivity.mTitleView.setText(metadata.getTitle());
                }
            }

            String views = metadata.getViewCount();
            // NEWTUBE(watch-meta): prefer the relative date ("4 days ago") - the shape the card's own
            // line has, so the swap below doesn't jump. The absolute date is the fallback.
            String relativeDate = metadata.getRelativePublishedDate();
            String date = !TextUtils.isEmpty(relativeDate) ? relativeDate : metadata.getPublishedDate();
            if (date != null) {
                date = date.replaceFirst("(?i)^(published|premiered|streamed live) on ", "");
                // Non-English locales label the date "Data de publicació: 29 de des. 2019" /
                // "Fecha de publicación: ..." - drop the leading "Label:" too. Publish dates
                // never contain a colon themselves, so this can't clip the date.
                String unlabeled = date.replaceFirst("^[^:]{1,40}:\\s*", "");
                if (!unlabeled.isEmpty()) {
                    date = unlabeled;
                }
            }
            String meta;
            if (!TextUtils.isEmpty(views) && !TextUtils.isEmpty(date)) {
                meta = views + com.newtube.mobile.ui.common.MetaSeparator.DOT + date;
            } else if (!TextUtils.isEmpty(views)) {
                meta = views;
            } else {
                meta = date;
            }
            // NEWTUBE(watch-meta): a relative line replaces whatever the card put there - it reads like
            // a feed card's line anyway, and the card's line isn't always views + date (a download
            // shows "144p • 8.8 MB", a signed-out Subscriptions card "1.6M • Thu Sep 3 2026"). An
            // absolute-only answer fills just an empty line: swapping a card's "4 days ago" for
            // "Sep 20, 2026" a second after opening was the jump UX-14 removed.
            if (!TextUtils.isEmpty(meta)
                    && (!TextUtils.isEmpty(relativeDate) || mWatchMeta.length() == 0)) {
                setWatchTextFaded(mWatchMeta, meta);
            }

            String description = metadata.getDescription();
            if (!TextUtils.isEmpty(description)) {
                mWatchDescription = description;
            }

            if (!TextUtils.isEmpty(metadata.getAuthor())) {
                mWatchAuthor = metadata.getAuthor();
            }
            if (metadata.getChannelId() != null) {
                mWatchChannelId = metadata.getChannelId();
            }
            setWatchTextFaded(mWatchChannelName, watchChannelLine());
            updateWatchAvatarLabel();
            if (mWatchChannelId != null && mWatchChannelId.startsWith("UC")) {
                ChannelHandles.request(mActivity, mWatchChannelId, channelId -> {
                    if (channelId.equals(mWatchChannelId) && !mActivity.isDestroyed()) {
                        setWatchTextFaded(mWatchChannelName, watchChannelLine());
                    }
                });
            }

            if (!TextUtils.isEmpty(metadata.getSubscriberCount())) {
                mWatchSubscribers = metadata.getSubscriberCount();
            }
            rememberBell(metadata);

            setChannelIcon(metadata.getAuthorImageUrl());

            // Counts: prefer the real values already synced onto the Video; fall back to metadata.
            if (isCountUnset(mWatchLikeCount) && !TextUtils.isEmpty(metadata.getLikeCount())) {
                setWatchTextFaded(mWatchLikeCount, metadata.getLikeCount());
            }
            // NEWTUBE(ryd-opt-in): metadata's dislike count is only an estimate from the likes.
            if (showsDislikeCount() && isCountUnset(mWatchDislikeCount)
                    && !TextUtils.isEmpty(metadata.getDislikeCount())) {
                mWatchDislikeCount.setText(metadata.getDislikeCount());
            }

            // Initial like/dislike/subscribe button states (also pushed by PlayerUIController.onMetadata).
            mActivity.setButtonState(R.id.action_thumbs_up,
                    metadata.getLikeStatus() == MediaItemMetadata.LIKE_STATUS_LIKE ? PlayerUI.BUTTON_ON : PlayerUI.BUTTON_OFF);
            mActivity.setButtonState(R.id.action_thumbs_down,
                    metadata.getLikeStatus() == MediaItemMetadata.LIKE_STATUS_DISLIKE ? PlayerUI.BUTTON_ON : PlayerUI.BUTTON_OFF);
            mActivity.setButtonState(R.id.action_subscribe, metadata.isSubscribed() ? PlayerUI.BUTTON_ON : PlayerUI.BUTTON_OFF);

            mActivity.bindCommentsAndChat(metadata);

            Utils.removeCallbacks(mRevealActions);
            mActionsSkeleton.reveal();
        }
    }

    /**
     * NEWTUBE(motion): the page's lines settle as the video's details arrive (right after its first
     * frame): the card's short title becomes the full one, "-" becomes "5.4K", the channel line gets
     * its subscriber count. Swapped in one frame, that was a flurry of pops; a line whose text really
     * changes now fades in (150 ms), all of them in the same frame, so it reads as one settle.
     */
    static void setWatchTextFaded(@Nullable TextView view, CharSequence text) {
        if (view == null || TextUtils.equals(view.getText(), text)) {
            return;
        }
        view.setText(text);
        if (!view.isShown()) {
            return;
        }
        view.animate().cancel();
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(Motion.FADE_IN_MS).setInterpolator(Motion.STANDARD).start();
    }

    /** "@handle", or the channel's name while (or if) it has none. */
    private CharSequence watchChannelLine() {
        String handle = ChannelHandles.get(mActivity, mWatchChannelId);
        return handle != null ? handle : mWatchAuthor != null ? mWatchAuthor : "";
    }

    private void updateWatchAvatarLabel() {
        mWatchAvatar.setContentDescription(TextUtils.isEmpty(mWatchAuthor) ? mActivity.getString(R.string.open_channel)
                : mActivity.getString(R.string.mobile_card_go_to_channel, mWatchAuthor));
    }

    /** The channel for its bell; null while unknown, or when it cannot have one. */
    @Nullable
    SubscribedChannels.Channel watchChannel() {
        if (mWatchChannelId == null || !mWatchChannelId.startsWith("UC")) {
            return null;
        }
        SubscribedChannels.Channel known = SubscribedChannels.find(mWatchChannelId);
        return known != null ? known : SubscribedChannels.channel(mWatchChannelId,
                mWatchAuthor != null ? mWatchAuthor : "", mWatchChannelIcon);
    }

    /** The video's own data names the bell's state: no request of its own for the pill's icon. */
    private void rememberBell(MediaItemMetadata metadata) {
        SubscribedChannels.Channel channel = watchChannel();
        List<NotificationState> states = metadata.getNotificationStates();
        if (channel == null || !metadata.isSubscribed() || states == null || states.size() != 3
                || SubscribedChannels.getBell(channel) != -1) { // a kept page may be older than that
            return;
        }
        for (int i = 0; i < states.size(); i++) {
            if (states.get(i).isSelected()) {
                SubscribedChannels.setBell(channel, i);
                return;
            }
        }
    }

    void setChannelIcon(String iconUrl) {
        mActivity.runOnUiThread(() -> {
            mWatchChannelIcon = iconUrl;
            if (mWatchAvatar == null) {
                return;
            }
            if (TextUtils.isEmpty(iconUrl)) {
                mWatchAvatar.setImageResource(R.drawable.ic_watch_channel_placeholder);
            } else {
                Glide.with(mActivity)
                        .load(iconUrl)
                        .circleCrop()
                        .placeholder(R.drawable.ic_watch_channel_placeholder)
                        .error(R.drawable.ic_watch_channel_placeholder)
                        // NEWTUBE(motion): cross-fade from the placeholder (network loads only).
                        .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
                                .withCrossFade((int) Motion.FADE_IN_MS))
                        .into(mWatchAvatar);
            }
        });
    }

    private boolean showsDislikeCount() {
        return PlayerTweaksData.instance(mActivity).isReturnYouTubeDislikeEnabled();
    }

    private boolean isCountUnset(TextView view) {
        CharSequence text = view.getText();
        return TextUtils.isEmpty(text) || mActivity.getString(R.string.mobile_watch_count_placeholder).contentEquals(text);
    }

    private void showDescriptionSheet() {
        boolean isLoading = mActivity.mWatchSuggestions.isRelatedLoading();
        if (TextUtils.isEmpty(mWatchDescription) && isLoading || mDescriptionSheet != null) {
            return; // a video without one still has its whole title to show
        }

        StringBuilder meta = new StringBuilder();
        if (!TextUtils.isEmpty(mWatchAuthor)) {
            meta.append(mWatchAuthor);
        }
        if (!TextUtils.isEmpty(mWatchSubscribers)) {
            meta.append(meta.length() > 0 ? com.newtube.mobile.ui.common.MetaSeparator.DOT : "")
                    .append(mWatchSubscribers);
        }
        // A live stream has none of those numbers on YouTube either: its line says how many watch.
        boolean hasFacts = mWatchVideo != null && !mWatchVideo.isLive;
        BottomSheetDialog dialog = DescriptionSheet.create(mActivity, mWatchTitle.getText(), meta, mWatchMeta.getText(),
                hasFacts ? mWatchVideoId : null,
                mWatchDescription != null ? mWatchDescription : "", mActivity.sheetHeightUnderVideo(),
                mActivity.mExoPlayerController != null ? mActivity.mExoPlayerController.getDurationMs() : 0,
                new DescriptionSheet.Listener() {
                    @Override
                    public void onTimestampClicked(long positionMs) {
                        mActivity.seekFromList(positionMs, null);
                    }

                    @Override
                    public void onHashtagClicked(String hashtag) {
                        // The video goes on in the mini player, as when a channel is opened.
                        MiniPlayerBridge.prepareNavigation(mActivity);
                        SearchPresenter.instance(mActivity).startSearch(hashtag);
                    }

                    @Override
                    public Runnable channelAction() {
                        return WatchHeader.this::openCurrentChannel;
                    }
                });
        dialog.setOnDismissListener(d -> {
            if (mDescriptionSheet == d) {
                mDescriptionSheet = null;
            }
        });
        mDescriptionSheet = dialog;
        mActivity.showPlayerSheet(dialog);
    }

    /** Watch-page channel avatar tap → the mobile channel screen. Same routing as the card menu's
     *  "Open channel" entry; playback stays alive behind the channel screen (the pending-view
     *  flag in onUserLeaveHint keeps auto-PiP from hijacking the in-app navigation). */
    private void openCurrentChannel() {
        Video video = mActivity.getVideo();
        if (video == null || !ChannelPresenter.canOpenChannel(video)) {
            return;
        }
        // Channel-id lookup may be asynchronous. Mark the route now, but detach/activate the live
        // mini session only when MobileChannelActivity is actually created; a failed lookup leaves
        // the watch page untouched.
        MiniPlayerBridge.prepareNavigation(mActivity);
        MediaServiceManager.chooseChannelPresenter(mActivity, video);
    }
}
