package com.newtube.mobile.ui.browse;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.window.SplashScreenView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.LaunchMilestones;
import com.newtube.mobile.ui.common.ThemeMode;

import java.time.Duration;
import java.time.Instant;

/**
 * NEWTUBE(splash): the end of the launch splash, over Home. Home is laid out, drawn and loading
 * underneath the whole time: nothing at startup waits for the animation.
 *
 * <p>Android 12+: the system plays {@code splash_animated} in its launch window from the tap on the
 * icon ({@code Theme.NewTube.Splash}). When Home has drawn, the system hands that window over; what
 * is left of the animation plays out, then it fades.</p>
 *
 * <p>Older versions only show a plain launch window, so the same drawable plays over Home from its
 * first frame - only when Home is the first screen of the process (not when it opens behind a
 * shared video, or on a theme change).</p>
 */
final class LaunchSplash {
    /** The length of splash_animated.xml (Theme.NewTube.Splash has it too). */
    static final long ANIMATION_MS = 500;
    static final long FADE_MS = 150;
    private static final long FIRST_FRAME_FALLBACK_MS = 1_000;

    private LaunchSplash() {
    }

    /** Call from onCreate, after setContentView. */
    static void attach(@NonNull Activity activity) {
        if (Build.VERSION.SDK_INT >= 31) {
            activity.getSplashScreen().setOnExitAnimationListener(LaunchSplash::finishSystemSplash);
        } else if (!LaunchMilestones.isFirstFrameSeen() && animationsEnabled()) {
            playOverlay(activity);
        }
    }

    @RequiresApi(31)
    private static void finishSystemSplash(SplashScreenView splash) {
        if (!animationsEnabled()) {
            splash.remove();
            return;
        }
        long wait = remainingMs(splash.getIconAnimationStart(), splash.getIconAnimationDuration(), Instant.now());
        View icon = splash.getIconView();
        if (icon != null) {
            // An animated icon is a surface of its own above the window: it does not fade with its parent.
            icon.animate().alpha(0f).setStartDelay(wait).setDuration(FADE_MS);
        }
        splash.animate().alpha(0f).setStartDelay(wait).setDuration(FADE_MS).withEndAction(splash::remove);
    }

    /** What is left of the icon's animation; never more than its length, whatever the clock did. */
    @RequiresApi(26)
    static long remainingMs(@Nullable Instant start, @Nullable Duration duration, @NonNull Instant now) {
        if (start == null || duration == null) {
            return 0;
        }
        long left = Duration.between(now, start.plus(duration)).toMillis();
        return Math.max(0, Math.min(left, ANIMATION_MS));
    }

    private static void playOverlay(Activity activity) {
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        Drawable mark = ContextCompat.getDrawable(activity, R.drawable.splash_animated);

        ImageView icon = new ImageView(activity);
        icon.setImageDrawable(mark);
        FrameLayout overlay = new FrameLayout(activity);
        overlay.setId(R.id.launch_splash);
        overlay.setBackgroundColor(ThemeMode.color(activity, R.attr.newtubeColorBackground));
        overlay.setClickable(true); // no taps on what cannot be seen yet
        overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        overlay.addView(icon, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        decor.addView(overlay, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // From the first frame, so the time Home takes to build does not eat the animation.
        LaunchMilestones.runAfterFirstFrame(FIRST_FRAME_FALLBACK_MS, () -> {
            if (mark instanceof Animatable) {
                ((Animatable) mark).start();
            }
            overlay.animate().alpha(0f).setStartDelay(ANIMATION_MS).setDuration(FADE_MS)
                    .withEndAction(() -> decor.removeView(overlay));
        });
    }

    private static boolean animationsEnabled() {
        return Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
    }
}
