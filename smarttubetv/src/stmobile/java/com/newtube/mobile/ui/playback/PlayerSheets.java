package com.newtube.mobile.ui.playback;

import android.content.res.Configuration;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.MobileSheets;

import java.util.ArrayList;
import java.util.List;

/**
 * The bottom sheets shown over the player ({@link MobilePlaybackActivity}): opening one so it sits
 * right over the watch page and the fullscreen video, keeping track of the open ones, handing over
 * from one to the next, and the scaffold and rows they are built from. What a sheet offers is up
 * to its owner ({@link PlayerGearMenu}, {@link CaptionsControl}, ...).
 */
final class PlayerSheets {

    private final MobilePlaybackActivity mActivity;

    PlayerSheets(MobilePlaybackActivity activity) {
        mActivity = activity;
    }

    /**
     * Shared scaffold for the gear sheets: rounded background + drag handle, no title. Returns the
     * column the rows go in; the sheet's content view is {@link #sheetRoot} of it.
     *
     * <p>NEWTUBE(sheet-landscape): the rows scroll under a fixed handle. The column used to be the
     * sheet itself, so the More level - taller than a phone held sideways - ran over the top of the
     * screen with its last rows below the bottom, and a drag meant to reach them dragged the whole
     * sheet away instead. In a scroll view the sheet's own drag only takes over once the list is at
     * its top (nested scrolling), like any Material sheet.</p>
     */
    LinearLayout createSheetContent() {
        LinearLayout root = new LinearLayout(mActivity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_mobile_sheet);
        root.setPadding(0, mActivity.dp(8), 0, 0);

        View handle = new View(mActivity);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(mActivity.dp(36), mActivity.dp(4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = mActivity.dp(8);
        handle.setLayoutParams(handleLp);
        handle.setBackgroundResource(R.drawable.bg_mobile_sheet_handle);
        root.addView(handle);

        NestedScrollView scroll = new NestedScrollView(mActivity);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(scroll);

        LinearLayout content = new LinearLayout(mActivity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, mActivity.dp(16));
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return content;
    }

    /** The sheet view around a column from {@link #createSheetContent}. */
    static View sheetRoot(LinearLayout content) {
        return content.getRootView(); // not attached yet: the topmost parent, the scaffold's root
    }

    /**
     * NEWTUBE(theme): the sheets shown over this screen, closed by a theme change (onThemeChanged)
     * and by a turn to the other orientation (onConfigurationChanged).
     */
    private final List<java.lang.ref.WeakReference<BottomSheetDialog>> mShownSheets = new ArrayList<>();

    /** See {@link #openedOrientation}. */
    private int mSheetsOrientation = Configuration.ORIENTATION_UNDEFINED;

    /** The layout orientation the last sheet opened in. */
    int openedOrientation() {
        return mSheetsOrientation;
    }

    void dismissPlayerSheets() {
        for (java.lang.ref.WeakReference<BottomSheetDialog> ref : mShownSheets) {
            BottomSheetDialog sheet = ref.get();
            if (sheet != null && sheet.isShowing()) {
                sheet.dismiss();
            }
        }
        mShownSheets.clear();
    }

    /**
     * A bare BottomSheetDialog over the player misbehaves two ways: it opens half-collapsed at the
     * default auto peek height (tall content ends up cut off below the screen edge), and in the
     * immersive landscape player its focusable window re-summons the system bars, shifting the
     * sheet's layout so it lands partly off-screen. Every in-player sheet must open through here:
     * expanded and never collapsible, shown focus-less first with the player's hidden bars asked
     * for on its own window too (focus is restored right after, per the standard immersive-dialog
     * recipe) so the bars stay hidden.
     */
    void showPlayerSheet(BottomSheetDialog dialog) {
        pruneShownSheets();
        mShownSheets.add(new java.lang.ref.WeakReference<>(dialog));
        mSheetsOrientation = mActivity.layoutOrientation();
        Window window = dialog.getWindow();
        boolean immersive = mSheetsOrientation == Configuration.ORIENTATION_LANDSCAPE;
        if (immersive && window != null) {
            window.setFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            window.getDecorView().setSystemUiVisibility(
                    mActivity.getWindow().getDecorView().getSystemUiVisibility());
            // NEWTUBE(sheet-landscape): the copy above carries nothing from Android 12 on (the
            // player hides its bars through the insets controller): the bars came back over the
            // video and the sheet jumped up a moment after its entrance.
            MobileSheets.keepSystemBarsHidden(window);
        }
        if (immersive) {
            // NEWTUBE(sheet-landscape): most of these sheets are taller than a phone held sideways.
            // Uncapped, a sheet that did not fit filled the screen up to its top edge; capped, it
            // stops short of it, the video stays in sight above, and its list scrolls.
            int cap = landscapeSheetMaxHeight();
            if (cap > 0) {
                MobileSheets.capHeight(dialog, cap);
            }
        }

        // NEWTUBE(sheet-landscape): the controls stay as they were for as long as a sheet is up -
        // neither timer pulls them out from under it (showOverlay, onAutoHideTick) - and their
        // countdown starts again when the last sheet closes. The shared UI timer hid them ~2 s
        // into a sheet, so the whole picture behind it changed while the person was choosing.
        // Hooked on the window, not a dismiss listener: callers (chapters, cast) keep their own.
        mActivity.cancelAutoHide();
        if (window != null) {
            View decor = window.getDecorView();
            decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View v) {
                }

                @Override
                public void onViewDetachedFromWindow(@NonNull View v) {
                    v.removeOnAttachStateChangeListener(this);
                    // Posted: a row that opens the next sheet dismisses this one first.
                    Utils.post(PlayerSheets.this::onPlayerSheetClosed);
                }
            });
        }

        // NEWTUBE(sheet-landscape): expanded before the first layout. Asked for in the show
        // listener, it came too late for that layout: a sheet taller than its peek opened as a
        // stub (one row, or just its title) and only snapped fully open on the next layout -
        // a second or two later, when the bars came back.
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        if (immersive && window != null) {
            dialog.setOnShowListener(d -> window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE));
        }

        dialog.show();
    }

    /** The free space left above a sheet over the fullscreen video (see showPlayerSheet). */
    private static final int LANDSCAPE_SHEET_TOP_GAP_DP = 48;

    private int landscapeSheetMaxHeight() {
        View decor = mActivity.getWindow().getDecorView();
        int height = decor.getHeight();
        return height > 0 ? height - mActivity.dp(LANDSCAPE_SHEET_TOP_GAP_DP) : 0;
    }

    private void pruneShownSheets() {
        for (int i = mShownSheets.size() - 1; i >= 0; i--) {
            BottomSheetDialog shown = mShownSheets.get(i).get();
            if (shown == null || !shown.isShowing()) {
                mShownSheets.remove(i);
            }
        }
    }

    /**
     * A sheet from {@link #showPlayerSheet} is open over the player, or a picker screen is
     * ({@code MobileAppDialogActivity}: Repeat, Zoom, Save to playlist...), or is on its way.
     */
    boolean isPlayerSheetShown() {
        pruneShownSheets();
        return !mShownSheets.isEmpty() || MobileSheets.isPickerShown()
                || AppDialogPresenter.instance(mActivity).isDialogShown(); // the screen still on its way
    }

    private void onPlayerSheetClosed() {
        if (!isPlayerSheetShown() && !mActivity.isFinishing()) {
            mActivity.armAutoHide();
        }
    }

    /**
     * One gear-sheet row, official-app anatomy: leading icon, label, then (optionally) the
     * current value in secondary color and a chevron when the row opens a sub-picker.
     */
    void addMenuRow(LinearLayout container, BottomSheetDialog sheet, int iconRes,
                    int labelRes, String trailing, boolean chevron, Runnable action) {
        LinearLayout row = new LinearLayout(mActivity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackgroundResource(resolveSelectableItemBackground());
        // 48dp, the pickers' row (item_mobile_quality_row) and the official app's.
        row.setPadding(mActivity.dp(20), mActivity.dp(13), mActivity.dp(20), mActivity.dp(13));
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ImageView icon = new ImageView(mActivity);
        icon.setImageResource(iconRes);
        icon.setColorFilter(ContextCompat.getColor(mActivity, R.color.mobile_color_on_surface));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(mActivity.dp(24), mActivity.dp(24));
        iconLp.setMarginEnd(mActivity.dp(20));
        icon.setLayoutParams(iconLp);
        row.addView(icon);

        TextView label = new TextView(mActivity);
        label.setText(labelRes);
        label.setTextColor(ContextCompat.getColor(mActivity, R.color.mobile_color_on_surface));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        label.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(label);

        if (trailing != null) {
            TextView state = new TextView(mActivity);
            state.setText(trailing);
            state.setTextColor(ContextCompat.getColor(mActivity, R.color.mobile_color_on_surface_secondary));
            state.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            row.addView(state);
        }

        if (chevron) {
            ImageView arrow = new ImageView(mActivity);
            arrow.setImageResource(R.drawable.ic_chevron_right);
            arrow.setColorFilter(ContextCompat.getColor(mActivity, R.color.mobile_color_on_surface_secondary));
            LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(mActivity.dp(20), mActivity.dp(20));
            arrowLp.setMarginStart(mActivity.dp(4));
            arrow.setLayoutParams(arrowLp);
            row.addView(arrow);
        }

        row.setOnClickListener(v -> {
            if (mSheetHandingOff == sheet) {
                return; // already opening what a row asked for
            }
            if (!chevron) {
                sheet.dismiss();
                action.run();
                return;
            }
            action.run();
            handOffSheet(sheet);
        });

        container.addView(row);
    }

    /** NEWTUBE(sheet-landscape): the sheet waiting for what one of its rows opened (handOffSheet). */
    @Nullable private BottomSheetDialog mSheetHandingOff;

    /** Longest a sheet waits for the picker its row opened before it leaves anyway. */
    private static final long SHEET_HAND_OFF_TIMEOUT_MS = 1_000;

    /**
     * NEWTUBE(sheet-landscape): {@code sheet}'s row opened the next level - another sheet, or a
     * picker screen (Repeat, Zoom, Save to playlist...). Closing the sheet first left a gap: for
     * a moment, or a second on a slow phone, the bare bright video and its controls showed between
     * the two dimmed menus. Now the next level comes up first: over a sheet already shown, this
     * one fades out under it at once; for a picker screen, it waits until that screen's sheet
     * starts sliding in. Anything else - a confirmation dialog, a message, a picker that loads
     * first (Download) - and it closes at once, as it always did: waiting for a screen that is
     * not coming kept it up a second and then took it away under whatever had opened.
     */
    void handOffSheet(BottomSheetDialog sheet) {
        if (!sheet.isShowing()) {
            return;
        }
        pruneShownSheets();
        for (java.lang.ref.WeakReference<BottomSheetDialog> ref : mShownSheets) {
            if (ref.get() != null && ref.get() != sheet) {
                sheet.dismiss(); // the next sheet is already on top
                return;
            }
        }
        if (!AppDialogPresenter.instance(mActivity).isDialogShown()) { // true while its screen is pending
            sheet.dismiss();
            return;
        }
        mSheetHandingOff = sheet;
        Runnable leave = new Runnable() {
            @Override
            public void run() {
                Utils.removeCallbacks(this);
                if (mSheetHandingOff == sheet) {
                    mSheetHandingOff = null;
                    MobileSheets.setCoveringSheetListener(null);
                }
                if (sheet.isShowing()) {
                    sheet.dismiss();
                }
            }
        };
        MobileSheets.setCoveringSheetListener(leave);
        Utils.postDelayed(leave, SHEET_HAND_OFF_TIMEOUT_MS);
    }

    /** {@code sheet} is waiting for the next level one of its rows opened (see {@link #handOffSheet}). */
    boolean isHandingOff(BottomSheetDialog sheet) {
        return mSheetHandingOff == sheet;
    }

    /** One row of a picker sheet: its label, with a leading check on the active choice. */
    void addQualityRow(LinearLayout parent, CharSequence label, boolean selected, Runnable onClick) {
        View row = mActivity.getLayoutInflater().inflate(R.layout.item_mobile_quality_row, parent, false);
        TextView labelView = row.findViewById(R.id.quality_row_label);
        labelView.setText(label);
        if (selected) {
            // YouTube-style: the leading check alone marks the active choice (no bold).
            row.findViewById(R.id.quality_row_check).setVisibility(View.VISIBLE);
        }
        row.setOnClickListener(v -> {
            if (mSheetHandingOff == null) { // a footer row is opening the next level
                onClick.run();
            }
        });
        parent.addView(row);
    }

    private int resolveSelectableItemBackground() {
        TypedValue tv = new TypedValue();
        mActivity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        return tv.resourceId;
    }
}
