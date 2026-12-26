package com.newtube.mobile.ui.playback;

import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.media3.exoplayer.SeekParameters;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Motion;

import java.util.ArrayList;
import java.util.List;

/**
 * The current video's chapters (NEWTUBE(chapters), issue #13). Data = the isChapters() suggestions
 * group. UI, as in YouTube: a mark on the time bar at every chapter start, the playing chapter's
 * title above the bar (tap = the Chapters list, {@link ChaptersSheet}), and while dragging the bar
 * the title of the chapter under the finger in its place (the player's scrub pill, {@link #titleAt}).
 */
final class ChaptersUi {

    private final MobilePlaybackActivity mActivity;
    private final PlayerSheets mSheets;

    /**
     * A chapter jump never lands before the chapter's start (the player-wide default may land 5 s
     * early, which would play the end of the previous chapter and name it above the bar): the
     * start itself, or a keyframe at most 2 s into the chapter when there is one.
     */
    private static final SeekParameters CHAPTER_SEEK_PARAMETERS =
            new SeekParameters(/* toleranceBeforeUs= */ 0, /* toleranceAfterUs= */ 2_000_000);

    /** Chapters of the current video (Video.isChapter items from the suggestions pipeline). */
    private final List<Video> mChapterVideos = new ArrayList<>();
    /**
     * NEWTUBE(chapters, issue #13): above the seek bar while the controls are up and the bar is not
     * being dragged - the playing chapter's title; a tap opens the Chapters list (ChaptersSheet).
     */
    private TextView mChapterButton;
    /** The chapter mChapterButton shows (-1 = hidden), so the progress tick only writes on a change. */
    private int mChapterButtonIndex = -1;
    /** The open Chapters list, closed when the chapters change (autoplay): its rows would seek the next video. */
    @Nullable private BottomSheetDialog mChaptersSheet;

    ChaptersUi(MobilePlaybackActivity activity, PlayerSheets sheets) {
        mActivity = activity;
        mSheets = sheets;
    }

    /** The chapter line above the seek bar, found with the screen's other views. */
    void bind(TextView chapterButton) {
        mChapterButton = chapterButton;
        mChapterButton.setOnClickListener(v -> {
            float controlsAlpha = mActivity.mControlsRoot != null ? mActivity.mControlsRoot.getAlpha() : 1f;
            if (canOpenChaptersOnTap(mActivity.mControlsVisible, mActivity.mScrubChromeHidden, mActivity.mScrubbing, controlsAlpha)) {
                showChaptersSheet();
            }
        });
    }

    /** Only allow chapter sheet opens while controls are visibly settled and not hidden for scrub. */
    static boolean canOpenChaptersOnTap(boolean controlsVisible, boolean scrubChromeHidden,
            boolean scrubbing, float controlsAlpha) {
        return controlsVisible && !scrubChromeHidden && !scrubbing && controlsAlpha >= 0.9f;
    }

    @Nullable
    View getButton() {
        return mChapterButton;
    }

    /** Hidden or fading controls must not take its taps. */
    void setButtonClickable(boolean clickable) {
        if (mChapterButton != null) {
            mChapterButton.setClickable(clickable);
        }
    }

    /** Store the current video's chapters (null/empty clears them). */
    void setChapters(List<Video> chapters) {
        if (mChaptersSheet != null && !sameChapters(mChapterVideos, chapters)) {
            mChaptersSheet.dismiss();
            mChaptersSheet = null;
        }

        mChapterVideos.clear();

        if (chapters != null && !chapters.isEmpty()) {
            mChapterVideos.addAll(chapters);
        }

        updateChapterMarks();
        mChapterButtonIndex = -1;
        updateChapterButton(mActivity.mExoPlayerController != null ? mActivity.mExoPlayerController.getPositionMs() : 0);
    }

    /** Same starts and titles: a re-delivered document of the same video, not a new chapter list. */
    private static boolean sameChapters(List<Video> current, @Nullable List<Video> incoming) {
        int size = incoming != null ? incoming.size() : 0;
        if (current.size() != size) {
            return false;
        }
        for (int i = 0; i < size; i++) {
            Video a = current.get(i);
            Video b = incoming.get(i);
            if (a.startTimeMs != b.startTimeMs || !TextUtils.equals(a.title, b.title)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The chapter line sits right above the seek row, and on a narrow portrait player (a 360 dp wide
     * phone's 16:9 box is ~202 dp tall) it reaches up into the previous / play buttons: a long title
     * would slide under them and take their taps. Its width is capped to end short of any transport
     * button whose height it shares (layout positions, so the controls' fade-in motion can't move it).
     */
    void fitChapterButton() {
        if (mChapterButton == null || !(mChapterButton.getParent() instanceof View)) {
            return;
        }

        View line = (View) mChapterButton.getParent();
        int lineBottom = offsetInControls(line, false) + line.getHeight();
        int lineTop = lineBottom - Math.max(mChapterButton.getMinHeight(), mChapterButton.getHeight());
        int buttonLeft = offsetInControls(line, true)
                + ((ViewGroup.MarginLayoutParams) mChapterButton.getLayoutParams()).getMarginStart();

        int maxWidth = Integer.MAX_VALUE;
        for (View control : new View[] {mActivity.mPrevButton, mActivity.mPlayPauseButton, mActivity.mNextButton}) {
            if (control == null || control.getVisibility() != View.VISIBLE) {
                continue;
            }
            // Grazing the touch box around the previous / next circles is fine
            // (bg_mobile_player_skip); the center circle is its whole box.
            int inset = control == mActivity.mPlayPauseButton ? 0 : mActivity.dp(4);
            int controlBottom = offsetInControls(control, false) + control.getHeight() - inset;
            int controlLeft = offsetInControls(control, true) + inset;
            if (controlBottom > lineTop && controlLeft > buttonLeft) {
                maxWidth = Math.min(maxWidth, Math.max(mActivity.dp(64), controlLeft - buttonLeft - mActivity.dp(8)));
            }
        }

        if (mChapterButton.getMaxWidth() != maxWidth) {
            mChapterButton.setMaxWidth(maxWidth);
        }
    }

    /** {@code view}'s left (or top) edge relative to mControlsRoot, from layout positions only. */
    private int offsetInControls(View view, boolean horizontal) {
        int offset = 0;
        View current = view;
        while (current != null && current != mActivity.mControlsRoot) {
            offset += horizontal ? current.getLeft() : current.getTop();
            current = current.getParent() instanceof View ? (View) current.getParent() : null;
        }
        return offset;
    }

    /** The seek bar's chapter gaps: one per chapter start after the first. */
    private void updateChapterMarks() {
        if (mActivity.mTimeBar == null) {
            return;
        }

        long[] starts = new long[mChapterVideos.size()];
        for (int i = 0; i < starts.length; i++) {
            starts[i] = mChapterVideos.get(i).startTimeMs;
        }
        mActivity.mTimeBar.setChapterStarts(starts);
    }

    /** The chapter playing at {@code positionMs}: an index into mChapterVideos, -1 if none. */
    private int chapterIndexAt(long positionMs) {
        int index = -1;
        for (int i = 0; i < mChapterVideos.size(); i++) {
            if (mChapterVideos.get(i).startTimeMs <= positionMs) {
                index = i;
            } else {
                break;
            }
        }
        return index;
    }

    /** The title of the chapter at {@code positionMs}, {@code null} if none. */
    @Nullable
    String titleAt(long positionMs) {
        int index = chapterIndexAt(positionMs);
        return index >= 0 ? mChapterVideos.get(index).title : null;
    }

    /**
     * The playing chapter's title after the time ("· Title >"); hidden without chapters. While the
     * bar is dragged the whole row is faded aside, so it keeps what it showed.
     */
    void updateChapterButton(long positionMs) {
        if (mChapterButton == null) {
            return;
        }

        int index = chapterIndexAt(positionMs);
        if (index >= 0 && TextUtils.isEmpty(mChapterVideos.get(index).title)) {
            index = -1;
        }

        if (index < 0) {
            mChapterButtonIndex = -1;
            mChapterButton.setVisibility(View.GONE);
            return;
        }

        if (index != mChapterButtonIndex) {
            boolean changed = mChapterButtonIndex >= 0 && mChapterButton.getVisibility() == View.VISIBLE;
            mChapterButtonIndex = index;
            String title = mChapterVideos.get(index).title;
            CharSequence text = mActivity.getString(R.string.mobile_player_chapter_title, title);
            mChapterButton.setContentDescription(mActivity.getString(R.string.mobile_player_chapter_button, title));
            if (changed && mActivity.mControlsVisible && !mActivity.mScrubbing) {
                // Playback moved into the next chapter under the reader's eyes: a quick fade-through.
                crossfadeText(mChapterButton, text);
            } else {
                mChapterButton.animate().cancel(); // a pending fade-through would put its text back
                mChapterButton.setAlpha(1f);
                mChapterButton.setText(text);
            }
        }
        mChapterButton.setVisibility(View.VISIBLE);
    }

    /** Fade {@code view} out, swap its text, fade it back in (Motion's fade-through timing). */
    private static void crossfadeText(TextView view, CharSequence text) {
        view.animate().cancel();
        view.animate().alpha(0f).setDuration(Motion.FADE_OUT_MS).setInterpolator(Motion.STANDARD_ACCELERATE)
                .withEndAction(() -> {
                    view.setText(text);
                    view.animate().alpha(1f).setDuration(Motion.FADE_IN_MS)
                            .setInterpolator(Motion.STANDARD_DECELERATE).start();
                }).start();
    }

    /**
     * The Chapters list over the player. In portrait it stops at the bottom of the video, like the
     * comments panel, so the chapter being picked stays in view; fullscreen gets the usual sheet.
     */
    private void showChaptersSheet() {
        if (mChapterVideos.isEmpty()) {
            return;
        }
        mActivity.cancelAutoHide();

        mActivity.releaseImageRequests("chapters-sheet"); // like the chat sheet: its frames are what's on screen now
        long positionMs = mActivity.mExoPlayerController != null ? mActivity.mExoPlayerController.getPositionMs() : 0;
        BottomSheetDialog dialog = ChaptersSheet.create(mActivity, mChapterVideos, chapterIndexAt(positionMs),
                mActivity.sheetHeightUnderVideo(), chapter -> mActivity.seekFromList(chapter.startTimeMs, CHAPTER_SEEK_PARAMETERS));
        dialog.setOnDismissListener(d -> {
            if (mChaptersSheet == d) {
                mChaptersSheet = null;
            }
        });
        mChaptersSheet = dialog;
        mSheets.showPlayerSheet(dialog);
    }
}
