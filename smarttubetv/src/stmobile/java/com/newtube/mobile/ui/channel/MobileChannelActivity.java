package com.newtube.mobile.ui.channel;

import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;
import com.newtube.mobile.ui.browse.VideoCardAdapter;
import com.newtube.mobile.ui.common.FilteredPageTopUp;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.ui.common.ShortsFilter;
import com.newtube.mobile.ui.playback.CommentsPanel;
import com.newtube.mobile.ui.playback.CommentsPanelLayout;
import com.newtube.mobile.ui.playback.MiniPlayerBridge;
import com.newtube.mobile.ui.playback.MobileMiniPlayerController;
import com.newtube.mobile.ui.playback.WatchActionFeedback;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Touch Channel page (Wave 4a; tabbed 2026-07-09).
 *
 * <p>The touch replacement for the Leanback {@code ChannelFragment}/{@code ChannelActivity}.
 * {@link ChannelView} delivers MULTIPLE {@link VideoGroup}s (one per channel section:
 * Videos, Live, Playlists, Shorts, ...). YouTube-style but pure Material: each section is a
 * {@link TabLayout} tab, and the selected section renders below as the standard full-width
 * card feed (the same {@link VideoCardAdapter} as Home/Search) — no nested carousels, no
 * interleaved mega-list.</p>
 *
 * <p>Drives the unchanged {@link ChannelPresenter} via the standard MVP seam. Routing is
 * fully natural: tapping a plain video plays it ({@code MobilePlaybackActivity}); tapping a
 * playlist/sub-channel item opens {@code MobileChannelUploadsActivity}/this screen again
 * (via {@code VideoActionPresenter.apply()}); long-press/⋮ shows the context menu through
 * the Wave-3 {@code MobileAppDialogActivity}.</p>
 */
public class MobileChannelActivity extends MobileActivity
        implements ChannelView, MiniPlayerBridge.MiniHost {
    private static final int SCROLL_END_THRESHOLD_ITEMS = 6;

    /** A channel section, keyed by its {@link VideoGroup#getId()} so continuations/replacements
     *  for the same row merge into it instead of creating a duplicate tab. */
    private static final class Section {
        final int id;
        String title;
        final List<Video> videos = new ArrayList<>();
        /** NEWTUBE(shorts): pages this tab fetches itself when its dropped Shorts left it short. */
        final FilteredPageTopUp topUp = new FilteredPageTopUp();
        /**
         * NEWTUBE(shorts): the group this tab pages - its last video (a Short, maybe) is the anchor
         * for the next page, so a tab whose cards were all Shorts can still continue.
         */
        VideoGroup group;
        /** NEWTUBE(channel-tabs): its first page. {@code failure} is a LoadFailure, or -1. */
        boolean loading;
        boolean loaded;
        int failure = -1;

        Section(int id, String title) {
            this.id = id;
            this.title = title;
        }
    }

    private ChannelPresenter mPresenter;

    private TabPages mPages;
    /** Pull-to-refresh is on its way. */
    private boolean mRefreshing;
    /** The presenter's loading state (showProgressBar). */
    private boolean mProgressShowing;
    private TextView mTitleView;
    /** The header holds a real channel name (from the card, or from the loaded videos). */
    private boolean mTitleFromCard;
    private ImageButton mBackButton;
    private AppBarLayout mAppBar;
    private ChannelHeaderView mHeader;
    private int mHeaderOffset;
    private MobileMiniPlayerController mMiniPlayer;
    private boolean mAnimateMiniFromPlayer;
    /** Section whose next page failed; its scroll-end paging is suspended until Try again. */
    private int mLoadMoreFailedSectionId = -1;
    /** Section the last next-page request was made for (a failure is reported without it). */
    private int mPagingSectionId = -1;
    /** Pull-to-refresh: re-select this tab when a section with this title comes back. */
    private String mRestoreSectionTitle;

    /**
     * NEWTUBE(channel-tabs): the page shows YouTube's own lists ({@link ChannelTabs}). The rows the
     * presenter brings only tell how far each video was watched, which those lists do not know, and
     * stand in when a channel has none of them (a topic) or the website does not answer.
     */
    private boolean mTabbed;
    private final List<VideoGroup> mTvGroups = new ArrayList<>();
    /** How the presenter's load failed, or -1. */
    private int mTvFailure = -1;
    /** Video id to percent watched. */
    private final Map<String, Float> mWatched = new java.util.HashMap<>();
    private final io.reactivex.rxjava3.disposables.CompositeDisposable mTabRequests =
            new io.reactivex.rxjava3.disposables.CompositeDisposable();
    private ChannelPostsAdapter mPosts;
    /** How long the first list, once in, waits for a slow header or subscription. */
    private static final long PAGE_WAIT_MS = 1_500;
    private View mPage;
    private com.newtube.mobile.ui.common.SkeletonView mPageSkeleton;
    private boolean mPageWaiting;
    private final Runnable mShowPage = () -> setPageShown(true);
    @Nullable private String mNextPosts;
    /** Of a post, over the page; made with the first one opened. */
    @Nullable private CommentsPanel mComments;
    /** Posts whose like is on its way. */
    private final java.util.Set<ChannelPost> mLikesSending = new java.util.HashSet<>();

    /** Sections in delivery order; iteration order == tab order. */
    private final Map<Integer, Section> mSections = new LinkedHashMap<>();
    /** NEWTUBE(shorts): sections arrived but the Shorts filter left nothing of them (#63). */
    private boolean mShortsEmptied;
    /** Group id of the section on screen (its tab is selected); -1 = a page of its own, before any. */
    private int mActiveSectionId = -1;
    private int mLastPaginationTriggerCount = -1;
    /** NEWTUBE(shorts): onDestroy has begun - the presenter's teardown must not page on. */
    private boolean mTornDown;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_mobile_channel);

        registerBackHandler(this::handleBack);

        bindViews();
        mMiniPlayer = new MobileMiniPlayerController(this);
        mAnimateMiniFromPlayer = MiniPlayerBridge.completePendingNavigation();
        if (mAnimateMiniFromPlayer) {
            // The live card supplies the spatial transition from the watch page; suppress the
            // channel window's generic alpha so the two motions do not stack.
            overridePendingTransition(0, 0);
        }
        setupPages();

        mBackButton.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        mPresenter = ChannelPresenter.instance(this);
        findViewById(R.id.mobile_channel_search).setOnClickListener(v ->
                com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter.instance(this).startSearch(null));

        applyChannelTitle();

        mPresenter.setView(this);
        mPresenter.onViewInitialized();
    }

    /**
     * Prefer the channel/author name (e.g. "Ibai") over the source item's own title (which, when
     * a channel is opened from a video, is that video's title). Mirrors the TV ChannelFragment
     * header (Helpers.firstNonNull(author, title)). NEWTUBE: a channel opened from a link has no
     * card; keep the default header until {@link #update} names it from the loaded videos.
     */
    private void applyChannelTitle() {
        Video channel = mPresenter != null ? mPresenter.getChannel() : null;
        String name = channel != null ? Helpers.firstNonNull(channel.getAuthor(), channel.getTitle()) : null;
        mTitleFromCard = name != null;
        mTitleView.setText(name != null ? name : getString(R.string.header_channels));
        syncHeader();
    }

    /** NEWTUBE(channel-header): whether another channel can be opened into this page. */
    private boolean syncHeader() {
        if (mPresenter == null) {
            return false;
        }
        Video card = mPresenter.getChannel();
        String name = card != null ? Helpers.firstNonNull(card.getAuthor(), card.getTitle()) : null;
        boolean changed = mHeader.show(mPresenter.getChannelId(), name, card);
        syncToolbarTitle();
        return changed;
    }

    // NEWTUBE(channel-tabs)

    private void startTabs() {
        mTabRequests.clear();
        mTvGroups.clear();
        mTvFailure = -1;
        mWatched.clear();
        mNextPosts = null;
        mPosts.replace(new ArrayList<>());
        mSections.clear();
        mActiveSectionId = -1;
        mPages.clear();
        mTabbed = mHeader.isShown();
        setPageShown(!mTabbed);
        if (!mTabbed) {
            rebuildTabs();
            return;
        }
        // Nearly every channel has videos: they need not wait for the header to say so.
        Section videos = new Section(ChannelTabs.Tab.VIDEOS.id, getString(R.string.mobile_channel_tab_videos));
        mSections.put(videos.id, videos);
        mActiveSectionId = videos.id;
        rebuildTabs();
        loadTab(videos);
        syncTabs();
    }

    /** One skeleton for the whole page, which then appears complete, not piece by piece. */
    private void setPageShown(boolean shown) {
        mPageWaiting = false;
        mPage.removeCallbacks(mShowPage);
        mPage.setVisibility(shown ? View.VISIBLE : View.INVISIBLE);
        if (shown) {
            mPageSkeleton.reveal();
        } else {
            mPageSkeleton.show();
        }
    }

    private void showPageWhenReady() {
        Section active = mSections.get(mActiveSectionId);
        if (!mTabbed || active == null || !active.loaded && active.failure == -1
                || mPage.getVisibility() == View.VISIBLE) {
            return;
        }
        if (mHeader.isComplete()) {
            setPageShown(true);
        } else if (!mPageWaiting) {
            mPageWaiting = true;
            mPage.postDelayed(mShowPage, PAGE_WAIT_MS);
        }
    }

    /** The header names the lists this channel has. */
    private void syncTabs() {
        if (!mTabbed) {
            return;
        }
        ChannelHeader header = mHeader.getHeader();
        if (header == null) {
            Section videos = mSections.get(ChannelTabs.Tab.VIDEOS.id);
            if (mHeader.isFailed() && videos != null && videos.failure != -1) {
                showTvRows();
            } else {
                syncTabState();
            }
            return;
        }
        if (!header.tabs.containsKey(ChannelTabs.Tab.VIDEOS) && !header.tabs.containsKey(ChannelTabs.Tab.LIVE)) {
            showTvRows();
            return;
        }
        Map<Integer, Section> old = new LinkedHashMap<>(mSections);
        mSections.clear();
        for (Map.Entry<ChannelTabs.Tab, String> tab : header.tabs.entrySet()) {
            Section section = old.get(tab.getKey().id);
            if (section == null) {
                section = new Section(tab.getKey().id, tab.getValue());
            }
            section.title = tab.getValue();
            mSections.put(section.id, section);
        }
        if (!mSections.containsKey(mActiveSectionId)) {
            mActiveSectionId = mSections.keySet().iterator().next();
        }
        rebuildTabs();
        loadActiveTab();
    }

    private void showTvRows() {
        List<VideoGroup> groups = new ArrayList<>(mTvGroups);
        mTabRequests.clear();
        mTabbed = false;
        setPageShown(true);
        mSections.clear();
        mActiveSectionId = -1;
        mPages.clear();
        rebuildTabs();
        setRefreshing(false);
        if (groups.isEmpty()) {
            page().skeleton.show();
        }
        for (VideoGroup group : groups) {
            update(group);
        }
        if (mTvFailure != -1) {
            showLoadFailure(mTvFailure);
        }
    }

    private void loadActiveTab() {
        loadIfNew(mSections.get(mActiveSectionId));
        syncTabState();
    }

    private void loadIfNew(@Nullable Section section) {
        if (section != null && !section.loaded && !section.loading && section.failure == -1) {
            loadTab(section);
        }
    }

    /** The tab's first page; the rows it has stay until the answer. */
    private void loadTab(Section section) {
        String channelId = mHeader.getChannelId();
        ChannelTabs.Tab tab = ChannelTabs.Tab.byId(section.id);
        if (channelId == null || tab == null || section.loading) {
            return;
        }
        section.loading = true;
        section.failure = -1;
        syncTabState(section);
        if (tab == ChannelTabs.Tab.POSTS) {
            mTabRequests.add(ChannelPost.load(channelId, null).subscribe(page -> {
                mPosts.replace(page.posts);
                mNextPosts = page.next;
                onTabLoaded(section);
                loadPostLikes(channelId);
            }, error -> onTabFailed(section, error)));
            return;
        }
        mTabRequests.add(ChannelTabs.load(channelId, tab, section.title).subscribe(answer -> {
            section.videos.clear();
            VideoGroup group = VideoGroup.from(answer);
            group.setId(section.id);
            mPresenter.showGroup(group); // comes back through update()
            onTabLoaded(section);
        }, error -> onTabFailed(section, error)));
    }

    private void onTabLoaded(Section section) {
        section.loading = false;
        section.loaded = true;
        if (mLoadMoreFailedSectionId == section.id) {
            mLoadMoreFailedSectionId = -1;
            syncLoadMoreFooter();
        }
        setRefreshing(false);
        syncTabState(section);
        if (section.id == mActiveSectionId) {
            topUpActiveIfShort();
        }
    }

    private void onTabFailed(Section section, Throwable error) {
        com.liskovsoft.sharedutils.mylogger.Log.e("ChannelTabs", section.title + ": " + error.getMessage());
        section.loading = false;
        setRefreshing(false);
        int failure = LoadFailure.classify(this, error);
        if (isEmpty(section)) {
            section.failure = failure;
        } else if (section.id == mActiveSectionId) {
            showRefreshFailed(failure);
        }
        syncTabState(section);
        syncTabs();
    }

    private boolean isEmpty(Section section) {
        return section.id == ChannelTabs.Tab.POSTS.id ? !mPosts.hasPosts() : section.videos.isEmpty();
    }

    /** The skeleton, or the message, of the tab on screen. */
    private void syncTabState() {
        Section active = mSections.get(mActiveSectionId);
        if (active != null) {
            syncTabState(active);
        }
    }

    private void syncTabState(Section section) {
        TabPages.Page page = mPages.find(section.id);
        if (!mTabbed || page == null) {
            return;
        }
        boolean empty = isEmpty(section);
        page.skeleton.setLoading(empty && section.loading && !page.swipe.isRefreshing(), !empty, page.grid);
        if (empty && !section.loading && (section.loaded || section.failure != -1)) {
            showMessage(page, section.failure != -1 ? section.failure : LoadFailure.EMPTY);
        } else {
            hideMessage(page);
        }
        showPageWhenReady();
    }

    private void showMessage(TabPages.Page page, int state) {
        if (page.id == mActiveSectionId) {
            mAppBar.setExpanded(false, false); // room for the message
        }
        page.grid.setVisibility(View.GONE);
        page.state.show(state);
    }

    private static void hideMessage(TabPages.Page page) {
        page.state.hide();
        page.grid.setVisibility(View.VISIBLE);
    }

    /** The page on screen. */
    private TabPages.Page page() {
        return mPages.get(mActiveSectionId);
    }

    private void setRefreshing(boolean refreshing) {
        mRefreshing = refreshing;
        if (refreshing) {
            page().swipe.setRefreshing(true);
        } else {
            for (TabPages.Page page : mPages.all()) {
                page.swipe.setRefreshing(false);
            }
        }
    }

    private void loadMorePosts(Section posts) {
        if (mNextPosts == null || posts.loading || mLoadMoreFailedSectionId == posts.id) {
            return;
        }
        posts.loading = true;
        mTabRequests.add(ChannelPost.load(mHeader.getChannelId(), mNextPosts).subscribe(page -> {
            posts.loading = false;
            mPosts.add(page.posts);
            mNextPosts = page.next;
        }, error -> {
            posts.loading = false;
            mLoadMoreFailedSectionId = posts.id;
            syncLoadMoreFooter();
        }));
    }

    /** The posts are read without the account, so what it likes is a request of its own. */
    private void loadPostLikes(String channelId) {
        if (YouTubeSignInService.instance().isSigned()) {
            mTabRequests.add(PostLikes.load(channelId).subscribe(mPosts::setLiked, error ->
                    com.liskovsoft.sharedutils.mylogger.Log.e("ChannelTabs", "post likes: " + error.getMessage())));
        }
    }

    private void togglePostLike(ChannelPost post) {
        if (WatchActionFeedback.blockIfSignedOut(this, R.string.mobile_channel_post_sign_in_to_like)) {
            return;
        }
        com.newtube.mobile.ui.common.Haptics.click(mPage);
        boolean liked = !post.liked;
        showPostLike(post, liked, CommentsPanel.countAfterLike(post.likes, liked));
        sendPostLike(post);
    }

    /** One request at a time for a post, so that quick taps end as the last one says. */
    private void sendPostLike(ChannelPost post) {
        if (!mLikesSending.add(post)) {
            return;
        }
        boolean liked = post.liked;
        // Not one of the page's requests: a like is sent even if the page closes.
        PostLikes.set(post.channelId, post.id, liked).subscribe(done -> {
            mLikesSending.remove(post);
            if (post.liked != liked) {
                sendPostLike(post);
            }
        }, error -> {
            mLikesSending.remove(post);
            if (!mTornDown && post.liked == liked) {
                showPostLike(post, !liked, CommentsPanel.countAfterLike(post.likes, !liked));
                WatchActionFeedback.ratingNotSaved(this);
            }
        });
    }

    private void showPostLike(ChannelPost post, boolean liked, @Nullable String count) {
        post.liked = liked;
        post.likes = count != null ? count : "";
        mPosts.refreshLike(post);
    }

    private final PostComments mPostComments = new PostComments();

    private void openPostComments(ChannelPost post) {
        if (mComments == null) {
            CommentsPanelLayout layout = findViewById(R.id.mobile_comments_panel);
            // Under the toolbar, so it reads as a sheet over the page.
            ((android.view.ViewGroup.MarginLayoutParams) layout.getSheet().getLayoutParams()).topMargin =
                    getResources().getDimensionPixelSize(R.dimen.mobile_title_bar_height);
            mComments = new CommentsPanel(this, layout, mCommentsHost, mPostComments);
            findViewById(R.id.comments_scrim).setOnClickListener(v -> mComments.close());
        }
        mPostComments.setChannel(post.channelId);
        mComments.setSource(post.id, PostComments.key(post.channelId, post.id, false),
                PostComments.key(post.channelId, post.id, true), post.comments);
        mComments.open();
    }

    private final CommentsPanel.Host mCommentsHost = new CommentsPanel.Host() {
        @Override
        public void onCommentTimestamp(long positionMs) {
            // a post has no time line
        }

        @Override
        public void onCommentVideoLink(String videoId) {
            onVideoClicked(Video.from(videoId));
        }

        @Override
        public void onCommentAuthor(String channelId) {
            com.newtube.mobile.ui.common.ChannelPages.open(MobileChannelActivity.this, channelId);
        }

        @Override
        public void onCommentsPanelShown(boolean shown) {
            mPage.setImportantForAccessibility(shown ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        }
    };

    /** {@code latest}: these know better than what is remembered (just watched). */
    private void rememberWatched(@Nullable List<Video> videos, boolean latest) {
        if (!mTabbed || videos == null) {
            return;
        }
        for (Video video : videos) {
            if (video != null && video.videoId != null && video.percentWatched > 0
                    && (latest || !mWatched.containsKey(video.videoId))) {
                mWatched.put(video.videoId, video.percentWatched);
            }
        }
        for (Section section : mSections.values()) {
            List<Video> changed = markWatched(section.videos);
            TabPages.Page page = mPages.find(section.id);
            if (page != null && !changed.isEmpty()) {
                page.cards.refreshItems(changed);
            }
        }
    }

    /** From the account, or else from what was played on this phone. */
    private List<Video> markWatched(@Nullable List<Video> videos) {
        List<Video> changed = new ArrayList<>();
        for (Video video : videos != null ? videos : new ArrayList<Video>()) {
            if (video.videoId == null || video.playlistId != null && video.isPlaylistCard()) {
                continue;
            }
            Float watched = mWatched.get(video.videoId);
            if (watched == null && video.percentWatched <= 0) {
                VideoStateService.State state = VideoStateService.instance(this).getByVideoId(video.videoId);
                watched = state == null ? null : state.durationMs > 0
                        ? Math.min(100f, state.positionMs * 100f / state.durationMs) : state.video.percentWatched;
            }
            if (watched != null && watched > 0 && watched != video.percentWatched) {
                video.percentWatched = watched;
                changed.add(video);
            }
        }
        return changed;
    }

    /** The header says the name in large; the toolbar takes over once that has scrolled off. */
    private void syncToolbarTitle() {
        View name = findViewById(R.id.channel_header_name);
        View header = findViewById(R.id.channel_header);
        float alpha = 1f;
        if (mHeader.isShown()) {
            android.graphics.Rect bounds = new android.graphics.Rect(0, 0, name.getWidth(), name.getHeight());
            ((android.view.ViewGroup) header).offsetDescendantRectToMyCoords(name, bounds);
            alpha = bounds.height() > 0 && -mHeaderOffset >= bounds.bottom ? 1f : 0f;
        }
        if (mTitleView.getAlpha() != alpha) {
            mTitleView.setAlpha(alpha);
        }
    }

    /** NEWTUBE: name a link-opened channel once its first videos arrive. */
    private void maybeNameFromVideos(@Nullable List<Video> videos) {
        if (mTitleFromCard || videos == null) {
            return;
        }
        List<String> authors = new ArrayList<>();
        for (Video video : videos) {
            if (video != null) {
                authors.add(video.getAuthor());
            }
        }
        String name = ChannelTitle.fromAuthors(authors);
        if (name != null) {
            mTitleFromCard = true;
            mTitleView.setText(name);
        }
    }

    private void bindViews() {
        mTitleView = findViewById(R.id.mobile_channel_title);
        mAppBar = findViewById(R.id.mobile_channel_app_bar);
        mPage = findViewById(R.id.mobile_channel_page);
        mPageSkeleton = findViewById(R.id.mobile_channel_page_loading);
        mHeader = new ChannelHeaderView(this, findViewById(R.id.channel_header), new ChannelHeaderView.Listener() {
            @Override
            public void onChannelName(String name) {
                mTitleFromCard = true;
                mTitleView.setText(name);
            }

            @Override
            public void onHeaderAnswer() {
                syncTabs();
                showPageWhenReady();
            }

            @Override
            public void onSubscriptionKnown() {
                showPageWhenReady();
            }
        });
        mAppBar.addOnOffsetChangedListener((bar, offset) -> {
            mHeaderOffset = offset;
            syncToolbarTitle();
        });
        mBackButton = findViewById(R.id.mobile_channel_back);
    }

    private void setupPages() {
        mPosts = new ChannelPostsAdapter(this::onVideoClicked, new ChannelPostsAdapter.Listener() {
            @Override
            public void onLikeClicked(ChannelPost post) {
                togglePostLike(post);
            }

            @Override
            public void onCommentsClicked(ChannelPost post) {
                openPostComments(post);
            }

            @Override
            public void onImageClicked(ChannelPost post, int index) {
                PostImageViewer.show(MobileChannelActivity.this, post.images, index);
            }
        });
        mPages = new TabPages(findViewById(R.id.mobile_channel_pager), findViewById(R.id.mobile_channel_tabs),
                new TabPages.Listener() {
                    @Override
                    public void onPageCreated(TabPages.Page page) {
                        setupPage(page);
                    }

                    @Override
                    public void onPageRevealed(int id) {
                        if (mTabbed) {
                            loadIfNew(mSections.get(id));
                        }
                    }

                    @Override
                    public void onPageSelected(int id) {
                        onTabPicked(id);
                    }

                    @Override
                    public void onTabTappedAgain() {
                        page().grid.scrollToPosition(0);
                    }
                });
        rebuildTabs();
    }

    private void setupPage(TabPages.Page page) {
        page.layout = new GridLayoutManager(this, computeSpanCount());
        page.cards = new VideoCardAdapter(this::onVideoClicked, this::onVideoLongClicked);
        page.cards.setRows();
        page.footer = new LoadMoreFailureAdapter(this::retryLoadMore);
        page.state = new PageLoadState(page.root.findViewById(R.id.mobile_page_load_state), this::retryFirstPage);
        // NEWTUBE(mini-inset): the last row can scroll clear of the docked mini-player card.
        com.newtube.mobile.ui.playback.MiniPlayerListInset.attach(findViewById(R.id.mobile_mini_player), page.grid);

        // Channel rows (rare here) span the whole grid width in multi-column layouts, and so does
        // the "Couldn't load more" row after the cards.
        page.layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return position >= page.cards.getItemCount() || page.cards.isFullSpan(position)
                        ? page.layout.getSpanCount() : 1;
            }
        });

        page.grid.setHasFixedSize(true);
        page.grid.setItemViewCacheSize(8);
        page.grid.setLayoutManager(page.layout);
        // Cards first, so grid positions below the footer are card positions.
        if (mTabbed && page.id == ChannelTabs.Tab.POSTS.id) {
            page.skeleton.setRow(R.layout.item_mobile_skeleton_post);
            page.grid.setAdapter(new ConcatAdapter(page.cards, mPosts, page.footer));
        } else {
            page.grid.setAdapter(new ConcatAdapter(page.cards, page.footer));
        }
        // Next cards' thumbnails decoded before they scroll in (no grey card + fade on a fling).
        com.newtube.mobile.ui.common.FeedThumbnailPreloader.attach(page.grid, page.cards);
        page.grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                // dy == 0: a layout pass changed the visible range, not the user.
                if (page.id == mActiveSectionId) {
                    maybeTriggerPagination(dy != 0);
                }
            }
        });
        setupSwipeRefresh(page);
        render(page.id);
        Section section = mSections.get(page.id);
        if (section != null) {
            syncTabState(section);
        }
    }

    private void onTabPicked(int id) {
        if (id == mActiveSectionId) {
            return;
        }
        mActiveSectionId = id;
        mLastPaginationTriggerCount = -1;
        mRestoreSectionTitle = null; // the user picked a tab; a refresh must not undo it
        if (mTabbed) {
            loadActiveTab();
        }
        Section picked = mSections.get(id);
        if (picked != null) {
            picked.topUp.onUserAction(); // NEWTUBE(shorts)
            picked.topUp.onShown();
            topUpActiveIfShort();
        }
    }

    private void onVideoClicked(Video video) {
        if (mPresenter != null) {
            mPresenter.onVideoItemClicked(video);
        }
    }

    private boolean onVideoLongClicked(Video video) {
        if (mPresenter == null) {
            return false;
        }

        mPresenter.onVideoItemLongClicked(video);
        return true;
    }

    private void setupSwipeRefresh(TabPages.Page page) {
        page.swipe.setColorSchemeColors(getResources().getColor(R.color.mobile_color_on_surface));
        page.swipe.setProgressBackgroundColorSchemeColor(com.newtube.mobile.ui.common.ThemeMode.color(this, R.attr.newtubeColorSurface));
        page.swipe.setRefreshing(mRefreshing && page.id == mActiveSectionId);
        page.swipe.setOnRefreshListener(() -> {
            mRefreshing = true;
            boolean hasContent = hasContent();
            Section active = mSections.get(mActiveSectionId);
            if (mTabbed && active != null) {
                loadTab(active);
                setRefreshing(active.loading);
                return;
            }
            // The refresh rebuilds the tabs; land back on the one being read.
            mRestoreSectionTitle = hasContent && active != null ? active.title : null;

            if (mPresenter == null || !mPresenter.reload(hasContent)) {
                setRefreshing(false);
            }
        });
    }

    /** Failure state's Try again: the same first load, from a blank page. */
    private void retryFirstPage() {
        Section active = mSections.get(mActiveSectionId);
        if (mTabbed && active != null) {
            active.failure = -1;
            loadTab(active);
            syncTabState();
            return;
        }
        mHeader.retry();
        if (mPresenter != null) {
            mPresenter.reload(false);
        }
    }

    /** Footer's Try again: re-ask for the page that failed (its continuation key is unchanged). */
    private void retryLoadMore() {
        mLoadMoreFailedSectionId = -1;
        syncLoadMoreFooter();

        Section active = mSections.get(mActiveSectionId);
        if (mTabbed && active != null && active.id == ChannelTabs.Tab.POSTS.id) {
            loadMorePosts(active);
            return;
        }
        Video anchor = active != null ? anchorOf(active) : null;
        if (anchor == null || mPresenter == null) {
            return;
        }

        mPagingSectionId = active.id;
        mLastPaginationTriggerCount = page().cards.getItemCount();
        mPresenter.onScrollEnd(anchor);
    }

    /** The footer belongs to the section whose page failed; other tabs page normally. */
    private void syncLoadMoreFooter() {
        for (TabPages.Page page : mPages.all()) {
            page.footer.setFailed(mLoadMoreFailedSectionId != -1 && mLoadMoreFailedSectionId == page.id);
        }
    }

    private boolean hasContent() {
        for (Section section : mSections.values()) {
            if (!section.videos.isEmpty()) {
                return true;
            }
        }

        return false;
    }

    private void maybeTriggerPagination(boolean userScroll) {
        Section active = mSections.get(mActiveSectionId);
        if (mTabbed && active != null && active.id == ChannelTabs.Tab.POSTS.id) {
            if (mPosts.hasPosts() && page().layout.findLastVisibleItemPosition() >= mPosts.getItemCount() - 3) {
                loadMorePosts(active);
            }
            return;
        }
        Video anchor = active != null ? anchorOf(active) : null;
        if (active == null || active.videos.isEmpty() || anchor == null || mPresenter == null) {
            return;
        }

        // Its next page failed: wait for Try again instead of re-firing on every scroll frame.
        if (mLoadMoreFailedSectionId == active.id) {
            return;
        }

        int lastVisible = page().layout.findLastVisibleItemPosition();
        int itemCount = page().cards.getItemCount();

        if (lastVisible == RecyclerView.NO_POSITION || itemCount == 0) {
            return;
        }

        if (lastVisible >= itemCount - SCROLL_END_THRESHOLD_ITEMS && itemCount != mLastPaginationTriggerCount) {
            if (userScroll) {
                active.topUp.onUserAction(); // NEWTUBE(shorts): the user asked for more
            } else if (!active.topUp.takeAutomatic(hasMore(anchor))) {
                return; // a layout pass, not the user: only within the top-up budget
            }
            mLastPaginationTriggerCount = itemCount;
            mPagingSectionId = active.id;
            // Continues the ACTIVE section; the continuation arrives as an ACTION_APPEND
            // VideoGroup with the same id and merges back into it.
            mPresenter.onScrollEnd(anchor);
        }
    }

    /** The video the section's next page continues from: the last of its group, Shorts included. */
    private static Video anchorOf(Section section) {
        List<Video> raw = section.group != null ? section.group.getVideos() : null;
        if (raw != null && !raw.isEmpty()) {
            return raw.get(raw.size() - 1);
        }
        return section.videos.isEmpty() ? null : section.videos.get(section.videos.size() - 1);
    }

    private static boolean hasMore(Video anchor) {
        return anchor != null && anchor.getGroup() != null && anchor.getGroup().getNextPageKey() != null;
    }

    /**
     * NEWTUBE(shorts): with its Shorts dropped the tab on screen may be too short to scroll, and
     * then nothing would ever ask for its next page: fetch it now, within the tab's
     * {@link FilteredPageTopUp} budget - only right after one of its pages landed (not after a
     * cancel or a failure) or when its tab is picked. Returns whether a page was asked for.
     */
    private boolean topUpActiveIfShort() {
        Section active = mSections.get(mActiveSectionId);
        Video anchor = active != null ? anchorOf(active) : null;
        if (active == null || anchor == null || mPresenter == null || mTornDown || isFinishing()
                || isDestroyed() || mLoadMoreFailedSectionId == active.id) {
            return false;
        }
        if (!active.topUp.take(active.videos.size(), hasMore(anchor))) {
            return false;
        }
        mPagingSectionId = active.id;
        com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log("channel-topup section=" + active.id
                + " page=" + active.topUp.pages() + " items=" + active.videos.size());
        mPresenter.onScrollEnd(anchor);
        return true;
    }

    private int computeSpanCount() {
        return com.newtube.mobile.ui.common.MobileGrid.computeSpanCount(this);
    }

    /** Sync the TabLayout with the current sections (delivery order), keeping the selection. */
    private void rebuildTabs() {
        Map<Integer, String> titles = new LinkedHashMap<>();
        for (Section section : mSections.values()) {
            String title = section.title != null && !section.title.isEmpty() ? section.title
                    : getString(ChannelTabShortcuts.isShortcutRow(section.videos) // NEWTUBE(#63)
                            ? R.string.mobile_channel_tab_more : R.string.mobile_channel_tab_videos);
            titles.put(section.id, title);
        }
        if (titles.isEmpty()) {
            titles.put(-1, "");
        }
        mPages.setTabs(titles, mActiveSectionId);
    }

    /** Push the section's videos into its list, if it has one yet. */
    private void render(int id) {
        if (id == mActiveSectionId) {
            mLastPaginationTriggerCount = -1;
        }
        syncLoadMoreFooter();
        TabPages.Page page = mPages.find(id);
        Section section = mSections.get(id);
        if (page != null) {
            page.cards.submitList(section != null ? new ArrayList<>(section.videos) : new ArrayList<>());
        }
    }

    // ---------------------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------------------

    @Override
    protected void onResume() {
        super.onResume();

        // REORDER_TO_FRONT may reuse an existing channel Activity, bypassing onCreate entirely.
        // Complete a watch-page channel handoff here as well so that path still becomes mini mode.
        if (MiniPlayerBridge.completePendingNavigation()) {
            mAnimateMiniFromPlayer = true;
            overridePendingTransition(0, 0);
        }

        if (mPresenter != null) {
            mPresenter.onViewResumed();
        }
        // Last-resumed host wins: a video opened from this channel minimizes back onto it.
        MiniPlayerBridge.registerMiniHost(this);
        if (mMiniPlayer != null) {
            mMiniPlayer.sync(mAnimateMiniFromPlayer);
            mAnimateMiniFromPlayer = false;
        }
    }

    @Override
    public boolean prepareMiniPlayerForHandoff(Runnable onDrawn) {
        return mMiniPlayer != null && mMiniPlayer.prepareForHandoff(onDrawn);
    }

    @Override
    public Class<?> getMiniHostViewClass() {
        return ChannelView.class;
    }

    @Override
    public int getMiniCardBottomOffsetPx() {
        // Overlay card (mobile_mini_player_overlay.xml) sits flush at the content bottom.
        return 0;
    }

    @Override
    protected void onPause() {
        // NEWTUBE(motion): a docked card stays up frozen until the player covers it.
        if (mMiniPlayer != null) {
            mMiniPlayer.onHostPause();
        }
        super.onPause();

        if (mPresenter != null) {
            mPresenter.onViewPaused();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mMiniPlayer != null) {
            mMiniPlayer.onHostStop();
        }
    }

    @Override
    protected void onDestroy() {
        MiniPlayerBridge.unregisterMiniHost(this);
        mTornDown = true;
        if (mComments != null) {
            mComments.release();
        }
        mPage.removeCallbacks(mShowPage);
        mTabRequests.clear();
        mHeader.release();

        if (mPresenter != null && mPresenter.getView() == this) {
            mPresenter.onViewDestroyed();
        }

        super.onDestroy();
    }

    private void handleBack() {
        if (mPresenter != null && mPresenter.getView() == this) {
            mPresenter.onFinish();
        }

        finish();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        if (mPages != null) {
            for (TabPages.Page page : mPages.all()) {
                page.layout.setSpanCount(com.newtube.mobile.ui.common.MobileGrid.computeSpanCount(newConfig));
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // ChannelView
    // ---------------------------------------------------------------------------------

    @Override
    public void update(VideoGroup group) {
        if (group == null) {
            return;
        }

        runOnUiThread(() -> {
            if (syncHeader()) {
                startTabs();
            }
            int id = group.getId();
            Section section = mSections.get(id);
            boolean isNewSection = section == null;
            List<Video> shown = ShortsFilter.withoutShorts(group.getVideos()); // NEWTUBE(shorts)
            boolean content = group.getAction() != VideoGroup.ACTION_REMOVE && group.getAction() != VideoGroup.ACTION_SYNC;
            boolean own = mTabbed && ChannelTabs.Tab.byId(id) != null;
            if (mTabbed && !own) {
                rememberWatched(group.getVideos(), !content);
                if (content) {
                    mTvGroups.add(group);
                    return;
                }
            } else if (own && content) {
                markWatched(group.getVideos());
            }
            int shortsDropped = (group.getVideos() != null ? group.getVideos().size() : 0)
                    - (shown != null ? shown.size() : 0);
            mShortsEmptied |= content && shortsDropped > 0;
            // ...and no Shorts tab: the channel's Shorts section (emptied here, or already by the
            // service under a stored "Hide shorts from a channel") never becomes a tab. Any other
            // section keeps its tab while it has more to load, even if this page was all Shorts
            // (its last Short is the next page's anchor); one with nothing now and nothing more to
            // load, or nothing to continue from, is left out.
            if (isNewSection && content && (shown == null || shown.isEmpty())
                    && (ShortsFilter.isShortsSection(group.getTitle(), getString(R.string.header_shorts), group.getVideos())
                        || group.getNextPageKey() == null || group.isEmpty())) {
                return;
            }

            if (content) {
                maybeNameFromVideos(group.getVideos());
            }

            switch (group.getAction()) {
                case VideoGroup.ACTION_REPLACE:
                    section = new Section(id, group.getTitle());
                    section.videos.addAll(shown);
                    mSections.put(id, section);
                    break;
                case VideoGroup.ACTION_REMOVE:
                    if (section != null) {
                        section.videos.removeAll(group.getVideos());
                    }
                    break;
                case VideoGroup.ACTION_SYNC:
                    if (section != null) {
                        syncVideos(section, group.getVideos());
                    }
                    // NEWTUBE(#45): a SYNC item was mutated in place (Original titles, DeArrow),
                    // so submitList() sees the same objects and never rebinds - rebind it here.
                    for (TabPages.Page page : mPages.all()) {
                        page.cards.refreshItems(group.getVideos());
                    }
                    break;
                case VideoGroup.ACTION_PREPEND:
                    if (section == null) {
                        section = new Section(id, group.getTitle());
                        mSections.put(id, section);
                    }
                    section.videos.addAll(0, shown);
                    break;
                case VideoGroup.ACTION_APPEND:
                default:
                    if (section == null) {
                        section = new Section(id, group.getTitle());
                        mSections.put(id, section);
                    } else if ((section.title == null || section.title.isEmpty()) && group.getTitle() != null) {
                        section.title = group.getTitle();
                    }
                    appendNew(section, shown);
                    break;
            }

            if (content && section != null) {
                section.group = group; // NEWTUBE(shorts): the next page's anchor
                section.topUp.onPageLanded(shortsDropped);
            }

            // A SYNC/REMOVE for an unknown section (e.g. the just-watched video's position
            // sync arriving on resume before any section loaded) must not touch the map —
            // guard the empty case or iterator().next() throws.
            if (mSections.isEmpty()) {
                return;
            }

            // Pull-to-refresh rebuilt the sections: the tab that was being read wins again.
            if (isNewSection && mRestoreSectionTitle != null && mSections.containsKey(id)
                    && mRestoreSectionTitle.equals(mSections.get(id).title)) {
                mActiveSectionId = id;
                mRestoreSectionTitle = null;
            }

            // First section to arrive becomes the visible one.
            if (mActiveSectionId == -1 || !mSections.containsKey(mActiveSectionId)) {
                mActiveSectionId = mSections.keySet().iterator().next();
            }

            TabPages.Page blank = mPages.find(-1);
            boolean waited = blank != null && blank.skeleton.isLoading();
            rebuildTabs();
            if (hasContent()) {
                hideMessage(page());
            }
            render(id);
            if (waited && id == mActiveSectionId) { // the blank page's skeleton fades over the first list
                page().skeleton.show();
                page().skeleton.setLoading(false, hasContent(), page().grid);
            }
        });
    }

    private void appendNew(Section section, List<Video> videos) {
        for (Video video : videos) {
            if (!section.videos.contains(video)) {
                section.videos.add(video);
            }
        }
    }

    private void syncVideos(Section section, List<Video> videos) {
        for (Video video : videos) {
            int idx = section.videos.indexOf(video);
            if (idx >= 0) {
                section.videos.set(idx, video);
            }
        }
    }

    @Override
    public void setPosition(int index) {
        runOnUiThread(() -> {
            mPages.select(index, false); // comes back through onPageSelected
        });
    }

    @Override
    public void clear() {
        runOnUiThread(() -> {
            mSections.clear();
            mShortsEmptied = false;
            mActiveSectionId = -1;
            mLastPaginationTriggerCount = -1;
            mLoadMoreFailedSectionId = -1;
            mPagingSectionId = -1;
            if (!mRefreshing) {
                mRestoreSectionTitle = null; // only a refresh's own clear carries the tab over
                mAppBar.setExpanded(true, false);
            }
            mPages.clear();
            rebuildTabs();
            if (!mRefreshing) {
                applyChannelTitle(); // NEWTUBE: another channel opened into this page
                startTabs();
            }
        });
    }

    @Override
    public void showProgressBar(boolean show) {
        runOnUiThread(() -> {
            if (mTabbed) { // each tab has a skeleton of its own
                if (!show) {
                    topUpActiveIfShort();
                }
                return;
            }
            if (!show && topUpActiveIfShort()) {
                return; // NEWTUBE(shorts): another page is on its way - still loading
            }
            // Pull-to-refresh draws its own spinner over the rows; the skeleton is for an empty list.
            mProgressShowing = show;
            if (show) {
                page().skeleton.setLoading(!hasContent() && !mRefreshing, hasContent(), page().grid);
            } else {
                // "Done" comes just before the rows: decided once they are in.
                mPage.post(() -> {
                    if (!mProgressShowing && !mTabbed) {
                        page().skeleton.setLoading(false, hasContent(), page().grid);
                    }
                });
            }
            if (!show) {
                setRefreshing(false);
                showEmptyIfShortsLeftNothing();
            }
        });
    }

    /**
     * NEWTUBE(shorts): the page loaded, but the Shorts filter left no card in any tab (a channel of
     * only Shorts, or a Shorts list reached some other way) - the empty state, never a blank page
     * (#63). ShortsFilter drops the tiles that lead to a Shorts list; this is the safety net.
     */
    private void showEmptyIfShortsLeftNothing() {
        if (mShortsEmptied && !hasContent() && !page().state.isShowing()) {
            showMessage(page(), LoadFailure.EMPTY);
        }
    }

    /**
     * NEWTUBE(page-load-errors): the first load put nothing on screen. Rows still on screen (a
     * pull-to-refresh that failed) stay - stale rows beat a full-page error, as on Home - with a
     * snackbar saying the refresh failed. Otherwise the grid gives way to the Home-style empty
     * state with Try again.
     */
    @Override
    public void showLoadFailure(int state) {
        runOnUiThread(() -> {
            if (mTabbed) {
                mTvFailure = state;
                return;
            }
            setRefreshing(false);
            page().skeleton.setLoading(false, hasContent(), page().grid);
            mRestoreSectionTitle = null;

            if (hasContent()) {
                if (state != LoadFailure.EMPTY) {
                    showRefreshFailed(state);
                }
                return;
            }

            showMessage(page(), state);
        });
    }

    private void showRefreshFailed(int state) {
        Snackbar.make(findViewById(android.R.id.content),
                state == LoadFailure.NO_CONNECTION
                        ? R.string.mobile_empty_no_connection : R.string.mobile_refresh_error,
                Snackbar.LENGTH_SHORT).show();
    }

    /** NEWTUBE(page-load-errors): a next page failed - footer row with Try again, rows stay. */
    @Override
    public void showLoadMoreFailure() {
        runOnUiThread(() -> {
            mLoadMoreFailedSectionId = mPagingSectionId != -1 ? mPagingSectionId : mActiveSectionId;
            syncLoadMoreFooter();
        });
    }
}
