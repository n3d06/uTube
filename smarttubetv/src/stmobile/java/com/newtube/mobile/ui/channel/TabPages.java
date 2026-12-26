package com.newtube.mobile.ui.channel;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.browse.VideoCardAdapter;
import com.newtube.mobile.ui.common.SkeletonView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * NEWTUBE(channel-tabs): the channel's tabs side by side, each with a list of its own that keeps its
 * place; Android's pager drags them and the tabs' underline along with the finger.
 */
final class TabPages extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    interface Listener {
        /** Sets its lists up and fills them. */
        void onPageCreated(Page page);

        /** The finger is pulling this one into sight. */
        void onPageRevealed(int id);

        void onPageSelected(int id);

        void onTabTappedAgain();
    }

    /** One tab's list, with its pull-to-refresh, skeleton and error message. */
    static final class Page {
        final int id;
        final View root;
        final SwipeRefreshLayout swipe;
        final RecyclerView grid;
        final SkeletonView skeleton;
        GridLayoutManager layout;
        VideoCardAdapter cards;
        LoadMoreFailureAdapter footer;
        PageLoadState state;

        private Page(int id, View root) {
            this.id = id;
            this.root = root;
            swipe = root.findViewById(R.id.mobile_channel_swipe);
            grid = root.findViewById(R.id.mobile_channel_grid);
            skeleton = root.findViewById(R.id.mobile_channel_list_loading);
        }
    }

    private final ViewPager2 mPager;
    private final TabLayout mTabs;
    private final Listener mListener;
    private final List<Integer> mIds = new ArrayList<>();
    private final List<String> mTitles = new ArrayList<>();
    private final Map<Integer, Page> mPages = new HashMap<>();
    private boolean mDragging;
    private boolean mSyncing;
    /** The pager also names the page it is on again after a layout. */
    private int mActive = -1;

    TabPages(ViewPager2 pager, TabLayout tabs, Listener listener) {
        mPager = pager;
        mTabs = tabs;
        mListener = listener;
        setHasStableIds(true);
        pager.setSaveEnabled(false); // which tabs there are is only known once loaded
        pager.setOffscreenPageLimit(1); // the one beside is laid out before the finger pulls it in
        pager.setAdapter(this);
        new TabLayoutMediator(tabs, pager, (tab, position) -> tab.setText(mTitles.get(position))).attach();
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrollStateChanged(int state) {
                mDragging = state == ViewPager2.SCROLL_STATE_DRAGGING;
            }

            @Override
            public void onPageScrolled(int position, float offset, int offsetPixels) {
                if (mDragging && offsetPixels != 0) {
                    int revealed = position == mPager.getCurrentItem() ? position + 1 : position;
                    if (revealed < mIds.size()) {
                        mListener.onPageRevealed(mIds.get(revealed));
                    }
                }
            }

            @Override
            public void onPageSelected(int position) {
                if (!mSyncing && position < mIds.size() && mIds.get(position) != mActive) {
                    mActive = mIds.get(position);
                    mListener.onPageSelected(mIds.get(position));
                }
            }
        });
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) { }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) { }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                if (!mSyncing) {
                    mListener.onTabTappedAgain();
                }
            }
        });
    }

    /** {@code titles}: by id, in order, never empty. The pages of those that are gone go too. */
    void setTabs(Map<Integer, String> titles, int active) {
        List<Integer> ids = new ArrayList<>(titles.keySet());
        List<String> names = new ArrayList<>(titles.values());
        mSyncing = true;
        mActive = active;
        if (!ids.equals(mIds) || !names.equals(mTitles)) {
            mIds.clear();
            mIds.addAll(ids);
            mTitles.clear();
            mTitles.addAll(names);
            for (Integer id : new ArrayList<>(mPages.keySet())) {
                if (!ids.contains(id)) {
                    drop(id);
                }
            }
            notifyDataSetChanged();
        }
        select(ids.indexOf(active), false);
        mSyncing = false;
        // Tabs only earn their space from two on.
        mTabs.setVisibility(ids.size() > 1 ? View.VISIBLE : View.GONE);
    }

    void select(int position, boolean smooth) {
        if (position >= 0 && position < mIds.size()) {
            mPager.setCurrentItem(position, smooth);
        }
    }

    /** Another channel: none of the lists is good any more. {@link #setTabs} comes next. */
    void clear() {
        for (Integer id : new ArrayList<>(mPages.keySet())) {
            drop(id);
        }
        mIds.clear();
        mTitles.clear();
    }

    private void drop(int id) {
        Page page = mPages.remove(id);
        if (page != null) {
            page.skeleton.hide();
            page.grid.setAdapter(null);
        }
    }

    Iterable<Page> all() {
        return new ArrayList<>(mPages.values());
    }

    @Nullable
    Page find(int id) {
        return mPages.get(id);
    }

    Page get(int id) {
        Page page = mPages.get(id);
        if (page == null) {
            page = new Page(id, LayoutInflater.from(mPager.getContext())
                    .inflate(R.layout.item_mobile_channel_page, mPager, false));
            mPages.put(id, page);
            mListener.onPageCreated(page);
        }
        return page;
    }

    @Override
    public int getItemCount() {
        return mIds.size();
    }

    @Override
    public long getItemId(int position) {
        return mIds.get(position) & 0xFFFFFFFFL; // -1 means "none" to a list
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        FrameLayout frame = new FrameLayout(parent.getContext());
        frame.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return new RecyclerView.ViewHolder(frame) { };
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ViewGroup frame = (ViewGroup) holder.itemView;
        View page = get(mIds.get(position)).root;
        if (page.getParent() != frame) {
            if (page.getParent() != null) {
                ((ViewGroup) page.getParent()).removeView(page);
            }
            frame.removeAllViews();
            frame.addView(page);
        }
    }
}
