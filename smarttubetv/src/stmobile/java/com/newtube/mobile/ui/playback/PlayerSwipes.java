package com.newtube.mobile.ui.playback;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;
import com.liskovsoft.smartyoutubetv2.tv.BuildConfig;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.MagneticDrag;

/**
 * NEWTUBE(gestures): the player's swipes (PlayerContainerLayout.SwipeListener, issue #12).
 * Portrait: down minimizes, up goes fullscreen. Fullscreen: down comes back out, and up/down on
 * the left or right 3/8 sets the brightness or the volume. Sideways anywhere seeks, like a
 * drag on the seek bar. Nothing starts while the finger holds 2x, a seek bar drag or a morph
 * is under way, or the player is in PiP.
 *
 * <p>The minimize drag's own movement (the morph onto the mini card) stays in
 * {@link MobilePlaybackActivity}.</p>
 */
final class PlayerSwipes implements PlayerContainerLayout.SwipeListener {
    private static final int SWIPE_MINIMIZE = 1;
    private static final int SWIPE_ENTER_FULLSCREEN = 2;
    private static final int SWIPE_EXIT_FULLSCREEN = 3;
    private static final int SWIPE_BRIGHTNESS = 4;
    private static final int SWIPE_VOLUME = 5;
    private static final int SWIPE_SEEK = 6;
    /**
     * Fullscreen: this share of the screen on the left (brightness) and the right (volume) - the
     * zones of ReVanced's swipe controls, which most people who swipe on YouTube learned them from.
     * The quarter between them keeps YouTube's swipe down out of fullscreen.
     */
    private static final float LEVEL_ZONE = 3f / 8f;
    /** The fullscreen swipes stick and click like the minimize one; a flick this fast (dp/s) goes at once. */
    private static final float FULLSCREEN_FLICK_DP = 800f;
    static final long FULLSCREEN_ROTATION_WAIT_MS = 700;
    /**
     * YouTube 21.18, measured: dragged down, the fullscreen video shrinks to 95% within ~38 dp and
     * slides down until 30% of its height, where it stops dead.
     */
    private static final float FULLSCREEN_PULL_SCALE = 0.95f;
    private static final float FULLSCREEN_PULL_SCALE_DP = 38f;
    private static final float FULLSCREEN_PULL_MAX = 0.3f;

    private final MobilePlaybackActivity mActivity;
    @Nullable private ImageView mLevelIcon;
    @Nullable private LevelBar mLevelBar;
    /** Null until {@link #setupLevels}. */
    private SwipeLevels mSwipeLevels;
    private float mSwipeDownRawX;
    /** Finger travel when a level swipe was recognized: the level starts moving from there. */
    private float mSwipeStartDy;
    @Nullable
    private MagneticDrag mFullscreenMagnet;
    /** SWIPE_ENTER_FULLSCREEN / SWIPE_EXIT_FULLSCREEN while one is under the finger or settling. */
    private int mFullscreenSwipe;
    @Nullable
    private ValueAnimator mFullscreenSettle;

    PlayerSwipes(MobilePlaybackActivity activity) {
        mActivity = activity;
    }

    void bindViews() {
        mLevelIcon = mActivity.findViewById(R.id.mobile_player_level_icon);
        mLevelBar = mActivity.findViewById(R.id.mobile_player_level_bar);
    }

    void setupLevels() {
        mSwipeLevels = new SwipeLevels(mActivity, mActivity.getWindow(), mActivity.mContainer,
                new SwipeLevels.Pill() {
            /**
             * Shown or fading in. Every move of the finger updates the level, and a fade restarted
             * that often never gets past its first frame: the pill stayed invisible until the
             * finger stopped.
             */
            private boolean mShown;

            @Override
            public void showLevel(int iconRes, float level) {
                if (mLevelIcon != null && mLevelBar != null) {
                    mLevelIcon.setImageResource(iconRes);
                    mLevelBar.setLevel(level);
                }
                if (!mShown) {
                    mShown = true;
                    MobilePlaybackActivity.fadePill(mActivity.mLevelPill, true);
                }
            }

            @Override
            public void hideLevel() {
                mShown = false;
                MobilePlaybackActivity.fadePill(mActivity.mLevelPill, false);
            }
        });
    }

    void onPipModeChanged(boolean inPip) {
        if (mSwipeLevels != null) {
            if (inPip) {
                mSwipeLevels.cancel();
            }
            updateSwipeBrightness(); // NEWTUBE(gestures): only fullscreen in front keeps it
        }
    }

    @Override
    public int onSwipeStart(int direction, float downRawX, float downRawY, float dx, float dy) {
        if (mActivity.mClosing || mActivity.mIsInPip || mActivity.mPipEnterPending
                || mActivity.mScrubbing || mActivity.mBackPreview
                || mFullscreenSwipe != 0 || mActivity.mVideoArea == null
                || (mActivity.mExoPlayerController != null && mActivity.mExoPlayerController.isHoldSpeedOn())) {
            return PlayerContainerLayout.SWIPE_NONE;
        }
        mSwipeDownRawX = downRawX;
        boolean vertical = direction == PlayerContainerLayout.UP || direction == PlayerContainerLayout.DOWN;
        if (!vertical) {
            return beginSeekSwipe(downRawX + dx);
        }
        if (!mActivity.isLandscape()) {
            if (direction == PlayerContainerLayout.DOWN) {
                return mActivity.canStartDismissDrag() ? SWIPE_MINIMIZE : PlayerContainerLayout.SWIPE_NONE;
            }
            return beginFullscreenSwipe(SWIPE_ENTER_FULLSCREEN);
        }
        int level = levelSwipeAt(downRawX);
        if (level != PlayerContainerLayout.SWIPE_NONE) {
            mSwipeStartDy = dy;
            mActivity.hideControls();
            mSwipeLevels.begin(level == SWIPE_VOLUME ? SwipeLevels.VOLUME : SwipeLevels.BRIGHTNESS,
                    mActivity.mVideoArea.getHeight());
            return level;
        }
        return direction == PlayerContainerLayout.DOWN
                ? beginFullscreenSwipe(SWIPE_EXIT_FULLSCREEN) : PlayerContainerLayout.SWIPE_NONE;
    }

    @Override
    public void onSwipeMove(int swipe, float dx, float dy) {
        switch (swipe) {
            case SWIPE_MINIMIZE:
                mActivity.onDismissDrag(Math.max(0f, dy));
                break;
            case SWIPE_ENTER_FULLSCREEN:
            case SWIPE_EXIT_FULLSCREEN:
                if (mFullscreenSwipe == swipe) { // else a configuration change ended it under the finger
                    fullscreenMagnet().move(Math.max(0f, swipe == SWIPE_ENTER_FULLSCREEN ? -dy : dy));
                }
                break;
            case SWIPE_BRIGHTNESS:
            case SWIPE_VOLUME:
                mSwipeLevels.move(mSwipeStartDy - dy);
                break;
            case SWIPE_SEEK:
                mActivity.mTimeBar.moveSwipeScrub(mSwipeDownRawX + dx);
                break;
            default:
                break;
        }
    }

    @Override
    public void onSwipeReleased(int swipe, float dx, float dy, float xVelocity, float yVelocity) {
        switch (swipe) {
            case SWIPE_MINIMIZE:
                mActivity.onDismissDragReleased(Math.max(0f, dy), yVelocity);
                break;
            case SWIPE_ENTER_FULLSCREEN:
            case SWIPE_EXIT_FULLSCREEN:
                if (mFullscreenSwipe == swipe) {
                    boolean up = swipe == SWIPE_ENTER_FULLSCREEN;
                    fullscreenMagnet().move(Math.max(0f, up ? -dy : dy));
                    endFullscreenSwipe(up ? -yVelocity : yVelocity);
                }
                break;
            case SWIPE_BRIGHTNESS:
            case SWIPE_VOLUME:
                mSwipeLevels.move(mSwipeStartDy - dy);
                mSwipeLevels.end();
                break;
            case SWIPE_SEEK:
                mActivity.mTimeBar.moveSwipeScrub(mSwipeDownRawX + dx);
                mActivity.mTimeBar.stopSwipeScrub(false);
                break;
            default:
                break;
        }
    }

    @Override
    public void onSwipeCancelled(int swipe) {
        switch (swipe) {
            case SWIPE_MINIMIZE:
                mActivity.onDismissDragCancelled();
                break;
            case SWIPE_ENTER_FULLSCREEN:
            case SWIPE_EXIT_FULLSCREEN:
                if (mFullscreenSwipe == swipe) {
                    fullscreenMagnet().finish();
                    settleFullscreenPull();
                }
                break;
            case SWIPE_BRIGHTNESS:
            case SWIPE_VOLUME:
                mSwipeLevels.end();
                break;
            case SWIPE_SEEK:
                mActivity.mTimeBar.stopSwipeScrub(true);
                break;
            default:
                break;
        }
    }

    /** Fullscreen: SWIPE_BRIGHTNESS / SWIPE_VOLUME for a swipe that began at {@code rawX}, if any. */
    private int levelSwipeAt(float rawX) {
        if (!PlayerGesturePrefs.isLevelSwipesOn(mActivity) || mActivity.mCast.isOverlayShown()) {
            return PlayerContainerLayout.SWIPE_NONE;
        }
        int[] at = new int[2];
        mActivity.mContainer.getLocationOnScreen(at);
        float width = Math.max(1, mActivity.mContainer.getWidth());
        float x = (rawX - at[0]) / width;
        if (x < LEVEL_ZONE && mSwipeLevels.canSwipe(SwipeLevels.BRIGHTNESS)) {
            return SWIPE_BRIGHTNESS;
        }
        if (x > 1f - LEVEL_ZONE && mSwipeLevels.canSwipe(SwipeLevels.VOLUME)) {
            return SWIPE_VOLUME;
        }
        return PlayerContainerLayout.SWIPE_NONE;
    }

    /**
     * Sideways: the seek bar's own drag, from anywhere on the video - the controls come up, step
     * aside for the bar, and the time and chapter under the dot show in the pill, as when the bar
     * is dragged. Not from the screen's side edges, where gesture navigation's Back begins.
     */
    private int beginSeekSwipe(float rawX) {
        if (!PlayerGesturePrefs.isSeekSwipeOn(mActivity) || mActivity.mPlayer == null
                || mActivity.mExoPlayerController == null
                || mActivity.mTimeBar == null || mActivity.mCast.isOverlayShown()
                || mActivity.mMorphAnimator != null || mActivity.mMorphFraction != 0f
                || mActivity.mContainer.isInSideSystemGestureBand(mSwipeDownRawX)) {
            return PlayerContainerLayout.SWIPE_NONE;
        }
        long duration = mActivity.getDurationMs();
        if (duration <= 0) {
            return PlayerContainerLayout.SWIPE_NONE;
        }
        if (!mActivity.mControlsVisible) {
            mActivity.showControlsInternal(true);
        }
        // The bar only follows playback while the controls are up: bring it to now first.
        mActivity.mTimeBar.setDuration(duration);
        mActivity.mTimeBar.setPosition(Math.max(mActivity.mExoPlayerController.getPositionMs(), 0));
        return mActivity.mTimeBar.startSwipeScrub(rawX) ? SWIPE_SEEK : PlayerContainerLayout.SWIPE_NONE;
    }

    /**
     * Up into fullscreen from the portrait page, or down out of it. Coming down moves the way
     * YouTube 21.18's does (measured): the video shrinks a little and slides down with the finger,
     * stopping at 30% of its height. Going up, YouTube shows nothing until the rotation; here the
     * page slides up beneath the video as far, so the finger sees where it is going. Both stick and
     * let go with the minimize drag's click at the same 72 dp (YouTube: ~70 dp up, ~150 dp down,
     * no haptics); past it, letting go rotates - the fullscreen button's own toggle.
     */
    private int beginFullscreenSwipe(int swipe) {
        if (mActivity.mPlayer == null || mActivity.mMorphAnimator != null || mActivity.mMorphFraction != 0f) {
            return PlayerContainerLayout.SWIPE_NONE;
        }
        if (mFullscreenSettle != null) {
            mFullscreenSettle.cancel();
            mFullscreenSettle = null;
        }
        mFullscreenSwipe = swipe;
        mActivity.hideControls();
        fullscreenMagnet().start();
        return swipe;
    }

    private MagneticDrag fullscreenMagnet() {
        if (mFullscreenMagnet == null) {
            mFullscreenMagnet = new MagneticDrag(mActivity.mContainer, MobilePlaybackActivity.MINIMIZE_PULL,
                    this::applyFullscreenPull);
        }
        return mFullscreenMagnet;
    }

    /** {@code px} along the finger's way (up to enter, down to leave); 0 = at rest. */
    private void applyFullscreenPull(float px) {
        if (mActivity.mVideoArea == null || mFullscreenSwipe == 0) {
            return;
        }
        float pulled = Math.min(Math.max(0f, px), mActivity.mVideoArea.getHeight() * FULLSCREEN_PULL_MAX);
        if (mFullscreenSwipe == SWIPE_ENTER_FULLSCREEN) {
            // The page passes under the video box: the watch column draws that box last.
            View page = mActivity.findViewById(R.id.mobile_watch_area);
            if (page != null) {
                page.setTranslationY(-pulled);
            }
            return;
        }
        float shrink = Math.min(1f, pulled
                / (FULLSCREEN_PULL_SCALE_DP * mActivity.getResources().getDisplayMetrics().density));
        float scale = 1f - (1f - FULLSCREEN_PULL_SCALE) * shrink;
        mActivity.mVideoArea.setPivotX(mActivity.mVideoArea.getWidth() / 2f);
        mActivity.mVideoArea.setPivotY(0f);
        mActivity.mVideoArea.setScaleX(scale);
        mActivity.mVideoArea.setScaleY(scale);
        mActivity.mVideoArea.setTranslationY(pulled);
    }

    /** {@code velocity}: px/s toward the swipe's goal (negative = flicked back). */
    private void endFullscreenSwipe(float velocity) {
        MagneticDrag magnet = fullscreenMagnet();
        boolean detached = magnet.isDetached();
        magnet.finish();
        boolean go;
        if (detached) {
            go = velocity >= -1200f; // past the click it goes, unless flicked back
        } else {
            go = velocity > FULLSCREEN_FLICK_DP * mActivity.getResources().getDisplayMetrics().density;
            if (go) {
                Haptics.threshold(mActivity.mContainer, true);
            }
        }
        if (!go) {
            settleFullscreenPull();
            return;
        }
        // The pull stays as it is through the rotation (its snapshot is the first frame), and the
        // new orientation's layout puts the video back at rest (onFullscreenSwipeConfigured).
        if (BuildConfig.DEBUG) {
            NetPath.log("gesture fullscreen " + (mFullscreenSwipe == SWIPE_ENTER_FULLSCREEN ? "enter" : "exit")
                    + " detached=" + detached);
        }
        boolean landscapeNow = mActivity.isLandscape();
        mActivity.toggleFullscreen();
        // The rotation's configuration change arrives a few frames later. If none comes (a window
        // whose orientation requests are ignored - large screens on Android 16), rest here.
        mActivity.mContainer.postDelayed(() -> {
            if (mFullscreenSwipe != 0 && mActivity.isLandscape() == landscapeNow) {
                settleFullscreenPull();
            }
        }, FULLSCREEN_ROTATION_WAIT_MS);
    }

    /** Back to rest, at the decelerating pace a released minimize drag returns with. */
    private void settleFullscreenPull() {
        if (mActivity.mVideoArea == null) {
            mFullscreenSwipe = 0;
            return;
        }
        if (mFullscreenSettle != null) {
            mFullscreenSettle.cancel();
        }
        float from = fullscreenMagnet().position();
        ValueAnimator settle = ValueAnimator.ofFloat(from, 0f);
        settle.setDuration(180);
        settle.setInterpolator(new android.view.animation.DecelerateInterpolator());
        settle.addUpdateListener(a -> applyFullscreenPull((float) a.getAnimatedValue()));
        settle.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                mCancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (mFullscreenSettle == animation) {
                    mFullscreenSettle = null;
                }
                if (!mCancelled) {
                    resetFullscreenPull();
                }
            }
        });
        mFullscreenSettle = settle;
        settle.start();
    }

    private void resetFullscreenPull() {
        if (mFullscreenSettle != null) {
            mFullscreenSettle.cancel();
            mFullscreenSettle = null;
        }
        if (mFullscreenMagnet != null) {
            mFullscreenMagnet.finish(); // a configuration change mid-drag: its catch-up spring stops too
        }
        if (mFullscreenSwipe != 0) {
            View page = mActivity.findViewById(R.id.mobile_watch_area);
            if (page != null) {
                page.setTranslationY(0f);
            }
            if (mActivity.mVideoArea != null) {
                mActivity.mVideoArea.setScaleX(1f);
                mActivity.mVideoArea.setScaleY(1f);
                mActivity.mVideoArea.setTranslationY(0f);
            }
        }
        mFullscreenSwipe = 0;
    }

    /**
     * The orientation changed (or the player came back to the front): a fullscreen swipe's pull
     * comes off, and the swiped brightness holds only while the player is fullscreen in front.
     */
    void onFullscreenSwipeConfigured() {
        resetFullscreenPull();
        updateSwipeBrightness();
    }

    void updateSwipeBrightness() {
        if (mSwipeLevels != null) {
            mSwipeLevels.setBrightnessActive(mActivity.isLandscape() && !mActivity.mIsInPip
                    && !mActivity.mPipEnterPending);
        }
    }
}
