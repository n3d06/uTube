package com.newtube.mobile.ui.playback;

import android.content.res.Configuration;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.mediaserviceinterfaces.data.PlaylistInfo;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.MobileGrid;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.dialog.MaxHeightRecyclerView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Suggestions: the related / up-next list in the portrait watch page, and the queue card over it.
 *
 * <p>The SuggestionsController feeds this. On each new video it calls clearSuggestions() then
 * updateSuggestions(group) once per row (chapters/queue/related). We flatten all non-chapter
 * rows into a single related list keyed by group id (LinkedHashMap preserves delivery order),
 * so continuations (ACTION_APPEND, same id) append to that row. isSuggestionsShown() returns
 * false so the controller always (re)populates suggestions for the current video (the mobile
 * watch page rebuilds them per video rather than preserving a TV-style focused row).</p>
 */
final class WatchSuggestions {
    private final MobilePlaybackActivity mActivity;
    private TextView mWatchRelatedLabel;
    private com.newtube.mobile.ui.common.SkeletonView mRelatedSkeleton;
    private RecyclerView mWatchRelated;
    private RelatedVideoAdapter mRelatedAdapter;
    private final DeferredPlaybackUi mRelatedRenderGate = new DeferredPlaybackUi();

    // Suggestions store: id -> accumulated videos (LinkedHashMap keeps delivery/row order).
    private final LinkedHashMap<Integer, List<Video>> mSuggestionVideos = new LinkedHashMap<>();
    private final LinkedHashMap<Integer, VideoGroup> mSuggestionGroups = new LinkedHashMap<>();
    private final List<Video> mRelatedVideos = new ArrayList<>();
    private Video mLastPagedVideo;

    // Queue card ("Playing from <playlist>"). The queue row is one of the suggestion groups: the
    // one that contains the CURRENTLY PLAYING video (see findQueueGroupId). Its videos are shown
    // here instead of being flattened into Up next.
    private View mQueueCard;
    private View mQueueHeader;
    private TextView mQueueTitle;
    private TextView mQueueSubtitle;
    private ImageView mQueueChevron;
    private MaxHeightRecyclerView mQueueList;
    private RelatedVideoAdapter mQueueAdapter;
    /** Collapsed by default, like YouTube's queue. Survives video changes within a session. */
    private boolean mQueueExpanded;
    private final List<Video> mQueueVideos = new ArrayList<>();

    WatchSuggestions(MobilePlaybackActivity activity) {
        mActivity = activity;
    }

    void bindViews() {
        mWatchRelatedLabel = mActivity.findViewById(R.id.mobile_watch_related_label);
        mRelatedSkeleton = mActivity.findViewById(R.id.mobile_watch_related_skeleton);
        mWatchRelated = mActivity.findViewById(R.id.mobile_watch_related);
        mQueueCard = mActivity.findViewById(R.id.mobile_watch_queue_card);
        mQueueHeader = mActivity.findViewById(R.id.mobile_watch_queue_header);
        mQueueTitle = mActivity.findViewById(R.id.mobile_watch_queue_title);
        mQueueSubtitle = mActivity.findViewById(R.id.mobile_watch_queue_subtitle);
        mQueueChevron = mActivity.findViewById(R.id.mobile_watch_queue_chevron);
        mQueueList = mActivity.findViewById(R.id.mobile_watch_queue_list);
    }

    void setup() {
        // NEWTUBE(touch-prefetch, experiment): off unless a debug/benchmark build sets
        // debug.arc.touch_prefetch_ms (see SwitchExperiments); release builds always pass 0.
        long touchPrefetchMs = com.newtube.mobile.player.SwitchExperiments.touchPrefetchStillMs();
        mRelatedAdapter = new RelatedVideoAdapter(this::onRelatedClicked,
                touchPrefetchMs > 0 ? this::onRelatedPressed : null, touchPrefetchMs);
        mRelatedAdapter.setCards(this::onRelatedMenu, this::onRelatedChannelClicked);
        mWatchRelated.setLayoutManager(new GridLayoutManager(mActivity, MobileGrid.computeSpanCount(mActivity)));
        mWatchRelated.setNestedScrollingEnabled(false);
        mWatchRelated.setHasFixedSize(false);
        // NEWTUBE(watch-jump): no add/remove fade. The rows' first frame was an alpha-0 fade-in
        // start drawn in the same pass that hid the spinner, and on a busy main thread (binding a
        // dozen rows while the video starts) that empty frame stayed up ~1 s.
        mWatchRelated.setItemAnimator(null);
        mWatchRelated.setAdapter(mRelatedAdapter);

        // Queue list: small rows with the same click routing as Up next, and it scrolls INSIDE the
        // card (nested scrolling on + a max height) so a long playlist can't push the rest of the
        // watch page off the bottom. Rows are re-bound on every video change, so no fixed size.
        mQueueAdapter = new RelatedVideoAdapter(this::onRelatedClicked);
        mQueueList.setLayoutManager(new LinearLayoutManager(mActivity));
        mQueueList.setHasFixedSize(false);
        mQueueList.setAdapter(mQueueAdapter);
        mQueueList.setMaxHeight(Math.round(mActivity.getResources().getDisplayMetrics().heightPixels * 0.5f));
        mQueueHeader.setOnClickListener(v -> toggleQueueExpanded());
    }

    /** The window changed size or shape: as many columns as it has room for. */
    void applySpanCount(Configuration config) {
        if (mWatchRelated != null && mWatchRelated.getLayoutManager() instanceof GridLayoutManager) {
            ((GridLayoutManager) mWatchRelated.getLayoutManager())
                    .setSpanCount(MobileGrid.computeSpanCount(config));
        }
    }

    /** A new video: its rows wait for its first frame ({@link #releaseRender}). */
    void resetRender() {
        mRelatedRenderGate.reset();
    }

    void releaseRender() {
        mRelatedRenderGate.release();
    }

    void cancelPendingRender() {
        mRelatedRenderGate.cancelPending();
    }

    boolean hasRelated() {
        return !mRelatedVideos.isEmpty();
    }

    boolean isRelatedLoading() {
        return mRelatedSkeleton != null && mRelatedSkeleton.isLoading();
    }

    void updateSuggestions(VideoGroup group) {
        if (group == null || group.isEmpty()) {
            return;
        }

        // Chapter rows aren't related videos: route them to the YouTube-style "Chapters" entry
        // (titled list + tap-to-seek) instead of the Up-next list.
        if (group.isChapters()) {
            mActivity.runOnUiThread(() -> mActivity.setChapters(group.getVideos()));
            return;
        }

        mActivity.runOnUiThread(() -> {
            int id = group.getId();
            List<Video> incoming = group.getVideos();

            switch (group.getAction()) {
                case VideoGroup.ACTION_REPLACE:
                    mSuggestionVideos.put(id, new ArrayList<>(incoming));
                    mSuggestionGroups.put(id, group);
                    break;
                case VideoGroup.ACTION_REMOVE:
                case VideoGroup.ACTION_REMOVE_AUTHOR: {
                    List<Video> existing = mSuggestionVideos.get(id);
                    if (existing != null) {
                        existing.removeAll(incoming);
                    }
                    break;
                }
                case VideoGroup.ACTION_SYNC: {
                    List<Video> existing = mSuggestionVideos.get(id);
                    if (existing == null) {
                        mSuggestionVideos.put(id, new ArrayList<>(incoming));
                        mSuggestionGroups.put(id, group);
                    } else {
                        for (Video v : incoming) {
                            int idx = existing.indexOf(v);
                            if (idx >= 0) {
                                existing.set(idx, v);
                            }
                        }
                    }
                    // #129: a sync carries objects changed in place (DeArrow): the identity diff
                    // of the rebuild below cannot see that, so repaint their bound rows here.
                    if (mRelatedAdapter != null) {
                        mRelatedAdapter.refreshItems(incoming);
                    }
                    if (mQueueAdapter != null) {
                        mQueueAdapter.refreshItems(incoming);
                    }
                    break;
                }
                case VideoGroup.ACTION_APPEND:
                default: {
                    List<Video> existing = mSuggestionVideos.get(id);
                    if (existing == null) {
                        mSuggestionVideos.put(id, new ArrayList<>(incoming));
                    } else {
                        for (Video v : incoming) {
                            if (!existing.contains(v)) {
                                existing.add(v);
                            }
                        }
                    }
                    mSuggestionGroups.put(id, group);
                    break;
                }
            }

            rebuildRelatedList();
        });
    }

    void removeSuggestions(VideoGroup group) {
        if (group == null) {
            return;
        }

        mActivity.runOnUiThread(() -> {
            mSuggestionVideos.remove(group.getId());
            mSuggestionGroups.remove(group.getId());
            rebuildRelatedList();
        });
    }

    int getSuggestionsIndex(VideoGroup group) {
        if (group == null) {
            return -1;
        }

        int id = group.getId();
        int i = 0;
        for (Integer key : mSuggestionVideos.keySet()) {
            if (key != null && key == id) {
                return i;
            }
            i++;
        }
        return -1;
    }

    VideoGroup getSuggestionsByIndex(int index) {
        // Callers null-check this (see SuggestionsController.focusCurrentChapter).
        if (mRelatedVideos.isEmpty() || index < 0) {
            return null;
        }

        int i = 0;
        for (Integer key : mSuggestionVideos.keySet()) {
            if (i == index) {
                List<Video> vids = mSuggestionVideos.get(key);
                return (vids == null || vids.isEmpty()) ? null : VideoGroup.from(vids);
            }
            i++;
        }
        return null;
    }

    boolean isSuggestionsEmpty() {
        // Queue rows are suggestions too - they're just rendered in their own card. Reporting
        // "empty" while a playlist is on screen would invite the controller to refetch them.
        return mRelatedVideos.isEmpty() && mQueueVideos.isEmpty();
    }

    void clearSuggestions() {
        mActivity.runOnUiThread(() -> {
            mRelatedRenderGate.cancelPending();
            mSuggestionVideos.clear();
            mSuggestionGroups.clear();
            mRelatedVideos.clear();
            mQueueVideos.clear();
            mLastPagedVideo = null;
            mRelatedWindow = RELATED_WINDOW_INITIAL; // new video: back to one screenful of thumbnails
            mActivity.setChapters(null);
            if (mRelatedAdapter != null) {
                mRelatedAdapter.submitList(new ArrayList<>());
            }
            // Hide the queue card until the new video's rows say it's still in one. mQueueExpanded
            // is deliberately NOT reset: staying open across an in-queue advance is the point.
            if (mQueueCard != null) {
                mQueueCard.setVisibility(View.GONE);
            }
            if (mQueueAdapter != null) {
                mQueueAdapter.submitList(new ArrayList<>());
            }
            if (mWatchRelatedLabel != null) {
                // NEWTUBE(watch-jump): held over the skeleton instead of inserted above it later.
                mWatchRelatedLabel.setText(R.string.mobile_watch_related);
                mWatchRelatedLabel.setVisibility(View.VISIBLE);
            }
            // A new video is loading: the video itself starts first (by design), so show the
            // "up next" skeleton until the related feed lands.
            showRelatedSkeleton();
        });
    }

    /**
     * LOADING SKELETON: under "Up next" while the related feed loads.
     * The video deliberately starts before the page content (all fetches are parallelized), so the
     * skeleton communicates "this part is on its way" instead of leaving dead space. Hidden the
     * moment real rows land ({@link #rebuildRelatedList}) or after a safety timeout (no related).
     */
    private static final long SKELETON_TIMEOUT_MS = 10_000;
    private final Runnable mHideSkeletonTimeout = this::onRelatedSkeletonTimeout;

    /**
     * The related feed never came. Collapse what was held for it; and with no network (typically a
     * download played offline) say so once instead of an empty "Up next" and "–" like counts that
     * look like a broken page (NEWTUBE(watch-offline)).
     */
    private void onRelatedSkeletonTimeout() {
        hideRelatedSkeleton();
        if (!mRelatedVideos.isEmpty()) {
            return;
        }
        boolean offline = !com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure.hasValidatedNetwork(mActivity);
        if (mWatchRelatedLabel != null) {
            if (offline) {
                mWatchRelatedLabel.setText(R.string.mobile_watch_offline);
                mWatchRelatedLabel.setVisibility(View.VISIBLE);
            } else {
                mWatchRelatedLabel.setVisibility(View.GONE);
            }
        }
        // Nothing came for this page at all: drop what was held for it (online too - a failed
        // /next leaves no comments key either; a late metadata bind re-shows the row).
        if (mActivity.mCommentsKey == null && mActivity.mWatchCommentsEntry != null) {
            mActivity.mWatchCommentsEntry.setVisibility(View.GONE);
        }
        if (offline) {
            mActivity.mWatchHeader.hideUnsetCounts();
        }
    }

    void showRelatedSkeleton() {
        if (mRelatedSkeleton == null) {
            return;
        }
        mRelatedSkeleton.show();
        Utils.removeCallbacks(mHideSkeletonTimeout);
        Utils.postDelayed(mHideSkeletonTimeout, SKELETON_TIMEOUT_MS);
    }

    void hideRelatedSkeleton() {
        Utils.removeCallbacks(mHideSkeletonTimeout);
        if (mRelatedSkeleton != null) {
            mRelatedSkeleton.reveal();
        }
    }

    /** Video id + elapsedRealtime of the last touch-prefetch, to report whether the tap used it. */
    private String mTouchPrefetchVideoId;
    private long mTouchPrefetchAtMs;

    /**
     * NEWTUBE(touch-prefetch, experiment): a finger rests on a related row - resolve its /player now
     * so the tap that usually follows finds it in flight or cached. Never for the playing video,
     * local files or while the page is going away.
     */
    private void onRelatedPressed(Video video) {
        Video current = mActivity.getVideo();
        if (video == null || video.videoId == null || video.isLocal() || mActivity.isFinishing()
                || (current != null && video.videoId.equals(current.videoId))) {
            return;
        }
        if (MediaServiceManager.instance().speculativePrefetchFormatInfo(video)) {
            mTouchPrefetchVideoId = video.videoId;
            mTouchPrefetchAtMs = android.os.SystemClock.elapsedRealtime();
            NetPath.log(NetPath.context() + " touch-prefetch fire video=" + video.videoId);
        }
    }

    void onRelatedClicked(Video video) {
        onRelatedClicked(video, null);
    }

    private void onRelatedClicked(Video video, @Nullable ImageView thumbnail) {
        mActivity.seedTappedStill(video, thumbnail);
        if (video != null && video.videoId != null && video.hasVideo() && !video.isLocal()) {
            // NEWTUBE(open-phases): an in-player switch is a tap like a Home card's: start its
            // NetPath window here (the open line then keeps this t0), so a related hop shows up as
            // tap -> open -> info -> prepare -> first-frame in the same harness as card taps.
            NetPath.logTap(video.videoId);
        }
        if (video != null && video.videoId != null && video.videoId.equals(mTouchPrefetchVideoId)) {
            NetPath.log("touch-prefetch used video=" + video.videoId + " leadMs="
                    + (android.os.SystemClock.elapsedRealtime() - mTouchPrefetchAtMs));
            mTouchPrefetchVideoId = null;
        }
        if (mActivity.mPresenter != null && video != null) {
            // Loads + plays the tapped video in this same player (VideoLoaderController.openVideoInt).
            mActivity.mPresenter.onSuggestionItemClicked(video);
        }
    }

    /** The ⋮ and long press of an Up next card. */
    private boolean onRelatedMenu(Video video) {
        if (mActivity.mPresenter == null || video == null) {
            return false;
        }
        MiniPlayerBridge.prepareNavigation(mActivity); // its "Open channel" keeps the video playing
        mActivity.mPresenter.onSuggestionItemLongClicked(video);
        return true;
    }

    private void onRelatedChannelClicked(Video video) {
        if (video == null || !ChannelPresenter.canOpenChannel(video)) {
            return;
        }
        MiniPlayerBridge.prepareNavigation(mActivity);
        MediaServiceManager.chooseChannelPresenter(mActivity, video);
    }

    void maybePageSuggestions() {
        // A temporarily empty adapter can look scrolled to the bottom while its model is already
        // populated. Do not let that layout callback bypass the first-frame rendering gate.
        if (!mRelatedRenderGate.isReleased()) {
            return;
        }
        if (mActivity.mPresenter == null || mRelatedVideos.isEmpty()) {
            return;
        }

        // NEWTUBE(net): reveal what's already fetched before asking for more. Every bound row loads
        // its thumbnail immediately (the list never recycles - see the image-hold block), so binding
        // the full 30-80 suggestions at open costs 1-2.5 MB that nobody has scrolled to yet.
        if (mRelatedWindow < mRelatedVideos.size()) {
            mRelatedWindow += RELATED_WINDOW_STEP;
            submitRelatedWindow();
            return;
        }

        Video last = mRelatedVideos.get(mRelatedVideos.size() - 1);
        if (last == mLastPagedVideo) {
            return;
        }

        mLastPagedVideo = last;
        // The controller derives the row to continue from last.getGroup().
        mActivity.mPresenter.onScrollEnd(last);
    }

    private void rebuildRelatedList() {
        mRelatedVideos.clear();
        mQueueVideos.clear();

        // When playing from a playlist, the section-playlist row (SuggestionsController.
        // appendSectionPlaylistIfNeeded) contains the WHOLE playlist including the video that's
        // already playing. It used to be flattened into "Up next" with the playing item filtered
        // out, which lost the playlist entirely: no name, no position, and the rest of the
        // playlist was indistinguishable from algorithmic suggestions. It now goes to the queue
        // card instead, and keeps the playing item (marked "Now playing") because that is what the
        // "3 / 48" line points at. The controller's next/prev logic walks the group objects, which
        // stay untouched either way.
        Video current = mActivity.getVideo();
        String currentId = current != null ? current.videoId : null;
        Integer queueId = findQueueGroupId(current);

        for (Map.Entry<Integer, List<Video>> entry : mSuggestionVideos.entrySet()) {
            boolean isQueueRow = queueId != null && queueId.equals(entry.getKey());
            List<Video> vids = entry.getValue();
            if (vids == null) {
                continue;
            }
            for (Video v : vids) {
                if (v == null || com.newtube.mobile.ui.common.ShortsFilter.isShort(v)) {
                    continue; // NEWTUBE(shorts): neither Up next nor the queue card lists Shorts
                }
                if (isQueueRow) {
                    mQueueVideos.add(v);
                } else if (currentId == null || !currentId.equals(v.videoId)) {
                    // Match by videoId, not Video.equals (unreliable across instances).
                    mRelatedVideos.add(v);
                }
            }
        }

        NetPath.log("related-list rows=" + mSuggestionVideos.size() + " size=" + mRelatedVideos.size()
                + " queue=" + mQueueVideos.size());

        // Keep these models current for controller queries and queue actions, but coalesce the
        // adapter submissions/row inflation until moving playback has priority on the main thread.
        mRelatedRenderGate.renderWhenReady(this::renderRelatedList);
    }

    private void renderRelatedList() {
        if (mActivity.isFinishing() || mActivity.isDestroyed()) {
            return;
        }
        Video current = mActivity.getVideo();
        String currentId = current != null ? current.videoId : null;
        bindQueueCard(current, currentId, findQueueGroupId(current));

        // Queue rows count as "content landed" too: a playlist whose suggestions are ALL queue
        // would otherwise leave the Up-next skeleton up until its safety timeout.
        // NEWTUBE(watch-jump): hide it once the rows are actually in the list - submitList diffs
        // off the main thread, and hiding before its commit left "Up next" blank for ~1 s.
        submitRelatedWindow(() -> {
            if (!mRelatedVideos.isEmpty() || !mQueueVideos.isEmpty()) {
                hideRelatedSkeleton(); // real rows are in
            }
        });
    }

    /**
     * How many Up-next rows are bound on open, and how many more each scroll-to-bottom reveals.
     * Bound rows are NOT a preview: this list never recycles, so a bound row is a thumbnail
     * downloaded whether or not it is ever scrolled into view. Six cards are about three times what
     * fits under the video, so the window is never visibly the reason the list ends.
     */
    private static final int RELATED_WINDOW_INITIAL = 6;
    private static final int RELATED_WINDOW_STEP = 6;
    private int mRelatedWindow = RELATED_WINDOW_INITIAL;

    /** Push the currently revealed slice of {@link #mRelatedVideos} into the Up-next adapter. */
    private void submitRelatedWindow() {
        submitRelatedWindow(null);
    }

    /** As {@link #submitRelatedWindow()}; {@code onCommitted} runs once the list shows the slice. */
    private void submitRelatedWindow(Runnable onCommitted) {
        if (mRelatedAdapter != null) {
            int end = Math.min(mRelatedWindow, mRelatedVideos.size());
            mRelatedAdapter.submitList(new ArrayList<>(mRelatedVideos.subList(0, end)), onCommitted);
        } else if (onCommitted != null) {
            onCommitted.run();
        }
        if (mWatchRelatedLabel != null && !mRelatedVideos.isEmpty()) {
            mWatchRelatedLabel.setText(R.string.mobile_watch_related);
            mWatchRelatedLabel.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Id of the suggestion row that is the queue, or null when the video isn't playing from one.
     *
     * <p>The test is "the row contains the video that is PLAYING". A playlist/queue row always
     * does (it's the whole playlist); an algorithmic related row never does. That is
     * self-maintaining - it leans on no row ordering, no group title we don't control, and no
     * playlist-id plumbing that varies by entry point (section playlist vs /next playlist vs the
     * local Playlist queue).</p>
     *
     * <p>Two things bound what can reach here. Upstream, {@code Video.isSectionPlaylistEnabled}
     * only pushes the row a video was opened from when that row really is a playlist, so an
     * ordinary feed/search/subscriptions open delivers no section row. And here, the video must
     * be playing from a playlist a person chose - see {@link #isChosenPlaylist}.</p>
     */
    private Integer findQueueGroupId(Video current) {
        String currentId = current != null ? current.videoId : null;

        if (currentId == null || !isChosenPlaylist(current)) {
            return null;
        }

        for (Map.Entry<Integer, List<Video>> entry : mSuggestionVideos.entrySet()) {
            List<Video> vids = entry.getValue();
            if (vids == null) {
                continue;
            }
            for (Video v : vids) {
                if (v != null && currentId.equals(v.videoId)) {
                    return entry.getKey();
                }
            }
        }

        return null;
    }

    /**
     * Is this video playing from a playlist a PERSON chose, rather than one YouTube attached?
     *
     * <p>Having a playlist id isn't enough. YouTube hangs an auto-radio off ordinary videos - the
     * home-feed item that opened as "Playing from Relaxing July Morning Jazz - 1 / 20" carried
     * {@code playlistId=RDrLNaachBzBI}, i.e. literally {@code "RD" + its own videoId} - and its
     * {@code /next} panel row does contain the playing video, so the row test alone brought the
     * card back on exactly the videos this was supposed to clear it from. YouTube keeps that radio
     * to itself: no panel on a plain video, panel only once you open a playlist.</p>
     *
     * <p>So: a playlist id that isn't a radio. {@code RD...} covers auto-radios and Mixes; real
     * playlists are {@code PL/LL/UU/OL/FL...}. The trade is that deliberately tapping a Mix card
     * shows no card either (its videos still list under Up next) - worth it, because a Mix and an
     * auto-radio are the same object here and there is no signal left at this point to tell "the
     * user picked this mix" from "YouTube attached one".</p>
     */
    private boolean isChosenPlaylist(Video video) {
        String playlistId = video != null ? video.getPlaylistId() : null;

        return playlistId != null && !playlistId.startsWith("RD");
    }

    /**
     * Binds (or hides) the "Playing from X - i/N" card.
     *
     * <p>Position and size come from {@code PlaylistInfo} when the /next document carried one -
     * it's YouTube's own count, and it stays right for playlists longer than the rows we've paged
     * in so far. Otherwise they're derived from the rows actually in hand, which is the honest
     * number for a locally-built queue.</p>
     */
    private void bindQueueCard(Video current, String currentId, Integer queueId) {
        if (mQueueCard == null) {
            return;
        }

        if (mQueueVideos.isEmpty()) {
            mQueueCard.setVisibility(View.GONE);
            if (mQueueAdapter != null) {
                mQueueAdapter.submitList(new ArrayList<>());
            }
            return;
        }

        // WHICH playlist are we actually listing? Two different things can own the queue and they
        // do NOT agree: the SECTION playlist (the playlist row the video was opened from - the app
        // auto-advances through it) and the /next playlist. They can describe different lists, and
        // naming one after the other reads as a bug - the card said "Playing from <mix>" over a
        // list that wasn't the mix. So PlaylistInfo is trusted only when the queue is NOT the
        // section group.
        // ...unless it names the SAME playlist we are listing (Play all / a video opened from a
        // playlist page): then the two agree and PlaylistInfo is the better source, because its
        // size is the playlist's server-side total while the rows in hand are only the first page
        // ("1 / 15" over a 30-video Watch later).
        VideoGroup sectionGroup = current != null ? current.getGroup() : null;
        boolean isSectionQueue = sectionGroup != null && queueId != null
                && queueId.equals(sectionGroup.getId());
        PlaylistInfo currentInfo = current != null ? current.playlistInfo : null;
        boolean namesSameList = currentInfo != null && current != null
                && Helpers.equals(currentInfo.getPlaylistId(), current.getPlaylistId());
        PlaylistInfo info = !isSectionQueue || namesSameList ? currentInfo : null;

        VideoGroup queueGroup = queueId != null ? mSuggestionGroups.get(queueId) : null;
        // Prefer the title of the group whose videos are on screen, so the name always describes
        // the list under it.
        String name = queueGroup != null ? queueGroup.getTitle() : null;
        if (TextUtils.isEmpty(name) && info != null) {
            name = info.getTitle();
        }
        if (TextUtils.isEmpty(name)) {
            name = mActivity.getString(R.string.mobile_watch_queue_fallback);
        }
        mQueueTitle.setText(mActivity.getString(R.string.mobile_watch_queue_from, name));

        int size = info != null ? info.getSize() : 0;
        int index = info != null ? info.getCurrentIndex() + 1 : 0; // PlaylistInfo index is 0-based
        if (size <= 0 || index <= 0 || index > size) {
            // No usable server count: fall back to this video's spot among the rows we hold.
            size = mQueueVideos.size();
            index = indexOfQueueVideo(currentId) + 1; // -1 (absent) collapses to 0 = "unknown"
        }

        if (index > 0 && size > 0) {
            mQueueSubtitle.setText(mActivity.getString(R.string.mobile_watch_queue_position, index, size));
            mQueueSubtitle.setVisibility(View.VISIBLE);
        } else {
            mQueueSubtitle.setVisibility(View.GONE);
        }

        mQueueAdapter.setCurrentVideoId(currentId);
        mQueueAdapter.submitList(new ArrayList<>(mQueueVideos));
        mQueueCard.setVisibility(View.VISIBLE);
        applyQueueExpanded();
    }

    /** Position of {@code videoId} among the queue rows in hand, or -1. */
    private int indexOfQueueVideo(String videoId) {
        if (videoId == null) {
            return -1;
        }

        for (int i = 0; i < mQueueVideos.size(); i++) {
            Video v = mQueueVideos.get(i);
            if (v != null && videoId.equals(v.videoId)) {
                return i;
            }
        }

        return -1;
    }

    private void toggleQueueExpanded() {
        mQueueExpanded = !mQueueExpanded;
        float chevronFrom = mQueueChevron != null ? mQueueChevron.getRotation() : 0f;
        applyQueueExpanded();
        if (mQueueChevron != null) {
            // NEWTUBE(motion): the chevron spins like the description's instead of snapping.
            mQueueChevron.setRotation(chevronFrom);
            mQueueChevron.animate().rotation(mQueueExpanded ? 180f : 0f).setDuration(180)
                    .setInterpolator(Motion.STANDARD).start();
        }

        // Jump straight to the playing row so expanding a long playlist doesn't open on item 1.
        // Matched by videoId, NOT List.indexOf: Video.equals is a composite hash (playlistId,
        // sectionId, channelGroupId, mediaItem, ...), so the playing Video and its own row in the
        // queue - which arrived in a different group - almost never compare equal. indexOf
        // returned -1 and the scroll silently no-opped on exactly the long playlists it exists
        // for. Everything else in this card already keys off videoId; this now matches.
        if (mQueueExpanded) {
            int index = indexOfQueueVideo(mActivity.getVideo() != null ? mActivity.getVideo().videoId : null);
            if (index > 0) {
                mQueueList.scrollToPosition(index);
            }
        }
    }

    private void applyQueueExpanded() {
        if (mQueueList == null || mQueueChevron == null) {
            return;
        }

        mQueueList.setVisibility(mQueueExpanded ? View.VISIBLE : View.GONE);
        mQueueChevron.animate().cancel();
        mQueueChevron.setRotation(mQueueExpanded ? 180f : 0f);
    }
}
