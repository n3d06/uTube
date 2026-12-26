package com.newtube.mobile.ui.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.content.Intent;
import android.speech.RecognizerIntent;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowToast;

/** The mic button: whether an app listens is only known by asking, and nobody listening is said. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MobileSearchVoiceTest {
    private MobileSearchActivity mActivity;

    @Before
    public void setUp() {
        mActivity = Robolectric.buildActivity(MobileSearchActivity.class).get();
        mActivity.setTheme(R.style.Theme_NewTube);
        mActivity.setContentView(R.layout.activity_mobile_search);
        org.robolectric.util.ReflectionHelpers.setField(mActivity, "mSearchInput",
                mActivity.findViewById(R.id.mobile_search_input));
    }

    @Test
    public void asksEvenWithoutABackgroundService() {
        mActivity.startVoiceRecognition();
        Intent asked = Shadows.shadowOf(mActivity).getNextStartedActivity();
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, asked.getAction());
        assertNull(ShadowToast.getLatestToast());
    }

    @Test
    public void saysSoWhenNoAppListens() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true);
        mActivity.startVoiceRecognition();
        assertEquals(mActivity.getString(R.string.mobile_search_voice_missing), ShadowToast.getTextOfLatestToast());
    }
}
