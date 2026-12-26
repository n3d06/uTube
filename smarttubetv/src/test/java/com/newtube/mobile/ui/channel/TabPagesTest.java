package com.newtube.mobile.ui.channel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;

import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.tabs.TabLayout;
import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TabPagesTest {
    private final List<Integer> mSelected = new ArrayList<>();
    private final List<Integer> mCreated = new ArrayList<>();
    private ViewPager2 mPager;
    private TabLayout mTabs;
    private TabPages mPages;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.Theme_NewTube);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        mTabs = new TabLayout(activity);
        mPager = new ViewPager2(activity);
        root.addView(mTabs, new LinearLayout.LayoutParams(-1, 100));
        root.addView(mPager, new LinearLayout.LayoutParams(-1, 700));
        activity.setContentView(root);
        mPages = new TabPages(mPager, mTabs, new TabPages.Listener() {
            @Override
            public void onPageCreated(TabPages.Page page) {
                mCreated.add(page.id);
            }

            @Override
            public void onPageRevealed(int id) { }

            @Override
            public void onPageSelected(int id) {
                mSelected.add(id);
            }

            @Override
            public void onTabTappedAgain() { }
        });
        Robolectric.flushForegroundThreadScheduler();
    }

    private void show(int active, Object... idsAndTitles) {
        Map<Integer, String> titles = new LinkedHashMap<>();
        for (int i = 0; i < idsAndTitles.length; i += 2) {
            titles.put((Integer) idsAndTitles[i], (String) idsAndTitles[i + 1]);
        }
        mPages.setTabs(titles, active);
        layOut();
    }

    private void layOut() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        View root = (View) mPager.getParent();
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void aSinglePageHasNoTabs() {
        show(-1, -1, "");
        assertEquals(View.GONE, mTabs.getVisibility());
        assertNotNull(mPages.find(-1));
    }

    @Test
    public void newTabsKeepTheListOnScreenAndSayNothing() {
        show(7, 7, "Videos");
        TabPages.Page videos = mPages.get(7);
        show(7, 5, "Home", 7, "Videos", 9, "Posts");
        assertSame(videos, mPages.get(7));
        assertEquals(1, mPager.getCurrentItem());
        assertEquals(3, mTabs.getTabCount());
        assertEquals("Posts", mTabs.getTabAt(2).getText());
        assertEquals(1, mTabs.getSelectedTabPosition());
        assertEquals(View.VISIBLE, mTabs.getVisibility());
        assertEquals(new ArrayList<>(), mSelected);
        assertNotNull(videos.root.getParent());
    }

    @Test
    public void aTappedTabIsSelected() {
        show(7, 7, "Videos", 9, "Posts");
        mTabs.selectTab(mTabs.getTabAt(1));
        assertEquals(java.util.Collections.singletonList(9), mSelected);
    }

    @Test
    public void anotherChannelGetsNewLists() {
        show(7, 7, "Videos", 9, "Posts");
        TabPages.Page old = mPages.get(7);
        mPages.clear();
        assertNull(mPages.find(7));
        show(7, 7, "Videos");
        assertNotSame(old, mPages.get(7));
        assertNull(old.grid.getAdapter());
        assertNotNull(mPages.get(7).root.getParent());
    }
}
