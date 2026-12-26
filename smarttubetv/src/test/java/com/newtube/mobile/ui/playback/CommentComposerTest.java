package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.os.Looper;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowDialog;

import java.util.concurrent.TimeUnit;

/** NEWTUBE(write-comments): the bar comes and goes with the keyboard, never standing alone without it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CommentComposerTest {
    private CommentComposer mComposer;
    private View mBar;
    private boolean mClosed;

    @Before
    public void open() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_NewTube);
        mComposer = new CommentComposer(activity, R.string.mobile_comments_add_hint, null, null, null,
                new CommentComposer.Callback() {
                    @Override
                    public void onSend(CommentComposer composer, String text) {
                    }

                    @Override
                    public void onClosed(CommentComposer composer, @Nullable String draft) {
                        mClosed = true;
                    }
                });
        mComposer.show();
        Dialog dialog = ShadowDialog.getLatestDialog();
        mBar = dialog.findViewById(R.id.comment_composer_root);
    }

    @Test
    public void rises_with_the_keyboard_and_leaves_with_it() {
        assertEquals(0f, mBar.getAlpha(), 0f);
        assertTrue(mBar.findViewById(R.id.comment_composer_input).isFocused());

        keyboard(800);
        assertEquals(1f, mBar.getAlpha(), 0f);
        assertEquals(-800f, mBar.getTranslationY(), 0f);

        keyboard(0);
        idle(500);
        assertTrue(mClosed);
        assertFalse(mComposer.isShowing());
    }

    @Test
    public void shows_without_a_keyboard_too() {
        idle(1000);
        assertEquals(1f, mBar.getAlpha(), 0f);
        assertTrue(mComposer.isShowing());
    }

    @Test
    public void stays_while_sending_and_leaves_once_posted() {
        keyboard(800);
        mComposer.setSending(true);
        keyboard(0);
        idle(500);
        assertTrue(mComposer.isShowing());
        assertEquals(1f, mBar.getAlpha(), 0f);

        mComposer.finish();
        idle(500);
        assertFalse(mComposer.isShowing());
    }

    private void keyboard(int height) {
        ViewCompat.dispatchApplyWindowInsets(mBar, new WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
                .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
                .build());
    }

    private static void idle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
    }
}
