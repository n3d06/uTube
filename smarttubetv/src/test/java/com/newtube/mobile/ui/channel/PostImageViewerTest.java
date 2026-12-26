package com.newtube.mobile.ui.channel;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;

import org.robolectric.RuntimeEnvironment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PostImageViewerTest {
    @Test
    public void asksForTheWholePicture() {
        assertEquals("https://i.ytimg.com/a.jpg", PostImageViewer.whole("https://i.ytimg.com/a.jpg"));
        assertEquals("https://yt3.ggpht.com/b0_--g=s2048",
                PostImageViewer.whole("https://yt3.ggpht.com/b0_--g=s1000-c-fcrop64=1,00000000ffffffff-nd-v1"));
    }

    @Test
    public void zoomsBetweenFittingAndItsLimitAndLeavesNoGap() {
        Application app = RuntimeEnvironment.getApplication();
        PostImageViewer.ZoomView view = new PostImageViewer.ZoomView(app);
        view.layout(0, 0, 100, 200);
        view.setImageDrawable(new BitmapDrawable(app.getResources(), Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888)));
        float width = view.getDrawable().getIntrinsicWidth();
        view.zoomTo(9, 0, 100);
        assertEquals(4f, view.getZoom(), 0f);
        RectF shown = new RectF(0, 0, width, width);
        view.getImageMatrix().mapRect(shown);
        assertEquals(new RectF(0, -100, 400, 300), shown);
        view.zoomTo(0.1f, 100, 100);
        assertEquals(1f, view.getZoom(), 0f);
        shown.set(0, 0, width, width);
        view.getImageMatrix().mapRect(shown);
        assertEquals(new RectF(0, 50, 100, 150), shown);
    }
}
