package com.newtube.mobile.ui.channel;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.List;

/**
 * NEWTUBE(channel-tabs): a post's pictures, whole and over the full screen. Swipe for the next one,
 * pinch or double tap to look closer; a tap beside the controls does nothing, Back or the X closes.
 */
final class PostImageViewer {
    private PostImageViewer() {
    }

    static void show(Activity activity, List<ChannelPost.Image> images, int first) {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar);
        FrameLayout root = new FrameLayout(activity);
        ViewPager2 pager = new ViewPager2(activity);
        pager.setAdapter(new Pages(images));
        pager.setCurrentItem(first, false);
        root.addView(pager);

        ImageView close = new ImageView(activity);
        close.setImageResource(R.drawable.ic_sheet_close);
        close.setColorFilter(Color.WHITE);
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setContentDescription(activity.getString(R.string.mobile_comments_close));
        close.setOnClickListener(v -> dialog.dismiss());
        int size = Math.round(48 * activity.getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.END);
        root.addView(close, corner);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            corner.topMargin = bars.top;
            corner.rightMargin = bars.right;
            close.setLayoutParams(corner);
            return insets;
        });

        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            WindowCompat.setDecorFitsSystemWindows(window, false);
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
        }
        dialog.show();
    }

    /** The feed's address is cropped to its row: the same picture whole, and large enough to zoom. */
    @VisibleForTesting
    static String whole(String url) {
        int options = url.indexOf('=', url.lastIndexOf('/') + 1);
        return options >= 0 ? url.substring(0, options) + "=s2048" : url;
    }

    private static final class Pages extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<ChannelPost.Image> mImages;

        Pages(List<ChannelPost.Image> images) {
            mImages = images;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ZoomView view = new ZoomView(parent.getContext());
            view.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return new RecyclerView.ViewHolder(view) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            String url = mImages.get(position).url;
            ImageView view = (ImageView) holder.itemView;
            Glide.with(view).load(whole(url)).thumbnail(Glide.with(view).load(url)).fitCenter().into(view);
        }

        @Override
        public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
            Glide.with(holder.itemView).clear(holder.itemView);
        }

        @Override
        public int getItemCount() {
            return mImages.size();
        }
    }

    /** A picture that fits its page, up to {@link #MAX} times closer. Only one that is closer keeps the drags. */
    @VisibleForTesting
    static final class ZoomView extends AppCompatImageView {
        private static final float MAX = 4;
        private static final float DOUBLE_TAP = 2.5f;

        private final Matrix mMatrix = new Matrix();
        private final RectF mBounds = new RectF();
        private final ScaleGestureDetector mPinch;
        private final GestureDetector mDrag;
        private float mZoom = 1;

        ZoomView(Context context) {
            super(context);
            setScaleType(ScaleType.MATRIX);
            mPinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(@NonNull ScaleGestureDetector detector) {
                    zoomTo(mZoom * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                    return true;
                }
            });
            mDrag = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onDown(@NonNull MotionEvent e) {
                    return true;
                }

                @Override
                public boolean onScroll(MotionEvent start, @NonNull MotionEvent now, float dx, float dy) {
                    if (mZoom > 1) {
                        mMatrix.postTranslate(-dx, -dy);
                        apply();
                    }
                    return true;
                }

                @Override
                public boolean onDoubleTap(@NonNull MotionEvent e) {
                    zoomTo(mZoom > 1 ? 1 : DOUBLE_TAP, e.getX(), e.getY());
                    return true;
                }
            });
        }

        float getZoom() {
            return mZoom;
        }

        void zoomTo(float zoom, float x, float y) {
            float next = Math.max(1, Math.min(MAX, zoom));
            mMatrix.postScale(next / mZoom, next / mZoom, x, y);
            mZoom = next;
            apply();
        }

        @Override
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        public boolean onTouchEvent(MotionEvent event) {
            mPinch.onTouchEvent(event);
            mDrag.onTouchEvent(event);
            getParent().requestDisallowInterceptTouchEvent(mZoom > 1 || event.getPointerCount() > 1);
            return true;
        }

        @Override
        public void setImageDrawable(Drawable drawable) {
            super.setImageDrawable(drawable);
            if (mMatrix != null) { // called by the constructor too
                fit();
            }
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            super.onSizeChanged(width, height, oldWidth, oldHeight);
            fit();
        }

        private void fit() {
            Drawable drawable = getDrawable();
            mZoom = 1;
            mMatrix.reset();
            if (drawable != null && drawable.getIntrinsicWidth() > 0 && getWidth() > 0) {
                mMatrix.setRectToRect(new RectF(0, 0, drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight()),
                        new RectF(0, 0, getWidth(), getHeight()), Matrix.ScaleToFit.CENTER);
            }
            setImageMatrix(mMatrix);
        }

        /** No gap opens between the picture and an edge it reaches past; a narrower one stays centred. */
        private void apply() {
            Drawable drawable = getDrawable();
            if (drawable != null) {
                mBounds.set(0, 0, drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight());
                mMatrix.mapRect(mBounds);
                mMatrix.postTranslate(correction(mBounds.left, mBounds.right, getWidth()),
                        correction(mBounds.top, mBounds.bottom, getHeight()));
            }
            setImageMatrix(mMatrix);
        }

        private static float correction(float start, float end, float size) {
            if (end - start <= size) {
                return (size - end - start) / 2;
            }
            return start > 0 ? -start : end < size ? size - end : 0;
        }
    }
}
