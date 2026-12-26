package com.newtube.mobile.ui.channel;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.HorizontalScrollView;

/**
 * NEWTUBE(channel-tabs): a post's row of pictures, inside a list that scrolls up and down and tabs
 * that swipe sideways. It keeps a sideways drag while it has pictures that way; the rest is theirs.
 */
public final class PictureRow extends HorizontalScrollView {
    private final int mTouchSlop;
    private float mDownX;
    private float mDownY;
    private boolean mUndecided;
    private boolean mLeaveIt;

    public PictureRow(Context context, AttributeSet attrs) {
        super(context, attrs);
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mDownX = event.getX();
            mDownY = event.getY();
            mUndecided = canScrollHorizontally(1) || canScrollHorizontally(-1);
            mLeaveIt = !mUndecided;
            getParent().requestDisallowInterceptTouchEvent(mUndecided);
        } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && mUndecided) {
            float dx = event.getX() - mDownX;
            float dy = event.getY() - mDownY;
            if (Math.max(Math.abs(dx), Math.abs(dy)) > mTouchSlop) {
                mUndecided = false;
                mLeaveIt = Math.abs(dx) <= Math.abs(dy) || !canScrollHorizontally(dx > 0 ? -1 : 1);
                getParent().requestDisallowInterceptTouchEvent(!mLeaveIt);
            }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        return !mLeaveIt && super.onInterceptTouchEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return mLeaveIt || super.onTouchEvent(event);
    }
}
