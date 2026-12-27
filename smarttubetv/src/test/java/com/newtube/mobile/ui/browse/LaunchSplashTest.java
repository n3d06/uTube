package com.newtube.mobile.ui.browse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.res.TypedArray;
import android.os.Looper;
import android.view.View;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.LaunchMilestones;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.time.Instant;

@RunWith(RobolectricTestRunner.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, application = android.app.Application.class)
public class LaunchSplashTest {
    private static final Instant START = Instant.ofEpochMilli(10_000);
    private static final Duration LENGTH = Duration.ofMillis(LaunchSplash.ANIMATION_MS);

    @Test
    public void waitsOnlyForWhatIsLeftOfTheAnimation() {
        assertEquals(200, LaunchSplash.remainingMs(START, LENGTH, START.plusMillis(300)));
        assertEquals(0, LaunchSplash.remainingMs(START, LENGTH, START.plusMillis(5_000)));
        assertEquals(LaunchSplash.ANIMATION_MS, LaunchSplash.remainingMs(START, LENGTH, START.minusSeconds(60)));
        assertEquals(0, LaunchSplash.remainingMs(null, null, START));
    }

    @Test
    public void theThemeHoldsTheSameLength() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        TypedArray values = activity.obtainStyledAttributes(R.style.Theme_NewTube_Splash,
                new int[] {android.R.attr.windowSplashScreenAnimationDuration});
        assertEquals(LaunchSplash.ANIMATION_MS, values.getInt(0, 0));
        values.recycle();
    }

    @Test
    @Config(sdk = 28)
    public void onOlderAndroidItPlaysOverTheFirstScreenOnly() {
        LaunchMilestones.resetForTest(); // an earlier test may have drawn
        LaunchMilestones.install(RuntimeEnvironment.getApplication());
        ActivityController<Activity> home = Robolectric.buildActivity(Activity.class);
        View decor = home.get().getWindow().getDecorView();
        home.get().setTheme(R.style.Theme_NewTube);
        LaunchSplash.attach(home.get());
        assertNotNull(decor.findViewById(R.id.launch_splash));

        home.setup();
        decor.getViewTreeObserver().dispatchOnDraw();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertNull(decor.findViewById(R.id.launch_splash));

        Activity later = Robolectric.buildActivity(Activity.class).get();
        later.setTheme(R.style.Theme_NewTube);
        LaunchSplash.attach(later);
        assertNull(later.getWindow().getDecorView().findViewById(R.id.launch_splash));
    }
}
