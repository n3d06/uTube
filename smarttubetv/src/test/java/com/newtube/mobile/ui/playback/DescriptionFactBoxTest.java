package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.SkeletonView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;

@RunWith(RobolectricTestRunner.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = 34, application = android.app.Application.class, qualifiers = "w393dp-h873dp-night-xxhdpi")
public class DescriptionFactBoxTest {
    @Test
    public void theBlocksHoldTheBoxsHeightAndLeaveWithTheNumbers() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.Theme_NewTube);
        LinearLayout row = new LinearLayout(activity);
        for (int i = 0; i < DescriptionFacts.MAX; i++) {
            activity.getLayoutInflater().inflate(R.layout.item_mobile_description_fact, row);
            skeleton(row, i).show();
        }
        int loading = height(row);

        DescriptionSheet.bindFacts(row, Arrays.asList(new DescriptionFacts.Fact("1,2 N", "Lượt thích", ""),
                new DescriptionFacts.Fact("34.567", "Lượt xem", "")));

        assertEquals(loading, height(row));
        assertFalse(skeleton(row, 0).isLoading());
        assertEquals(View.GONE, skeleton(row, 0).getVisibility());
        assertEquals(View.GONE, row.getChildAt(2).getVisibility()); // a video with two
    }

    private static SkeletonView skeleton(LinearLayout row, int box) {
        return row.getChildAt(box).findViewById(R.id.description_fact_skeleton);
    }

    private static int height(View row) {
        row.measure(View.MeasureSpec.makeMeasureSpec(1083, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return row.getMeasuredHeight();
    }
}
