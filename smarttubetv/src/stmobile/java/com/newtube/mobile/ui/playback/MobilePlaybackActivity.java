package com.newtube.mobile.ui.playback;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.tv.BuildConfig;
import com.liskovsoft.mediaserviceinterfaces.LiveChatService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;
import io.reactivex.rxjava3.disposables.Disposable;

import com.github.vkay94.dtpv3.DoubleTapPlayerView;
import com.github.vkay94.dtpv3.DoubleTapPlayerViewImpl;
import com.github.vkay94.dtpv3.youtube.YouTubeOverlay;

import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.TimeBar;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.mediaserviceinterfaces.data.ChatItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.ChatReceiver;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.SeekBarSegment;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.BrowseView;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;
import com.newtube.mobile.casting.CastPickerLauncher;
import com.newtube.mobile.casting.CastSessionManager;
import com.newtube.mobile.casting.CastVolumeKeys;
import com.newtube.mobile.player.Media3DebugInfoManager;
import com.newtube.mobile.player.Media3PlayerController;
import com.newtube.mobile.player.Media3PlayerInitializer;
import com.newtube.mobile.player.Media3SubtitleManager;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.liskovsoft.smartyoutubetv2.common.utils.ClickbaitRemover;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.downloads.DownloadItem;
import com.newtube.mobile.SessionWarmup;
import com.newtube.mobile.ui.common.ChannelAvatars;
import com.newtube.mobile.ui.common.FrameGate;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.MagneticDrag;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.ui.common.MobileSheets;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.common.ThemeMode;
import com.newtube.mobile.ui.common.ThemeRefresh;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Formatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Touch player - PLAYER POLISH wave.
 *
 * <p>Built the same way as the {@code EmbedPlayerView} template (ARCHITECTURE.md, section 6): a
 * plain media3 {@code PlayerView} (here the {@link DoubleTapPlayerViewImpl} subclass, still no
 * Leanback) wired straight to {@link Media3PlayerController} and {@link Media3PlayerInitializer}, with
 * this Activity itself implementing {@link PlaybackView} and being handed to
 * {@link PlaybackPresenter#setView}. The 11 playback controllers owned by {@code PlaybackPresenter}
 * (VideoLoader, VideoState, Suggestions, ErrorFixer, PlayerUI, ...) are reused completely unchanged;
 * this class is only the touch View layer. The engine (open calls, position, duration, play-pause,
 * speed, formats, resize) is untouched - this wave adds a polished custom control surface, open/close
 * transitions, swipe-down-to-dismiss and buffer tuning on top.</p>
 *
 * <h3>Controls</h3>
 * The stock {@code PlaybackControlView} is disabled ({@code use_controller="false"}); instead a
 * custom overlay (top back + title, large center play/pause/replay, bottom {@link PlayerTimeBar}
 * with current/total time + fullscreen toggle) is shown/hidden on a single tap and auto-hidden after
 * {@link #AUTO_HIDE_MS}. Double-tap left/right seeks +/-10s via the {@code doubletapplayerview}
 * module's {@link YouTubeOverlay}, wired to the live player. Position/buffer are polled and seeking
 * is wired straight to {@link Media3PlayerController}.
 */
public class MobilePlaybackActivity extends MobileActivity
        implements PlaybackView, LiveChatSheet.Host {

    private static final long AUTO_HIDE_MS = 3_500;
    private static final long PROGRESS_UPDATE_MS = 500;
    /** Live-edge jump target: mirrors the shared VideoStateController's ~15s park behind the edge. */
    private static final long LIVE_EDGE_OFFSET_MS = 15_000;
    /** Within this of the edge counts as "watching live" (the park offset plus segment slack). */
    private static final long LIVE_EDGE_THRESHOLD_MS = 20_000;
    /** Trigger related-list paging when the content is scrolled within this many px of the bottom. */
    private static final int SUGGESTIONS_PAGE_THRESHOLD_PX = 800;

    PlayerContainerLayout mContainer;
    PinchZoomLayout mVideoArea;
    private TextView mZoomHintView;
    private DoubleTapPlayerViewImpl mPlayerView;
    private YouTubeOverlay mYouTubeOverlay;
    View mControlsRoot;
    @Nullable private View mTopScrim;
    @Nullable private View mBottomScrim;
    /** NEWTUBE(issue #9): the last known video display aspect (pixel aspect included), 0 = none yet. */
    private float mVideoAspect;
    TextView mTitleView;
    private ImageButton mBackButton;
    ImageButton mPlayPauseButton;
    private ImageButton mFullscreenButton;
    private TextView mPositionView;
    private TextView mDurationView;
    private TextView mLiveChip;
    /**
     * NEWTUBE(seek bar): YouTube's seek bar. Outside mControlsRoot: in portrait it stays on the
     * video's bottom edge as a thin progress line while the controls are hidden.
     */
    PlayerTimeBar mTimeBar;
    /** The row on the bar: time, current chapter, fullscreen. */
    @Nullable private View mBottomRow;
    /** Previous / play-pause / next, and the top-right options: they step aside while scrubbing. */
    @Nullable private View mTransport;
    @Nullable private View mOptionsRow;
    /** Over the top of the video: "Release to cancel" (seek bar). */
    @Nullable private TextView mTopPill;
    /** NEWTUBE(gestures): brightness / volume while a side swipe sets it (SwipeLevels). */
    @Nullable View mLevelPill;
    private final PlayerSwipes mSwipes = new PlayerSwipes(this);
    /** The controls faded aside for a seek-bar drag (setScrubChrome). */
    boolean mScrubChromeHidden;
    private ProgressBar mProgressBar;
    /** First-run only: "one-time setup" line under the spinner while the session is cold. */
    private TextView mSetupHint;
    /** Persistent "why playback stopped" line (see {@link #showPlaybackNotice}). */
    private TextView mNoticeView;
    ImageButton mSubtitlesButton;
    private ImageButton mMoreButton;
    ImageButton mPrevButton;
    ImageButton mNextButton;
    private ViewGroup mDebugViewGroup;

    // Casting: cast button + the "Playing on TV" remote panel. The session is kept here too, for
    // the player's own checks (re-pause at READY, hold-speed, seeks to the TV).
    final CastPanel mCast = new CastPanel(this);
    private CastSessionManager mCastSessionManager;

    // Subtitle styling + debug overlay. Both mirror the TV PlaybackFragment wiring: the subtitle
    // manager applies the user's stored SubtitleStyle to the PlayerView's built-in SubtitleView;
    // the debug manager drives the "stats for nerds" overlay. Created lazily once the player exists.
    private Media3SubtitleManager mSubtitleManager;
    private Media3DebugInfoManager mDebugInfoManager;

    // Watch page (portrait content column under the video).
    private View mWatchRoot;
    NestedScrollView mWatchScroll;
    private View mWatchContent;
    final WatchHeader mWatchHeader = new WatchHeader(this);
    final WatchActions mWatchActions = new WatchActions(this);
    final WatchDownloads mWatchDownloads = new WatchDownloads(this);
    final WatchSuggestions mWatchSuggestions = new WatchSuggestions(this);
    private ImageView mWatchComposeAvatar;

    // Comments + live chat entries. Keys come from the loaded metadata. Comments open the panel
    // over the watch page (CommentsPanel); live chat opens its bottom sheet.
    View mWatchCommentsEntry;
    private TextView mWatchCommentsCount;
    private CommentsPanel mCommentsPanel;
    /** NEWTUBE(comments-panel): best effort, a little after the video starts, so the panel opens full. */
    private static final long COMMENTS_PREFETCH_DELAY_MS = 2_000;
    private final Runnable mPrefetchComments = this::prefetchComments;
    /** Shown above the seek bar ONLY while scrubbing: a pill with the time and chapter under the finger. */
    private TextView mScrubChapterView;
    private final PlayerSheets mSheets = new PlayerSheets(this);
    private final ChaptersUi mChapters = new ChaptersUi(this, mSheets);
    private final QualityAndAudioSheets mQualityAndAudio = new QualityAndAudioSheets(this, mSheets);
    private final CaptionsControl mCaptions = new CaptionsControl(this, mSheets);
    private final SpeedSheet mSpeed = new SpeedSheet(this, mSheets);
    private final PlayerGearMenu mGearMenu =
            new PlayerGearMenu(this, mSheets, mQualityAndAudio, mCaptions, mSpeed);
    private View mWatchChatEntry;
    String mCommentsKey;
    private String mLiveChatKey;

    // Live chat stream: the reused ChatController pushes a ChatReceiver here; incoming messages
    // accumulate into a bounded buffer that the LiveChatSheet seeds from and observes live.
    private static final int MAX_CHAT_ITEMS = 250;
    private final List<ChatItem> mChatItems = new ArrayList<>();
    private ChatReceiver mChatReceiver;
    private LiveChatSheet.Observer mChatObserver;
    private Disposable mLiveChatAction;

    /**
     * Keep the portrait video box tied to the width the watch page actually receives. Display
     * metrics can still describe the old landscape window inside onConfigurationChanged (observed
     * on Pixel), which used to leave a 2251 * 9 / 16 tall black box after rotating back.
     */
    private final View.OnLayoutChangeListener mWatchRootLayoutListener =
            (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                int width = right - left;
                // Not in PiP: a portrait layout override (a landscape tablet that left
                // fullscreen in place) outlives the PiP window, which must stay video-only.
                if (width > 0 && !this.mIsInPip && !this.mPipEnterPending
                        && layoutOrientation()
                        == Configuration.ORIENTATION_PORTRAIT) {
                    applyPortraitVideoHeight(width);
                }
            };

    PlaybackPresenter mPresenter;
    private Media3PlayerInitializer mPlayerInitializer;
    Media3PlayerController mExoPlayerController;
    ExoPlayer mPlayer;
    // NEWTUBE(bench): position/seek evidence for the in-app source benchmark; null unless
    // debug.arc.bench=1 on a debug or benchmark build (see BenchTicker).
    @Nullable
    private com.newtube.mobile.player.BenchTicker mBenchTicker;
    private boolean mIsEngineBlocked;

    boolean mControlsVisible;
    boolean mScrubbing;
    boolean mIsEnded;
    boolean mIsInPip;
    /** True between onStop and onStart; distinguishes PiP-dismiss orderings (see onPictureInPictureModeChanged). */
    private boolean mIsStopped;
    /** True between onResume and onPause. Gates auto-enter PiP (see {@link PictureInPicture#shouldAutoEnterPip()}). */
    boolean mIsResumed;
    /**
     * Set when PiP mode ends, cleared when the fullscreen UI actually resumes. If onStop arrives
     * with it still set, the PiP window was DISMISSED (the X / swipe-away), not expanded: Android 16's
     * pip2 shell doesn't finish the activity on dismiss (it delivers modeChanged(false) then onStop
     * and parks the task at the bottom), so without this the "closed" video kept playing audio
     * forever and the stopped player lingered as a zombie task that hijacked the next video open.
     */
    private boolean mPipDismissPending;
    /**
     * The player's orientation request at rest: follow the phone, within the system auto-rotate
     * setting. USER rather than UNSPECIFIED because the player window is translucent: an
     * UNSPECIFIED translucent activity has no say, so the display took its orientation from
     * whatever was behind it - fine over Browse, but a video opened from another app sits over
     * that app or the launcher (portrait-only on Pixel), and never rotated. Same value as the
     * manifest's screenOrientation.
     */
    private static final int FREE_ORIENTATION = ActivityInfo.SCREEN_ORIENTATION_USER;
    /** Pending hand-back of the fullscreen button's forced orientation (see toggleFullscreen). */
    private final OrientationHandBack mOrientationHandBack = new OrientationHandBack();
    @Nullable
    private android.view.OrientationEventListener mOrientationListener;
    private int mLastPhoneDegrees = android.view.OrientationEventListener.ORIENTATION_UNKNOWN;
    private final Runnable mOrientationSettleCheck = () -> onPhoneOrientation(mLastPhoneDegrees);
    /** True while in true background audio-only playback (video renderer dropped); see setBackgroundAudioMode. */
    private boolean mBackgroundAudioMode;

    // Background-playback foreground service (reuses THIS Activity's player; see MobilePlaybackService).
    private final BackgroundPlayback mBackground = new BackgroundPlayback(this);

    private final PictureInPicture mPip = new PictureInPicture(this);

    private final StringBuilder mFormatBuilder = new StringBuilder();
    private final Formatter mFormatter = new Formatter(mFormatBuilder, Locale.getDefault());

    private final Runnable mHideControlsRunnable = this::onAutoHideTick;
    private final Runnable mProgressUpdateRunnable = this::onProgressTick;
    private final Runnable mLineUpdateRunnable = this::onLineTick;

    // ---------------------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------------------

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SystemPipBridge.attach(this);
        sCurrent = new java.lang.ref.WeakReference<>(this);

        // A tapped card supplies its own geometry-driven open below. Suppress Android's whole-
        // window animation so it cannot fade/scale the custom thumbnail morph a second time.
        if (PlayerTransitionBridge.hasPending()) {
            overridePendingTransition(0, 0);
        }

        // NOTE: buffer tuning is applied locally around createPlayer() (see createPlayerObjects),
        // NOT here - forcing PlayerData.setVideoBufferType() on every onCreate permanently
        // overwrote the user's persisted global buffer preference. See createPlayerObjects().

        setContentView(R.layout.activity_mobile_playback);

        // NEWTUBE(motion): Back minimizes like YouTube, and the back gesture previews it (the video
        // shrinks toward the mini card with the finger). Added here, before the comments panel's
        // callback, so an open panel still takes Back first.
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackStarted(@NonNull androidx.activity.BackEventCompat backEvent) {
                onBackGestureStarted();
            }

            @Override
            public void handleOnBackProgressed(@NonNull androidx.activity.BackEventCompat backEvent) {
                onBackGestureProgressed(backEvent.getProgress());
            }

            @Override
            public void handleOnBackCancelled() {
                onBackGestureCancelled();
            }

            @Override
            public void handleOnBackPressed() {
                handleBack();
            }
        });

        bindViews();
        setupVideoSurface();
        setupControls();
        setupWatchContent();

        int orientation = layoutOrientation();
        applyWatchLayoutForOrientation(orientation);
        applySystemBarsForOrientation(orientation);
        updateFullscreenIcon(orientation);

        // NOTE: position matters! Mirrors EmbedPlayerView.initPlayer()/PlaybackFragment.onCreate():
        // create the controller objects and hand the presenter our view BEFORE building the actual
        // player, then call onViewInitialized() to (re-)init all 11 playback controllers.
        // NEWTUBE(media3): the engine behind this activity is androidx.media3; the controller
        // mirrors ExoPlayerController's surface, so everything below it is unchanged.
        mPresenter = PlaybackPresenter.instance(this);
        mPlayerInitializer = new Media3PlayerInitializer(this);
        mExoPlayerController = new Media3PlayerController(this, mPresenter);

        mPresenter.setView(this);
        mPresenter.onViewInitialized();

        createPlayerObjects();

        mPip.registerPipReceiver();

        // Casting: observe the (process-wide) session so the "Playing on TV" panel follows
        // whatever session connects/updates/ends while this player is open. A session that
        // already exists (activity recreated mid-cast) restores the panel immediately.
        mCastSessionManager = CastSessionManager.instance(this);
        mCast.attach(mCastSessionManager);

        finishIfNothingToPlay(savedInstanceState);
    }

    /**
     * NEWTUBE(dead-player): this Activity can be brought up by something OTHER than a video open,
     * and when it is, nothing downstream ever gives it a video - so it renders the full watch page
     * parked at 00:00 with an empty title/duration, no error and no way forward. Observed on the
     * Pixel 9 after an in-place update (2026-09-07): the install killed the process
     * ("Force removing ActivityRecord{...MobilePlaybackActivity}: app died, no saved state") and
     * SystemUI relaunched the component directly - {@code START u0 {cmp=.../MobilePlaybackActivity}
     * with LAUNCH_SINGLE_TOP from uid 10244 (com.android.systemui)} - a bare Intent with no video.
     * The process then logged nothing at all beyond auto-hide timer ticks for 19 minutes. The same
     * shape applies to any task restore after process death.
     *
     * <p>The video always precedes the Activity on a real open: {@code PlaybackPresenter.openVideo}
     * runs {@code onNewVideo} (which strongly parks the item in {@code Playlist.instance()}, so the
     * presenter's WeakReference cannot be collected out from under us) BEFORE
     * {@code startView(PlaybackView.class)}. So "presenter has no video" at the end of onCreate is
     * a reliable "nobody asked for a video", not a race. A pending card morph is treated as a real
     * open too, belt-and-braces, and a configuration recreate is exempt (it has saved state and the
     * presenter still holds the video).
     *
     * <p>Deliberately at the END of onCreate rather than an early return: the Activity is fully
     * constructed, so every later lifecycle callback stays safe on the way out. Building a player
     * we immediately discard costs a few hundred ms on a path that only happens after an app
     * update - far cheaper than guarding seven lifecycle methods against a half-built screen.
     */
    private void finishIfNothingToPlay(@Nullable Bundle savedInstanceState) {
        if (mPresenter == null) {
            return;
        }

        if (!shouldFinishWithoutVideo(savedInstanceState != null,
                PlayerTransitionBridge.hasPending(), mPresenter.getVideo() != null)) {
            return;
        }

        NetPath.log("playback-activity abort=no-video reason=bare-launch");

        // Land the user on Home instead of a dead player. startDefaultView picks the stack top, or
        // the root (Browse) when the stack is empty - which is exactly the cold-process case here.
        getViewManager().startDefaultView();
        finishReally();
    }

    /**
     * Decision half of {@link #finishIfNothingToPlay}, split out so the exact conditions are
     * unit-testable without an Activity. Bail out ONLY on a fresh launch that carries no video
     * anywhere: saved state means a configuration recreate (the presenter still owns the video),
     * and a pending card morph means a tap is in flight.
     */
    static boolean shouldFinishWithoutVideo(boolean hasSavedState, boolean hasPendingTransition,
            boolean presenterHasVideo) {
        return !hasSavedState && !hasPendingTransition && !presenterHasVideo;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        cancelClose();
        super.onNewIntent(intent);
        // REORDER_TO_FRONT reuses this instance after mini mode. The pending card snapshot means
        // this is a new feed selection, not a plain mini-card expansion.
        if (PlayerTransitionBridge.hasPending()) {
            overridePendingTransition(0, 0);
        }
        // NEWTUBE(link-while-playing): see mRoutedInWhileLeaving.
        if (routedInWhileLeaving(mIsResumed, mIsInPip, SystemPipBridge.isRestoreIntent(intent))) {
            mRoutedInWhileLeaving = true;
            logPip("routed-in while-leaving");
        }
    }

    /**
     * NEWTUBE(link-while-playing): a share link opened while this player plays in the foreground
     * starts the external-intent router in its OWN task ({@code :router}, see the manifest). That
     * task switch pauses us with the Android 12+ auto-enter flag armed, so the system starts moving
     * this task into PiP; the router then routes the new video back here (onNewIntent), but the PiP
     * shell ignores a relaunch while the entry is still animating - the new video ended up playing
     * in a PiP window over the launcher (Pixel 9, r3a; 1.9.0 has the same router and auto-enter, so
     * the same race). A later link expanded it again, because a relaunch of an ENTERED PiP task
     * expands. So: a video routed in while we are leaving (paused, not yet in PiP) marks the PiP
     * that follows as unwanted, and onPictureInPictureModeChanged expands it straight back.
     * Cleared by onResume (the normal case: the routed-in open simply brings us to the front).
     */
    private boolean mRoutedInWhileLeaving;
    private int mRoutedInRestoreAttempts;
    private final Runnable mRoutedInRestore = this::restoreRoutedInPip;

    /**
     * Expand a PiP the routed-in link started. Our mode-change callback can arrive while the PiP
     * shell is still animating the entry, and it ignores a relaunch until that ends - so re-check
     * shortly after, a bounded number of times.
     */
    private void restoreRoutedInPip() {
        if (!mIsInPip || isFinishing() || isDestroyed() || mRoutedInRestoreAttempts >= 3) {
            return;
        }
        mRoutedInRestoreAttempts++;
        logPip("restore reason=routed-in-during-pip-entry attempt=" + mRoutedInRestoreAttempts);
        SystemPipBridge.restore(this);
        Utils.postDelayed(mRoutedInRestore, 500);
    }

    private boolean isInPipModeNow() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode();
    }

    /** NEWTUBE(theme): the one player instance, for {@link #isCoveringScreens}. */
    private static java.lang.ref.WeakReference<MobilePlaybackActivity> sCurrent = new java.lang.ref.WeakReference<>(null);

    /**
     * NEWTUBE(theme): the full-window player is on screen (started, not minimized, not in PiP), so
     * the screen under it is paused but visible. Relaunching that screen there is not safe: the
     * relaunch passes through onResume, whose ViewManager.addTop drops the player from the view
     * stack, and the next minimize never completed (a frozen morph over a blank page). A theme
     * change waits for that screen's own onResume instead (MobileActivity.onThemeChanged).
     */
    public static boolean isCoveringScreens() {
        MobilePlaybackActivity player = sCurrent.get();
        return player != null && !player.mIsStopped && !player.isFinishing() && !player.isDestroyed()
                && !player.isInPipModeNow();
    }

    /** Pinned as far as the launcher restore is concerned (see {@link #mPipStateStale}). */
    boolean isPinnedForRestore() {
        return pinnedForRestore(isInPipModeNow(), mPipStateStale);
    }

    static boolean pinnedForRestore(boolean platformSaysPinned, boolean stateStale) {
        return platformSaysPinned && !stateStale;
    }

    /** Decision half of {@link #mRoutedInWhileLeaving}; our own expand request never counts. */
    static boolean routedInWhileLeaving(boolean resumed, boolean inPip, boolean ownRestoreRequest) {
        return !resumed && !inPip && !ownRestoreRequest;
    }

    private void bindViews() {
        mContainer = findViewById(R.id.mobile_player_container);
        mVideoArea = findViewById(R.id.mobile_video_area);
        mZoomHintView = findViewById(R.id.mobile_player_zoom_hint);
        mPlayerView = findViewById(R.id.mobile_player_view);
        // NEWTUBE(seek bar): the video box leaves its children unclipped so that the seek bar's dot
        // can hang over the page - but the picture must stay in the box: zoomed to fill, a vertical
        // video's frame is far taller than the portrait box and spilled over the page.
        mPlayerView.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
        mPlayerView.setClipToOutline(true);
        mYouTubeOverlay = findViewById(R.id.mobile_player_yt_overlay);
        mControlsRoot = findViewById(R.id.mobile_controls_root);
        mTopScrim = findViewById(R.id.mobile_player_top_scrim);
        mBottomScrim = findViewById(R.id.mobile_player_bottom_scrim);
        mTitleView = findViewById(R.id.mobile_player_title);
        mBackButton = findViewById(R.id.mobile_player_back);
        mPlayPauseButton = findViewById(R.id.mobile_player_play_pause);
        mFullscreenButton = findViewById(R.id.mobile_player_fullscreen);
        mPositionView = findViewById(R.id.mobile_player_position);
        mDurationView = findViewById(R.id.mobile_player_duration);
        mLiveChip = findViewById(R.id.mobile_player_live);
        mLiveChip.setOnClickListener(v -> jumpToLiveEdge());
        mTimeBar = findViewById(R.id.mobile_player_time_bar);
        mBottomRow = findViewById(R.id.mobile_player_bottom_row);
        mTransport = findViewById(R.id.mobile_player_transport);
        mOptionsRow = findViewById(R.id.mobile_player_options);
        mTopPill = findViewById(R.id.mobile_player_top_pill);
        mLevelPill = findViewById(R.id.mobile_player_level_pill);
        mSwipes.bindViews();
        mProgressBar = findViewById(R.id.mobile_player_progress);
        mSpinnerShown = mProgressBar != null && mProgressBar.getVisibility() == View.VISIBLE;
        syncPlayPauseWithSpinner();
        mSetupHint = findViewById(R.id.mobile_player_setup_hint);
        mNoticeView = findViewById(R.id.mobile_player_notice);
        mCast.bindViews();
        mSubtitlesButton = findViewById(R.id.mobile_player_subtitles);
        mMoreButton = findViewById(R.id.mobile_player_more);
        mPrevButton = findViewById(R.id.mobile_player_previous);
        mNextButton = findViewById(R.id.mobile_player_next);
        mDebugViewGroup = findViewById(R.id.mobile_player_debug);

        // Watch page content column.
        mWatchRoot = findViewById(R.id.mobile_watch_root);
        mWatchRoot.addOnLayoutChangeListener(mWatchRootLayoutListener);
        mWatchScroll = findViewById(R.id.mobile_watch_scroll);
        mWatchContent = findViewById(R.id.mobile_watch_content);
        mWatchHeader.bindViews();
        mWatchActions.bindViews();
        mWatchDownloads.bindViews();
        mWatchSuggestions.bindViews();
        mWatchCommentsEntry = findViewById(R.id.mobile_watch_comments_entry);
        mWatchCommentsCount = findViewById(R.id.mobile_watch_comments_count);
        mWatchChatEntry = findViewById(R.id.mobile_watch_chat_entry);
        mScrubChapterView = findViewById(R.id.mobile_player_scrub_chapter);
        mChapters.bind(findViewById(R.id.mobile_player_chapter));
    }

    private void setupControls() {
        mContainer.setSwipeListener(mSwipes);
        // Only let a swipe begin over the video box, so the watch content scrolls freely.
        mContainer.setDragStartBoundView(mVideoArea);
        mSwipes.setupLevels();

        // Pinch on the video = YouTube's zoom-to-fill toggle. Enabled in landscape/fullscreen only
        // (applyWatchLayoutForOrientation), like the official app.
        mVideoArea.setPinchListener(this::onPinchZoom);

        // PLAYER LAYOUT POLISH. The controls overlay fills the video box.
        //  * LANDSCAPE/fullscreen: the video is full-bleed to the screen edges, so inset the whole
        //    overlay by the system bars (notch/status/nav) so the back/title and the seek row never
        //    hide under, or get their taps eaten by, the status/navigation bars.
        //  * PORTRAIT: the decor fits the system windows (see applyMobileSystemBars) - the video box
        //    starts below a solid status bar, YouTube-style, so the window insets are already
        //    consumed and the controls just anchor FLUSH to the video box (no extra padding).
        ViewCompat.setOnApplyWindowInsetsListener(mControlsRoot, (v, insets) -> {
            applyControlsInsets();
            return insets;
        });
        // Re-run on every size change too: the insets pass alone proved unreliable across the
        // fullscreen rotation (it can fire before the window has its landscape size, leaving the
        // controls pinned to the far screen corners).
        mControlsRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or_, ob) -> {
            if ((r - l) != (or_ - ol) || (b - t) != (ob - ot)) {
                applyControlsInsets();
            }
            mChapters.fitChapterButton();
        });
        // ...and on the video box's, which the controls fill: hidden controls are GONE, never laid
        // out, so a rotation while they were away (the phone turned; a fullscreen swipe puts them
        // away first) reached neither pass with the new size. The seek bar kept the other
        // orientation's place - inset and lifted inside the portrait video, or a fullscreen strip
        // measured on the portrait box (seen on the emulator 2026-10-02, swipe or not).
        mVideoArea.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or_, ob) -> {
            if ((r - l) != (or_ - ol) || (b - t) != (ob - ot)) {
                applyControlsInsets();
            }
        });

        // No extra system-bar padding on the watch page itself: in portrait the Activity content
        // container already applies the top/bottom safe insets (MobileActivity.installContentInsets;
        // under enforced edge-to-edge the insets arrive UNconsumed, so padding here again doubled
        // the bottom margin), and in landscape the content column is GONE and the video is
        // deliberately full-bleed.

        // Single tap on the video surface toggles the overlay. DoubleTapPlayerViewImpl routes a
        // single (non-double) tap to performClick() on the view captured at construction (itself,
        // since it isn't attached yet), so an OnClickListener here is exactly that single tap.
        mPlayerView.setOnClickListener(v -> {
            boolean reveal = !mControlsVisible;
            toggleControls();
            mInstantRevealAt = reveal ? android.os.SystemClock.uptimeMillis() : 0L;
        });
        // NEWTUBE(motion): ...on the tap's release, like YouTube - it used to wait out the double-tap
        // timeout (~300 ms of a tap doing nothing). A second tap makes it a double tap after all:
        // a seek puts the controls away (the seek ripple takes the screen), anything else undoes
        // the first tap's toggle.
        mPlayerView.setInstantSingleTap(true);
        // NEWTUBE(hold-speed): press and hold the video = 2x for as long as the finger stays,
        // YouTube's gesture, with its firm buzz and a "2x" pill; letting go returns to the speed
        // that was chosen. Never saved as a speed.
        mPlayerView.setHoldListener(new DoubleTapPlayerViewImpl.HoldListener() {
            @Override
            public boolean onHoldStart(float x, float y) {
                return beginHoldSpeed();
            }

            @Override
            public void onHoldEnd() {
                endHoldSpeed();
            }
        });
        mPlayerView.setDoubleTapBeganListener(posX -> {
            if (mPlayer != null && doubleTapSeekForward(mPlayer, posX) != null) {
                hideControls();
            } else {
                toggleControls();
            }
        });

        // Tap on empty overlay space hides the controls (buttons/seek bar consume their own taps).
        mControlsRoot.setOnClickListener(v -> hideControls());
        // NEWTUBE(motion): empty overlay space passes its touches to the player's tap detector (the
        // two views cover the same box), so the first tap's controls do not swallow the second tap
        // of a double tap, and a double tap seeks with the controls up too. A single tap still
        // hides them (the detector's click toggles). The click listener above stays for TalkBack.
        mControlsRoot.setOnTouchListener((v, event) -> mPlayerView.onTouchEvent(event));
        // A tap right after one that revealed the controls may be the second of a double tap: it
        // goes to the detector whole, not to a control that just appeared under the finger. Except
        // play/pause, like YouTube (measured 21.18): a quick double tap on the middle of a hidden
        // player pauses or plays it; the sides still seek.
        mVideoArea.setTapRouter(new PinchZoomLayout.TapRouter() {
            private final int[] mAreaAt = new int[2];
            private final int[] mButtonAt = new int[2];

            @Override
            public boolean claimDown(android.view.MotionEvent down) {
                return isSecondTapOfReveal(down) && !isOnPlayPause(down);
            }

            private boolean isOnPlayPause(android.view.MotionEvent down) {
                if (mPlayPauseButton == null || !mPlayPauseButton.isShown()) {
                    return false;
                }
                mVideoArea.getLocationInWindow(mAreaAt);
                mPlayPauseButton.getLocationInWindow(mButtonAt);
                float x = down.getX() + mAreaAt[0] - mButtonAt[0];
                float y = down.getY() + mAreaAt[1] - mButtonAt[1];
                return x >= 0 && x < mPlayPauseButton.getWidth()
                        && y >= 0 && y < mPlayPauseButton.getHeight();
            }

            @Override
            public void route(android.view.MotionEvent event) {
                mPlayerView.onTouchEvent(event);
            }
        });
        // NEWTUBE(seek bar): the seek bar's touch band - YouTube's, ~20 dp above the track to 16 dp
        // below it, over the page in portrait - is hit-tested on the watch column, which holds both
        // the video box and the page; the bar's own 18 dp view takes no touches directly.
        mTimeBar.setTouchRouted(true);
        if (mWatchRoot instanceof WatchRootLayout) {
            ((WatchRootLayout) mWatchRoot).setTouchRouter(new SeekBandRouter());
        }

        mBackButton.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        mPlayPauseButton.setOnClickListener(v -> togglePlayPause());
        mFullscreenButton.setOnClickListener(v -> toggleFullscreen());

        // Manual previous/next skip (auto-advance already handled by the controllers).
        if (mPrevButton != null) {
            mPrevButton.setOnClickListener(v -> {
                if (mPresenter != null) {
                    mPresenter.onPreviousClicked();
                }
                armAutoHide();
            });
        }
        if (mNextButton != null) {
            mNextButton.setOnClickListener(v -> {
                if (mPresenter != null) {
                    mPresenter.onNextClicked();
                }
                armAutoHide();
            });
        }

        // Gear menu: quality/speed/PiP plus the long tail of SmartTube player actions
        // (see PlayerGearMenu). The top-right row stays a YouTube-style trio: cast, CC, gear.
        if (mMoreButton != null) {
            mMoreButton.setOnClickListener(v -> mGearMenu.openPlayerMenu());
        }

        mCast.setup();
        // CC tap toggles captions like the official app (last-used track <-> off; first use falls
        // through to the picker). The full track picker is the native captions sheet, reachable via
        // long-press here and the gear menu's Subtitles row - see CaptionsControl.showCaptionsSheet().
        mSubtitlesButton.setOnClickListener(v -> mCaptions.toggleCaptions());
        mSubtitlesButton.setOnLongClickListener(v -> {
            mCaptions.showCaptionsSheet();
            return true;
        });

        mTimeBar.addListener(new TimeBar.OnScrubListener() {
            @Override
            public void onScrubStart(TimeBar timeBar, long position) {
                mScrubbing = true;
                // Grabbing the bar definitively ends any double-tap seek burst: make sure the
                // release seek below resolves with the bounded default, not a leaked directional
                // NEXT/PREVIOUS_SYNC (see the seek-burst watchdog doc).
                endUserSeekBurst();
                cancelAutoHide();
                updateScrubLabel(position);
                setScrubChrome(true);
            }

            @Override
            public void onScrubMove(TimeBar timeBar, long position) {
                updateScrubLabel(position);
            }

            @Override
            public void onScrubStop(TimeBar timeBar, long position, boolean canceled) {
                mScrubbing = false;
                setScrubChrome(false);
                if (!canceled) {
                    setTextIfChanged(mPositionView, formatTime(position));
                    mChapters.updateChapterButton(position);
                }
                if (!canceled && mExoPlayerController != null) {
                    // Plain seek -> the player's mobile default, the bounded 5s/1s tolerance
                    // set at player creation (see that comment for the EXACT-vs-PREVIOUS_SYNC
                    // measurements this replaces).
                    mExoPlayerController.setPositionMs(position);
                }
                armAutoHide();
            }
        });
        // Dragged back onto where playback was: letting go cancels (the bar snaps there with a click).
        mTimeBar.setCancelListener(armed ->
                showTopPill(armed ? getString(R.string.mobile_player_release_to_cancel) : null));

        // Start with the controls visible so the back button / title are immediately reachable on
        // open; the auto-hide timer takes them away once playback is actually running.
        mControlsVisible = true;
        mControlsRoot.setVisibility(View.VISIBLE);
        mControlsRoot.setAlpha(1f);
        armAutoHide();
    }

    private void setupWatchContent() {
        mWatchSuggestions.setup();
        mWatchHeader.setup();
        mWatchActions.setup();
        mWatchDownloads.setup();

        // Comments open the panel over the watch page; live chat opens its bottom sheet. The
        // panel is created here, after the player's back handler, so its own is asked first.
        mCommentsPanel = new CommentsPanel(this, findViewById(R.id.mobile_comments_panel), mCommentsHost);
        if (mWatchCommentsEntry != null) {
            mWatchCommentsEntry.setOnClickListener(v -> onCommentsEntryClicked());
            // The panel's own compose row as a picture: the card around it takes the tap.
            View compose = findViewById(R.id.mobile_watch_compose);
            compose.setClickable(false);
            compose.setFocusable(false);
            compose.findViewById(R.id.comment_compose_field)
                    .setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            mWatchComposeAvatar = compose.findViewById(R.id.comment_compose_avatar);
        }
        if (mWatchChatEntry != null) {
            mWatchChatEntry.setOnClickListener(v -> onChatEntryClicked());
        }

        // Related-list paging: when the content is scrolled near the bottom, page the last row.
        mWatchScroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                (v, scrollX, scrollY, oldX, oldY) -> {
                    View child = v.getChildAt(0);
                    if (child == null) {
                        return;
                    }
                    int distanceToBottom = child.getBottom() - (v.getHeight() + scrollY);
                    if (distanceToBottom <= SUGGESTIONS_PAGE_THRESHOLD_PX) {
                        mWatchSuggestions.maybePageSuggestions();
                    }
                });

        // Reflect the initial (empty) button states.
        mWatchActions.updateButtonVisual(R.id.action_thumbs_up, BUTTON_OFF);
        mWatchActions.updateButtonVisual(R.id.action_thumbs_down, BUTTON_OFF);
        mWatchActions.updateButtonVisual(R.id.action_subscribe, BUTTON_OFF);
    }

    /**
     * Portrait: 16:9 video box pinned at the top, scrollable watch content filling the rest.
     * Landscape: hide the content and let the video fill the whole screen (PLAYER POLISH immersive).
     */
    private void applyWatchLayoutForOrientation(int orientation) {
        if (mVideoArea == null) {
            return;
        }

        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) mVideoArea.getLayoutParams();

        // Pinch-zoom is a fullscreen gesture (the portrait 16:9 box keeps its two-finger touches
        // for nothing - matching YouTube, which only zooms in fullscreen).
        mVideoArea.setPinchEnabled(orientation == Configuration.ORIENTATION_LANDSCAPE);

        if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
            lp.height = LinearLayout.LayoutParams.MATCH_PARENT;
            lp.weight = 0;
            mVideoArea.setLayoutParams(lp);
            if (mWatchScroll != null) {
                mWatchScroll.setVisibility(View.GONE);
            }
            // Fullscreen hides an open comments panel and keeps its place for portrait.
            if (mCommentsPanel != null) {
                mCommentsPanel.setSuspended(true);
            }
            // The watch-page title is hidden with the content in fullscreen, so retain the compact
            // title in the player chrome there.
            if (mTitleView != null) {
                mTitleView.setVisibility(View.VISIBLE);
            }
        } else {
            // Configuration width is already updated when display metrics/window views can still
            // have the previous landscape bounds. The layout listener above then makes this exact
            // for split-screen, inset and resize changes once the new window has been laid out.
            Configuration config = getResources().getConfiguration();
            int width = Math.round(config.screenWidthDp
                    * getResources().getDisplayMetrics().density);
            if (width > 0) {
                lp.height = inlineBoxHeight(width);
                lp.weight = 0;
                mVideoArea.setLayoutParams(lp);
            }
            if (mWatchScroll != null) {
                mWatchScroll.setVisibility(View.VISIBLE);
            }
            mWatchSuggestions.applySpanCount(config);
            if (mCommentsPanel != null) {
                mCommentsPanel.setSuspended(false);
            }
            // Portrait already presents the complete title immediately below the video. Repeating
            // it in the overlay squeezes five useful controls into half the top bar and makes the
            // player look crowded, especially for two-line titles.
            if (mTitleView != null) {
                mTitleView.setVisibility(View.GONE);
            }
        }
    }

    /**
     * A pinch crossed the trigger ratio: snap between "fill the screen" (crop) and "original"
     * (fit). Writes the same PlayerData pair as the overflow "Zoom / aspect ratio" dialog
     * (AppDialogUtil.createVideoZoomCategory), so the gesture, the dialog selection and the
     * PlayerUIController restore-on-init all stay one setting.
     */
    private void onPinchZoom(boolean zoomIn) {
        int mode = zoomIn ? RESIZE_MODE_FIT_BOTH : RESIZE_MODE_DEFAULT;
        if (mode != getResizeMode()) {
            // NEWTUBE(haptics): the pinch snapped into the other zoom - a tick as it crosses over.
            Haptics.tick(mVideoArea);
        }
        PlayerData playerData = PlayerData.instance(this);
        playerData.setResizeMode(mode);
        playerData.setZoomPercents(-1);
        animateResizeMode(mode);
        showZoomHint(zoomIn ? R.string.mobile_player_zoom_fill : R.string.mobile_player_zoom_original);
    }

    /**
     * Apply a resize mode with YouTube's smooth grow/shrink instead of a one-frame snap: capture
     * the content frame's current VISUAL size, switch the mode, then on the first pre-draw of the
     * new layout start scaled to the old size and animate to 1. Aspect is preserved in both fit
     * and zoom modes, so a single uniform factor is exact.
     */
    private void animateResizeMode(int mode) {
        ViewGroup contentFrame = mPlayerView != null ? mPlayerView.getContentFrame() : null;
        if (contentFrame == null || contentFrame.getWidth() == 0 || getResizeMode() == mode) {
            setResizeMode(mode);
            return;
        }
        final float visualWidth = contentFrame.getWidth() * contentFrame.getScaleX();
        contentFrame.animate().cancel();
        setResizeMode(mode);
        OneShotPreDrawListener.add(contentFrame, () -> {
            if (contentFrame.getWidth() == 0) {
                return;
            }
            float startScale = visualWidth / contentFrame.getWidth();
            contentFrame.setScaleX(startScale);
            contentFrame.setScaleY(startScale);
            contentFrame.animate().scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(new DecelerateInterpolator()).start();
        });
    }

    private final Runnable mHideZoomHint = new Runnable() {
        @Override
        public void run() {
            mZoomHintView.animate().alpha(0f).setDuration(250)
                    .withEndAction(() -> mZoomHintView.setVisibility(View.GONE)).start();
        }
    };

    /** Show the YouTube-style zoom chip, re-arming the fade-out if a pinch fires again mid-show. */
    private void showZoomHint(int textRes) {
        if (mZoomHintView == null) {
            return;
        }
        mZoomHintView.removeCallbacks(mHideZoomHint);
        mZoomHintView.animate().cancel();
        mZoomHintView.setText(textRes);
        if (mZoomHintView.getVisibility() != View.VISIBLE) {
            mZoomHintView.setAlpha(0f);
            mZoomHintView.setVisibility(View.VISIBLE);
        }
        mZoomHintView.animate().alpha(1f).setDuration(120).start();
        mZoomHintView.postDelayed(mHideZoomHint, 900);
    }

    private void createPlayerObjects() {
        // NEWTUBE(media3): the initializer owns the mobile tuning that used to be scattered here
        // (ABR 5s up-switch, 1080p Auto ceiling, 50/75s buffer + TTFF start gate + 120s back-buffer);
        // the buffer numbers are baked in, so the old PlayerData.setVideoBufferType() juggling is gone.
        // Native track selection replaces RestoreTrackSelector + the custom renderers factory: media3
        // ABR under app-level constraints, decoder fallback instead of the codec blacklist.
        DefaultTrackSelector trackSelector = mPlayerInitializer.createTrackSelector();

        mExoPlayerController.setTrackSelector(trackSelector);

        // An engine restart (error fix, network flap) while backgrounded builds a FRESH selector
        // with video re-enabled; re-apply the audio-only drop so the restart doesn't resume video.
        if (mBackgroundAudioMode) {
            mExoPlayerController.setVideoTrackDisabled(true);
        }

        mPlayer = mPlayerInitializer.createPlayer(
                trackSelector, mExoPlayerController.getMediaSourceFactory().getBandwidthMeter());
        // NEWTUBE(diagnostics): media3's stock per-event logcat tap (tag EventLogger) - track/ABR
        // switches, renderer state, loadError. Debug builds only, kept permanently.
        // NOTE: stock EventLogger does NOT emit loadStarted/loadCompleted lines, so per-chunk
        // network timing is invisible with it alone - NetPathLoadListener (tag NetPath) fills
        // exactly that gap with one dense line per load event.
        // NEWTUBE(quality-start): video rung switches, every build (a user's diagnostic log too).
        mPlayer.addAnalyticsListener(new com.newtube.mobile.player.VideoRungLog());
        if (BuildConfig.DEBUG) {
            mPlayer.addAnalyticsListener(new androidx.media3.exoplayer.util.EventLogger());
            mPlayer.addAnalyticsListener(new NetPathLoadListener(this));
        } else if (BuildConfig.BENCHMARK) {
            // Release-like timing evidence without verbose per-chunk/debug transport logging.
            mPlayer.addListener(new Player.Listener() {
                private boolean tracksLogged;

                @Override public void onMediaItemTransition(androidx.media3.common.MediaItem item, int reason) {
                    tracksLogged = false;
                }

                @Override public void onPlaybackStateChanged(int state) {
                    String name = state == Player.STATE_READY ? "READY"
                            : state == Player.STATE_BUFFERING ? "BUFFERING"
                            : state == Player.STATE_ENDED ? "ENDED" : "IDLE";
                    com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log("benchmark-state state=" + name
                            + " position-ms=" + (mPlayer != null ? mPlayer.getCurrentPosition() : -1)
                            + " elapsed-realtime-ms=" + android.os.SystemClock.elapsedRealtime());
                }

                @Override public void onTracksChanged(androidx.media3.common.Tracks tracks) {
                    if (tracksLogged || tracks.getGroups().isEmpty()) return;
                    tracksLogged = true;
                    for (androidx.media3.common.Tracks.Group group : tracks.getGroups()) {
                        for (int index = 0; index < group.length; index++) {
                            if (!group.isTrackSelected(index)) continue;
                            androidx.media3.common.Format format = group.getTrackFormat(index);
                            com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log("benchmark-track type="
                                    + group.getType() + " width=" + format.width + " height=" + format.height
                                    + " bitrate=" + format.bitrate + " mime=" + format.sampleMimeType);
                        }
                    }
                }
            });
        }
        mPlayer.setPlayWhenReady(true);
        mBenchTicker = com.newtube.mobile.player.BenchTicker.startIfEnabled(
                BuildConfig.DEBUG || BuildConfig.BENCHMARK, mPlayer, () -> {
                    Video video = getVideo();
                    return video != null ? video.videoId : null;
                });

        // Bounded-tolerance seeking as the player-wide default (scrub release, position restore -
        // every plain seekTo); see MOBILE_SEEK_PARAMETERS for the measurements behind it.
        // Double-tap bursts override per-direction (setUserSeekDirection) and restore to this.
        mPlayer.setSeekParameters(MOBILE_SEEK_PARAMETERS);

        mExoPlayerController.setPlayer(mPlayer);
        mExoPlayerController.attachPreloader(mPlayerInitializer.getPreloadManagerBuilder(),
                mPlayerInitializer.getPreloadTrackSelector());
        mPlayerView.setPlayer(mPlayer);

        // Persistent surface: PlayerView owns no surface (surface_type="none"); hand the
        // session-long Surface to each new player instance. On the very first open the texture
        // may not exist yet - the SurfaceTextureListener attaches it on availability.
        if (mSessionSurface != null) {
            mPlayer.setVideoSurface(mSessionSurface);
        }
        // The stock black shutter only lifts on a "rendered first frame" event tied to
        // PlayerView-owned surfaces; with the external surface it would sit over the loading
        // still forever. The still + black video area do its job now.
        mPlayerView.setShutterBackgroundColor(Color.TRANSPARENT);

        // Wire the YouTube-style double-tap seek overlay to the live player.
        // NOTE: PerformListener.shouldForward() compiles to an abstract method (the Kotlin default
        // body lives in DefaultImpls, invisible to Java), so it must be implemented here. We use the
        // ExoPlayer-correct version: left third rewinds, right third forwards, middle is ignored.
        mYouTubeOverlay
                .performListener(new YouTubeOverlay.PerformListener() {
                    @Override
                    public void onAnimationStart() {
                        // FAST-SEEK: the overlay seeks the raw player during the animation; the
                        // directional keyframe-snap is installed per tap in shouldForward.
                        mYouTubeOverlay.setVisibility(View.VISIBLE);
                    }

                    @Override
                    public void onAnimationEnd() {
                        endUserSeekBurst();
                        mYouTubeOverlay.setVisibility(View.GONE);
                    }

                    @Override
                    public Boolean shouldForward(Player player, DoubleTapPlayerView playerView, float posX) {
                        Boolean forward = doubleTapSeekForward(player, posX);
                        if (forward != null) {
                            setUserSeekDirection(forward);
                        }
                        return forward;
                    }
                })
                .player(mPlayer)
                .playerView(mPlayerView);
        mPlayerView.controller(mYouTubeOverlay);

        // Our own lightweight UI listener (separate from ExoPlayerController's): drives the
        // buffering spinner, the play/pause/replay icon and the end-of-video state.
        mPlayer.addListener(mUiPlayerListener);

        // Apply the user's subtitle style to the PlayerView's built-in SubtitleView (see gap #2).
        // Registered AFTER setPlayer() so our (styled) SubtitleManager is the last TextOutput and
        // wins over PlayerView's default component that would otherwise render with embedded styles.
        createSubtitleManager();

        mPresenter.onEngineInitialized(); // VideoLoaderController picks up the pending video here

        // Attach the reused player to the background-playback service (media session + notification).
        // If already bound (e.g. after restartEngine) re-attach directly; otherwise start+bind now
        // while this Activity is in the foreground so startForeground is reached from the foreground.
        mBackground.attachPlayer();

        // NEWTUBE(perf): the progress loop only feeds the overlay time bar / labels, so it runs ONLY
        // while the controls are visible (started in showControlsInternal, stopped in hideControls);
        // while they are hidden, a slower loop feeds just the seek bar's line in portrait
        // (NEWTUBE(seek bar)). startProgressUpdates picks. The buffering spinner is driven
        // separately by mUiPlayerListener, so it keeps working either way.
        startProgressUpdates();
        updatePlayPauseIcon();
    }

    private void destroyPlayerObjects() {
        if (mPlayer == null) {
            return;
        }

        stopProgressUpdates();
        mPlayer.removeListener(mUiPlayerListener);

        // Tear down the debug overlay (removes its Player listener) and drop the subtitle manager
        // before the player is released. SubtitleManager registers on PlayerData via a WeakHashSet,
        // so nulling the reference is enough to let it be collected.
        if (mDebugInfoManager != null) {
            mDebugInfoManager.show(false);
            mDebugInfoManager = null;
        }
        mSubtitleManager = null;

        // Detach the player from the media session/notification BEFORE releasing it, so the service
        // never references a released player. The service (and any audio) stops here on real finish.
        mBackground.detachPlayer();

        // Don't release a different (e.g. embed) player's engine state.
        if (mPresenter.getView() == null || mPresenter.getView() == this) {
            mPresenter.onEngineReleased();
        }

        if (mBenchTicker != null) {
            mBenchTicker.stop();
            mBenchTicker = null;
        }
        mPlayerView.setPlayer(null);
        mExoPlayerController.release();
        mPlayer = null;
    }

    private boolean isActivelyPlaying() {
        if (mPlayer == null || !mPlayer.getPlayWhenReady()) {
            return false;
        }
        int state = mPlayer.getPlaybackState();
        return state == Player.STATE_READY || state == Player.STATE_BUFFERING;
    }

    /**
     * SCREEN-ON (#50): drives the WINDOW flag directly. It used to be {@code View#setKeepScreenOn}
     * on the PlayerView, which the window only reads back when a view-attribute recompute runs;
     * after a minimize/restore the window kept KEEP_SCREEN_ON through every later pause. The window
     * flag has no such indirection: on while playing/buffering, off otherwise and while stopped.
     */
    private void applyKeepScreenOn(boolean on) {
        Window window = getWindow();
        if (window == null) {
            return;
        }
        if (on && !mIsStopped) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        if (mPlayerView != null && mPlayerView.getKeepScreenOn()) {
            mPlayerView.setKeepScreenOn(false); // never a second, view-level holder
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        mIsStopped = false;
        applyKeepScreenOn(isActivelyPlaying());
        startProgressUpdates();
        if (mControlsVisible) {
            armAutoHide();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        PlayerTransitionBridge.LaunchSnapshot launch = PlayerTransitionBridge.take();

        mIsResumed = true;
        if (mControlsVisible && !mSheets.isPlayerSheetShown()) {
            // NEWTUBE(sheet-landscape): back from a picker screen (Repeat, Zoom...) that held the
            // controls up. It only paused this screen, so onStart's countdown does not run.
            armAutoHide();
        }
        // In the foreground again: auto-PiP behaves normally from here on.
        mSuppressAutoPip = false;
        mDismissDragActive = false;
        if (mPipEnterPending) {
            // NEWTUBE(menu-pip): resumed while a PiP entry is still pending (accepted, no mode
            // callback yet), so the entry was undone - an activity in PiP is paused, not resumed.
            // When the player is expanded right away (the menu PiP bounce, 1.11.0) the platform
            // may deliver neither mode callback, and isInPictureInPictureMode() still said pinned
            // here (API 35). enterPipMode had already stripped the window to video, and only the
            // exit callback puts the watch page and controls back: the player came back as video
            // over a black page with no controls.
            logPip("enter-aborted-restored inPip=" + (isInPipModeNow() ? "y" : "n"));
            mPipStateStale = isInPipModeNow();
            int orientation = layoutOrientation();
            applyWatchLayoutForOrientation(orientation);
            applySystemBarsForOrientation(orientation);
            showControlsInternal(false);
            SystemPipBridge.onPipEnded();
        }
        mPipEnterPending = false;
        mSwipes.updateSwipeBrightness(); // NEWTUBE(gestures): after an undone PiP entry is cleared above
        if (!mIsInPip && mTimeBar != null && mTimeBar.getVisibility() != View.VISIBLE) {
            // NEWTUBE(seek bar): PiP hid the bar (applyPipVideoOnlyLayout); an entry undone before
            // any mode callback (above) came back without it.
            mTimeBar.setVisibility(View.VISIBLE);
            updateSeekBarLine();
        }
        // The PiP exit ended in the fullscreen UI, so it was an expand, not a dismiss.
        mPipDismissPending = false;
        mPipLayoutHold = mIsInPip || mPipEnterPending; // the real window's config is in now
        mRoutedInWhileLeaving = false; // NEWTUBE(link-while-playing): the routed-in open is in front
        // Re-enable the video track BEFORE any texture reattach below, so the first frame comes
        // back promptly (true background audio-only mode dropped the whole video renderer).
        setBackgroundAudioMode(false);
        if (!mIsInPip && mExoPlayerController != null) {
            // Back from the mini card / PiP: full size again, fetch full resolution (VideoViewportCap).
            mExoPlayerController.clearSmallWindowViewport("resume");
        }
        updatePipActions(); // re-arm the Android 12+ auto-enter flag cleared by the minimize hand-off

        // Back from the mini-player (expand tap, new video, notification, recents): the Browse
        // card displayed the session texture until Browse's onPause detached it (guaranteed to
        // run before this). Re-parent it into our content frame - the codec kept decoding into
        // it the whole time, so no surface change, no codec re-init, no frozen frames. The card
        // captured its last frame for us; it covers the 1-2 frames until the texture paints.
        boolean fromMini = MiniPlayerBridge.isActive();
        Rect miniBounds = fromMini ? MiniPlayerBridge.takeMiniBounds() : null;
        if (fromMini) {
            Bitmap handoff = MiniPlayerBridge.takeHandoffStill();
            if (handoff != null) {
                showHandoffStill(handoff);
            } else {
                mStillAwaitFrame = true; // minimize-time capture is showing; lift on first frame
            }
            reattachVideoTexture();
        }
        MiniPlayerBridge.deactivate();

        if (launch != null) {
            // A normal feed/search/channel tap: cover the video with the exact tapped thumbnail,
            // place it over the source rect, then grow it into the watch page while Browse remains
            // visible through the rest of our window.
            showHandoffStill(launch.frame);
            mStillAwaitFrame = false; // do not lift the source image before the morph completes
            if (fromMini) {
                // The old stream is still producing frames after its texture was re-parented.
                // Keep those frames behind the selected video's thumbnail until the new load wins.
                armStillForReady();
            }
            startOpenMorph(launch.sourceBounds, 300);
            // A docked card elsewhere on the host (another video was tapped): it goes once the
            // player's first frame is up.
            FrameGate.afterNextFrame(mContainer, HOST_CARD_FOLD_WAIT_MS,
                    () -> MiniPlayerBridge.foldHostCard(null));
        } else if (fromMini && mContainer != null) {
            // Plain mini-card expansion: exact reverse of minimize, from the card rectangle.
            overridePendingTransition(0, 0);
            mContainer.setVisibility(View.INVISIBLE);
            mMorphStartPending = true;
            mContainer.post(() -> {
                mMorphStartPending = false;
                if (miniBounds != null) {
                    computeMorphTarget(miniBounds);
                } else {
                    computeMorphTarget();
                }
                applyMorph(1f);
                mContainer.setVisibility(View.VISIBLE);
                // NEWTUBE(motion): the host kept its card up, frozen (MiniPlayerBridge
                // .setPendingCardFold). Our frame over it first, then the card folds, then the video
                // grows: no frame without either. Each step waits at most HOST_CARD_FOLD_WAIT_MS.
                FrameGate.afterNextFrame(mContainer, HOST_CARD_FOLD_WAIT_MS,
                        () -> MiniPlayerBridge.foldHostCard(() -> {
                            if (!isFinishing() && !isDestroyed() && mMorphAnimator == null) {
                                animateMorph(0f, 250, Motion.EMPHASIZED, this::resetMorph);
                            }
                        }));
            });
        } else {
            MiniPlayerBridge.foldHostCard(null);
        }

        if (mPresenter != null) {
            mPresenter.onViewResumed();
        }

        // Foreground recovery: if a background startForeground was rejected (API 31+, see
        // MobilePlaybackService.onNotificationPosted), re-run the promotion now that we're visible.
        mBackground.ensureForeground();

        applySystemBarsForOrientation(layoutOrientation());
        if (mMorphStartPending) {
            // NEWTUBE(motion): the morph's first step runs after the window's first frame(s), and
            // the line above just painted the backdrop solid again: the page stays clear until
            // then, or those frames were a blank black (dark) or white (light) screen over Home.
            clearBackdropForMorphStart();
        }
        updateOrientationHandBackListener();
    }

    private void clearBackdropForMorphStart() {
        if (mWatchScroll != null && mWatchScroll.getBackground() != null) {
            mWatchScroll.getBackground().mutate().setAlpha(0);
        }
        setWindowBackdropAlpha(0f);
    }

    @Override
    protected void onPause() {
        if (mPresenter != null) {
            mPresenter.onViewPaused();
        }

        mIsResumed = false;
        updateOrientationHandBackListener();

        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();

        mIsStopped = true;
        MobileSheets.setPlayerShown(false, false); // onResume's bars pass sets it again
        applyKeepScreenOn(false); // a hidden window must not hold the screen; onStart re-applies
        stopProgressUpdates();
        cancelAutoHide();
        if (mExoPlayerController != null && mExoPlayerController.isHoldSpeedOn()) {
            endHoldSpeed(); // the finger's lift can't reach a stopped window
        }

        // Glide pauses the activity's request manager on its own here and resumes it on the next
        // onStart. Drop our hold flag (WITHOUT resuming - that would defeat Glide's background
        // pause) so the two never disagree about who paused what.
        Utils.removeCallbacks(mReleaseImageRequests);
        mImageRequestsHeld = false;

        // Going to the background right after leaving PiP mode, without the fullscreen UI ever
        // resuming: the user dismissed the PiP window. Close the video for real (see
        // mPipDismissPending) instead of falling through into background-audio mode.
        if (mPipDismissPending) {
            mPipDismissPending = false;
            finishFromPipDismiss();
            return;
        }

        // True background audio-only playback: the window is no longer visible AND we're neither in
        // system PiP nor the in-app Browse mini-player (both of which show live video), so the
        // service is keeping only the audio going. Drop the video renderer so VIDEO stops streaming
        // and decoding - onStop is not delivered while a PiP window stays visible, so reaching here
        // uninhibited means a real background (home without PiP, screen off, another screen on top).
        // Re-enabled at the top of onResume, before the texture reattach.
        if (mPlayer != null && !mIsInPip && !mSuppressAutoPip && !isFinishing()) {
            setBackgroundAudioMode(true);
        }

        // The minimize drag left the video morphed onto the mini-card rect. Reset it once
        // this window is no longer visible (here, not in minimizeByDrag - resetting while our
        // window still shows behind the task switch would flash the fullscreen player back).
        // The expand path immediately re-applies the morph in onResume, so this never fights it.
        if (mContainer != null && mMorphFraction != 0f) {
            resetMorph();
            // Minimized with comments open: they went with the watch page, and the player comes
            // back without them (kept, so reopening is instant and in place).
            if (mCommentsPanel != null) {
                mCommentsPanel.closeImmediately();
            }
        }
        Utils.removeCallbacks(mPrefetchComments);
    }

    /**
     * Enter/exit true background audio-only mode: enabled = drop the whole video renderer so VIDEO
     * neither downloads nor decodes while the service keeps only audio going; disabled = restore it.
     * PiP and the Browse mini-player both render live video, so they never enter this mode. The flag
     * is the single source of truth (createPlayerObjects re-applies it after an engine restart).
     */
    private void setBackgroundAudioMode(boolean enabled) {
        mBackgroundAudioMode = enabled;
        if (mExoPlayerController != null) {
            mExoPlayerController.setVideoTrackDisabled(enabled);
            // NEWTUBE(keep-codec): no decoder kept for the next open while nothing is on screen.
            mExoPlayerController.onBackgroundAudio(enabled);
        }

        // The Activity-owned live-chat poll keeps hitting the network (~700 req/hr) even with the
        // video renderer dropped. Stop it going audio-only in the background; if the chat sheet
        // survived the stint (mChatObserver != null - the sheet fragment outlives onStop/onResume)
        // revive the stream on return so the user doesn't come back to a frozen panel. The
        // ChatController receiver path (mChatReceiver) owns its own stream, so never touch it here.
        if (enabled) {
            if (mLiveChatAction != null) {
                if (BuildConfig.DEBUG) {
                    android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                            "live-chat poll stop (background audio)");
                }
                stopLiveChatStream();
            }
        } else if (mChatObserver != null && mChatReceiver == null
                && mLiveChatAction == null && mLiveChatKey != null) {
            if (BuildConfig.DEBUG) {
                android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                        "live-chat poll resume (foreground)");
            }
            startLiveChatStream();
        }
    }

    @Override
    protected void onDestroy() {
        mWatchDownloads.release();
        MobileSheets.setPlayerShown(false, false);
        cancelAutoHide();
        mOrientationHandBack.disarm();
        updateOrientationHandBackListener();
        mWatchSuggestions.hideRelatedSkeleton(); // cancels the pending timeout
        Utils.removeCallbacks(mReleaseImageRequests);
        mWatchHeader.release();
        Utils.removeCallbacks(mPrefetchComments);
        if (mCommentsPanel != null) {
            mCommentsPanel.release();
        }
        mWatchSuggestions.cancelPendingRender();
        // The loading still is loaded through the application request manager (see
        // maybeShowLoadingStill), which has no lifecycle of its own - clear it by hand or the
        // pending request keeps this activity's ImageView alive.
        if (mVideoStill != null) {
            Glide.with(getApplicationContext()).clear(mVideoStill);
        }

        // Casting: stop observing the session. The session itself (manager + foreground service)
        // deliberately outlives this activity - the phone is just a remote.
        mCast.detach();

        if (mWatchRoot != null) {
            mWatchRoot.removeOnLayoutChangeListener(mWatchRootLayoutListener);
        }
        SystemPipBridge.detach(this);

        RxHelper.disposeActions(mLiveChatAction);

        // The only playback activity (singleInstance) is going away: no mini session can outlive it.
        MiniPlayerBridge.deactivate();

        // Fix situations when the engine wasn't properly destroyed (mirrors PlaybackFragment).
        destroyPlayerObjects();

        // The codec is gone (player released above): the session-long surface can die now.
        releaseSessionTexture();

        // Real finish: tear down the background-playback service and the PiP receiver.
        mBackground.unbind();
        mPip.unregisterPipReceiver();

        if (mPresenter != null && mPresenter.getView() == this) {
            mPresenter.onViewDestroyed();
        }

        super.onDestroy();
    }

    /**
     * HOME pressed (or the app is otherwise being sent to the background) while a video is playing:
     * slip into Picture-in-Picture so the video keeps playing in a floating window. If PiP isn't
     * available the background-playback service keeps the audio going instead (see MobilePlaybackService).
     */
    /** Set while minimizing into the in-app mini-player, so auto-PiP keeps its hands off. */
    boolean mSuppressAutoPip;

    /**
     * Set from the first pixel of a swipe-down minimize until the drag is cancelled or the player
     * has docked. {@link #mSuppressAutoPip} alone is too late: it is raised when the drag RELEASES,
     * and the system latches the standing auto-enter flag when the home gesture STARTS, so a home
     * gesture that overlaps the drag still pinned the task ~120ms after Browse had been reordered
     * into it - which is how the whole app ended up rendered inside the PiP window.
     */
    boolean mDismissDragActive;

    /**
     * True between {@code enterPictureInPictureMode()} being accepted and
     * {@link #onPictureInPictureModeChanged} actually arriving (~15-80ms). The task is already on
     * its way to pinned in that window, so the minimize guards have to treat it as PiP.
     */
    boolean mPipEnterPending;

    /**
     * NEWTUBE(menu-pip): an accepted PiP entry was undone without either mode callback, and
     * {@code isInPictureInPictureMode()} kept saying pinned for the fullscreen player (API 35). On
     * that word the launcher restore then "expanded" a player that was not in PiP on every later
     * Home focus, throwing it back to full screen right after a minimize. Cleared by the next real
     * mode callback. (The player's own {@link #mIsInPip} cannot stand in: a player recreated
     * while pinned - font size, locale - gets no callback either, yet must still be restored.)
     */
    private boolean mPipStateStale;

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();

        if (mSuppressAutoPip) {
            // Backgrounding into the Browse mini-player, not leaving the app: no system PiP.
            logPip("leave-skip reason=mini-handoff");
            return;
        }
        if (mDismissDragActive) {
            // A minimize swipe is in flight; mSuppressAutoPip is only raised when it RELEASES.
            // Entering PiP here pins the task, and the release then reorders Browse into it - the
            // whole app ends up drawn inside the PiP window. The drag wins: it docks in-app.
            logPip("leave-skip reason=minimize-drag");
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || mIsInPip || isFinishing()) {
            logPip("leave-skip reason=state");
            return;
        }
        if (!Helpers.isPictureInPictureSupported(this)) {
            logPip("leave-skip reason=unsupported");
            return;
        }
        // Only auto-enter PiP while actually playing (matches YouTube; avoids PiP on a paused pre-roll).
        if (mPlayer == null || !isPlaying()) {
            logPip("leave-skip reason=not-playing");
            return;
        }
        // Don't hijack navigation to one of our own screens (e.g. opening a dialog / channel).
        if (getViewManager() != null && getViewManager().isNewViewPending()) {
            logPip("leave-skip reason=internal-navigation");
            return;
        }
        // NEWTUBE(background-mode): "Only audio" leaves without PiP; onStop keeps the audio going.
        if (BackgroundModePolicy.onLeave(getBackgroundMode()) != BackgroundModePolicy.Action.PIP) {
            logPip("leave-skip reason=audio-mode");
            return;
        }

        logPip("leave-enter");
        enterPipMode();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // PiP entry delivers a config change right AFTER onPictureInPictureModeChanged(true) hid
        // the watch UI; reapplying the portrait layout here un-hid it again, squeezing the whole
        // watch page into the tiny PiP window. PiP owns its video-only layout; the exit branch of
        // onPictureInPictureModeChanged restores everything below.
        if (mIsInPip) {
            // The follow-up of PiP entry, or a user resize of the PiP window: re-size the rung cap.
            if (mExoPlayerController != null) {
                mExoPlayerController.setSmallWindowViewport("pip", newConfig);
            }
            return;
        }

        refreshContentInsets();
        int orientation = layoutOrientation(newConfig.orientation);
        if (orientation != mSheets.openedOrientation()) {
            // NEWTUBE(sheet-landscape): a sheet is sized and its window's bars set for the shape
            // it opened over - the fullscreen video, or the watch page - and the other one has
            // just taken its place.
            dismissPlayerSheets();
        }
        applyWatchLayoutForOrientation(orientation);
        applySystemBarsForOrientation(orientation);
        updateFullscreenIcon(orientation);
        mSwipes.onFullscreenSwipeConfigured();
        // The standing auto-enter params carry a sourceRectHint captured from the video box; after
        // a rotation that rect is stale (portrait box vs fullscreen), which degrades the
        // home-gesture shrink animation. Re-push with the post-rotation geometry.
        if (mVideoArea != null) {
            mVideoArea.post(this::updatePipActions);
        }
    }

    /** NEWTUBE(theme): the status bar is over the black video band in both themes. */
    @Override
    protected boolean isStatusBarOverDarkContent() {
        return true;
    }

    /**
     * NEWTUBE(theme): a theme change must not restart the video (recreating this screen reopened
     * it with a 0.5-0.8 s gap - why uiMode is in the manifest's configChanges), so the player
     * changes side in place. The video area is dark in both themes and is left alone; the watch
     * page under it - title, actions, description, cards, Up next, the comments panel - takes its
     * colours from a fresh inflation of this layout under the new theme (ThemeRefresh), its lists
     * rebuild their rows, and what code draws from state (thumbs, Save, Subscribe, Download) is
     * drawn again. A sheet that happens to be open (gear and its pickers, cast, live chat) closes:
     * it was built on the other side, and reopens on the new one.
     */
    @Override
    protected boolean onThemeChanged(int night) {
        dismissPlayerSheets();
        for (androidx.fragment.app.Fragment fragment : getSupportFragmentManager().getFragments()) {
            if (fragment instanceof androidx.fragment.app.DialogFragment) {
                ((androidx.fragment.app.DialogFragment) fragment).dismissAllowingStateLoss();
            }
        }
        ThemeMode.syncResources(this, night);
        View liveArea = findViewById(R.id.mobile_watch_area);
        if (liveArea == null) {
            return true;
        }
        int scrollY = mWatchScroll != null ? mWatchScroll.getScrollY() : 0;
        View fresh = getLayoutInflater().inflate(R.layout.activity_mobile_playback, new FrameLayout(this), false);
        View freshArea = fresh.findViewById(R.id.mobile_watch_area);
        List<RecyclerView> lists = new ArrayList<>();
        int skipped = freshArea != null ? ThemeRefresh.copyColors(liveArea, freshArea, lists) : 1;
        if (mCommentsPanel != null) {
            mCommentsPanel.onThemeChanged(); // before its rows are rebound
        }
        for (RecyclerView list : lists) {
            ThemeRefresh.rebuildRows(list);
        }
        for (int id : new int[] {R.id.action_thumbs_up, R.id.action_thumbs_down, R.id.action_playlist_add,
                R.id.action_subscribe}) {
            mWatchActions.updateButtonVisual(id, getButtonState(id));
        }
        mWatchDownloads.updateDownloadPill();
        if (!mIsInPip) {
            applySystemBarsForOrientation(layoutOrientation());
        }
        if (mWatchScroll != null && scrollY > 0) {
            mWatchScroll.post(() -> mWatchScroll.scrollTo(0, scrollY));
        }
        NetPath.log("theme player in-place lists=" + lists.size() + " skipped=" + skipped);
        return true;
    }

    private void handleBack() {
        if (mClosing) {
            return;
        }
        // NEWTUBE(motion): like YouTube - Back leaves fullscreen first, then minimizes.
        if (!mIsInPip && !mPipEnterPending
                && layoutOrientation() == Configuration.ORIENTATION_LANDSCAPE) {
            mBackPreview = false;
            toggleFullscreen();
            return;
        }
        if (mBackPreview || canMinimizeByBack()) {
            minimizeByBack();
            return;
        }
        if (canAnimateClose()) {
            animateCloseThenFinish();
            return;
        }
        if (mPresenter != null) {
            mPresenter.onFinish();
        }

        finish();
    }

    // ---------------------------------------------------------------------------------
    // NEWTUBE(motion): Back closes the player in its own window. The window animation it replaces
    // cross-faded the whole watch page over Home, so for ~120 ms two screens of text sat on top of
    // each other (Pixel 9, frame by frame). Now the page's text goes first, as in the minimize,
    // and the video and the dark backdrop then sink and fade over Home, which is already drawn
    // beneath this translucent window - in the same 200 ms. Playback is muted at the press. Only
    // over a screen of ours in portrait: a deep-linked player (nothing beneath) or a landscape one
    // (rotation) keeps the window animation.
    // ---------------------------------------------------------------------------------

    // NEWTUBE(motion): Back = minimize. The back gesture previews the minimize morph up to
    // BACK_PREVIEW_FRACTION of the way (the page's text is gone by then, the video is visibly on its
    // way to the corner); letting go finishes it, cancelling springs it back.
    private static final float BACK_PREVIEW_FRACTION = 0.2f;
    private static final long BACK_MINIMIZE_MS = 300;
    boolean mBackPreview;

    private boolean canMinimizeByBack() {
        return mPlayer != null && mContainer != null && mVideoArea != null && !mIsInPip && !mPipEnterPending
                && !mScrubbing && mMorphAnimator == null && mMorphFraction == 0f
                && layoutOrientation() == Configuration.ORIENTATION_PORTRAIT;
    }

    private void onBackGestureStarted() {
        mBackPreview = false;
        if (mClosing || !canMinimizeByBack()) {
            return;
        }
        beginMinimizeMorph();
        mBackPreview = true;
    }

    private void onBackGestureProgressed(float progress) {
        if (mBackPreview) {
            applyMorph(BACK_PREVIEW_FRACTION * Motion.STANDARD_DECELERATE.getInterpolation(progress));
        }
    }

    private void onBackGestureCancelled() {
        if (mBackPreview) {
            mBackPreview = false;
            animateMorph(0f, 180, Motion.STANDARD, this::resetMorph);
        }
    }

    private void minimizeByBack() {
        boolean moving = mBackPreview;
        mBackPreview = false;
        if (!moving) {
            beginMinimizeMorph();
        }
        float remaining = Math.max(0f, 1f - mMorphFraction);
        long durationMs = Math.max(120L, Math.round(BACK_MINIMIZE_MS * remaining));
        // Already moving under the finger: continue decelerating. From rest (the button, a key):
        // the gentle-start curve, as the open does.
        animateMorph(1f, durationMs, moving ? Motion.EMPHASIZED_DECELERATE : Motion.EMPHASIZED,
                this::minimizeByDrag);
    }

    private static final long CLOSE_MS = 200;
    boolean mClosing;
    @Nullable
    private ValueAnimator mCloseAnimator;
    private float mVolumeBeforeClose = 1f;

    private boolean canAnimateClose() {
        return mContainer != null && mVideoArea != null && !mIsInPip && !mPipEnterPending
                && mMorphAnimator == null && mMorphFraction == 0f
                && layoutOrientation() == Configuration.ORIENTATION_PORTRAIT
                && !isTaskRoot() && getViewManager().hasParentView(this)
                && !MiniPlayerBridge.isActive();
    }

    private void animateCloseThenFinish() {
        mClosing = true;
        if (mPlayer != null) {
            // NEWTUBE(loudness): through the controller, which keeps this apart from loudness
            // normalization - a direct ExoPlayer mute would be undone by a gain update mid-fade.
            mVolumeBeforeClose = mExoPlayerController.getVolume();
            mExoPlayerController.setVolume(0f);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        mVideoArea.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        final float drop = 0.08f * mContainer.getHeight();
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        mCloseAnimator = animator;
        animator.setDuration(CLOSE_MS);
        animator.setInterpolator(Motion.EMPHASIZED_ACCELERATE);
        animator.addUpdateListener(a -> applyCloseProgress((float) a.getAnimatedValue(), drop));
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                mCancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (mCloseAnimator == animator) {
                    mCloseAnimator = null;
                }
                if (!mCancelled && !isFinishing() && !isDestroyed()) {
                    // The presenter learns only now: a video picked meanwhile (setVideo) cancelled this.
                    if (mPresenter != null) {
                        mPresenter.onFinish();
                    }
                    finish();
                    overridePendingTransition(0, 0);
                }
            }
        });
        animator.start();
    }

    private void applyCloseProgress(float p, float drop) {
        float content = Math.max(0f, 1f - p * 3f);
        if (mWatchContent != null) {
            mWatchContent.setAlpha(content);
        }
        if (mControlsRoot != null && mControlsRoot.getVisibility() == View.VISIBLE) {
            mControlsRoot.setAlpha(content);
        }
        if (mTimeBar != null) {
            mTimeBar.setAlpha(content);
        }
        if (mCommentsPanel != null) {
            mCommentsPanel.setMorphAlpha(content);
        }
        float backdrop = 1f - p;
        if (mWatchScroll != null && mWatchScroll.getBackground() != null) {
            mWatchScroll.getBackground().mutate().setAlpha(Math.round(255f * backdrop));
        }
        setWindowBackdropAlpha(backdrop);
        mVideoArea.setTranslationY(drop * p);
        mVideoArea.setAlpha(1f - p);
    }

    /**
     * A new video routed into this player while it was closing (a feed tap goes through while it
     * fades - touches pass to the screen below): stay, as it was. Reached from onNewIntent and
     * from setVideo, since a selection with the player still the logical top view never relaunches.
     */
    private void cancelClose() {
        if (!mClosing) {
            return;
        }
        mClosing = false;
        if (mCloseAnimator != null) {
            mCloseAnimator.cancel();
            mCloseAnimator = null;
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        if (mPlayer != null) {
            mExoPlayerController.setVolume(mVolumeBeforeClose);
        }
        mVideoArea.setLayerType(View.LAYER_TYPE_NONE, null);
        mVideoArea.setAlpha(1f);
        resetMorph(); // puts back translation, backdrop, content, controls and comments alpha
    }

    /**
     * The user dismissed the system PiP window (X / swipe-away): close the video like YouTube does.
     * The player sits alone in its own (formerly pinned) task at this point, so
     * {@code finishAndRemoveTask()} kills exactly that task - the shared Browse task is untouched.
     * Bypasses the {@code MobileActivity.finish()} routing on purpose: its root-screen branches
     * (parent relaunch / task-to-back) are for screens the user is looking at, not for an invisible
     * dismissed player.
     */
    private void finishFromPipDismiss() {
        if (isFinishing() || isDestroyed()) {
            return; // the system already finished us (older PiP shell) - nothing to do
        }
        if (BuildConfig.DEBUG) {
            android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                    "pip dismissed -> closing playback");
        }
        if (mPresenter != null) {
            mPresenter.onFinish();
        }
        getViewManager().removeTop(this);
        finishAndRemoveTask();
    }

    /**
     * The player is the one mobile screen where landscape means TRUE immersive fullscreen, so the
     * {@code MobileActivity} override (always-standard bars) is re-specialized by orientation.
     */
    @Override
    protected void applyFullscreenModeIfNeeded() {
        applySystemBarsForOrientation(layoutOrientation());
    }

    @Override
    protected boolean shouldInsetContentForSystemBars() {
        return layoutOrientation() != Configuration.ORIENTATION_LANDSCAPE;
    }

    /**
     * Landscape = edge-to-edge immersive fullscreen; portrait = normal with the status bar back.
     * Actual rotation is handled by the system (manifest {@code configChanges} keeps the live
     * ExoPlayer instance across rotation); this only follows it.
     */
    /**
     * PLAYER LAYOUT POLISH + REACH FIX. Portrait: the decor fits the system windows, controls
     * anchor flush to the video box (no padding). Landscape/fullscreen: inset by the system bars
     * AND by the pillarbox strip beside the video (see {@link #controlsStrip}), so the whole
     * overlay - especially the fullscreen-exit button in the bottom-right - aligns with the video
     * content edges ("where the black strips start", like YouTube) instead of the far screen corners.
     * The top/bottom scrims are exempt: they cover the whole video area (bleedScrim).
     */
    private void applyControlsInsets() {
        if (mControlsRoot == null) {
            return;
        }
        int left = 0, top = 0, right = 0, bottom = 0;
        if (isLandscape()) {
            WindowInsetsCompat rootInsets = ViewCompat.getRootWindowInsets(mControlsRoot);
            // The camera cutout too: a film wider than 16:9 has no pillarbox to keep the back
            // button and the time label off the punch hole any more (controlsStrip).
            Insets bars = rootInsets != null
                    ? rootInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout()) : Insets.NONE;
            // The video box's size: the controls fill it, but keep a stale one while they are GONE.
            View box = mVideoArea != null && mVideoArea.getWidth() > 0 ? mVideoArea : mControlsRoot;
            int width = box.getWidth() > 0
                    ? box.getWidth() : getResources().getDisplayMetrics().widthPixels;
            int height = box.getHeight() > 0
                    ? box.getHeight() : getResources().getDisplayMetrics().heightPixels;
            int strip = controlsStrip(width, height, mVideoAspect, getResizeMode());
            left = Math.max(bars.left, strip);
            right = Math.max(bars.right, strip);
            top = bars.top;
            bottom = bars.bottom;
        }
        if (mControlsRoot.getPaddingLeft() != left || mControlsRoot.getPaddingTop() != top
                || mControlsRoot.getPaddingRight() != right || mControlsRoot.getPaddingBottom() != bottom) {
            mControlsRoot.setPadding(left, top, right, bottom);
        }
        bleedScrim(mTopScrim, left, top, right, 0);
        bleedScrim(mBottomScrim, left, 0, right, bottom);
        applySeekBarLayout(left, top, right, bottom);
    }

    /**
     * NEWTUBE(seek bar): portrait = the bar on the video's bottom edge, edge to edge (its dot hangs
     * over the page), and its played part stays there as a line while the controls are hidden;
     * fullscreen = the bar lifted off the bottom inside the controls' insets, hidden with them. The
     * row on it and the pills follow (they live in the unpadded video box, the row in the padded
     * controls root).
     */
    private void applySeekBarLayout(int left, int top, int right, int bottom) {
        if (mTimeBar == null) {
            return;
        }
        boolean inline = !isLandscape();
        int side = inline ? 0 : dp(12);
        int lift = inline ? 0 : dp(8);
        setMargins(mTimeBar, left + side, 0, right + side, bottom + lift);
        mTimeBar.setTrackAtBottom(inline);
        updateSeekBarLine();
        setMargins(mBottomRow, 0, 0, 0,
                getResources().getDimensionPixelSize(R.dimen.mobile_player_bottom_row_margin) + lift);
        setMargins(mScrubChapterView, 0, 0, 0,
                getResources().getDimensionPixelSize(R.dimen.mobile_player_scrub_pill_margin) + bottom + lift);
        setMargins(mTopPill, 0, top + dp(12), 0, 0);
        setMargins(mLevelPill, 0, top + dp(12), 0, 0);
        // The playback notice sits just over the row (60 dp in portrait, as in the layout).
        setMargins(mNoticeView, 0, 0, 0, dp(60) + bottom + lift);
    }

    /**
     * The seek bar's line (hidden controls): portrait only, not in PiP, not for a live stream (the
     * played part of a DVR window says nothing), not while casting (the local player is idle).
     */
    void updateSeekBarLine() {
        if (mTimeBar == null) {
            return;
        }
        Video video = getVideo();
        boolean casting = mCast.isOverlayShown();
        boolean line = !isLandscape() && !mIsInPip && !mPipEnterPending && !casting
                && (video == null || !video.isLive);
        if (line != mTimeBar.isLineWhenHidden()) {
            mTimeBar.setLineWhenHidden(line);
            if (!mControlsVisible) {
                startProgressUpdates();
            }
        }
    }

    /**
     * NEWTUBE(motion): a touch right after the tap that revealed the controls may be the second tap
     * of a double tap: the video box hands it to the player's tap detector whole (setTapRouter), and
     * the seek bar's band leaves it alone too - else a double tap near the bottom edge would seek to
     * wherever its second tap landed.
     */
    private boolean isSecondTapOfReveal(android.view.MotionEvent down) {
        return mInstantRevealAt != 0L && mControlsVisible
                && down.getEventTime() - mInstantRevealAt
                        <= android.view.ViewConfiguration.getDoubleTapTimeout();
    }

    /**
     * NEWTUBE(seek bar): claims the touches in the seek bar's band for the bar
     * ({@link PlayerTimeBar#isInTouchBand}), on the watch column. The row's buttons inside the band
     * (fullscreen, the chapter, LIVE) keep their taps, and nothing is routed while the video box is
     * transformed (the minimize and Back animations).
     */
    private final class SeekBandRouter implements WatchRootLayout.TouchRouter {
        private final int[] mRootAt = new int[2];
        private final int[] mBarAt = new int[2];
        private final int[] mViewAt = new int[2];
        /** Column to bar coordinates, fixed for the whole touch. */
        private float mDx;
        private float mDy;

        @Override
        public boolean claimDown(android.view.MotionEvent down) {
            if (mTimeBar == null || mVideoArea == null || !mVideoArea.getMatrix().isIdentity()
                    || isSecondTapOfReveal(down)) {
                return false;
            }
            mWatchRoot.getLocationInWindow(mRootAt);
            mTimeBar.getLocationInWindow(mBarAt);
            mDx = mRootAt[0] - mBarAt[0];
            mDy = mRootAt[1] - mBarAt[1];
            if (!mTimeBar.isInTouchBand(down.getX() + mDx, down.getY() + mDy)) {
                return false;
            }
            float windowX = down.getX() + mRootAt[0];
            float windowY = down.getY() + mRootAt[1];
            boolean chapterActive = mControlsVisible && !mScrubChromeHidden && !mScrubbing;
            return !isOn(mFullscreenButton, windowX, windowY)
                    && !(chapterActive && isOn(mChapters.getButton(), windowX, windowY))
                    && !isOn(mLiveChip, windowX, windowY);
        }

        @Override
        public void route(android.view.MotionEvent event) {
            android.view.MotionEvent local = android.view.MotionEvent.obtain(event);
            local.offsetLocation(mDx, mDy);
            mTimeBar.onRoutedTouchEvent(local);
            local.recycle();
        }

        /** Whether a window point is on this view while it shows (a button in the band keeps its tap). */
        private boolean isOn(@Nullable View view, float windowX, float windowY) {
            if (view == null || !view.isShown() || view.getAlpha() <= 0f) {
                return false;
            }
            view.getLocationInWindow(mViewAt);
            return windowX >= mViewAt[0] && windowX < mViewAt[0] + view.getWidth()
                    && windowY >= mViewAt[1] && windowY < mViewAt[1] + view.getHeight();
        }
    }

    private static void setMargins(@Nullable View view, int left, int top, int right, int bottom) {
        if (view == null || !(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (lp.leftMargin != left || lp.topMargin != top || lp.rightMargin != right || lp.bottomMargin != bottom) {
            lp.setMargins(left, top, right, bottom);
            view.setLayoutParams(lp);
        }
    }

    /**
     * NEWTUBE(issue #9): undo the controls root's padding for a scrim, so it spans the whole video
     * area. Padded with the root, the scrims stopped at the 16:9 box or at the cutout inset and left
     * a hard vertical edge on any picture that reaches the screen edge.
     */
    private static void bleedScrim(@Nullable View scrim, int left, int top, int right, int bottom) {
        if (scrim == null || !(scrim.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) scrim.getLayoutParams();
        if (lp.leftMargin != -left || lp.topMargin != -top
                || lp.rightMargin != -right || lp.bottomMargin != -bottom) {
            lp.setMargins(-left, -top, -right, -bottom);
            scrim.setLayoutParams(lp);
        }
    }

    /**
     * NEWTUBE(issue #9): width of the pillarbox strip beside a fitted video in a width x height
     * box - where the fullscreen controls start. It used to be the 16:9 strip for every video, so on
     * a 20:9 phone the controls of a film wider than 16:9 (2.35:1 fills the width) sat 272 px in,
     * over the picture, and their scrims (then padded with them) ended there as two hard vertical
     * edges. Capped at the 16:9 strip, so a narrower video (4:3, vertical)
     * keeps the 16:9 control box instead of a thin column; 0 when the video covers the width: a
     * wider film, or a fill/zoom resize mode. An unknown aspect (no video size yet) counts as 16:9.
     */
    static int controlsStrip(int width, int height, float videoAspect, int resizeMode) {
        int strip16x9 = Math.max(0, Math.round((width - height * 16f / 9f) / 2f));
        if (resizeMode != PlayerConstants.RESIZE_MODE_DEFAULT
                && resizeMode != PlayerConstants.RESIZE_MODE_FIT_HEIGHT) {
            return 0; // fixed width, fill and zoom all cover the full width
        }
        if (!(videoAspect > 0f)) {
            return strip16x9;
        }
        return Math.min(strip16x9, Math.max(0, Math.round((width - height * videoAspect) / 2f)));
    }

    private void applySystemBarsForOrientation(int orientation) {
        MobileSheets.setPlayerShown(!mIsStopped && !mIsInPip,
                orientation == Configuration.ORIENTATION_LANDSCAPE);
        if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
            applyDisplayCutoutMode(true);
            // Immersive full-bleed video (PLAYER POLISH behaviour).
            applyImmersiveSystemBars();
            if (ThemeMode.isLight(this)) {
                // NEWTUBE(theme): all video - not the light portrait backdrop's white page band.
                getWindow().getDecorView().setBackgroundColor(Color.BLACK);
            }
        } else {
            applyDisplayCutoutMode(false);
            // Watch page: standard phone chrome (solid status bar, video box below it -
            // YouTube-style). Replaces the old transparent-status-bar-over-the-video design,
            // whose edge-to-edge flags survived the fullscreen round-trip and left the status
            // bar overlapping the video (and leaked into the other screens).
            applyMobileSystemBars();
            // Keep the safe status-bar inset, but paint it the same black as the video surface.
            // Otherwise the app's #0F0F0F window background reads as a stray top margin above
            // the #000000 player on cutout devices with a tall safe inset (notably Pixel). Modern
            // Android makes the status bar transparent for edge-to-edge apps, so its effective
            // color comes from the decor background rather than setStatusBarColor alone. The
            // minimize morph animates this drawable's alpha so it does not become an opaque black
            // wall between the shrinking player and the translucent window's live backdrop.
            Window window = getWindow();
            if (ThemeMode.isLight(this)) {
                // NEWTUBE(theme): black only behind the status bar; the navigation-bar band takes
                // the white page's colour instead of drawing a black strip under it.
                window.getDecorView().setBackground(new WatchBackdropDrawable(window.getDecorView(),
                        Color.BLACK, com.newtube.mobile.ui.common.ThemeMode.color(this, R.attr.newtubeColorBackground)));
            } else {
                window.getDecorView().setBackgroundColor(Color.BLACK);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.setStatusBarContrastEnforced(false);
            }
            window.setStatusBarColor(Color.BLACK);
        }

        if (mControlsRoot != null) {
            ViewCompat.requestApplyInsets(mControlsRoot);
        }
        if (mWatchRoot != null) {
            ViewCompat.requestApplyInsets(mWatchRoot);
        }
    }

    /**
     * NEWTUBE(issue #68): fullscreen's hidden, sticky-immersive bars. A swipe from an edge shows
     * them over the video for a moment; a tap is the player's and never shows them.
     *
     * <p>Was {@code Helpers.makeActivityFullscreen2}, which only told the insets controller - and
     * on Android 11 that does not last. Android 11's ViewRootImpl rebuilds its window attributes
     * from the Window's own copy on EVERY attribute change (that helper's own translucent flags
     * right after, the cutout mode, KEEP_SCREEN_ON on play/pause) and drops the "behaviour set by
     * the controller" flag doing it; the behaviour is then re-derived from the legacy
     * systemUiVisibility flags, which held no IMMERSIVE_STICKY: BEHAVIOR_SHOW_BARS_BY_TOUCH. So
     * the system ate the first tap to show the navigation bar (gesture pill) and left it shown
     * for good (Mi A3; reproduced on an API 30 emulator: no {@code bhv=}, nav visible after one
     * tap). Android 12 keeps the flag across attribute copies, so there the controller is enough.
     * Android 11 gets the legacy flags too: the visibility is carried over every copy, so the
     * re-derived behaviour is the sticky one.</p>
     */
    private void applyImmersiveSystemBars() {
        Window window = getWindow();
        View decor = window.getDecorView();
        // Window flags first: on Android 11 a later attribute change resets the behaviour below.
        window.addFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        int legacy = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            if (Build.VERSION.SDK_INT == 30) {
                decor.setSystemUiVisibility(legacy);
            }
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                // Bars swiped in over the video: light icons, whatever the page theme asked for.
                controller.setSystemBarsAppearance(0,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            }
        } else {
            decor.setSystemUiVisibility(legacy);
        }
    }

    /**
     * Hiding the bars does not by itself let a window use the camera-cutout strip. Without this,
     * Android inset the whole landscape decor by the Pixel's 173px cutout and the 16:9 frame was
     * visibly shifted right by 86.5px. ALWAYS is the modern full-bleed mode; Android 9/10 use the
     * closest available SHORT_EDGES behavior. Portrait returns to the platform default.
     */
    private void applyDisplayCutoutMode(boolean fullscreen) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return;
        }

        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        int desired;
        if (!fullscreen) {
            desired = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            desired = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else {
            desired = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        if (attributes.layoutInDisplayCutoutMode != desired) {
            attributes.layoutInDisplayCutoutMode = desired;
            getWindow().setAttributes(attributes);
        }
    }

    private void applyPortraitVideoHeight(int width) {
        if (mVideoArea == null || width <= 0) {
            return;
        }
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) mVideoArea.getLayoutParams();
        int height = inlineBoxHeight(width);
        if (lp.height != height || lp.weight != 0) {
            lp.height = height;
            lp.weight = 0;
            mVideoArea.setLayoutParams(lp);
        }
    }

    /**
     * The inline video box: 16:9 of the window's width, except in a landscape-shaped window (a
     * tablet that left fullscreen without rotating), where a full-width 16:9 box would be taller
     * than the screen and bury the watch page - there it stops at 60% of the window height.
     */
    private int inlineBoxHeight(int width) {
        int height = Math.round(width * 9f / 16f);
        Configuration config = getResources().getConfiguration();
        if (config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.screenHeightDp > 0) {
            // screenHeightDp is in system dp while this activity's density carries the UI scale
            // override: convert with the system density (VideoViewportCap.windowPixels).
            float systemDensity = getApplicationContext().getResources().getConfiguration()
                    .densityDpi / 160f;
            int cap = Math.round(config.screenHeightDp * systemDensity * 0.6f);
            height = Math.min(height, cap);
        }
        return height;
    }

    boolean isLandscape() {
        return layoutOrientation() == Configuration.ORIENTATION_LANDSCAPE;
    }

    // ---------------------------------------------------------------------------------
    // Picture-in-Picture
    // ---------------------------------------------------------------------------------

    /**
     * The menu's Picture-in-picture row: an explicit request, so it works in every background mode
     * (with "Only audio" it is the one way into PiP). NEWTUBE(menu-pip): the screen under the player
     * stays on screen and regains focus, which must not read as a launcher return - see
     * {@code SystemPipBridge.sInAppPip}.
     */
    void enterPipFromMenu() {
        // Read before the request: once it is accepted the player already sits in its own pinned
        // task, where it is always the root.
        boolean screenUnderPlayer = !isTaskRoot();
        enterPipMode();
        if (mPipEnterPending) { // accepted
            SystemPipBridge.onMenuPipEntered(screenUnderPlayer);
        }
    }

    /** Enter PiP: shrink the video into a floating window that keeps playing, with a play/pause action. */
    private void enterPipMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || !Helpers.isPictureInPictureSupported(this)
                || mIsInPip) {
            logPip("enter-skip");
            return;
        }

        logPip("enter-request");
        // Strip the window down to video BEFORE handing it to the system: the shrink animation
        // captures the live window content, and waiting for onPictureInPictureModeChanged(true)
        // to hide things meant the whole watch page + controls stayed visible squeezed inside the
        // shrinking PiP window for its first ~300 ms (the "enter-animation flash").
        applyPipVideoOnlyLayout();

        boolean entered = false;
        try {
            entered = enterPictureInPictureMode(mPip.buildPipParams());
        } catch (Exception e) {
            // Device reported PiP support but refused (e.g. OEM restriction) - stay full-screen.
            logPip("enter-exception error=" + e.getClass().getSimpleName()
                    + ':' + com.liskovsoft.smartyoutubetv2.common.misc.NetPath.trunc(
                            e.getMessage(), 100));
        }
        if (!entered) {
            // Refused: undo the pre-stripped layout so the watch page comes back.
            int orientation = layoutOrientation();
            applyWatchLayoutForOrientation(orientation);
            applySystemBarsForOrientation(orientation);
            if (mTimeBar != null) {
                mTimeBar.setVisibility(View.VISIBLE);
            }
            showControlsInternal(false);
            logPip("enter-refused-restored");
        } else {
            // onPictureInPictureModeChanged(true) lands a frame or two later; until it does,
            // mIsInPip is still false and the minimize guards would wave a hand-off through into
            // what is already becoming a pinned task. Treat "accepted" as "in PiP" from here.
            mPipEnterPending = true;
            mPipLayoutHold = true;
            logPip("enter-accepted");
        }
    }

    /** Video-only window: what PiP shows. Idempotent; onPictureInPictureModeChanged exit undoes it. */
    private void applyPipVideoOnlyLayout() {
        cancelAutoHide();
        hideControls();
        // NEWTUBE(hold-speed): a hold does not follow the video into PiP (no touch ends it there).
        cancelHoldSpeed();
        // NEWTUBE(seek bar): the pills beside the controls go at once, not on a fade that the
        // pinned window would show.
        for (View pill : new View[] {mTopPill, mScrubChapterView}) {
            if (pill != null) {
                pill.animate().cancel();
                pill.setVisibility(View.GONE);
            }
        }
        // NEWTUBE(theme): the pinned window is all video - black behind it in both themes (the
        // light theme's portrait backdrop is white below the status band). The exit restores it
        // through applySystemBarsForOrientation.
        getWindow().getDecorView().setBackgroundColor(Color.BLACK);
        // Defensive surface repair: a task/mini-player hand-off can leave the Activity-owned
        // TextureView detached for a frame. PiP must never snapshot the watch UI with no video
        // consumer. Do not steal a texture that is legitimately owned by an active mini card.
        if (!MiniPlayerBridge.isActive()) {
            reattachVideoTexture();
        }
        if (mVideoTexture != null) {
            mVideoTexture.setVisibility(View.VISIBLE);
        }
        if (mControlsRoot != null) {
            mControlsRoot.setVisibility(View.GONE);
        }
        if (mTimeBar != null) {
            mTimeBar.setVisibility(View.GONE); // not even its line: the pinned window is all video
        }
        if (mWatchScroll != null) {
            mWatchScroll.setVisibility(View.GONE);
        }
        if (mCommentsPanel != null) {
            mCommentsPanel.setSuspended(true);
        }
        if (mVideoArea != null) {
            mVideoArea.setVisibility(View.VISIBLE);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) mVideoArea.getLayoutParams();
            lp.height = LinearLayout.LayoutParams.MATCH_PARENT;
            lp.weight = 0;
            mVideoArea.setLayoutParams(lp);
        }
    }

    /**
     * The user's "Play in background" choice, read fresh: the dialog that changes it is a separate
     * activity, and the resume after it closes re-pushes the auto-enter flag (onResume).
     */
    int getBackgroundMode() {
        return PlayerData.instance(this).getBackgroundMode();
    }

    private void updatePipActions() {
        mPip.updatePipActions();
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);

        mIsInPip = isInPictureInPictureMode;
        mPipStateStale = false;
        mPipLayoutHold = true; // entering, or on the way out until onResume
        mPipEnterPending = false;
        logPip("mode-changed inPip=" + (isInPictureInPictureMode ? "y" : "n")
                + " stopped=" + (mIsStopped ? "y" : "n"));

        if (isInPictureInPictureMode && mRoutedInWhileLeaving) {
            // NEWTUBE(link-while-playing): this PiP was started by the task switch of a link that
            // routed a new video HERE - the user asked for the full player. Expand right back.
            mRoutedInWhileLeaving = false;
            mRoutedInRestoreAttempts = 0;
            restoreRoutedInPip();
        } else if (!isInPictureInPictureMode) {
            Utils.removeCallbacks(mRoutedInRestore);
        }

        mSwipes.onPipModeChanged(isInPictureInPictureMode);
        if (isInPictureInPictureMode) {
            mPipDismissPending = false;
            MobileSheets.setPlayerShown(false, false); // the screen under PiP keeps its bars
            // A forced orientation must not survive into the pinned task - it wedges the window
            // there permanently (see PictureInPicture.mPrePipOrientation). Done here rather than in
            // enterPipMode() because the Android 12+ home-gesture auto-enter never goes through that method.
            mPip.releaseOrientationLockForPip();
            // Video only: hide the controls overlay and the watch-page content, fill with the
            // video. Usually already done (enterPipMode pre-applies it; the auto-enter home
            // gesture is the path that arrives here without it).
            applyPipVideoOnlyLayout();
            // Fetch NEW chunks at the PiP window's rung; already-buffered chunks keep playing.
            if (mExoPlayerController != null) {
                mExoPlayerController.setSmallWindowViewport("pip", newConfig);
            }
            // The PiP window renders only video: an open chat sheet is invisible, so its poll is
            // pure waste (same rule as background audio in setBackgroundAudioMode).
            if (mLiveChatAction != null) {
                if (BuildConfig.DEBUG) {
                    android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                            "live-chat poll stop (pip)");
                }
                stopLiveChatStream();
            }
            updatePipActions();
        } else {
            SystemPipBridge.onPipEnded();
            if (mExoPlayerController != null) {
                mExoPlayerController.clearSmallWindowViewport("pip-exit");
            }
            // Dismiss vs expand: an expand always ends with onResume (which clears the flag); a
            // dismiss ends with onStop. On the older PiP shell the dismissal onStop ran BEFORE this
            // callback, so if we're already stopped this exit can only be a dismissal - finish now.
            if (mIsStopped) {
                mPip.forgetOrientationLock(); // dismissed; nothing left to restore onto
                finishFromPipDismiss();
                return;
            }
            mPipDismissPending = true;
            mPip.restoreOrientationLockAfterPip();

            // Mirror of the setBackgroundAudioMode(false) revive: the sheet fragment survives the
            // PiP stint, so bring its stream back when the full watch UI returns.
            if (mChatObserver != null && mChatReceiver == null
                    && mLiveChatAction == null && mLiveChatKey != null) {
                if (BuildConfig.DEBUG) {
                    android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                            "live-chat poll resume (pip exit)");
                }
                startLiveChatStream();
            }
            // Restore the normal layout and controls. Explicitly showing them also resets the
            // GONE/alpha state left by PiP; on some task-reparent exits the first PlayerView tap
            // is swallowed by the system transition, otherwise leaving the restored player with
            // no apparent controls.
            int orientation = newConfig != null ? layoutOrientation(newConfig.orientation)
                    : layoutOrientation();
            logPip("exit-layout newConfig=" + (newConfig != null ? newConfig.orientation : -1)
                    + " resources=" + layoutOrientation()
                    + " chosen=" + orientation);
            applyWatchLayoutForOrientation(orientation);
            applySystemBarsForOrientation(orientation);
            updatePlayPauseIcon();
            if (mTimeBar != null) {
                mTimeBar.setVisibility(View.VISIBLE);
                updateSeekBarLine();
            }
            if (mControlsRoot != null) {
                showControlsInternal(false);
            }
        }
    }

    /** Sparse, credential-free PiP/surface snapshot for OEM/system transition bug reports. */
    void logPip(String event) {
        Video video = getVideo();
        boolean textureAttached = mVideoTexture != null && mVideoTexture.getParent() != null;
        boolean textureAvailable = mVideoTexture != null && mVideoTexture.isAvailable();
        boolean surfaceValid = mSessionSurface != null && mSessionSurface.isValid();
        int playbackState = mPlayer != null ? mPlayer.getPlaybackState() : -1;
        boolean playWhenReady = mExoPlayerController != null
                && mExoPlayerController.getPlayWhenReady();
        com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log(
                com.liskovsoft.smartyoutubetv2.common.misc.NetPath.context()
                        + " pip " + event
                        + " video=" + (video != null ? video.videoId : "?")
                        + " state=" + playbackState
                        + " pwr=" + (playWhenReady ? "y" : "n")
                        + " ended=" + (mIsEnded ? "y" : "n")
                        + " texture=" + (textureAttached ? "attached" : "detached")
                        + '/' + (textureAvailable ? "available" : "unavailable")
                        + " surface=" + (surfaceValid ? "valid" : "invalid")
                        + " mini=" + (MiniPlayerBridge.isActive() ? "y" : "n"));
    }

    // ---------------------------------------------------------------------------------
    // Casting: the activity's own callbacks (the rest is in CastPanel)
    // ---------------------------------------------------------------------------------

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        CastPickerLauncher.handlePermissionResult(this, requestCode, this::showPlayerSheet);
    }

    /**
     * Hardware volume keys drive the TV while casting (official-app behavior); everything else -
     * including volume keys with no session - falls through to normal dispatch.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (CastVolumeKeys.onDispatchKeyEvent(this, event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    // ---------------------------------------------------------------------------------
    // Custom touch controls
    // ---------------------------------------------------------------------------------

    /**
     * Where a double tap at {@code posX} seeks: left third back (not in the first half second),
     * right third forward, null = no seek (the middle, or nothing playing).
     */
    @Nullable
    private Boolean doubleTapSeekForward(Player player, float posX) {
        int state = player.getPlaybackState();
        if (state == Player.STATE_IDLE || state == Player.STATE_ENDED) {
            return null;
        }
        int width = mPlayerView.getPlayerWidth();
        if (player.getCurrentPosition() > 500 && posX < width * 0.35f) {
            return false;
        }
        if (posX > width * 0.65f) {
            return true;
        }
        return null;
    }

    private void toggleControls() {
        if (mControlsVisible) {
            hideControls();
        } else {
            showControlsInternal(true);
        }
    }

    void showControlsInternal(boolean animate) {
        mControlsVisible = true;
        mControlsRoot.setVisibility(View.VISIBLE);
        mControlsRoot.animate().cancel();
        if (animate) {
            mControlsRoot.setAlpha(0f);
            mControlsRoot.animate().alpha(1f).setDuration(150).start();
        } else {
            mControlsRoot.setAlpha(1f);
        }
        if (mScrubChromeHidden && !mScrubbing) {
            setScrubChrome(false); // a drag that ended while hidden must not leave them invisible
        }
        mChapters.setButtonClickable(!mScrubChromeHidden && !mScrubbing);
        mTimeBar.setShown(true, animate);
        updatePlayPauseIcon();

        // NEWTUBE(perf): drive the 500ms progress loop only while controls are visible. startProgress
        // ticks once immediately (refresh on show) then reschedules every 500ms.
        startProgressUpdates();

        if (mPresenter != null) {
            mPresenter.onControlsShown(true);
        }

        armAutoHide();
    }

    void hideControls() {
        if (!mControlsVisible) {
            return;
        }

        mControlsVisible = false;
        cancelAutoHide();
        mChapters.setButtonClickable(false);
        // NEWTUBE(perf): controls hidden -> the progress loop stops; in portrait the seek bar's line
        // keeps a slower one (startProgressUpdates picks).
        startProgressUpdates();
        mTimeBar.setShown(false, true);
        mControlsRoot.animate().cancel();
        mControlsRoot.animate().alpha(0f).setDuration(150)
                .withEndAction(() -> {
                    if (!mControlsVisible) {
                        mControlsRoot.setVisibility(View.GONE);
                    }
                }).start();

        if (mPresenter != null) {
            mPresenter.onControlsShown(false);
        }
    }

    void armAutoHide() {
        cancelAutoHide();
        if (!mIsStopped) {
            Utils.postDelayed(mHideControlsRunnable, AUTO_HIDE_MS);
        }
    }

    /**
     * The mobile default seek resolution: snap to a known sync point when it is within 5s before /
     * 1s after the target, otherwise land at the window edge. Measured on the Norway repro video
     * (bnQI3v_MpOs, 1080p60 VP9):
     *  - EXACT everywhere froze the player in "buffering" ~5-7s per seek (decode from the previous
     *    keyframe up to the requested frame; sw-decode emulator numbers - shorter on hw decode but
     *    still a visible freeze), 13.5s after a rapid tap-around burst.
     *  - PREVIOUS_SYNC everywhere resumed in &lt;1s but could land up to 52s BEFORE the finger:
     *    ExoPlayer 2.10's seek adjustment sometimes consults a much coarser index than the ~5s
     *    container keyframes its own loader uses ("jumped back" feel).
     * With the bounded window, seeks resolved in ~0.9s and landed at most ~5s early - scrubbing
     * feels like YouTube's keyframe-aligned bar. 5s is ~2px on the portrait seekbar of a 30-min
     * video, well under scrub aim precision.
     */
    private static final SeekParameters MOBILE_SEEK_PARAMETERS =
            new SeekParameters(/* toleranceBeforeUs= */ 5_000_000, /* toleranceAfterUs= */ 1_000_000);

    /**
     * FAST-SEEK, scoped to the double-tap gesture only. Each +10s/-10s tap seeks with a
     * DIRECTIONAL keyframe snap - NEXT_SYNC going forward, PREVIOUS_SYNC going back - so a tap
     * always makes progress in the tapped direction at keyframe speed. The earlier CLOSEST_SYNC
     * could snap BACKWARD past a forward target: on sparse-keyframe streams repeated forward taps
     * kept landing on the same keyframe (video "stuck"/jumping - user-reported on device).
     *
     * <p>Restoring the default must NOT rely on the overlay's onAnimationEnd alone: shouldForward
     * installs the directional parameters on every double-tap detection, and a skipped animation
     * cycle used to leak PREVIOUS_SYNC as the permanent default (observed: later scrubs landing
     * ~20s early). Three layers now restore MOBILE_SEEK_PARAMETERS: onAnimationEnd (normal path),
     * a watchdog re-armed on every directional tap (covers missed/skipped animation ends), and
     * onScrubStart (a scrub definitively ends any double-tap burst).
     * setSeekParameters/seekTo post FIFO to the player's internal handler, so per-tap set -> seek
     * -> restore brackets exactly the burst's own seeks.</p>
     */
    private static final long SEEK_BURST_WATCHDOG_MS = 1_500;

    private final Runnable mSeekBurstWatchdog = this::endUserSeekBurst;

    /** Per-tap: snap to the next keyframe in the tapped direction. */
    private void setUserSeekDirection(boolean forward) {
        if (mPlayer != null) {
            mPlayer.setSeekParameters(forward ? SeekParameters.NEXT_SYNC : SeekParameters.PREVIOUS_SYNC);
            Utils.removeCallbacks(mSeekBurstWatchdog);
            Utils.postDelayed(mSeekBurstWatchdog, SEEK_BURST_WATCHDOG_MS);
        }
    }

    private void endUserSeekBurst() {
        Utils.removeCallbacks(mSeekBurstWatchdog);
        if (mPlayer != null) {
            mPlayer.setSeekParameters(MOBILE_SEEK_PARAMETERS);
        }
    }

    void cancelAutoHide() {
        Utils.removeCallbacks(mHideControlsRunnable);
    }

    /**
     * NEWTUBE(seek bar): a finger on the seek bar, dragging or still within its slop - a drag only
     * starts (onScrubStart) once the finger has moved, and hiding the controls before that took the
     * bar out from under a finger about to drag.
     */
    private boolean isHoldingSeekBar() {
        return mScrubbing || (mTimeBar != null && mTimeBar.isHeld());
    }

    private void onAutoHideTick() {
        if (!mControlsVisible || mIsStopped || mSheets.isPlayerSheetShown()) {
            return; // a sheet re-arms this when the last one closes (showPlayerSheet)
        }

        // Keep the controls up while the user is scrubbing or while paused/buffering/ended;
        // re-check shortly. Only auto-hide during steady playback (matches YouTube/PlayerUIController).
        if (isHoldingSeekBar() || mIsEnded || mPlayer == null || !isPlaying()) {
            armAutoHide();
            return;
        }

        hideControls();
    }

    void togglePlayPause() {
        if (mExoPlayerController == null) {
            return;
        }

        if (mIsEnded) {
            // Replay from the start.
            mIsEnded = false;
            mExoPlayerController.setPositionMs(0);
            mExoPlayerController.setPlayWhenReady(true);
            if (mPresenter != null) {
                mPresenter.onPlayClicked();
            }
        } else {
            boolean play = !mExoPlayerController.getPlayWhenReady();
            mExoPlayerController.setPlayWhenReady(play);
            if (mPresenter != null) {
                if (play) {
                    mPresenter.onPlayClicked();
                } else {
                    mPresenter.onPauseClicked();
                }
            }
        }

        updatePlayPauseIcon();
        armAutoHide();
    }

    void toggleFullscreen() {
        int windowOrientation = getResources().getConfiguration().orientation;
        boolean toLandscape =
                layoutOrientation() != Configuration.ORIENTATION_LANDSCAPE;
        int target = toLandscape
                ? Configuration.ORIENTATION_LANDSCAPE : Configuration.ORIENTATION_PORTRAIT;
        if (mContainer != null) {
            mContainer.removeCallbacks(mRotationFallback);
        }
        if (target == windowOrientation) {
            // The window already has that shape: only a layout override kept the other layout
            // (fullscreen/inline without a rotation), so dropping it is the whole toggle - and
            // the request that toggle may have left (a rotation slower than the fallback, a
            // request split screen held back) goes too, or it would rotate the player back.
            releaseFullscreenRequest();
            setLayoutOverride(Configuration.ORIENTATION_UNDEFINED);
            armAutoHide();
            return;
        }
        if (toLandscape && windowOrientation == Configuration.ORIENTATION_PORTRAIT
                && isVerticalVideo()) {
            // NEWTUBE(issue #69): a vertical video goes fullscreen upright, filling the screen,
            // like the official app; rotating it to landscape only pillarboxed it. The same
            // in-place layout as a tablet's: leaving it is the toggle above, and turning the phone
            // sideways (auto-rotate on) drops it for the landscape fullscreen.
            releaseFullscreenRequest();
            setLayoutOverride(target);
            armAutoHide();
            return;
        }
        if (areOrientationRequestsIgnored()) {
            // NEWTUBE(tablet): Android 16 ignores orientation requests on large screens (sw >=
            // 600dp, targetSdk 36+), and every Android ignores them in multi-window. Asking for
            // PORTRAIT there was a silent no-op, so a landscape tablet could never leave
            // fullscreen - neither the button nor Back (#44, #60). Fullscreen becomes a layout
            // of the current window instead.
            releaseFullscreenRequest();
            setLayoutOverride(target);
            armAutoHide();
            return;
        }
        setRequestedOrientation(toLandscape
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        armOrientationHandBack(target);
        // Any other policy that drops the request (an OEM's large-screen setting, a freeform
        // window) leaves no rotation behind it: flip the layout in place instead.
        mRotationFallbackTarget = target;
        mRotationFallbackFrom = windowOrientation;
        if (mContainer != null) {
            mContainer.postDelayed(mRotationFallback, PlayerSwipes.FULLSCREEN_ROTATION_WAIT_MS);
        }
        armAutoHide();
    }

    /**
     * NEWTUBE(issue #69): from a video change to that video's first frame, the player's size and
     * format may still be the previous video's, so its shape is unknown (and the fullscreen button
     * rotates, as it always did).
     */
    private boolean mVideoShapePending = true;

    /**
     * NEWTUBE(issue #69): whether the playing video is taller than wide; false while its shape is
     * not known yet. The video track's format, else the last decoded size.
     */
    private boolean isVerticalVideo() {
        if (mVideoShapePending) {
            return false;
        }
        float aspect = mVideoAspect;
        androidx.media3.common.Format format = mPlayer != null ? mPlayer.getVideoFormat() : null;
        if (format != null && format.width > 0 && format.height > 0) {
            float ratio = format.pixelWidthHeightRatio > 0f ? format.pixelWidthHeightRatio : 1f;
            aspect = format.width * ratio / format.height;
            if (format.rotationDegrees % 180 != 0) {
                aspect = 1f / aspect;
            }
        }
        return aspect > 0f && aspect < 1f;
    }

    /**
     * NEWTUBE(issue #69): the new video's first frame is up, so its shape is known. A landscape
     * video that an autoplay or a pick from Up next brought into a vertical one's upright
     * fullscreen goes to landscape fullscreen, as its own button press would have: the request
     * rotates the window, and that rotation drops the upright layout (layoutOrientation).
     */
    private void onVideoShapeKnown() {
        if (!mVideoShapePending) {
            return;
        }
        mVideoShapePending = false;
        boolean upright = mLayoutOverride == Configuration.ORIENTATION_LANDSCAPE
                && getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        if (!upright || isVerticalVideo() || mIsInPip || mPipEnterPending || isFinishing()
                || areOrientationRequestsIgnored()) {
            return;
        }
        float aspect = mVideoAspect;
        if (mPlayer != null && mPlayer.getVideoSize().width > 0 && mPlayer.getVideoSize().height > 0) {
            aspect = (float) mPlayer.getVideoSize().width / mPlayer.getVideoSize().height;
        }
        if (!(aspect >= 1f)) {
            return; // still unknown
        }
        if (BuildConfig.DEBUG) {
            NetPath.log("fullscreen upright-to-landscape aspect=" + aspect);
        }
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        armOrientationHandBack(Configuration.ORIENTATION_LANDSCAPE);
    }

    /**
     * Drop a rotation the fullscreen button asked for and its pending hand-back, when the toggle
     * is reversed in place before (or instead of) that rotation happening.
     */
    private void releaseFullscreenRequest() {
        mOrientationHandBack.disarm();
        updateOrientationHandBackListener();
        if (mIsInPip || mPipEnterPending) {
            return; // PiP owns the request meanwhile (releaseOrientationLockForPip)
        }
        int requested = getRequestedOrientation();
        if (requested == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                || requested == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) {
            setRequestedOrientation(FREE_ORIENTATION);
        }
    }

    private int mRotationFallbackTarget;
    private int mRotationFallbackFrom;
    private final Runnable mRotationFallback = () -> {
        if (isFinishing() || mIsInPip || mPipEnterPending
                || getResources().getConfiguration().orientation != mRotationFallbackFrom
                || layoutOrientation() == mRotationFallbackTarget) {
            return;
        }
        if (BuildConfig.DEBUG) {
            NetPath.log("fullscreen rotation-ignored target=" + mRotationFallbackTarget);
        }
        setLayoutOverride(mRotationFallbackTarget);
    };

    /**
     * NEWTUBE(tablet): the watch layout ("portrait" = inline, "landscape" = fullscreen) normally
     * IS the window's orientation. Where the window cannot rotate on request, the fullscreen
     * toggle overrides it: {@link #mLayoutOverride} is the layout shown while the window keeps
     * the orientation it had when the override was set; a real rotation drops the override.
     */
    private int mLayoutOverride = Configuration.ORIENTATION_UNDEFINED;
    private int mLayoutOverrideBase = Configuration.ORIENTATION_UNDEFINED;
    /**
     * From a PiP entry until the player resumes after it: the configurations seen meanwhile
     * describe the PiP window (and, right after the exit callback, may still), not a rotation.
     */
    private boolean mPipLayoutHold;

    int layoutOrientation() {
        return layoutOrientation(getResources().getConfiguration().orientation);
    }

    private int layoutOrientation(int windowOrientation) {
        if (mLayoutOverride != Configuration.ORIENTATION_UNDEFINED) {
            // A PiP stint (entering, pinned, and until the expanded player resumes) reports the
            // PiP window's shape, not a rotation: keep the override through it, so a portrait
            // tablet's in-place fullscreen comes back as fullscreen.
            if (windowOrientation == mLayoutOverrideBase
                    || mIsInPip || mPipEnterPending || mPipLayoutHold) {
                return mLayoutOverride;
            }
            if (BuildConfig.DEBUG) {
                NetPath.log("fullscreen override-dropped window=" + windowOrientation
                        + " base=" + mLayoutOverrideBase + " override=" + mLayoutOverride);
            }
            mLayoutOverride = Configuration.ORIENTATION_UNDEFINED; // the window rotated
            mLayoutOverrideBase = Configuration.ORIENTATION_UNDEFINED;
        }
        return windowOrientation;
    }

    private void setLayoutOverride(int orientation) {
        int window = getResources().getConfiguration().orientation;
        if (orientation == window) {
            orientation = Configuration.ORIENTATION_UNDEFINED;
        }
        mLayoutOverride = orientation;
        mLayoutOverrideBase = orientation == Configuration.ORIENTATION_UNDEFINED
                ? Configuration.ORIENTATION_UNDEFINED : window;
        if (mIsInPip || mPipEnterPending) {
            return;
        }
        int layout = layoutOrientation();
        refreshContentInsets();
        applyWatchLayoutForOrientation(layout);
        applySystemBarsForOrientation(layout);
        updateFullscreenIcon(layout);
        mSwipes.onFullscreenSwipeConfigured();
        if (mVideoArea != null) {
            mVideoArea.post(this::updatePipActions);
        }
    }

    /**
     * Whether fullscreen is a layout of the current window rather than a rotation. On a large
     * screen (sw >= 600dp) it always is: Android 16 ignores the request there (targetSdk 36+), and
     * older tablets that honour it either letterbox the app into a portrait strip of the landscape
     * display or rotate it - and {@link OrientationHandBack}'s angles assume a portrait-natural
     * phone, so on a landscape-natural tablet the hand-back read "held upright" at 0 degrees and
     * flipped the player straight back into fullscreen (API 35 Pixel Tablet emulator).
     */
    private boolean areOrientationRequestsIgnored() {
        if (Build.VERSION.SDK_INT >= 24 && isInMultiWindowMode()) {
            return true;
        }
        return getApplicationContext().getResources().getConfiguration()
                .smallestScreenWidthDp >= 600;
    }

    /**
     * NEWTUBE(fullscreen): the button's forced orientation goes back to the sensor once the phone
     * is held that way ({@link OrientationHandBack}), YouTube-style: after the button entered
     * fullscreen, turning the phone upright leaves it again, and after the button left it, laying
     * the phone sideways enters it again. Until this existed the force stuck for the activity's
     * whole life (the removed Rotate lock's "Off" was the only thing that reset it). With the
     * system auto-rotate setting off the phone never rotates the player anyway, so the force
     * simply stays, as before.
     */
    private void armOrientationHandBack(int target) {
        if (isAutoRotateOn()) {
            mOrientationHandBack.arm(target);
        } else {
            mOrientationHandBack.disarm();
        }
        updateOrientationHandBackListener();
    }

    /** Listen to the phone's angle only while a hand-back is pending and the player is in front. */
    private void updateOrientationHandBackListener() {
        boolean listen = mOrientationHandBack.isArmed() && mIsResumed && !mIsInPip;
        if (listen) {
            if (mOrientationListener == null) {
                mOrientationListener = new android.view.OrientationEventListener(this) {
                    @Override
                    public void onOrientationChanged(int degrees) {
                        onPhoneOrientation(degrees);
                    }
                };
            }
            if (mOrientationListener.canDetectOrientation()) {
                mOrientationListener.enable();
            }
        } else {
            Utils.removeCallbacks(mOrientationSettleCheck);
            mOrientationHandBack.pause(); // a pending target survives PiP/background, the hold not
            if (mOrientationListener != null) {
                mOrientationListener.disable();
            }
        }
    }

    private void onPhoneOrientation(int degrees) {
        mLastPhoneDegrees = degrees;
        long now = android.os.SystemClock.uptimeMillis();
        if (!mOrientationHandBack.onOrientation(degrees, now)) {
            long remaining = mOrientationHandBack.remainingMs(now);
            if (remaining >= 0) {
                Utils.postDelayed(mOrientationSettleCheck, remaining + 1); // re-posts, one pending
            } else {
                Utils.removeCallbacks(mOrientationSettleCheck);
            }
            return;
        }
        Utils.removeCallbacks(mOrientationSettleCheck);
        mOrientationHandBack.disarm();
        updateOrientationHandBackListener();

        // Only our own force goes back (a PiP stint may have replaced it meanwhile), and only
        // while auto-rotate is still on - otherwise freeing it would snap the player to the
        // phone's locked rotation.
        int requested = getRequestedOrientation();
        boolean ours = requested == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                || requested == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        if (ours && !mIsInPip && isAutoRotateOn()) {
            setRequestedOrientation(FREE_ORIENTATION);
        }
        if (BuildConfig.DEBUG) {
            android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                    "orientation hand-back degrees=" + degrees + " requested=" + requested
                            + " freed=" + (getRequestedOrientation() == FREE_ORIENTATION));
        }
    }

    private boolean isAutoRotateOn() {
        return android.provider.Settings.System.getInt(getContentResolver(),
                android.provider.Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
    }

    /**
     * Open one of the player option sheets by dispatching its {@code R.id.action_*} through the
     * presenter, which fans it out to the reused SmartTube controllers; the matching controller
     * builds an {@code AppDialog} option list and shows it via {@link MobileAppDialogActivity}.
     *
     * <ul>
     *   <li>Quality → {@code R.id.lb_control_high_quality} (onButtonClicked): HQDialogController's
     *       playback-settings sheet (video formats/resolutions, audio formats/language, presets, ...).</li>
     *   <li>Speed → {@code R.id.action_video_speed} (onButtonLongClicked): the speed list
     *       (0.25x..2x+). Same reasoning - the plain click can just toggle the remembered speed.</li>
     * </ul>
     */
    void openPlayerOption(int actionId, boolean asLongClick) {
        if (mPresenter == null) {
            return;
        }

        cancelAutoHide();

        int state = getButtonState(actionId);
        if (state == BUTTON_DISABLED) {
            state = BUTTON_OFF;
        }

        if (asLongClick) {
            mPresenter.onButtonLongClicked(actionId, state);
        } else {
            mPresenter.onButtonClicked(actionId, state);
        }
    }

    // ---------------------------------------------------------------------------------
    // Option sheets: PlayerSheets shows and builds them, PlayerGearMenu is the gear's.
    // ---------------------------------------------------------------------------------

    LinearLayout createSheetContent() {
        return mSheets.createSheetContent();
    }

    static View sheetRoot(LinearLayout content) {
        return PlayerSheets.sheetRoot(content);
    }

    private void dismissPlayerSheets() {
        mSheets.dismissPlayerSheets();
        mWatchActions.dismissBellSheet();
    }

    /** Every in-player sheet must open through here (see {@link PlayerSheets#showPlayerSheet}). */
    void showPlayerSheet(BottomSheetDialog dialog) {
        mSheets.showPlayerSheet(dialog);
    }

    void addMenuRow(LinearLayout container, BottomSheetDialog sheet, int iconRes,
                    int labelRes, String trailing, boolean chevron, Runnable action) {
        mSheets.addMenuRow(container, sheet, iconRes, labelRes, trailing, chevron, action);
    }

    int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void updateFullscreenIcon(int orientation) {
        if (mFullscreenButton == null) {
            return;
        }

        mFullscreenButton.setImageResource(orientation == Configuration.ORIENTATION_LANDSCAPE
                ? R.drawable.ic_player_fullscreen_exit
                : R.drawable.ic_player_fullscreen);
    }

    private static final int GLYPH_NONE = 0;
    private static final int GLYPH_PLAY = 1;
    private static final int GLYPH_PAUSE = 2;
    private static final int GLYPH_REPLAY = 3;
    /** What the center button shows; the progress tick re-asks every few hundred ms. */
    private int mPlayPauseGlyph = GLYPH_NONE;

    /**
     * The center button's glyph. NEWTUBE(motion): play and pause MORPH into each other, like
     * YouTube's, when the change happens in front of the viewer (the controls are up); otherwise,
     * and for replay, the glyph is simply set.
     */
    private void updatePlayPauseIcon() {
        if (mPlayPauseButton == null) {
            return;
        }

        int glyph;
        if (mIsEnded) {
            glyph = GLYPH_REPLAY;
        } else if (mExoPlayerController != null && mExoPlayerController.getPlayWhenReady()) {
            glyph = GLYPH_PAUSE;
        } else {
            glyph = GLYPH_PLAY;
        }
        if (glyph == mPlayPauseGlyph) {
            return;
        }

        boolean morph = mControlsVisible && mControlsRoot != null && mControlsRoot.getAlpha() > 0f
                && (mPlayPauseGlyph == GLYPH_PLAY && glyph == GLYPH_PAUSE
                        || mPlayPauseGlyph == GLYPH_PAUSE && glyph == GLYPH_PLAY);
        mPlayPauseGlyph = glyph;
        Drawable morphing = morph ? ContextCompat.getDrawable(this, glyph == GLYPH_PAUSE
                ? R.drawable.avd_player_play_to_pause : R.drawable.avd_player_pause_to_play) : null;
        if (morphing instanceof android.graphics.drawable.Animatable) {
            mPlayPauseButton.setImageDrawable(morphing);
            ((android.graphics.drawable.Animatable) morphing).start();
        } else {
            mPlayPauseButton.setImageResource(glyph == GLYPH_REPLAY ? R.drawable.ic_player_replay
                    : glyph == GLYPH_PAUSE ? R.drawable.ic_player_pause : R.drawable.ic_player_play);
        }
        mPlayPauseButton.setContentDescription(getString(glyph == GLYPH_REPLAY ? R.string.mobile_player_replay
                : glyph == GLYPH_PAUSE ? R.string.mobile_player_pause : R.string.mobile_player_play));
    }

    /**
     * The controls' progress loop while they are up; while they are hidden, the seek bar's line
     * loop when the bar shows one (portrait), else nothing.
     */
    private void startProgressUpdates() {
        stopProgressUpdates();
        if (mIsStopped) {
            return;
        }
        if (mControlsVisible) {
            Utils.postDelayed(mProgressUpdateRunnable, 0);
        } else if (mTimeBar != null && mTimeBar.isLineShownWhenHidden()) {
            Utils.postDelayed(mLineUpdateRunnable, 0);
        }
    }

    private void stopProgressUpdates() {
        Utils.removeCallbacks(mProgressUpdateRunnable);
        Utils.removeCallbacks(mLineUpdateRunnable);
    }

    /**
     * NEWTUBE(seek bar): how long until the bar's dot moves a pixel (the bar's own estimate, faster
     * at a raised speed), within [{@code minMs}, {@code maxMs}].
     */
    private long barUpdateDelayMs(long minMs, long maxMs) {
        long delay = mTimeBar != null ? mTimeBar.getPreferredUpdateDelay() : maxMs;
        float speed = mPlayer != null ? mPlayer.getPlaybackParameters().speed : 1f;
        if (speed > 0f && delay != Long.MAX_VALUE) {
            delay = (long) (delay / speed);
        }
        return Math.max(minMs, Math.min(maxMs, delay));
    }

    /**
     * Controls hidden, portrait: the seek bar's line along the video's bottom edge. Pixel-paced
     * while playing (a short video's line glides instead of stepping), once a second otherwise.
     */
    private void onLineTick() {
        if (mIsStopped || mControlsVisible || mPlayer == null || mExoPlayerController == null
                || !mTimeBar.isLineShownWhenHidden()) {
            return;
        }
        long duration = getDurationMs();
        mTimeBar.setDuration(Math.max(duration, 0));
        mTimeBar.setPosition(Math.max(mExoPlayerController.getPositionMs(), 0));
        Utils.postDelayed(mLineUpdateRunnable, isPlaying() ? barUpdateDelayMs(100, 1_000) : 1_000);
    }

    private static void setTextIfChanged(@Nullable TextView view, CharSequence text) {
        if (view != null && !TextUtils.equals(view.getText(), text)) {
            view.setText(text);
        }
    }

    private void onProgressTick() {
        if (mIsStopped || !mControlsVisible || mPlayer == null || mExoPlayerController == null) {
            return;
        }

        if (!mScrubbing) {
            long position = mExoPlayerController.getPositionMs();
            long duration = getDurationMs();
            long buffered = mPlayer.getBufferedPosition();

            if (duration < 0) {
                duration = 0;
            }
            if (position < 0) {
                position = 0;
            }

            mTimeBar.setDuration(duration);
            mTimeBar.setPosition(position);
            mTimeBar.setBufferedPosition(buffered);
            setTextIfChanged(mPositionView, formatTime(position));
            setTextIfChanged(mDurationView, getString(R.string.mobile_player_duration, formatTime(duration)));
            updateLiveChip(position, duration);
            mChapters.updateChapterButton(position);
        }

        updatePlayPauseIcon();

        // Pixel-paced like the line: the bar now spans the whole width, and a short video's dot
        // stepped visibly at a fixed 500 ms.
        Utils.postDelayed(mProgressUpdateRunnable,
                isPlaying() ? barUpdateDelayMs(100, PROGRESS_UPDATE_MS) : PROGRESS_UPDATE_MS);
    }

    /**
     * Live streams: a red LIVE chip when watching at the edge, dimmed while rewound into the DVR
     * window (the seekbar stays scrubbable); tapping it jumps back to the edge. Non-live keeps
     * the plain position/duration pair.
     */
    private void updateLiveChip(long positionMs, long durationMs) {
        if (mLiveChip == null) {
            return;
        }

        boolean isLive = getVideo() != null && getVideo().isLive;
        mLiveChip.setVisibility(isLive ? View.VISIBLE : View.GONE);
        updateSeekBarLine();

        if (isLive) {
            boolean atEdge = durationMs - positionMs <= LIVE_EDGE_THRESHOLD_MS;
            mLiveChip.setAlpha(atEdge ? 1f : 0.55f);
        }
    }

    private void jumpToLiveEdge() {
        long durationMs = getDurationMs();

        if (mExoPlayerController == null || durationMs <= 0) {
            return;
        }

        mExoPlayerController.setPositionMs(Math.max(0, durationMs - LIVE_EDGE_OFFSET_MS));

        if (mPlayer != null) {
            mPlayer.setPlayWhenReady(true);
        }
    }

    String formatTime(long timeMs) {
        if (timeMs < 0) {
            timeMs = 0;
        }
        return PlayerTimeBar.formatTime(mFormatBuilder, mFormatter, timeMs);
    }

    private final Player.Listener mUiPlayerListener = new Player.Listener() {
        @Override
        public void onVideoSizeChanged(VideoSize videoSize) {
            // NEWTUBE(issue #9): the fullscreen controls follow this video's shape (controlsStrip).
            // An unknown size keeps the last one, as the content frame does (DoubleTapPlayerViewImpl).
            if (videoSize.width > 0 && videoSize.height > 0) {
                mVideoAspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height;
                applyControlsInsets();
            }
        }

        @Override
        public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
            // The old 2-arg onPlayerStateChanged callback split in two in media3; both re-enter
            // the same state handler so the icon/PiP/screen-on logic sees every combination.
            if (mPlayer != null) {
                handleUiStateChange(playWhenReady, mPlayer.getPlaybackState());
            }
        }

        @Override
        public void onPlaybackStateChanged(int playbackState) {
            handleUiStateChange(mPlayer != null && mPlayer.getPlayWhenReady(), playbackState);
        }

        private void handleUiStateChange(boolean playWhenReady, int playbackState) {
            switch (playbackState) {
                case Player.STATE_BUFFERING:
                    showProgressBar(true);
                    break;
                case Player.STATE_READY:
                    showProgressBar(false);
                    mIsEnded = false;
                    // CASTING: the TV owns playback while a session is active - the local engine
                    // may load/buffer (so disconnect can resume instantly) but must never audibly
                    // play. Re-pause the moment any (re)load reaches READY.
                    if (mCastSessionManager != null && mCastSessionManager.isConnected()
                            && mPlayer != null && mPlayer.getPlayWhenReady()) {
                        mPlayer.setPlayWhenReady(false);
                    }
                    // A stream reached READY = the one-time session setup is complete (whether the
                    // background warmup or this very load did the work). Persists; kills the
                    // first-run hint for good.
                    SessionWarmup.markWarm(MobilePlaybackActivity.this);
                    // LOADING STILL: the NEW stream is ready. NEWTUBE(still-lift): when this open's
                    // first frame is already on the texture, lift now; otherwise the very next
                    // rendered frame is the new video, so let onSurfaceTextureUpdated lift it then.
                    if (mStillAwaitReady) {
                        mStillAwaitReady = false;
                        if (canLiftStillAtReady()) {
                            mStillAwaitFrame = false;
                            liftLoadingStill("ready");
                        } else {
                            mStillAwaitFrame = true;
                        }
                    }
                    // READY can precede the first rendered frame. Only an audio-only stream has
                    // no video frame to wait for; visible video releases its header when the new
                    // stream's texture frame lifts the loading still.
                    if (mBackgroundAudioMode || (mPlayer != null
                            && !mPlayer.getCurrentTracks().isTypeSelected(
                                    androidx.media3.common.C.TRACK_TYPE_VIDEO))) {
                        releaseWatchMetadata();
                    }
                    break;
                case Player.STATE_ENDED:
                    showProgressBar(false);
                    mIsEnded = true;
                    // Surface the replay affordance - but NOT while in PiP: full-size controls would
                    // appear inside the tiny PiP window and onAutoHideTick would keep re-arming them
                    // (mIsEnded stays true), so they'd never hide. In PiP the RemoteAction handles it.
                    if (!mIsInPip) {
                        showControlsInternal(true);
                    }
                    break;
                default:
                    break;
            }
            updatePlayPauseIcon();
            // Keep the PiP play/pause action icon in sync with the real playback state.
            updatePipActions();

            // SCREEN-ON: hold the screen awake while actively playing/buffering (like the YouTube
            // app); paused or ended releases it so the system's own display timeout applies. This
            // replaces the TV ScreensaverManager dim, which is disabled on mobile.
            applyKeepScreenOn(playWhenReady
                    && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING));
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            releaseWatchMetadata();
            // Never leave the loading still covering an error state.
            mStillAwaitReady = false;
            mStillAwaitFrame = false;
            hideVideoStill();
        }

        @Override
        public void onRenderedFirstFrame() {
            // NEWTUBE(still-lift): the controller's AnalyticsListener saw this event first, so
            // OpenFirstFrame already knows whether it was this open's; the texture may have it.
            maybeLiftStillAtFrame();
            onVideoShapeKnown();
        }
    };

    // ---------------------------------------------------------------------------------
    // Persistent video surface + loading still
    //
    // The video decodes into ONE SurfaceTexture for the whole life of this activity. PlayerView
    // no longer owns a surface (surface_type="none"): a code-managed TextureView lives inside its
    // content frame (so aspect-ratio/zoom still apply) and hands its very first SurfaceTexture to
    // the player as a Surface the player never lets go of. Every hand-off - minimize to the
    // Browse mini card, expand back, background/return - only RE-PARENTS that texture between
    // TextureViews. The codec's output surface never changes, so the decoder is never released
    // and re-initialized: no more "audio keeps playing while the frames are stuck" (a codec
    // re-init must decode from the previous keyframe back to the position, which takes seconds
    // on some devices). This is the same technique the YouTube app uses.
    //
    // The "loading still" ImageView covers the texture in the two moments a stale frame would
    // show: a NEW video opening on this reused activity (thumbnail until the new stream's first
    // frame - see maybeShowLoadingStill) and the mini-player hand-offs (a captured frame bridges
    // the couple of frames until the re-parented texture paints).
    // ---------------------------------------------------------------------------------

    private TextureView mVideoTexture;
    private SurfaceTexture mSessionTexture;
    private Surface mSessionSurface;
    private ImageView mVideoStill;
    /** Loading-still state: waiting for the NEW stream's STATE_READY... */
    private boolean mStillAwaitReady;
    /** ...then for the next actually-rendered frame; only then the still lifts. */
    private boolean mStillAwaitFrame;
    /** New selections reveal instantly once ready; mini-player handoffs retain their short fade. */
    private boolean mNewVideoStill;
    private String mStillVideoId;
    /** NEWTUBE(still-lift): elapsedRealtime of the last frame the video texture consumed. */
    private long mLastTextureFrameRealtimeMs;
    /** NEWTUBE(still-lift): elapsedRealtime at which the still last started waiting for READY. */
    private long mStillArmedRealtimeMs;

    /** The still waits for the NEW stream's READY (see canLiftStillAtReady). */
    private void armStillForReady() {
        mStillAwaitReady = true;
        mStillArmedRealtimeMs = android.os.SystemClock.elapsedRealtime();
    }

    /** Build the code-managed video texture + still inside the PlayerView's content frame. */
    private void setupVideoSurface() {
        ViewGroup contentFrame = mPlayerView.getContentFrame();

        mVideoTexture = new TextureView(this);
        // NEWTUBE(texture-opaque): a frame with alpha 0 (seen from the emulator's VP9 decoder
        // after a paused seek) punched through an OPAQUE TextureView and the translucent player
        // window, showing Home inside the video box. Blended, such a frame shows the black box.
        mVideoTexture.setOpaque(false);
        mVideoTexture.setSurfaceTextureListener(mVideoTextureListener);
        contentFrame.addView(mVideoTexture, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mVideoStill = new ImageView(this);
        mVideoStill.setScaleType(ImageView.ScaleType.FIT_XY);
        mVideoStill.setBackgroundColor(Color.BLACK);
        mVideoStill.setVisibility(View.GONE);
        contentFrame.addView(mVideoStill, 1, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private final TextureView.SurfaceTextureListener mVideoTextureListener = new TextureView.SurfaceTextureListener() {
        @Override
        public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
            if (mSessionTexture != null && !MiniPlayerBridge.isUsable(mSessionTexture)) {
                // #123: the session texture was released behind our back. Adopting it would throw
                // ("Cannot setSurfaceTexture to a released SurfaceTexture") and the codec's surface
                // is dead anyway: start a new session on this texture instead.
                logPip("surface-available session-released: new session texture");
                if (mSessionSurface != null) {
                    mSessionSurface.release();
                    mSessionSurface = null;
                }
                mSessionTexture = null;
            }
            if (mSessionTexture == null) {
                // Very first availability: adopt this texture for the whole session.
                mSessionTexture = texture;
                mSessionSurface = new Surface(texture);
                if (mPlayer != null) {
                    mPlayer.setVideoSurface(mSessionSurface);
                }
            } else if (texture != mSessionTexture) {
                // The view re-created its texture (re-attach after mini / return from background):
                // swap the session texture back in. The codec kept decoding into it all along, so
                // the live stream shows within a frame or two. The fresh texture is discarded.
                mVideoTexture.setSurfaceTexture(mSessionTexture);
                texture.release();
            }
            logPip("surface-available size=" + width + 'x' + height
                    + " adopted=" + (texture == mSessionTexture ? "y" : "n"));
        }

        @Override
        public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {
        }

        @Override
        public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
            // NEVER let a view release the session texture - that would detach the codec's
            // surface and force the re-init this whole design exists to avoid. Disposable
            // (never-adopted) textures may be released normally.
            boolean release = texture != mSessionTexture;
            logPip("surface-destroyed release=" + (release ? "y" : "n"));
            return release;
        }

        @Override
        public void onSurfaceTextureUpdated(SurfaceTexture texture) {
            mLastTextureFrameRealtimeMs = android.os.SystemClock.elapsedRealtime();
            // NEWTUBE(still-lift): this open's first frame reached the texture before READY.
            if (maybeLiftStillAtFrame()) {
                return;
            }
            // A real frame just rendered behind the still: lift it.
            if (mStillAwaitFrame && !mStillAwaitReady) {
                mStillAwaitFrame = false;
                liftLoadingStill("texture");
            }
        }
    };

    private void liftLoadingStill(String lift) {
        hideVideoStill(mNewVideoStill, lift);
        // The persistent Surface can deliver the previous video's queued renderer event
        // after a new selection. Reuse the still's new-stream READY + texture-frame gate
        // instead of letting an unconditional onRenderedFirstFrame release its metadata.
        releaseWatchMetadata();
    }

    /**
     * NEWTUBE(still-lift): at the new stream's READY, is its first frame already on screen behind
     * the still? The still used to wait for the NEXT texture frame after READY - frame 2, released on
     * the audio clock - which hid a decoded picture for 128 / 148 ms (median / p90, READY to
     * picture-visible, n=67 Pixel 9 LTE opens, 2026-09-29); the first frame came before READY in
     * 67 of 67. All of this must hold, so a stale frame of the previous video on this reused
     * surface can never be revealed: the controller saw THIS open's first frame (its generation,
     * delivered after the open's fence through the playback thread - see OpenFirstFrame), rendered
     * after the still began waiting (so an old stream re-reaching READY before the new open resets
     * it never counts); the texture consumed a frame since that render time; and READY itself,
     * which media3 reports with a surface attached only after the new stream's first frame was
     * released. Otherwise, or with
     * debug.arc.still_lift=texture, the texture-frame path (onSurfaceTextureUpdated after READY)
     * stays in charge.
     */
    private boolean canLiftStillAtReady() {
        if (mExoPlayerController == null || mBackgroundAudioMode
                || !com.newtube.mobile.player.SwitchExperiments.stillLiftAtReady()) {
            return false;
        }
        return firstFrameOnTexture(mExoPlayerController.getOpenFirstFrameRealtimeMs(),
                mStillArmedRealtimeMs, mLastTextureFrameRealtimeMs);
    }

    /**
     * NEWTUBE(still-lift): lift a new selection's still at this open's first rendered frame, before
     * READY (SwitchExperiments.StillLift.FRAME, the default): the picture shows while the player
     * finishes buffering to READY (the analysis measured first frame -> picture visible at 67-74 ms
     * on the Pixel, 20-48 on the Mi 8, all of it this wait). The same per-open marker as the READY
     * path guards it: the controller saw THIS open's first frame (its fence and generation, see
     * OpenFirstFrame), rendered after the still began waiting, and the texture consumed a frame
     * since. Called from the first-frame event and from each texture update while the still waits
     * for READY; whichever comes second lifts it.
     */
    private boolean maybeLiftStillAtFrame() {
        // Cheap state first: the switch reads a property (once per process) only while a new
        // selection's still waits.
        if (!mStillAwaitReady || !mNewVideoStill || mExoPlayerController == null
                || !com.newtube.mobile.player.SwitchExperiments.stillLiftAtFrame()) {
            return false;
        }
        if (!canLiftStillAtFrame(true, true, mBackgroundAudioMode,
                mExoPlayerController.getOpenFirstFrameRealtimeMs(), mStillArmedRealtimeMs,
                mLastTextureFrameRealtimeMs)) {
            return false;
        }
        mStillAwaitReady = false;
        mStillAwaitFrame = false;
        liftLoadingStill("frame");
        return true;
    }

    /**
     * NEWTUBE(still-lift): the FRAME lift's rule. A new selection's still that waits for READY, not
     * in background audio, and this open's first frame on the texture (see firstFrameOnTexture).
     *
     * <p>Known limit, shared with the READY lift since v17 (a Codex sol review of v21): the texture
     * callback's time says the texture latched A buffer after this open's first frame was released,
     * not WHICH one, so a buffer the previous stream queued and the view had not drawn yet could
     * be shown for a frame. Reading the buffer's own timestamp does not work here:
     * onSurfaceTextureUpdated runs before the RenderThread latches the buffer, so
     * SurfaceTexture.getTimestamp() still reports the previous one (0 on a fresh texture: the
     * emulator's first open logged exactly that). A real check needs the renderer's per-frame
     * release times (a VideoFrameMetadataListener) counted against latches: a follow-up. The READY
     * lift waits 20-70 ms longer for the same predicate, which narrows that window without closing it.
     */
    static boolean canLiftStillAtFrame(boolean awaitingReady, boolean newVideoStill,
            boolean backgroundAudio, long firstFrameAtMs, long stillArmedAtMs, long lastTextureFrameAtMs) {
        return awaitingReady && newVideoStill && !backgroundAudio
                && firstFrameOnTexture(firstFrameAtMs, stillArmedAtMs, lastTextureFrameAtMs);
    }

    /**
     * @param firstFrameAtMs when this open's first frame was released (0 = not yet, or stale)
     * @param stillArmedAtMs when the still started waiting for the new stream's READY
     * @param lastTextureFrameAtMs when the texture last consumed a frame (all one clock)
     */
    static boolean firstFrameOnTexture(long firstFrameAtMs, long stillArmedAtMs,
            long lastTextureFrameAtMs) {
        return firstFrameAtMs > 0 && firstFrameAtMs >= stillArmedAtMs
                && lastTextureFrameAtMs >= firstFrameAtMs;
    }

    /** Session-long video texture, handed to the Browse mini card (see MiniPlayerBridge). */
    SurfaceTexture getSessionTexture() {
        return mSessionTexture;
    }

    /** Detach the TextureView so the session texture is free for another view's GL consumer. */
    private void detachVideoTexture() {
        if (mVideoTexture != null && mVideoTexture.getParent() instanceof ViewGroup) {
            // NOTE: do NOT "swap a throwaway texture in" here to force an eager GL release.
            // TextureView#setSurfaceTexture releases the texture it currently holds, so that
            // swap destroys the session texture and the adopting mini card crashes with
            // "Cannot setSurfaceTexture to a released SurfaceTexture". The known cosmetic
            // cost of plain removeView is that the outgoing HWUI layer can keep the texture
            // GL-bound for a beat (observed 1.5-3s on Pixel), during which the adopting card
            // renders mis-transformed and then snaps - an open issue needing a different fix.
            ((ViewGroup) mVideoTexture.getParent()).removeView(mVideoTexture);
        }
    }

    /** Re-parent the (still decoding) session texture back into this player's content frame. */
    private void reattachVideoTexture() {
        if (mVideoTexture != null && mVideoTexture.getParent() == null) {
            ViewGroup contentFrame = mPlayerView.getContentFrame();
            contentFrame.addView(mVideoTexture, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /**
     * Card-thumbnail geometry for the loading still: byte-for-byte the request
     * {@code VideoCardAdapter} already issued for the tapped card, so the still normally costs ZERO
     * network. It must stay in sync with that adapter's {@code thumbWidth()} - a different size,
     * transformation or decode format is a different Glide cache key and would re-fetch.
     */
    private int mStillW;
    private int mStillH;

    private void ensureStillSize() {
        if (mStillW == 0) {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            mStillW = Math.min(dm.widthPixels, dm.heightPixels);
            mStillH = mStillW * 9 / 16;
        }
    }

    /**
     * NEWTUBE(motion): the picture of the Up-next row that was just tapped, drawn at the tap (the
     * presenter clears the rows right after). The loading still starts from it instead of black:
     * the box went black for ~90 ms on every related tap while the cached thumbnail decoded.
     */
    @Nullable
    private Bitmap mTappedStill;
    @Nullable
    private String mTappedStillVideoId;

    void seedTappedStill(@Nullable Video video, @Nullable ImageView thumbnail) {
        mTappedStill = null;
        mTappedStillVideoId = null;
        if (video == null || video.videoId == null || thumbnail == null || thumbnail.getDrawable() == null
                || thumbnail.getWidth() <= 0 || thumbnail.getHeight() <= 0) {
            return;
        }
        try {
            Bitmap frame = Bitmap.createBitmap(thumbnail.getWidth(), thumbnail.getHeight(), Bitmap.Config.RGB_565);
            thumbnail.draw(new android.graphics.Canvas(frame));
            mTappedStill = frame;
            mTappedStillVideoId = video.videoId;
        } catch (RuntimeException | OutOfMemoryError ignored) {
            // no seed: the still starts black, as before
        }
    }

    /**
     * NEWTUBE(motion): what the loading still shows until the cached thumbnail lands - the tapped
     * row's picture, else a picture already covering the box (the open morph's card snapshot), else
     * nothing (black).
     */
    @Nullable
    private android.graphics.drawable.Drawable takeStillSeed(String videoId) {
        Bitmap tapped = mTappedStill;
        boolean match = tapped != null && videoId.equals(mTappedStillVideoId);
        mTappedStill = null;
        mTappedStillVideoId = null;
        if (match) {
            return new android.graphics.drawable.BitmapDrawable(getResources(), tapped);
        }
        if (mVideoStill.getVisibility() == View.VISIBLE && mVideoStill.getDrawable() != null
                && mVideoStill.getWidth() > 0 && mVideoStill.getHeight() > 0) {
            // A copy, never the drawable itself: when it came from Glide, replacing the request
            // below releases its bitmap for reuse (Codex review of this change).
            try {
                Bitmap copy = Bitmap.createBitmap(mVideoStill.getWidth(), mVideoStill.getHeight(),
                        Bitmap.Config.RGB_565);
                mVideoStill.draw(new android.graphics.Canvas(copy));
                return new android.graphics.drawable.BitmapDrawable(getResources(), copy);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                return null;
            }
        }
        return null;
    }

    /** New video on this reused view: thumbnail over the stale frame until the new first frame. */
    private void maybeShowLoadingStill(Video item) {
        if (item == null || item.videoId == null || mVideoStill == null
                || Helpers.equals(item.videoId, mStillVideoId)) {
            return;
        }
        mStillVideoId = item.videoId;
        mNewVideoStill = true;
        armStillForReady(); // the OLD stream is still READY; wait for the new one
        mStillAwaitFrame = false;
        android.graphics.drawable.Drawable seed = takeStillSeed(item.videoId);
        mVideoStill.animate().cancel();
        mVideoStill.setImageDrawable(seed); // the seed, or solid black, until the thumbnail lands
        mVideoStill.setAlpha(1f);
        mVideoStill.setVisibility(View.VISIBLE);

        // NEWTUBE(net): a video is opening - hold every OTHER image request on this page until its
        // first frame renders (see holdImageRequests).
        holdImageRequests();

        // NEWTUBE(net): the CARD thumbnail, not getBackgroundUrl(). That one is the maxres still
        // (108-180 KB) and was fetched fresh on every open, straight into the critical path next to
        // /player and the first media chunks - to fill a ~190dp box that cannot show the detail. The
        // card image is normally already in Glide's cache (the feed/related row that was tapped just
        // drew it), so this usually resolves without touching the network at all.
        // Loaded through the APPLICATION request manager on purpose: the activity-scoped one is what
        // holdImageRequests() pauses, and the still is the one image that must not be held back.
        // NEWTUBE(net): and it must cost ZERO bytes, from either entry point. Whichever row was
        // tapped already drew this video's thumbnail, but the feed draws a full-width rendition
        // while a related row now draws a narrow one - so asking for one fixed size would put a
        // fresh ~114 KB download in the critical path for half of all opens. Ask for the wide one
        // FROM CACHE ONLY and let the narrow one (also cached, by the related row) serve the miss.
        String thumb = ClickbaitRemover.updateThumbnail(item, MainUIData.instance(this).getThumbQuality());
        if (thumb != null && !isFinishing() && !isDestroyed()) {
            ensureStillSize();
            String narrow = ClickbaitRemover.fitThumbnail(thumb, getResources().getDimensionPixelSize(
                    R.dimen.mobile_watch_related_thumb_width));
            Glide.with(getApplicationContext())
                    .load(thumb)
                    .onlyRetrieveFromCache(true)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .format(DecodeFormat.PREFER_RGB_565)
                    .override(mStillW, mStillH)
                    .centerCrop()
                    .placeholder(seed) // Glide would otherwise clear the seed while it loads
                    .error(Glide.with(getApplicationContext())
                            .load(narrow)
                            .onlyRetrieveFromCache(true)
                            .diskCacheStrategy(DiskCacheStrategy.ALL)
                            .format(DecodeFormat.PREFER_RGB_565)
                            .override(mStillW, mStillH)
                            .centerCrop()
                            .placeholder(seed)
                            .error(seed))
                    .into(mVideoStill);
        }
    }

    // ---------------------------------------------------------------------------------
    // NEWTUBE(net): image requests yield to the opening video
    //
    // The watch page asks for 30-80 related thumbnails (1-2.5 MB) the moment suggestions land,
    // which is exactly when /player and the first media chunks need the link. Worse, the related
    // RecyclerView sits in a NestedScrollView with wrap_content + nestedScrollingEnabled=false, so
    // it is measured UNSPECIFIED, lays out every row at once and never recycles - RelatedVideoAdapter
    // .unbind() (and with it Glide's per-row cancellation) is dead code today.
    //
    // So the whole activity-scoped RequestManager is paused for the open and resumed when the
    // loading still lifts, i.e. at the first rendered frame of the new video. Nothing is cancelled -
    // Glide re-runs the pending requests on resume. Blank-forever is guarded three ways: the still
    // always converges on hideVideoStill() (STATE_READY or its next frame, or onPlayerError), a watchdog
    // releases the hold regardless, and Glide's own activity lifecycle resumes the manager on every
    // onStart.
    //
    // FOLLOW-UP: the real fix is to make the whole watch page ONE outer RecyclerView so the related
    // rows recycle and only visible thumbnails are ever requested. That is a layout refactor of
    // activity_mobile_playback.xml plus a multi-view-type adapter, deliberately not done here.
    // ---------------------------------------------------------------------------------

    /** Upper bound on the hold. Longer than a healthy open, shorter than a person's patience. */
    private static final long IMAGE_HOLD_TIMEOUT_MS = 6_000;
    private boolean mImageRequestsHeld;
    private final Runnable mReleaseImageRequests = () -> releaseImageRequests("timeout");

    private void holdImageRequests() {
        Utils.removeCallbacks(mReleaseImageRequests);
        Utils.postDelayed(mReleaseImageRequests, IMAGE_HOLD_TIMEOUT_MS);
        if (mImageRequestsHeld || isFinishing() || isDestroyed()) {
            return;
        }
        mImageRequestsHeld = true;
        Glide.with(this).pauseRequests();
        NetPath.log(NetPath.context() + " image-hold on mgr="
                + Integer.toHexString(System.identityHashCode(Glide.with(this))));
    }

    void releaseImageRequests(String why) {
        Utils.removeCallbacks(mReleaseImageRequests);
        if (!mImageRequestsHeld) {
            return;
        }
        mImageRequestsHeld = false;
        if (!isDestroyed()) {
            Glide.with(this).resumeRequests();
        }
        NetPath.log(NetPath.context() + " image-hold off why=" + why);
    }

    private void releaseImageRequests() {
        releaseImageRequests("unspecified");
    }

    /** Mini hand-off: show a captured frame while the re-parented texture paints (1-2 frames). */
    private void showHandoffStill(Bitmap frame) {
        if (mVideoStill == null || frame == null) {
            return;
        }
        mStillAwaitReady = false;
        mStillAwaitFrame = true;
        mVideoStill.animate().cancel();
        mVideoStill.setImageBitmap(frame);
        mVideoStill.setAlpha(1f);
        mVideoStill.setVisibility(View.VISIBLE);
    }

    private void hideVideoStill() {
        hideVideoStill(false, "texture");
    }

    /** @param lift {@code frame}, {@code ready} or {@code texture}: which still-lift path revealed the new video. */
    private void hideVideoStill(boolean revealNewVideo, String lift) {
        mNewVideoStill = false;
        if (revealNewVideo) {
            boolean hidden = fadeOutLoadingStill(mVideoStill);
            if (hidden && mVideoArea != null && mVideoArea.isShown()) {
                // UI visibility milestone after a texture update of this open's frames, not a
                // compositor-present timestamp. There is no remaining still-fade interval after
                // this event. lift=frame: at this open's first frame, before READY; lift=ready: at
                // READY, that update came before it (NEWTUBE(still-lift)); lift=texture: it is the
                // first one after READY.
                NetPath.log(NetPath.context() + " picture-visible +" + NetPath.elapsedMs()
                        + " state=ready-texture-overlay-gone lift=" + lift);
            }
            releaseImageRequests("picture-visible");
            return;
        }
        // The still lifting IS the first-frame milestone, so it is also where the page's other
        // images get the link back. Before the visibility guard: every path that gives up on the
        // still (player error, a hand-off that never showed one) must release the hold too.
        releaseImageRequests("still-lifted");

        if (mVideoStill == null || mVideoStill.getVisibility() != View.VISIBLE) {
            return;
        }
        mVideoStill.animate().alpha(0f).setDuration(120).withEndAction(() -> {
            mVideoStill.setVisibility(View.GONE);
            mVideoStill.setAlpha(1f);
            mVideoStill.setImageDrawable(null);
        }).start();
    }

    /**
     * NEWTUBE(motion): how long the new video's first frame takes to come through the thumbnail. It
     * was a cut (a different picture swapped in one frame); the frame is already decoded and on the
     * texture behind the still, so the fade delays nothing, and the curve shows most of the picture
     * within the first frames. Kept short on purpose: Codex's review of the plan warned that a long
     * fade reads as a slower start.
     */
    static final long STILL_REVEAL_MS = 100;

    /** As {@link #hideLoadingStillImmediately}, fading the still off over {@link #STILL_REVEAL_MS}. */
    static boolean fadeOutLoadingStill(@Nullable ImageView still) {
        if (still == null || still.getVisibility() != View.VISIBLE) {
            return false;
        }
        still.animate().cancel();
        still.animate().alpha(0f).setDuration(STILL_REVEAL_MS).setInterpolator(Motion.STANDARD)
                .withEndAction(() -> {
                    still.setVisibility(View.GONE);
                    still.setAlpha(1f);
                    still.setImageDrawable(null);
                    // picture-visible marks the fade's START (the picture begins to show and is
                    // mostly through within ~40 ms); this marks the overlay fully gone.
                    NetPath.log(NetPath.context() + " picture-revealed +" + NetPath.elapsedMs());
                }).start();
        return true;
    }

    /**
     * Only called for a new stream after the caller observed READY and a texture frame of it: the
     * next one after READY, or one since this open's first frame (canLiftStillAtReady).
     */
    static boolean hideLoadingStillImmediately(@Nullable ImageView still) {
        if (still == null || still.getVisibility() != View.VISIBLE) {
            return false;
        }
        still.animate().cancel();
        still.setVisibility(View.GONE);
        still.setAlpha(1f);
        still.setImageDrawable(null);
        return true;
    }

    private void releaseSessionTexture() {
        if (mSessionSurface != null) {
            mSessionSurface.release();
            mSessionSurface = null;
        }
        if (mSessionTexture != null) {
            // If the texture is still displayed by the Browse card (we died while minimized) the
            // card's own detach releases it again - a double release is tolerated natively.
            try {
                mSessionTexture.release();
            } catch (RuntimeException ignored) {
            }
            mSessionTexture = null;
        }
    }

    // ---------------------------------------------------------------------------------
    // Swipe-down-to-dismiss (PlayerSwipes.SWIPE_MINIMIZE)
    // ---------------------------------------------------------------------------------

    /**
     * Swipe-down morph, YouTube-style: the video itself shrinks toward the exact spot where
     * Browse's floating mini-player card sits while the watch content fades away. The player
     * window is translucent, so every pixel uncovered by that movement reveals the already-live
     * screen underneath throughout the drag; there is no intermediate black window or route fade.
     * Geometry note: both activities fit system windows, so their coordinates line up and a 16:9
     * video scaled to the card's width lands exactly on the 16:9 card.
     */
    private float mMorphScaleX = 1f;
    private float mMorphScaleY = 1f;
    private float mMorphTx;
    private float mMorphTy;
    float mMorphFraction;
    ValueAnimator mMorphAnimator;
    /**
     * NEWTUBE(no-host-minimize): this drag has nothing of ours underneath - a cold share link
     * opened the player as the task root, so no Home/Search/Channel exists yet. Fading the backdrop
     * (below) then revealed the LAUNCHER through this translucent window, with the shrinking video
     * floating over it like a system PiP window until Home was created after the release (~0.7 s
     * on a Pixel 9). Such a drag keeps the dark backdrop: the video settles onto the mini-card spot
     * over it, and Home - created on the release, as before - fades in on top (minimizeByDrag).
     * Launching Home at the release instead was tried and rejected: its creation runs on this main
     * thread and froze the settle half-way. Decided once per drag.
     */
    /** NEWTUBE(motion): when a tap on the video last revealed the controls (0 = it hid them). */
    private long mInstantRevealAt;
    /** NEWTUBE(motion): finger travel for the whole drag (dragTravelFor); set when a drag begins. */
    private float mDragTravelPx = 1f;
    /**
     * NEWTUBE(haptics): the minimize drag sticks, then lets go with a click, like a notification on
     * the Pixel (MagneticDrag): letting go past that click minimizes, before it springs back. The
     * morph used to follow the finger from the first pixel and minimize past 30% of its travel
     * (~185 dp on a Pixel 9); it now commits at the click, 72 dp.
     */
    @Nullable
    private MagneticDrag mMinimizeMagnet;
    /** NEWTUBE(haptics): a minimize drag is under the finger (from its first move to its release). */
    private boolean mMagnetDragging;
    /** NEWTUBE(haptics): a flick this fast (dp/s) minimizes even before the drag lets go. */
    private static final float MINIMIZE_FLICK_DP = 800f;
    /**
     * NEWTUBE(haptics): the video follows 75% of the finger until the click - lighter than the
     * notification's half (owner, on the Pixel: at half it trailed the finger).
     */
    static final float MINIMIZE_PULL = 0.75f;
    private static final long SETTLE_MIN_MS = 90;
    private static final long SETTLE_MAX_MS = 280;
    /**
     * NEWTUBE(haptics): the spring a released minimize drag lands on the card with (Motion.Spring):
     * it settles ~10 px past the card before coming to rest - the small landing of the Pixel's
     * recents flick.
     */
    private static final float SETTLE_LAND_STIFFNESS = 800f;
    private static final float SETTLE_LAND_DAMPING = 0.85f;
    private boolean mMorphOverOwnBackdrop;
    /** NEWTUBE(motion): an open/expand morph is posted but has not placed its first frame yet. */
    private boolean mMorphStartPending;
    private static final int MINI_CARD_WIDTH_DP = 180;
    /** NEWTUBE(motion): see the mini expansion in onResume. */
    private static final long HOST_CARD_FOLD_WAIT_MS = 50;
    private static final int MINI_CARD_HEIGHT_DP = 102;
    /**
     * NEWTUBE(motion): the corner radius and elevation the video box morphs to - the mini card's
     * (mobile_mini_player_overlay.xml) and a feed card thumbnail's. The box used to stay square with
     * a 12dp shadow and swap in one frame for the rounded card on landing (and start square over a
     * rounded thumbnail on open).
     */
    private static final float MORPH_CORNER_DP = 12f;
    private static final float MORPH_ELEVATION_DP = 8f;
    /** Corner radius of the video box in its OWN coordinates: the morph scales it with the box. */
    private float mMorphCornerLocalPx;
    @Nullable
    private android.view.ViewOutlineProvider mVideoAreaOutline;
    private final android.view.ViewOutlineProvider mMorphOutline = new android.view.ViewOutlineProvider() {
        @Override
        public void getOutline(View view, android.graphics.Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), mMorphCornerLocalPx);
        }
    };

    /** Compute the video transform (pivot 0,0) that maps the video area onto the mini card. */
    private void computeMorphTarget() {
        float density = getResources().getDisplayMetrics().density;
        float cardW = MINI_CARD_WIDTH_DP * density;
        float margin = 12 * density;
        // Card bottom offset comes from the DESTINATION host: Browse's card floats above its
        // 56dp bottom-nav row, Search/Channel overlay cards sit flush at the content bottom.
        // Both containers already exclude the gesture inset in portrait, so no inset term here.
        MiniPlayerBridge.MiniHost host = MiniPlayerBridge.getMiniHost();
        float bottomNav = host != null ? host.getMiniCardBottomOffsetPx() : 56 * density;

        Rect video = new Rect();
        video.set(0, 0, mVideoArea.getWidth(), mVideoArea.getHeight());
        mContainer.offsetDescendantRectToMyCoords(mVideoArea, video);

        float scale = video.width() > 0 ? cardW / video.width() : 0.44f;
        float cardH = video.height() * scale; // 16:9 video -> ~the card's 102dp
        float targetX = mContainer.getWidth() - margin - cardW;
        float targetY = mContainer.getHeight() - bottomNav - margin - cardH;

        mMorphScaleX = scale;
        mMorphScaleY = scale;
        // mVideoArea's translation is expressed in its parent's (unscaled) coordinates. With a
        // top-left pivot its rendered origin is layoutOrigin + translation, independent of scale.
        mMorphTx = targetX - video.left;
        mMorphTy = targetY - video.top;
    }

    /** Map the watch-page video box onto an arbitrary tapped thumbnail in screen coordinates. */
    private void computeMorphTarget(Rect sourceBounds) {
        Rect video = new Rect(0, 0, mVideoArea.getWidth(), mVideoArea.getHeight());
        mContainer.offsetDescendantRectToMyCoords(mVideoArea, video);

        int[] containerLocation = new int[2];
        mContainer.getLocationOnScreen(containerLocation);
        float sourceLeft = sourceBounds.left - containerLocation[0];
        float sourceTop = sourceBounds.top - containerLocation[1];

        mMorphScaleX = video.width() > 0
                ? (float) sourceBounds.width() / video.width() : 1f;
        mMorphScaleY = video.height() > 0
                ? (float) sourceBounds.height() / video.height() : mMorphScaleX;
        mMorphTx = sourceLeft - video.left;
        mMorphTy = sourceTop - video.top;
    }

    /** Start with the player hidden, reveal it exactly over the tapped card, then expand. */
    private void startOpenMorph(Rect sourceBounds, long durationMs) {
        if (mContainer == null || mVideoArea == null) {
            return;
        }
        overridePendingTransition(0, 0);
        mContainer.setVisibility(View.INVISIBLE);
        mMorphStartPending = true;
        mContainer.post(() -> {
            mMorphStartPending = false;
            if (isFinishing() || isDestroyed()) {
                return;
            }
            computeMorphTarget(sourceBounds);
            applyMorph(1f);
            mContainer.setVisibility(View.VISIBLE);
            mContainer.postOnAnimation(() -> animateMorph(0f, durationMs, Motion.EMPHASIZED, () -> {
                resetMorph();
                // The launch thumbnail may now yield to the next actual frame. If a new stream is
                // still loading, mStillAwaitReady keeps it up until STATE_READY first.
                if (mVideoStill != null && mVideoStill.getVisibility() == View.VISIBLE) {
                    mStillAwaitFrame = true;
                }
            }));
        });
    }

    /** Apply the morph at fraction f (0 = fullscreen player, 1 = sitting on the mini card). */
    private void applyMorph(float f) {
        mMorphFraction = f;
        mVideoArea.setPivotX(0f);
        mVideoArea.setPivotY(0f);
        float sx = 1f + (mMorphScaleX - 1f) * f;
        float sy = 1f + (mMorphScaleY - 1f) * f;
        mVideoArea.setScaleX(sx);
        mVideoArea.setScaleY(sy);
        mVideoArea.setTranslationX(mMorphTx * f);
        mVideoArea.setTranslationY(mMorphTy * f);
        // The content column is the next LinearLayout child and would otherwise be drawn over the
        // moving video. Any positive Z keeps the live TextureView visually on top during the morph.
        float density = getResources().getDisplayMetrics().density;
        mVideoArea.setTranslationZ(f > 0f ? MORPH_ELEVATION_DP * density : 0f);
        // NEWTUBE(haptics): the settle spring lands a few px past the card (f a little over 1):
        // the box moves and shrinks on with it, but corners and fades stop at their card values.
        float settled = Math.min(1f, f);
        applyMorphCorners(settled, Math.min(sx, sy), density);

        // Remove labels/cards early so they do not ghost over Browse, then fade the solid watch
        // background more slowly. This reads as a black sheet becoming transparent while the live
        // video remains fully opaque above it.
        float contentAlpha = Math.max(0f, 1f - f * 5f);
        if (mWatchContent != null) {
            mWatchContent.setAlpha(contentAlpha);
        }
        float backdrop = morphBackdropAlpha(settled, mMorphOverOwnBackdrop); // NEWTUBE(no-host-minimize)
        if (mWatchScroll != null && mWatchScroll.getBackground() != null) {
            int backdropAlpha = Math.round(255f * backdrop);
            mWatchScroll.getBackground().mutate().setAlpha(backdropAlpha);
        }
        setWindowBackdropAlpha(backdrop);
        if (mControlsRoot != null && mControlsRoot.getVisibility() == View.VISIBLE) {
            mControlsRoot.setAlpha(contentAlpha);
        }
        if (mTimeBar != null) {
            mTimeBar.setAlpha(contentAlpha); // outside the controls since NEWTUBE(seek bar): fade it too
        }
        if (mCommentsPanel != null) {
            mCommentsPanel.setMorphAlpha(contentAlpha);
        }
    }

    /**
     * NEWTUBE(no-host-minimize): backdrop opacity at morph fraction {@code f}. It fades with the
     * morph to uncover the live screen beneath, except when there is none of ours beneath (see
     * {@link #mMorphOverOwnBackdrop}) - then it stays opaque rather than uncover the launcher.
     */
    static float morphBackdropAlpha(float f, boolean overOwnBackdrop) {
        return overOwnBackdrop ? 1f : 1f - f;
    }

    /**
     * Fade the edge-to-edge window backdrop with the view morph. On current Android versions the
     * decor drawable also paints the manually inset status/navigation-bar bands, so leaving it
     * opaque would hide the Activity below even after all watch-page children became transparent.
     */
    private void setWindowBackdropAlpha(float alpha) {
        Drawable backdrop = getWindow().getDecorView().getBackground();
        if (backdrop != null) {
            int drawableAlpha = Math.round(255f * Math.max(0f, Math.min(1f, alpha)));
            backdrop.mutate().setAlpha(drawableAlpha);
        }
    }

    /**
     * NEWTUBE(motion): round the video box as it shrinks toward a card - 12dp ON SCREEN at the card
     * end, square at full size. The outline lives in the box's own coordinates and the morph scales
     * it, so the local radius is divided by the scale. The clip covers the texture, the still and the
     * letterbox alike, and the elevation shadow follows it.
     */
    private void applyMorphCorners(float f, float scale, float density) {
        if (f <= 0f) {
            restoreVideoAreaOutline();
            return;
        }
        mMorphCornerLocalPx = scale > 0f ? MORPH_CORNER_DP * density * f / scale : 0f;
        if (mVideoArea.getOutlineProvider() != mMorphOutline) {
            mVideoAreaOutline = mVideoArea.getOutlineProvider();
            mVideoArea.setOutlineProvider(mMorphOutline);
            mVideoArea.setClipToOutline(true);
        }
        mVideoArea.invalidateOutline();
    }

    private void restoreVideoAreaOutline() {
        if (mVideoArea.getOutlineProvider() == mMorphOutline) {
            mVideoArea.setClipToOutline(false);
            mVideoArea.setOutlineProvider(mVideoAreaOutline != null
                    ? mVideoAreaOutline : android.view.ViewOutlineProvider.BACKGROUND);
            mVideoAreaOutline = null;
        }
        mMorphCornerLocalPx = 0f;
    }

    private void resetMorph() {
        if (mMorphAnimator != null) {
            mMorphAnimator.cancel();
            mMorphAnimator = null;
        }
        // NEWTUBE(haptics): a drag cut short without its release (onStop mid-drag) must not keep
        // its gap spring moving the box, nor leave the next drag thinking it already began.
        endMagnetDrag();
        // Drag cancelled (or undone by the in-PiP guard): this window owns the video again, so
        // re-arm the standing auto-enter flag the drag turned off.
        if (mDismissDragActive) {
            mDismissDragActive = false;
            updatePipActions();
        }
        mMorphFraction = 0f;
        mMorphOverOwnBackdrop = false;
        mVideoArea.setScaleX(1f);
        mVideoArea.setScaleY(1f);
        mVideoArea.setTranslationX(0f);
        mVideoArea.setTranslationY(0f);
        mVideoArea.setTranslationZ(0f);
        restoreVideoAreaOutline();
        if (mWatchContent != null) {
            mWatchContent.setAlpha(1f);
        }
        if (mWatchScroll != null && mWatchScroll.getBackground() != null) {
            mWatchScroll.getBackground().mutate().setAlpha(255);
        }
        setWindowBackdropAlpha(1f);
        if (mControlsRoot != null) {
            mControlsRoot.setAlpha(mControlsVisible ? 1f : 0f);
        }
        if (mTimeBar != null) {
            mTimeBar.setAlpha(1f);
        }
        if (mCommentsPanel != null) {
            mCommentsPanel.setMorphAlpha(1f);
        }
    }

    private void animateMorph(float to, long durationMs, @Nullable Runnable endAction) {
        animateMorph(to, durationMs, new DecelerateInterpolator(), endAction);
    }

    /**
     * NEWTUBE(motion): the end action runs only when the morph lands. It used to run on cancel too
     * (onAnimationEnd follows onAnimationCancel), so interrupting a settle could still dock or
     * finish the player.
     */
    private void animateMorph(float to, long durationMs, android.view.animation.Interpolator interpolator,
            @Nullable Runnable endAction) {
        if (mMorphAnimator != null) {
            mMorphAnimator.cancel();
        }
        ValueAnimator animator = ValueAnimator.ofFloat(mMorphFraction, to);
        mMorphAnimator = animator;
        animator.setDuration(durationMs);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(a -> applyMorph((float) a.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                mCancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (mMorphAnimator == animator) {
                    mMorphAnimator = null;
                }
                if (!mCancelled && endAction != null) {
                    endAction.run();
                }
            }
        });
        animator.start();
    }

    boolean canStartDismissDrag() {
        return !mScrubbing && mPlayer != null && mMorphAnimator == null;
    }

    void onDismissDrag(float dy) {
        if (!mMagnetDragging) {
            if (dy <= 0f) {
                return;
            }
            mMagnetDragging = true;
            beginMinimizeMorph();
            mDragTravelPx = dragTravelFor(mContainer.getDownRawY());
            minimizeMagnet().start();
        }
        minimizeMagnet().move(dy);
    }

    /** NEWTUBE(haptics): the magnet moves the morph; its position is finger travel in px. */
    private MagneticDrag minimizeMagnet() {
        if (mMinimizeMagnet == null) {
            mMinimizeMagnet = new MagneticDrag(mContainer, MINIMIZE_PULL,
                    position -> applyMorph(Math.max(0f, Math.min(1f, position / mDragTravelPx))));
        }
        return mMinimizeMagnet;
    }

    /** NEWTUBE(haptics): the finger let go (or was taken away): was the drag past its click? */
    private boolean endMagnetDrag() {
        if (!mMagnetDragging) {
            return false;
        }
        mMagnetDragging = false;
        MagneticDrag magnet = minimizeMagnet();
        magnet.finish();
        return magnet.isDetached();
    }

    /**
     * NEWTUBE(motion): finger travel (px) from full size to the card for the point the finger
     * grabbed to stay under it: at fraction f that point sits at videoTop + f * ty + v * h * s(f),
     * linear in f, so one travel length does it for the whole drag. The morph used to advance a
     * fixed 60% of the screen per unit, and the video slid away from the finger - most for a grab
     * low on the video. Sideways the video follows its path to the card, like YouTube's.
     */
    private float dragTravelFor(float downRawY) {
        float fallback = Math.max(1, mContainer.getHeight()) * 0.6f;
        float height = mVideoArea.getHeight();
        if (height <= 0f) {
            return fallback;
        }
        int[] location = new int[2];
        mVideoArea.getLocationOnScreen(location);
        float grabbed = Math.max(0f, Math.min(1f, (downRawY - location[1]) / height));
        float travel = mMorphTy + grabbed * height * (mMorphScaleY - 1f);
        // A grab the finger cannot keep (low on a fullscreen box, whose card end sits above it)
        // still needs a real distance to minimize: never under a third of the screen.
        return Math.max(travel, Math.max(1, mContainer.getHeight()) * 0.33f);
    }

    void onDismissDragCancelled() {
        endMagnetDrag();
        settleMorph(0f, 0f, this::resetMorph);
    }

    /**
     * NEWTUBE(motion): finish a released drag at the finger's own speed - a decelerating settle
     * whose first frames carry on at the release velocity (DecelerateInterpolator starts at twice
     * its average speed), so a flick lands fast and a slow release eases in. Bounded, so a
     * near-still release still moves promptly and a fast one never snaps in a frame or two.
     *
     * <p>NEWTUBE(haptics): onto the card, a spring instead, so it lands with a small settle. It is
     * launched at the speed that curve would have started with: a spring started at the finger's
     * own speed began from rest after a slow release and hung back behind the finger for its first
     * frames (owner, on the Pixel). Back to full size stays the curve - nothing to land there.</p>
     */
    private void settleMorph(float to, float yVelocity, Runnable endAction) {
        float distance = Math.abs(to - mMorphFraction);
        float speedToward = to > mMorphFraction ? yVelocity : -yVelocity; // px/s, >0 = the way we go
        long durationMs;
        if (speedToward > 300f) {
            durationMs = Math.round(2000f * distance * mDragTravelPx / speedToward);
        } else {
            durationMs = Math.round(60f + 150f * distance);
        }
        durationMs = Math.max(SETTLE_MIN_MS, Math.min(SETTLE_MAX_MS, durationMs));
        if (to <= mMorphFraction) {
            animateMorph(to, durationMs, new android.view.animation.DecelerateInterpolator(), endAction);
            return;
        }
        float travel = Math.max(1f, mDragTravelPx);
        // The curve's own start speed, or the finger's if faster - but never faster than the curve
        // ever started (its shortest, 90 ms): an unbounded flick in a short window (landscape,
        // tablet) sprang far enough past the card to shrink the box through zero. Capped, the
        // overshoot stays under 1.5% of the travel for any window.
        float launch = Math.max(yVelocity / travel, 2f * distance * 1000f / durationMs); // fraction/s
        launch = Math.min(launch, 2f * distance * 1000f / SETTLE_MIN_MS);
        Motion.Spring spring = new Motion.Spring(mMorphFraction, to, launch,
                SETTLE_LAND_STIFFNESS, SETTLE_LAND_DAMPING, 1f / travel);
        animateMorph(to, spring.durationMs, spring, endAction);
    }

    /** Start a minimize morph: the drag's first move, a back gesture or Back itself. */
    private void beginMinimizeMorph() {
        computeMorphTarget(); // anchor the corner path once per morph
        // NEWTUBE(no-host-minimize): nothing of ours beneath - see the field doc.
        mMorphOverOwnBackdrop = MiniPlayerBridge.getMiniHost() == null;
        // A minimize means "dock it inside the app", never "PiP it". Disarm auto-enter for the whole
        // morph so an overlapping home gesture cannot pin the task (see the field doc).
        mDismissDragActive = true;
        updatePipActions();
    }

    void onDismissDragReleased(float dy, float yVelocity) {
        if (mMagnetDragging) {
            minimizeMagnet().move(dy); // where the finger lifted, which a last MOVE may not have said
        }
        boolean dismiss;
        if (endMagnetDrag()) {
            // Past the click: it goes, unless flicked back up - the finger changed its mind.
            dismiss = yVelocity >= -1200f;
        } else {
            // Still stuck: only a real flick down takes it, with the click it skipped (a flung
            // notification clicks the same way).
            dismiss = yVelocity > MINIMIZE_FLICK_DP * getResources().getDisplayMetrics().density;
            if (dismiss) {
                Haptics.threshold(mContainer, true);
            }
        }

        if (!dismiss) {
            settleMorph(0f, yVelocity, this::resetMorph);
            return;
        }

        if (mPlayer == null) {
            // Error screen (nothing to dock): old close-by-drag behavior.
            animateMorph(1f, 150, () -> {
                if (mPresenter != null) {
                    mPresenter.onFinish();
                }
                finish();
                overridePendingTransition(0, 0);
            });
            return;
        }

        // The destination is already visible through our translucent window, so finish the live
        // video motion in this Activity first. Only then reorder Browse and hand it the texture;
        // its mini card occupies the same rectangle, making the Activity switch a visual no-op.
        // If the finger already dragged to the endpoint, do not run a 150ms no-op animator after
        // release: that pause made the eventual surface handoff look like a refresh/stutter.
        float remaining = Math.max(0f, 1f - mMorphFraction);
        if (remaining < 0.001f) {
            applyMorph(1f);
            minimizeByDrag();
        } else {
            settleMorph(1f, yVelocity, this::minimizeByDrag);
        }
    }

    /**
     * Swipe-down now MINIMIZES like the YouTube app (playback continues in the Browse mini
     * card) instead of closing. This activity stays alive behind Browse - it still owns the
     * player. Called once the release animation has landed on the mini-card rectangle.
     */
    private void minimizeByDrag() {
        // WHOLE-APP-IN-PIP GUARD: the host reorder below launches Browse into THIS activity's task.
        // While the task is pinned that puts Browse on top of the PiP window, so the system renders
        // the entire app - feed, tab bar and all - shrunk into the corner (and removeTop then leaves
        // Browse alone in the pinned task). The drag settles on an animator, so a minimize started
        // just before a home gesture still lands here ~150ms after PiP entry. Nothing to minimize
        // into once we are already a small window: undo the morph and stay put.
        if (mIsInPip || mPipEnterPending) {
            logPip("minimize-blocked reason=in-pip");
            resetMorph();
            return;
        }

        if (!prepareMiniPlayerHandoff(false)) {
            return;
        }

        // Return to the screen the video was opened from (Search, Channel, Home...) - the
        // last-resumed mini host is exactly the Activity visible through this translucent
        // window during the drag. Falling back to Home only when no host exists (deep link).
        MiniPlayerBridge.MiniHost host = MiniPlayerBridge.getMiniHost();
        final Class<?> hostView = host != null ? host.getMiniHostViewClass() : BrowseView.class;

        Runnable showHost = () -> {
            // prepareMiniHostForHandoff may run this a frame or more later, so re-check: the same
            // reorder-into-a-pinned-task hazard the guard above covers applies at THIS point too.
            if (isFinishing() || isDestroyed() || mIsInPip || mPipEnterPending) {
                return;
            }
            getViewManager().startView(hostView);
            if (host != null) {
                overridePendingTransition(0, 0);
            }
            // NEWTUBE(no-host-minimize): with no host Home is a NEW window over our dark backdrop,
            // not a reorder of one already visible - keep its quick fade-in instead of a cut.
            // Only AFTER the reorder launch: a docked player leaves the logical back stack (see
            // prepareMiniPlayerHandoff). Removing it first would make the host the logical top
            // and startView's "already top" guard would skip the reorder entirely, stranding the
            // transparent player window above the host (observed: taps fell through to nothing).
            getViewManager().removeTop(this);
        };

        boolean prepared = MiniPlayerBridge.prepareMiniHostForHandoff(showHost);
        if (BuildConfig.DEBUG) {
            android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                    "mini minimize host=" + (host != null ? host.getClass().getSimpleName() : "none")
                            + " prepared=" + prepared);
        }
        if (!prepared) {
            // Cold/deep-link path: no retained host instance exists to pre-render.
            showHost.run();
        }
    }

    /** Channel navigation completed: background this player as a live in-app mini session. */
    boolean minimizeForNavigation() {
        // Same hazard as minimizeByDrag: a channel route that resolves after PiP entry would dock
        // the player behind an Activity living in the pinned task. Let the route open normally
        // (own task) and leave the PiP window owning the video.
        if (mIsInPip || mPipEnterPending) {
            logPip("minimize-blocked reason=in-pip-navigation");
            return false;
        }

        if (!prepareMiniPlayerHandoff(true)) {
            return false;
        }
        // The channel is already launched and on top here, so the docked player can leave the
        // logical back stack immediately (the drag path defers this until after its reorder).
        getViewManager().removeTop(this);
        return true;
    }

    /** Capture/freeze the current frame and make the session texture available to a mini host. */
    private boolean prepareMiniPlayerHandoff(boolean captureFullSizeStill) {
        if (mPlayer == null) {
            return false;
        }

        // Freeze the current frame over the morphing video box, then detach the TextureView so
        // the session texture is free for the Browse card the moment it resumes (a SurfaceTexture
        // can feed only one GL consumer at a time). The codec keeps decoding into the briefly
        // consumer-less texture - audio and playback never hiccup - and the card picks the live
        // stream up without any surface change on the player.
        if (mVideoTexture != null && mVideoTexture.isAvailable()) {
            // A completed dismiss only needs a mini-card-sized bridge frame. Reading the entire
            // video TextureView back to a Bitmap on ACTION_UP forces a much larger GPU->CPU copy
            // on the UI thread and was the remaining hitch at the end of the gesture. Channel
            // navigation still starts its destination animation at full width, so retain the
            // full-size capture for that path.
            Bitmap frame;
            if (captureFullSizeStill) {
                frame = mVideoTexture.getBitmap();
            } else {
                float density = getResources().getDisplayMetrics().density;
                int width = Math.max(1, Math.round(MINI_CARD_WIDTH_DP * density));
                int height = Math.max(1, Math.round(MINI_CARD_HEIGHT_DP * density));
                frame = mVideoTexture.getBitmap(width, height);
            }
            if (frame != null) {
                showHandoffStill(frame);
                mStillAwaitFrame = false; // keep it until the expand path re-arms the lift
                // The destination paints this same frame until its TextureView receives the first
                // live update, avoiding a black/new-frame discontinuity at the Activity switch.
                MiniPlayerBridge.setMiniEntryStill(frame);
            }
        }
        detachVideoTexture();
        if (BuildConfig.DEBUG) {
            android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                    "mini handoff detach t=" + android.os.SystemClock.uptimeMillis());
        }
        MiniPlayerBridge.activate(this);
        // The card shows this player's live frames at card size: cap NEW chunks to that window.
        // Card px use the app density on purpose - it is the density the card is laid out with.
        float cardDensity = getResources().getDisplayMetrics().density;
        mExoPlayerController.setSmallWindowViewport("mini", Math.round(MINI_CARD_WIDTH_DP * cardDensity),
                Math.round(MINI_CARD_HEIGHT_DP * cardDensity));
        // A deep-linked open arms ViewManager's player-only mode ("watch, then back to the
        // launcher"). Minimizing into an in-app host means the user is now USING the app, so
        // drop the flag - a stale one makes startParentView "exit to Home" on the next back
        // press (observed: back from a channel with a docked card sent the app to the launcher).
        getViewManager().enablePlayerOnlyMode(false);
        // NOTE: the docked player also leaves ViewManager's logical stack (so a host's
        // back-press resolves its parent to the screen BELOW the player instead of expanding
        // the video), but each caller removes it at its own safe point - see minimizeByDrag
        // (after the reorder launch) and minimizeForNavigation. The next onResume's addTop()
        // re-inserts it when the card expands back to full screen.
        // Launching Browse over ourselves delivers onUserLeaveHint to this activity, and the
        // isNewViewPending() guard there is NOT reliable for this hand-off (observed: minimize
        // put the player into a system PiP window floating over the mini card). Suppress
        // explicitly; cleared on the next onResume. The param push disarms the Android 12+
        // auto-enter flag too - same failure mode, system-initiated instead of leave-hint.
        mSuppressAutoPip = true;
        updatePipActions();
        return true;
    }

    /** X tapped on the Browse mini bar: stop playback and quietly retire this hidden activity. */
    void closeFromMiniPlayer() {
        if (mPresenter != null) {
            mPresenter.onFinish();
        }
        // finishReally() (not finish()): Browse is already in the foreground; finish()'s root-screen
        // branch would send the whole app to the background when the player was deep-linked (no
        // parent view), yanking Browse away mid-scroll.
        finishReally();
    }

    /** Live player accessor for the mini bar (package-private, see MiniPlayerBridge). */
    ExoPlayer getSharedPlayer() {
        return mPlayer;
    }

    // ---------------------------------------------------------------------------------
    // PlayerUI - touch surface implemented (drives the custom overlay above).
    // ---------------------------------------------------------------------------------

    @Override
    public void showOverlay(boolean show) {
        if (show) {
            showControlsInternal(true);
        } else if (!isHoldingSeekBar() && !mSheets.isPlayerSheetShown()) {
            // NEWTUBE(seek bar): the shared UI timer (PlayerUIController's auto-hide) fires on its
            // own clock; it used to pull the controls - and now the seek bar with its drag - out
            // from under a finger that was still dragging. NEWTUBE(sheet-landscape): nor behind
            // an open sheet - see showPlayerSheet.
            hideControls();
        }
    }

    @Override
    public boolean isOverlayShown() {
        return mControlsVisible;
    }

    @Override
    public void showControls(boolean show) {
        showOverlay(show);
    }

    @Override
    public boolean isControlsShown() {
        return mControlsVisible;
    }

    @Override
    public void setTitle(String title) {
        if (mTitleView != null) {
            mTitleView.setText(title);
        }
    }

    /**
     * NEWTUBE(motion): while the spinner turns, the play/pause glyph steps aside (YouTube shows one
     * or the other). Not while a playback notice is up: then the play button is the retry.
     */
    private void syncPlayPauseWithSpinner() {
        if (mPlayPauseButton == null) {
            return;
        }
        boolean noticeUp = mNoticeView != null && mNoticeView.getVisibility() == View.VISIBLE;
        boolean hide = mSpinnerShown && !noticeUp;
        mPlayPauseButton.setClickable(!hide);
        float target = hide ? 0f : 1f;
        mPlayPauseButton.animate().cancel();
        if (mPlayPauseButton.getAlpha() != target) {
            mPlayPauseButton.animate().alpha(target)
                    .setDuration(hide ? Motion.FADE_OUT_MS : Motion.FADE_IN_MS)
                    .setInterpolator(Motion.STANDARD).start();
        }
    }

    @Override
    public void showPlaybackNotice(String message) {
        if (mNoticeView == null) {
            return;
        }

        boolean show = message != null && !message.isEmpty();
        mNoticeView.setText(show ? message : null);
        mNoticeView.setVisibility(show ? View.VISIBLE : View.GONE);
        syncPlayPauseWithSpinner(); // with a notice up, play is the retry: never hide it
        if (show) {
            // The video box is showing a frozen frame (or nothing) behind this - the play button is
            // the way out (it retries), so make sure the controls are up. They stay: the auto-hide
            // only runs during steady playback.
            showControls(true);
        }
    }

    /** NEWTUBE(motion): the buffering spinner's state, see showProgressBar. */
    private boolean mSpinnerShown;

    @Override
    public void showProgressBar(boolean show) {
        if (mProgressBar != null && show != mSpinnerShown) {
            // NEWTUBE(motion): fade in and out instead of popping, and take the play/pause glyph's
            // place rather than drawing over it (it spun around the pause bars on every open).
            mSpinnerShown = show;
            mProgressBar.animate().cancel();
            if (show) {
                mProgressBar.setAlpha(0f);
                mProgressBar.setVisibility(View.VISIBLE);
                mProgressBar.animate().alpha(1f).setDuration(Motion.FADE_IN_MS)
                        .setInterpolator(Motion.STANDARD).start();
            } else {
                mProgressBar.animate().alpha(0f).setDuration(Motion.FADE_OUT_MS)
                        .setInterpolator(Motion.STANDARD)
                        .withEndAction(() -> mProgressBar.setVisibility(View.GONE)).start();
            }
            syncPlayPauseWithSpinner();
        }
        // Fresh installs: while the one-time session setup is still running, tell the user why
        // this first load is longer than usual. Never shows again once any fetch succeeded.
        if (mSetupHint != null) {
            mSetupHint.setVisibility(show && !SessionWarmup.isWarm() ? View.VISIBLE : View.GONE);
        }
    }

    // ---------------------------------------------------------------------------------
    // PlayerUI - Suggestions (related / up-next list in the portrait watch page): WatchSuggestions.
    // ---------------------------------------------------------------------------------

    @Override
    public void updateSuggestions(VideoGroup group) {
        mWatchSuggestions.updateSuggestions(group);
    }

    @Override
    public void removeSuggestions(VideoGroup group) {
        mWatchSuggestions.removeSuggestions(group);
    }

    @Override
    public int getSuggestionsIndex(VideoGroup group) {
        return mWatchSuggestions.getSuggestionsIndex(group);
    }

    @Override
    public VideoGroup getSuggestionsByIndex(int index) {
        return mWatchSuggestions.getSuggestionsByIndex(index);
    }

    @Override
    public void focusSuggestedItem(int index) {
        // No TV-style row focus on touch; the related list is a plain scroll list.
    }

    @Override
    public void focusSuggestedItem(Video video) {
        // No TV-style row focus on touch.
    }

    @Override
    public void resetSuggestedPosition() {
        // No TV-style row focus on touch.
    }

    @Override
    public boolean isSuggestionsEmpty() {
        return mWatchSuggestions.isSuggestionsEmpty();
    }

    @Override
    public void clearSuggestions() {
        mWatchSuggestions.clearSuggestions();
    }

    @Override
    public void showSuggestions(boolean show) {
        // The related list is always visible as part of the scrollable portrait content.
    }

    @Override
    public boolean isSuggestionsShown() {
        // Report "not shown" so the controller always (re)loads suggestions for the current video.
        return false;
    }

    // ---------------------------------------------------------------------------------
    // PlayerUI - action buttons (Like / Dislike / Subscribe visual state).
    // ---------------------------------------------------------------------------------

    @Override
    public int getButtonState(int buttonId) {
        return mWatchActions.getButtonState(buttonId);
    }

    @Override
    public void setButtonState(int buttonId, int buttonState) {
        mWatchActions.setButtonState(buttonId, buttonState);
    }

    @Override
    public void setChannelIcon(String iconUrl) {
        mWatchHeader.setChannelIcon(iconUrl);
    }

    @Override
    public void setSeekPreviewTitle(String title) {
        // TODO Wave N: chapter/seek-preview UI.
    }

    @Override
    public void setNextTitle(Video nextVideo) {
        // The related/up-next list already surfaces what plays next; no separate label needed.
    }

    @Override
    public void showDebugInfo(boolean show) {
        // "Stats for nerds" overlay. Mirrors PlaybackFragment.showDebugInfo(): lazily build the
        // DebugInfoManager over the debug view group and toggle it. Driven by the reused
        // PlayerUIController (action_video_stats -> onDebugInfoClicked -> showDebugInfo()).
        createDebugManager();
        if (mDebugInfoManager != null) {
            mDebugInfoManager.show(show);
        }
    }

    @Override
    public void showSubtitles(boolean show) {
        // The user's subtitle STYLE (size/color/background/position) is applied by SubtitleManager
        // over the PlayerView's built-in SubtitleView. This toggles that view's visibility; actual
        // track selection is done by ExoPlayerController/TrackSelectorManager.
        createSubtitleManager();
        if (mSubtitleManager != null) {
            mSubtitleManager.show(show);
        }
    }

    /**
     * Build the {@link Media3SubtitleManager} over the PlayerView's built-in {@link
     * androidx.media3.ui.SubtitleView} and register it as a player listener (media3's cue path),
     * so the user's stored {@code SubtitleStyle} (from SubtitleSettingsPresenter) actually takes
     * effect. Mirrors PlaybackFragment.createSubtitleManager(). Idempotent.
     */
    private void createSubtitleManager() {
        if (mSubtitleManager != null || mPlayer == null || mPlayerView == null) {
            return;
        }

        androidx.media3.ui.SubtitleView subtitleView = mPlayerView.getSubtitleView();
        if (subtitleView == null) {
            return;
        }

        mSubtitleManager = new Media3SubtitleManager(subtitleView);
        mPlayer.addListener(mSubtitleManager);
    }

    /** Build the media3 stats-for-nerds over the debug overlay group. Mirrors the TV fragment. */
    private void createDebugManager() {
        if (mDebugInfoManager != null || mDebugViewGroup == null || mPlayer == null) {
            return;
        }
        mDebugInfoManager = new Media3DebugInfoManager(mDebugViewGroup, mPlayer,
                mExoPlayerController.getMediaSourceFactory().getBandwidthMeter());
    }

    @Override
    public void loadStoryboard() {
        // TODO Wave N: storyboard thumbnail preview on the seek bar.
    }

    @Override
    public void setSeekBarSegments(List<SeekBarSegment> segments) {
        // SponsorBlock colored ranges on the seek bar. SponsorBlockController resolves each range to
        // start/end progress fractions + an ARGB color and pushes them here (null to reset); the
        // overlay draws them on the scrubber track. Skipping itself is done by the controller.
        if (mTimeBar == null) {
            return;
        }
        runOnUiThread(() -> mTimeBar.setSegments(segments));
    }

    @Override
    public void updateEndingTime() {
        // TODO Wave N: "ends at HH:mm" label (no surface for it yet).
    }

    @Override
    public void setChatReceiver(ChatReceiver chatReceiver) {
        // The reused ChatController pushes a receiver when live chat is enabled for a live stream
        // (and null when it is torn down). Subscribe to it: each incoming ChatItem is buffered and
        // forwarded to an open LiveChatSheet. Best-effort - if the video isn't live this is never
        // called and the chat panel stays hidden.
        runOnUiThread(() -> {
            mChatReceiver = chatReceiver;

            if (chatReceiver == null) {
                return;
            }

            chatReceiver.setCallback(this::onChatItemReceived);

            // Chat is now streaming; make sure the entry is reachable even if metadata was slow.
            if (mWatchChatEntry != null) {
                mWatchChatEntry.setVisibility(View.VISIBLE);
            }
        });
    }

    private void onChatItemReceived(ChatItem item) {
        if (item == null) {
            return;
        }
        runOnUiThread(() -> {
            mChatItems.add(item);
            while (mChatItems.size() > MAX_CHAT_ITEMS) {
                mChatItems.remove(0);
            }
            if (mChatObserver != null) {
                mChatObserver.onChatItem(item);
            }
        });
    }

    /** Store the current video's chapters (null/empty clears them). */
    void setChapters(List<Video> chapters) {
        mChapters.setChapters(chapters);
    }

    /** While scrubbing: the pill above the bar - the time under the finger, then its chapter. */
    private void updateScrubLabel(long positionMs) {
        if (mScrubChapterView == null) {
            return;
        }

        CharSequence title = mChapters.titleAt(positionMs);
        String time = formatTime(positionMs);
        setTextIfChanged(mScrubChapterView, TextUtils.isEmpty(title) ? time : time + "   " + title);
    }

    /**
     * NEWTUBE(seek bar): while the bar is dragged the other controls step aside, like YouTube's: the
     * top row, the transport, the bottom row and the top scrim fade out and the time + chapter under
     * the finger shows in a pill above the bar (the bottom scrim stays, so the bar and the pill
     * read over a bright picture). Letting go brings everything back.
     */
    private void setScrubChrome(boolean scrubbing) {
        mScrubChromeHidden = scrubbing;
        float alpha = scrubbing ? 0f : 1f;
        long duration = scrubbing ? Motion.FADE_OUT_MS : Motion.FADE_IN_MS;
        for (View view : new View[] {mBackButton, mTitleView, mOptionsRow, mTransport, mBottomRow, mTopScrim}) {
            if (view != null) {
                view.animate().cancel();
                view.animate().alpha(alpha).setDuration(duration).setInterpolator(Motion.STANDARD).start();
            }
        }
        mChapters.setButtonClickable(!scrubbing && mControlsVisible);
        fadePill(mScrubChapterView, scrubbing);
    }

    /** The pill over the top of the video ({@code null} hides it). */
    private void showTopPill(@Nullable CharSequence text) {
        showTopPill(text, 0);
    }

    /** ...with {@code iconRes} after the text (0 = none). */
    private void showTopPill(@Nullable CharSequence text, int iconRes) {
        if (mTopPill == null) {
            return;
        }
        if (text != null) {
            setTextIfChanged(mTopPill, text);
            mTopPill.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, iconRes, 0);
            mTopPill.setCompoundDrawablePadding(iconRes != 0 ? dp(4) : 0);
        }
        fadePill(mTopPill, text != null);
    }

    /** Press-and-hold speed: YouTube's. */
    private static final float HOLD_SPEED = 2f;

    /**
     * A still finger on the video passed the long-press timeout: play at 2x until it lifts. Only
     * over local, non-live playback that is playing and slower than that; the controls step aside
     * like YouTube's and a pill says what is happening.
     */
    private boolean beginHoldSpeed() {
        Video video = getVideo();
        if (mExoPlayerController == null || mPlayer == null || mIsEnded || mIsInPip || mScrubbing
                || (mCastSessionManager != null && mCastSessionManager.isConnected())
                || (video != null && video.isLive)
                || !mExoPlayerController.getPlayWhenReady()
                || mExoPlayerController.getSpeed() >= HOLD_SPEED) {
            return false;
        }
        mExoPlayerController.beginHoldSpeed(HOLD_SPEED);
        Haptics.longPress(mPlayerView);
        hideControls();
        showTopPill(getString(R.string.mobile_player_hold_speed), R.drawable.ic_player_hold_speed);
        return true;
    }

    private void endHoldSpeed() {
        if (mExoPlayerController != null) {
            mExoPlayerController.endHoldSpeed();
        }
        showTopPill(null);
    }

    /**
     * Ends a press-and-hold boost that outlived its video or its window: a new video (autoplay
     * while the finger stayed down would have played it at 2x, over its own restored speed), PiP,
     * casting. The finger lifting later finds nothing to end.
     */
    void cancelHoldSpeed() {
        if (mExoPlayerController != null && mExoPlayerController.isHoldSpeedOn()) {
            endHoldSpeed();
        }
    }

    /** A pill appears with a short fade and scale-up from 90%, and leaves with a shorter fade. */
    static void fadePill(@Nullable View pill, boolean show) {
        if (pill == null) {
            return;
        }
        pill.animate().cancel();
        if (show) {
            if (pill.getVisibility() != View.VISIBLE) {
                pill.setAlpha(0f);
                pill.setScaleX(0.9f);
                pill.setScaleY(0.9f);
                pill.setVisibility(View.VISIBLE);
            }
            pill.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Motion.FADE_IN_MS)
                    .setInterpolator(Motion.STANDARD_DECELERATE).start();
        } else if (pill.getVisibility() == View.VISIBLE) {
            pill.animate().alpha(0f).setDuration(Motion.FADE_OUT_MS).setInterpolator(Motion.STANDARD_ACCELERATE)
                    .withEndAction(() -> pill.setVisibility(View.GONE)).start();
        }
    }

    /** The height a sheet may take to stop at the bottom of the video in portrait; 0 = no cap. */
    int sheetHeightUnderVideo() {
        if (isLandscape() || mVideoArea == null) {
            return 0;
        }
        int[] location = new int[2];
        mVideoArea.getLocationInWindow(location);
        int belowVideo = getWindow().getDecorView().getHeight() - (location[1] + mVideoArea.getHeight());
        return belowVideo >= dp(240) ? belowVideo : 0;
    }

    /**
     * A jump picked from a list (a chapter, a comment's timestamp): on the TV while casting, else
     * here - with {@code parameters} for this one seek when given - then the controls come up for
     * their usual while to show where it landed.
     */
    void seekFromList(long positionMs, @Nullable SeekParameters parameters) {
        if (mCastSessionManager != null && mCastSessionManager.isConnected()) {
            mCastSessionManager.seekTo(positionMs);
        } else if (mExoPlayerController != null) {
            // set -> seek -> restore reach the playback thread in order (see SEEK_BURST_WATCHDOG_MS).
            SeekParameters previous = parameters != null && mPlayer != null ? mPlayer.getSeekParameters() : null;
            if (previous != null) {
                mPlayer.setSeekParameters(parameters);
            }
            mExoPlayerController.setPositionMs(positionMs);
            if (previous != null) {
                mPlayer.setSeekParameters(previous);
            }
            mChapters.updateChapterButton(positionMs);
        }
        if (mControlsRoot != null && !mIsInPip) {
            showControlsInternal(true);
            armAutoHide();
        }
    }

    // ---------------------------------------------------------------------------------
    // The option sheets live in classes of their own (PlayerSheets, QualityAndAudioSheets,
    // CaptionsControl, SpeedSheet); these are the doors the cast panel's sheets use.
    // ---------------------------------------------------------------------------------

    void addQualityRow(LinearLayout parent, CharSequence label, boolean selected, Runnable onClick) {
        mSheets.addQualityRow(parent, label, selected, onClick);
    }

    static boolean isCaptionTrack(FormatItem item) {
        return CaptionsControl.isCaptionTrack(item);
    }

    static String captionLabel(FormatItem item) {
        return CaptionsControl.captionLabel(item);
    }

    void moveLastUsedCaptionsFirst(List<FormatItem> tracks) {
        mCaptions.moveLastUsedCaptionsFirst(tracks);
    }

    private void onCommentsEntryClicked() {
        if (mCommentsKey == null || mCommentsPanel == null) {
            return;
        }
        // NEWTUBE(comments-panel): the open-time image hold is NOT lifted here (the old sheet did):
        // that resumed every queued watch-page image before the first frame. Avatars wait for the
        // hold's normal release like the rest of the page.
        Utils.removeCallbacks(mPrefetchComments);
        mCommentsPanel.open();
    }

    /** Best effort: the first comments page, fetched while the video plays, so the panel opens full. */
    private void prefetchComments() {
        if (mCommentsPanel == null || mIsInPip || mIsStopped || isFinishing()) {
            return;
        }
        mCommentsPanel.prefetch();
    }

    private final CommentsPanel.Host mCommentsHost = new CommentsPanel.Host() {
        @Override
        public void onCommentTimestamp(long positionMs) {
            seekFromList(positionMs, null);
        }

        @Override
        public void onCommentVideoLink(String videoId) {
            mWatchSuggestions.onRelatedClicked(Video.from(videoId));
        }

        @Override
        public void onCommentAuthor(String channelId) {
            // #190: the same route as the watch page's channel row (openCurrentChannel); the
            // "@handle" id resolves like a youtube.com/@handle link.
            MiniPlayerBridge.prepareNavigation(MobilePlaybackActivity.this);
            com.newtube.mobile.ui.common.ChannelPages.open(MobilePlaybackActivity.this, channelId);
        }

        @Override
        public void onCommentsPanelShown(boolean shown) {
            // The page under the panel is covered: keep TalkBack off it (the video stays reachable).
            if (mWatchScroll != null) {
                mWatchScroll.setImportantForAccessibility(shown
                        ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            }
        }
    };

    private void onChatEntryClicked() {
        // If the reused ChatController already pushed a receiver (live chat auto-enabled in settings),
        // messages already flow through setChatReceiver(); just open the panel. Otherwise open our own
        // subscription to the same LiveChatService the controller uses, keyed by the live-chat key
        // from the metadata (live chat defaults to off, so the controller won't have started it).
        if (mChatReceiver == null && mLiveChatAction == null) {
            startLiveChatStream();
        }
        releaseImageRequests("chat-sheet"); // same as comments: the chat sheet's avatars are what's on screen now
        LiveChatSheet.show(getSupportFragmentManager());
    }

    private void startLiveChatStream() {
        if (mLiveChatKey == null) {
            return;
        }
        RxHelper.disposeActions(mLiveChatAction);
        LiveChatService chatService = YouTubeServiceManager.instance().getLiveChatService();
        mLiveChatAction = chatService.openLiveChatObserve(mLiveChatKey)
                .subscribe(
                        this::onChatItemReceived,
                        error -> { /* stream error - panel keeps last messages */ },
                        () -> { /* live chat session closed */ });
    }

    /**
     * Stop the Activity-owned live-chat poll (openLiveChatObserve loops forever) and clear it so a
     * later onChatEntryClicked re-seeds a fresh stream - its gate requires mLiveChatAction == null.
     * The ChatController receiver path (mChatReceiver) owns its own stream and is left untouched.
     */
    private void stopLiveChatStream() {
        RxHelper.disposeActions(mLiveChatAction);
        mLiveChatAction = null;
    }

    // ---------------------------------------------------------------------------------
    // LiveChatSheet.Host - expose the buffered chat stream to the open sheet.
    // ---------------------------------------------------------------------------------

    @Override
    public List<ChatItem> getChatSnapshot() {
        return new ArrayList<>(mChatItems);
    }

    @Override
    public void registerChatObserver(LiveChatSheet.Observer observer) {
        mChatObserver = observer;
    }

    @Override
    public void unregisterChatObserver(LiveChatSheet.Observer observer) {
        if (mChatObserver == observer) {
            mChatObserver = null;
        }
    }

    @Override
    public void onChatSheetDismissed() {
        // Panel closed by the user: stop the invisible forever-poll opened in onChatEntryClicked.
        // A later re-open re-seeds a fresh stream via the mLiveChatAction == null gate.
        stopLiveChatStream();
    }

    // ---------------------------------------------------------------------------------
    // Watch page - header binding, actions and related list.
    // ---------------------------------------------------------------------------------

    @Override
    public void onWatchMetadata(MediaItemMetadata metadata) {
        mWatchHeader.onWatchMetadata(metadata);
    }

    private void releaseWatchMetadata() {
        mWatchHeader.releaseWatchMetadata();
    }

    /** The comments panel closes for a new video and forgets the old video's comments. */
    void onCommentsVideoChanged(String videoId) {
        Utils.removeCallbacks(mPrefetchComments);
        if (mCommentsPanel != null) {
            mCommentsPanel.onVideoChanged(videoId);
        }
    }

    /** New video: clear comments/chat availability and any buffered chat until metadata returns. */
    void resetCommentsAndChat() {
        mCommentsKey = null;
        mLiveChatKey = null;
        if (mWatchCommentsEntry != null) {
            mWatchCommentsEntry.setVisibility(View.VISIBLE); // reserved; see WatchHeader.resetWatchHeader
            bindComposeAvatar();
        }
        if (mWatchCommentsCount != null) {
            mWatchCommentsCount.setText(null);
        }
        if (mWatchChatEntry != null) {
            mWatchChatEntry.setVisibility(View.GONE);
        }
        mChatItems.clear();
        RxHelper.disposeActions(mLiveChatAction);
        mLiveChatAction = null;
        mChatReceiver = null;
    }

    /**
     * Comments / live-chat availability. A non-null comments key = comments enabled; a
     * non-null live-chat key = live stream. Reuse the same keys the TV controllers use.
     */
    void bindCommentsAndChat(MediaItemMetadata metadata) {
        mCommentsKey = metadata.getCommentsKey();
        mLiveChatKey = metadata.getLiveChatKey();
        if (mWatchCommentsEntry != null) {
            mWatchCommentsEntry.setVisibility(mCommentsKey != null ? View.VISIBLE : View.GONE);
        }
        // NEWTUBE(comments-panel): the panel's source, the total on the card, and - best
        // effort, once the video has played a moment - the first page (bound after the first
        // frame already, see WatchMetadataGate).
        String commentsCount = mCommentsKey != null ? metadata.getCommentsCount() : null;
        if (mWatchCommentsCount != null && !TextUtils.isEmpty(commentsCount)) {
            WatchHeader.setWatchTextFaded(mWatchCommentsCount, commentsCount);
        }
        if (mCommentsPanel != null) {
            mCommentsPanel.setSource(mWatchHeader.videoId(), mCommentsKey, metadata.getNewestCommentsKey(), commentsCount);
            Utils.removeCallbacks(mPrefetchComments);
            if (mCommentsKey != null) {
                Utils.postDelayed(mPrefetchComments, COMMENTS_PREFETCH_DELAY_MS);
            }
        }
        if (mWatchChatEntry != null && mLiveChatKey != null) {
            mWatchChatEntry.setVisibility(View.VISIBLE);
        }
    }

    private void bindComposeAvatar() {
        if (mWatchComposeAvatar == null) {
            return;
        }
        com.liskovsoft.mediaserviceinterfaces.oauth.Account account =
                YouTubeSignInService.instance().getSelectedAccount();
        String photo = account != null ? account.getAvatarImageUrl() : null;
        if (TextUtils.isEmpty(photo)) {
            mWatchComposeAvatar.setImageResource(R.drawable.ic_watch_channel_placeholder);
        } else {
            ChannelAvatars.show(mWatchComposeAvatar, photo);
        }
    }

    /** NEWTUBE(snackbar): the rating did not reach YouTube; the controller already put the thumbs back. */
    @Override
    public void onRatingNotSaved() {
        runOnUiThread(() -> WatchActionFeedback.ratingNotSaved(this));
    }

    int getColorInt(int colorRes) {
        return androidx.core.content.ContextCompat.getColor(this, colorRes);
    }

    // ---------------------------------------------------------------------------------
    // Downloads (watch-page pill + gear -> More row)
    // ---------------------------------------------------------------------------------

    @Nullable
    DownloadItem currentDownload() {
        return mWatchDownloads.currentDownload();
    }

    @Nullable
    String downloadStateLabel() {
        return mWatchDownloads.downloadStateLabel();
    }

    void onDownloadTapped() {
        mWatchDownloads.onDownloadTapped();
    }

    // ---------------------------------------------------------------------------------
    // PlayerEngine - real, delegates to ExoPlayerController (playback-critical).
    // ---------------------------------------------------------------------------------

    @Override
    public void prebuildNextSource(MediaItemFormatInfo formatInfo) {
        // NEWTUBE(prepare-stash): pre-build + stash the likely next video's MediaSource so the
        // auto-advance open skips the MPD gen+parse (TV keeps the no-op PlayerEngine default).
        mExoPlayerController.prebuildNextSource(formatInfo);
    }

    @Override
    public void openSabr(MediaItemFormatInfo formatInfo) {
        mExoPlayerController.openSabr(formatInfo);
    }

    @Override
    public boolean allowsAutomaticSourceRecovery() {
        return mExoPlayerController == null || mExoPlayerController.allowsAutomaticSourceRecovery();
    }

    @Override
    public long getMediaReadinessHoldMs() {
        return mExoPlayerController != null ? mExoPlayerController.getMediaReadinessHoldMs() : 0;
    }

    @Override
    public void openDash(MediaItemFormatInfo formatInfo) {
        mExoPlayerController.openDash(formatInfo);
    }

    @Override
    public void openDash(InputStream dashManifest) {
        mExoPlayerController.openDash(dashManifest);
    }

    @Override
    public void openDashUrl(String dashManifestUrl) {
        mExoPlayerController.openDashUrl(dashManifestUrl);
    }

    @Override
    public void openHlsUrl(String hlsPlaylistUrl) {
        mExoPlayerController.openHlsUrl(hlsPlaylistUrl);
    }

    @Override
    public void openUrlList(List<String> urlList) {
        mExoPlayerController.openUrlList(urlList);
    }

    @Override
    public void openHlsVod(MediaItemFormatInfo formatInfo) {
        mExoPlayerController.openHlsVod(formatInfo);
    }

    @Override
    public void openProgressive(MediaItemFormatInfo formatInfo) {
        mExoPlayerController.openProgressive(formatInfo);
    }

    @Override
    public void openMerged(MediaItemFormatInfo formatInfo, String hlsPlaylistUrl) {
        mExoPlayerController.openMerged(formatInfo, hlsPlaylistUrl);
    }

    @Override
    public void openMerged(InputStream dashManifest, String hlsPlaylistUrl) {
        mExoPlayerController.openMerged(dashManifest, hlsPlaylistUrl);
    }

    @Override
    public long getPositionMs() {
        return mExoPlayerController.getPositionMs();
    }

    @Override
    public long getForbiddenMediaStartMs() {
        return mExoPlayerController != null ? mExoPlayerController.getMediaRequests().forbiddenStartMs() : -1;
    }

    @Override
    public long getLowestServedMediaStartMs() {
        return mExoPlayerController != null ? mExoPlayerController.getMediaRequests().lowestServedStartMs() : -1;
    }

    @Override
    public long getHighestServedMediaStartMs() {
        return mExoPlayerController != null ? mExoPlayerController.getMediaRequests().highestServedStartMs() : -1;
    }

    /** NEWTUBE(wall-swap): the recovery walk's answer for an open waiting on a refused request. */
    @Override
    public boolean repointMedia(MediaItemFormatInfo formatInfo) {
        return mExoPlayerController != null && mExoPlayerController.repointMedia(formatInfo);
    }

    @Override
    public void cancelRepoint() {
        if (mExoPlayerController != null) {
            mExoPlayerController.cancelRepoint();
        }
    }

    @Override
    public boolean isRepointPending() {
        return mExoPlayerController != null && mExoPlayerController.isRepointPending();
    }

    @Override
    public void setPositionMs(long positionMs) {
        mExoPlayerController.setPositionMs(positionMs);
    }

    /** NEWTUBE(resume-seek): history resume lands on the keyframe at or before the saved spot. */
    @Override
    public void setResumePositionMs(long positionMs) {
        mExoPlayerController.seekToResumePosition(positionMs);
    }

    /** NEWTUBE(resume-seek): never earlier than a snapped-over resume target not yet watched back. */
    @Override
    public long getHistoryPositionMs() {
        return mExoPlayerController.getHistoryPositionMs();
    }

    @Override
    public long getDurationMs() {
        long durationMs = mExoPlayerController.getDurationMs();

        long liveDurationMs = getVideo() != null ? getVideo().getLiveDurationMs() : 0;

        // Belt-and-braces for live: besides the legacy too-big clamp, catch a broken engine
        // duration (media3 computed a negative live window before the LiveDashManifestParser fix;
        // <=0 keeps the timebar dead and live-edge math garbage) and fall back to wall-clock
        // "now - stream start". liveDurationMs != 0 only for live videos (Video.getLiveDurationMs
        // returns 0 when startTimeMs == 0), so VOD's transient pre-prepare durationMs <= 0 is
        // never touched.
        if ((durationMs <= 0 || durationMs > Video.MAX_LIVE_DURATION_MS) && liveDurationMs != 0) {
            durationMs = liveDurationMs;
        }

        return durationMs;
    }

    @Override
    public void setPlayWhenReady(boolean play) {
        mExoPlayerController.setPlayWhenReady(play);
    }

    @Override
    public boolean getPlayWhenReady() {
        return mExoPlayerController.getPlayWhenReady();
    }

    @Override
    public boolean isPlaying() {
        return mExoPlayerController.isPlaying();
    }

    @Override
    public boolean isLoading() {
        return mExoPlayerController.isLoading();
    }

    @Override
    public List<FormatItem> getVideoFormats() {
        return mExoPlayerController.getVideoFormats();
    }

    @Override
    public List<FormatItem> getAudioFormats() {
        return mExoPlayerController.getAudioFormats();
    }

    @Override
    public List<FormatItem> getSubtitleFormats() {
        return mExoPlayerController.getSubtitleFormats();
    }

    @Override
    public void setFormat(FormatItem option) {
        mExoPlayerController.selectFormat(option);
    }

    @Override
    public FormatItem getVideoFormat() {
        return mExoPlayerController.getVideoFormat();
    }

    @Override
    public FormatItem getAudioFormat() {
        return mExoPlayerController.getAudioFormat();
    }

    @Override
    public FormatItem getSubtitleFormat() {
        return mExoPlayerController.getSubtitleFormat();
    }

    @Override
    public boolean isEngineInitialized() {
        return mPlayer != null;
    }

    @Override
    public void restartEngine() {
        destroyPlayerObjects();
        createPlayerObjects();
    }

    @Override
    public void reloadPlayback() {
        if (mPlayer != null) {
            mPresenter.onEngineReleased();
            mPresenter.onEngineInitialized();
        }
    }

    @Override
    public void blockEngine(boolean block) {
        mIsEngineBlocked = block;
    }

    @Override
    public boolean isEngineBlocked() {
        return mIsEngineBlocked;
    }

    @Override
    public boolean isInPIPMode() {
        return mIsInPip;
    }

    @Override
    public boolean containsMedia() {
        return mExoPlayerController != null && mExoPlayerController.containsMedia();
    }

    @Override
    public void setSpeed(float speed) {
        mExoPlayerController.setSpeed(speed);
    }

    @Override
    public float getSpeed() {
        return mExoPlayerController.getSpeed();
    }

    @Override
    public float getEffectiveSpeed() {
        return mExoPlayerController != null ? mExoPlayerController.getEffectiveSpeed() : getSpeed();
    }

    @Override
    public void setPitch(float pitch) {
        mExoPlayerController.setPitch(pitch);
    }

    @Override
    public float getPitch() {
        return mExoPlayerController.getPitch();
    }

    @Override
    public void setVolume(float volume) {
        mExoPlayerController.setVolume(volume);
    }

    @Override
    public float getVolume() {
        return mExoPlayerController.getVolume();
    }

    @Override
    public void setResizeMode(int mode) {
        if (mPlayerView != null) {
            mPlayerView.setResizeMode(mode);
        }
        applyControlsInsets(); // fill/zoom: the controls span the width (controlsStrip)
    }

    @Override
    public int getResizeMode() {
        return mPlayerView != null ? mPlayerView.getResizeMode() : RESIZE_MODE_DEFAULT;
    }

    @Override
    public void setZoomPercents(int percents) {
        // Pinch-to-zoom itself is handled by PinchZoomLayout -> onPinchZoom (snap fill/fit via
        // resize mode). TODO Wave N: the dialog's percent-based zoom values (50%-300%).
    }

    @Override
    public void setAspectRatio(float ratio) {
        // TODO Wave N: forced aspect-ratio setting (HQDialog quality sheet, Wave 4).
    }

    @Override
    public void setRotationAngle(int angle) {
        // TODO Wave N: forced video-frame rotation (rare edge case, HQDialog sheet).
    }

    @Override
    public void setVideoFlipEnabled(boolean enabled) {
        // TODO Wave N: forced video-frame flip (rare edge case, HQDialog sheet).
    }

    @Override
    public void setVideoGravity(int gravity) {
        // TODO Wave N: forced video-frame gravity (rare edge case, HQDialog sheet).
    }

    // ---------------------------------------------------------------------------------
    // PlayerManager
    // ---------------------------------------------------------------------------------

    @Override
    public void setVideo(Video item) {
        if (item != null && item.videoId != null) {
            SessionWarmup.onPlaybackRequested();
            if (!Helpers.equals(item.videoId, mWatchHeader.videoId())) {
                cancelClose(); // NEWTUBE(motion): a video picked while Back was closing this player
                // NEWTUBE(motion): or while a host's X was closing its card - this session goes on.
                MiniPlayerBridge.cancelClosing();
            }
        }
        if (mExoPlayerController != null) {
            mExoPlayerController.setVideo(item);
        }

        // Same keep-last-known-good rule as bindWatchVideo: a same-video rebind with an empty
        // title (bare error-reload Video) must not blank the controls title.
        boolean sameVideo = item != null && Helpers.equals(item.videoId, mWatchHeader.videoId());
        if (!sameVideo) {
            mVideoShapePending = true; // NEWTUBE(issue #69): known again at its first frame
            showPlaybackNotice(null);
            cancelHoldSpeed();
            // NEWTUBE(gestures): a drag held across an autoplay would have seeked the new video to
            // the old one's spot (the bar's and a swipe's alike): it ends here, seeking nothing.
            if (mTimeBar != null) {
                mTimeBar.cancelScrub();
            }
        }
        if (!sameVideo || (item != null && !TextUtils.isEmpty(item.getTitleFull()))) {
            setTitle(item != null ? item.getTitleFull() : null);
        }
        mWatchHeader.bindWatchVideo(item);

        // LOADING STILL: a DIFFERENT video was just set on this (reused) view. The texture still
        // shows the previous video's last frame and the new audio starts as soon as it buffers,
        // so cover the stale frame with the new video's thumbnail until ITS first frame renders
        // (YouTube does exactly this). Also gives the very first open a thumbnail instead of black.
        runOnUiThread(() -> maybeShowLoadingStill(item));

        // LOADING SKELETON: a new video is being set on the view and its related feed hasn't landed
        // yet. Covers the FIRST open too (clearSuggestions only fires on subsequent loads).
        if (item != null && !mWatchSuggestions.hasRelated()) {
            runOnUiThread(mWatchSuggestions::showRelatedSkeleton);
        }

        // CASTING: an active session claims every newly selected video (see CastPanel.maybeRouteVideoToCast).
        if (item != null && item.videoId != null) {
            final String videoId = item.videoId;
            runOnUiThread(() -> mCast.maybeRouteVideoToCast(videoId));
        }
    }

    @Override
    public Video getVideo() {
        return mExoPlayerController != null ? mExoPlayerController.getVideo() : null;
    }

    // finish()/finishReally() are inherited from MobileActivity/MotherActivity, which already
    // implement the PlayerManager contract (parent-aware back navigation via ViewManager). No
    // override needed here; player resource cleanup happens in onDestroy() above.

    @Override
    public void showBackground(String url) {
        // TODO Wave N: idle/loading background art (no UriBackgroundManager equivalent yet).
    }

    @Override
    public void showBackgroundColor(int colorResId) {
        // TODO Wave N: idle/loading background art.
    }

    @Override
    public void resetPlayerState() {
        if (mExoPlayerController != null) {
            mExoPlayerController.resetPlayerState();
        }
    }

    @Override
    public boolean isEmbed() {
        return false;
    }

    /**
     * NEWTUBE(diagnostics): debug-only per-chunk load logging under tag {@code NetPath}. media3's
     * stock {@code EventLogger} prints loadError only - loadStarted/loadCompleted (bytes, duration,
     * media position per chunk) never reach logcat with it. One dense line per event:
     * {@code load[S|C|X|E] <dataType>/<trackType> <uri-tail> bytes=<n> ms=<n> pos=<n>}
     * (S=started, C=completed, X=canceled, E=error; E appends the exception class+message).
     * Registered next to EventLogger in {@link #createPlayerObjects()} behind the same
     * {@code BuildConfig.DEBUG} gate. Uses android.util.Log directly so lines always reach logcat.
     */
    private static final class NetPathLoadListener implements androidx.media3.exoplayer.analytics.AnalyticsListener {
        private final Context mContext;

        NetPathLoadListener(Context context) {
            mContext = context.getApplicationContext();
        }

        @Override
        public void onLoadStarted(EventTime eventTime, androidx.media3.exoplayer.source.LoadEventInfo loadEventInfo,
                androidx.media3.exoplayer.source.MediaLoadData mediaLoadData, int retryCount) {
            log("load[S]", loadEventInfo, mediaLoadData, null);
        }

        @Override
        public void onLoadCompleted(EventTime eventTime, androidx.media3.exoplayer.source.LoadEventInfo loadEventInfo,
                androidx.media3.exoplayer.source.MediaLoadData mediaLoadData) {
            log("load[C]", loadEventInfo, mediaLoadData, null);
        }

        @Override
        public void onLoadCanceled(EventTime eventTime, androidx.media3.exoplayer.source.LoadEventInfo loadEventInfo,
                androidx.media3.exoplayer.source.MediaLoadData mediaLoadData) {
            log("load[X]", loadEventInfo, mediaLoadData, null);
        }

        @Override
        public void onLoadError(EventTime eventTime, androidx.media3.exoplayer.source.LoadEventInfo loadEventInfo,
                androidx.media3.exoplayer.source.MediaLoadData mediaLoadData, java.io.IOException error,
                boolean wasCanceled) {
            log("load[E]", loadEventInfo, mediaLoadData, error);
        }

        @Override
        public void onPositionDiscontinuity(EventTime eventTime,
                androidx.media3.common.Player.PositionInfo oldPosition,
                androidx.media3.common.Player.PositionInfo newPosition, int reason) {
            android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                    com.liskovsoft.smartyoutubetv2.common.misc.NetPath.context()
                            + " position-discontinuity reason=" + discontinuityReason(reason)
                            + " from=" + oldPosition.positionMs + " to=" + newPosition.positionMs
                            + " delta=" + (newPosition.positionMs - oldPosition.positionMs));
        }

        @Override
        public void onDownstreamFormatChanged(EventTime eventTime,
                androidx.media3.exoplayer.source.MediaLoadData mediaLoadData) {
            androidx.media3.common.Format format = mediaLoadData.trackFormat;
            if (format == null) {
                return;
            }
            android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                    com.liskovsoft.smartyoutubetv2.common.misc.NetPath.context()
                            + " track-selected type=" + mediaLoadData.trackType
                            + " id=" + com.liskovsoft.smartyoutubetv2.common.misc.NetPath.trunc(format.id, 32)
                            + " mime=" + format.sampleMimeType
                            + " bitrate=" + format.bitrate
                            + " size=" + format.width + 'x' + format.height
                            + " fps=" + format.frameRate);
        }

        private void log(String event,
                androidx.media3.exoplayer.source.LoadEventInfo info,
                androidx.media3.exoplayer.source.MediaLoadData data,
                @Nullable Exception error) {
            StringBuilder line = new StringBuilder(
                    com.liskovsoft.smartyoutubetv2.common.misc.NetPath.context())
                    .append(' ').append(event)
                    .append(" lid=").append(info.loadTaskId)
                    .append(' ').append(data.dataType).append('/').append(data.trackType)
                    .append(" host=").append(info.uri.getHost())
                    .append(' ').append(uriTail(info.uri))
                    .append(" req=").append(info.dataSpec.position).append('+').append(info.dataSpec.length)
                    .append(" bytes=").append(info.bytesLoaded)
                    .append(" ms=").append(info.loadDurationMs)
                    .append(" pos=").append(data.mediaStartTimeMs)
                    .append(" net=").append(activeNetwork());
            appendResponseSummary(line, info.responseHeaders);
            if (error != null) {
                // Errors get the request's byte range plus the URL's declared length/version
                // params: a req beyond clen, or an lmt that differs between /player mints, each
                // pin a distinct failure mode of a deterministic per-range 403 (seen on-device).
                if (info.uri.isHierarchical()) {
                    appendQueryParam(line, info.uri, "clen");
                    appendQueryParam(line, info.uri, "lmt");
                }
                line.append(' ').append(error.getClass().getSimpleName()).append(": ")
                        .append(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.trunc(error.getMessage(), 120));
                android.util.Log.w(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG, line.toString());
                // On HTTP errors log the rejection body plus a replay-useful but credential-safe
                // URL fingerprint. Complete googlevideo URLs contain signed credentials and must
                // never enter logcat.
                androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException http =
                        findInvalidResponseCode(error);
                if (http != null) {
                    StringBuilder detail = new StringBuilder(
                            com.liskovsoft.smartyoutubetv2.common.misc.NetPath.context())
                            .append(" load[E-http] code=").append(http.responseCode);
                    byte[] body = http.responseBody;
                    if (body != null && body.length > 0) {
                        detail.append(" body[").append(body.length).append("] hash=")
                                .append(fingerprint(body)).append(" text=").append(printable(body, 240));
                    }
                    android.util.Log.w(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG, detail.toString());
                    android.util.Log.w(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG,
                            com.liskovsoft.smartyoutubetv2.common.misc.NetPath.context()
                                    + " load[E-request] " + safeRequestFingerprint(info));
                }
            } else {
                android.util.Log.d(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.TAG, line.toString());
            }
        }

        private static void appendResponseSummary(StringBuilder line,
                java.util.Map<String, java.util.List<String>> headers) {
            if (headers == null || headers.isEmpty()) {
                line.append(" responseHeaders=none");
                return;
            }
            line.append(" responseHeaders=y");
            appendHeader(line, headers, "content-length", "respLen");
            appendHeader(line, headers, "content-range", "contentRange");
            appendHeader(line, headers, "accept-ranges", "acceptRanges");
            appendHeader(line, headers, "content-encoding", "encoding");
            appendHeader(line, headers, "server", "server");
        }

        private static void appendHeader(StringBuilder line,
                java.util.Map<String, java.util.List<String>> headers,
                String wantedName, String logName) {
            for (java.util.Map.Entry<String, java.util.List<String>> entry : headers.entrySet()) {
                if (entry.getKey() != null && wantedName.equalsIgnoreCase(entry.getKey())
                        && entry.getValue() != null && !entry.getValue().isEmpty()) {
                    line.append(' ').append(logName).append('=')
                            .append(com.liskovsoft.smartyoutubetv2.common.misc.NetPath.trunc(
                                    entry.getValue().get(0), 80));
                    return;
                }
            }
        }

        private static String discontinuityReason(int reason) {
            switch (reason) {
                case androidx.media3.common.Player.DISCONTINUITY_REASON_AUTO_TRANSITION:
                    return "auto";
                case androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK:
                    return "seek";
                case androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT:
                    return "seek-adjust";
                case androidx.media3.common.Player.DISCONTINUITY_REASON_SKIP:
                    return "skip";
                case androidx.media3.common.Player.DISCONTINUITY_REASON_REMOVE:
                    return "remove";
                case androidx.media3.common.Player.DISCONTINUITY_REASON_INTERNAL:
                    return "internal";
                default:
                    return Integer.toString(reason);
            }
        }

        private String activeNetwork() {
            return com.liskovsoft.smartyoutubetv2.common.misc.NetPath.networkId(mContext);
        }

        /** Last path segment plus the identifying query params (itag/range/sq/rn), max ~80 chars. */
        private static String uriTail(android.net.Uri uri) {
            StringBuilder tail = new StringBuilder();
            String segment = uri.getLastPathSegment();
            tail.append(segment != null ? segment : uri);
            if (uri.isHierarchical()) {
                appendQueryParam(tail, uri, "itag");
                appendQueryParam(tail, uri, "range");
                appendQueryParam(tail, uri, "sq");
                appendQueryParam(tail, uri, "rn");
            }
            return tail.length() <= 80 ? tail.toString() : tail.substring(0, 80);
        }

        private static void appendQueryParam(StringBuilder tail, android.net.Uri uri, String name) {
            String value = uri.getQueryParameter(name);
            if (value != null) {
                tail.append(' ').append(name).append('=').append(value);
            }
        }

        private static String safeRequestFingerprint(
                androidx.media3.exoplayer.source.LoadEventInfo info) {
            android.net.Uri uri = info.uri;
            StringBuilder result = new StringBuilder("host=").append(uri.getHost())
                    .append(" req=").append(info.dataSpec.position).append('+').append(info.dataSpec.length);
            appendQueryParam(result, uri, "itag");
            appendQueryParam(result, uri, "c");
            appendQueryParam(result, uri, "cver");
            appendQueryParam(result, uri, "range");
            String expire = uri.getQueryParameter("expire");
            if (expire != null) {
                try {
                    long remaining = Long.parseLong(expire) - System.currentTimeMillis() / 1_000L;
                    result.append(" expireInSec=").append(remaining);
                } catch (NumberFormatException ignored) {
                    result.append(" expire=invalid");
                }
            }
            result.append(" ipBound=").append(uri.getQueryParameter("ip") != null ? 'y' : 'n')
                    .append(" pot=").append(uri.getQueryParameter("pot") != null ? 'y' : 'n');
            return result.toString();
        }

        @Nullable
        private static androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
                findInvalidResponseCode(Throwable error) {
            for (Throwable e = error; e != null; e = e.getCause()) {
                if (e instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
                    return (androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) e;
                }
            }
            return null;
        }

        /** Body bytes as one logcat-safe line: printable ASCII kept, everything else becomes '.'. */
        private static String printable(byte[] body, int max) {
            int n = Math.min(body.length, max);
            StringBuilder sb = new StringBuilder(n);
            for (int i = 0; i < n; i++) {
                char c = (char) (body[i] & 0xFF);
                sb.append(c >= 0x20 && c < 0x7F ? c : '.');
            }
            if (body.length > max) {
                sb.append("...");
            }
            return sb.toString();
        }

        private static String fingerprint(byte[] value) {
            try {
                java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
                byte[] hash = digest.digest(value);
                StringBuilder result = new StringBuilder(10);
                for (int i = 0; i < 5; i++) {
                    result.append(String.format(Locale.US, "%02x", hash[i] & 0xff));
                }
                return result.toString();
            } catch (java.security.NoSuchAlgorithmException e) {
                return Integer.toHexString(java.util.Arrays.hashCode(value));
            }
        }
    }
}
