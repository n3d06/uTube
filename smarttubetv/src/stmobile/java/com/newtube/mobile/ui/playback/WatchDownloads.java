package com.newtube.mobile.ui.playback;

import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.misc.VideoDownloads;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.downloads.DownloadItem;
import com.newtube.mobile.downloads.DownloadMenu;
import com.newtube.mobile.downloads.DownloadOption;
import com.newtube.mobile.downloads.DownloadRegistry;

/** Downloads of the video on screen: the watch page's pill and the gear -> More row. */
final class WatchDownloads {
    private final MobilePlaybackActivity mActivity;
    private View mWatchDownload;
    private ImageView mWatchDownloadIcon;
    private TextView mWatchDownloadLabel;
    private final DownloadRegistry.Listener mDownloadsListener = this::updateDownloadPill;

    WatchDownloads(MobilePlaybackActivity activity) {
        mActivity = activity;
    }

    void bindViews() {
        mWatchDownload = mActivity.findViewById(R.id.mobile_watch_download);
        mWatchDownloadIcon = mActivity.findViewById(R.id.mobile_watch_download_icon);
        mWatchDownloadLabel = mActivity.findViewById(R.id.mobile_watch_download_label);
    }

    void setup() {
        // Download: the quality picker, or the download's own menu once it is on the device.
        mWatchDownload.setOnClickListener(v -> onDownloadTapped());
        DownloadRegistry.instance(mActivity).addListener(mDownloadsListener);
    }

    void release() {
        DownloadRegistry.instance(mActivity).removeListener(mDownloadsListener);
    }

    /** The download (finished or in flight) of the video on screen, if any. */
    @Nullable
    DownloadItem currentDownload() {
        Video video = mActivity.getVideo();
        if (video == null || video.videoId == null) {
            return null;
        }
        DownloadRegistry registry = DownloadRegistry.instance(mActivity);
        DownloadItem active = registry.findActive(video.videoId);
        return active != null ? active : registry.findDone(video.videoId, DownloadOption.KIND_VIDEO);
    }

    /** Trailing value for the More row: "Downloaded", "45%", "Waiting..." or nothing. */
    @Nullable
    String downloadStateLabel() {
        DownloadItem item = currentDownload();
        if (item == null) {
            return null;
        }
        if (item.isDone()) {
            return mActivity.getString(R.string.mobile_download_pill_downloaded);
        }
        if (item.state == DownloadItem.STATE_DOWNLOADING && item.progressPercent() >= 0) {
            return item.progressPercent() + "%";
        }
        if (item.isFailed()) {
            return mActivity.getString(R.string.mobile_download_retry);
        }
        return mActivity.getString(R.string.mobile_download_badge_queued);
    }

    void onDownloadTapped() {
        DownloadItem item = currentDownload();
        if (item != null) {
            DownloadMenu.show(mActivity, item);
        } else {
            VideoDownloads.request(mActivity, mActivity.getVideo());
        }
    }

    /**
     * The pill mirrors the download state of the video on screen, like YouTube's: "Download"
     * -> a live percentage while it fetches -> "Downloaded" (check icon). Hidden for streams
     * that cannot be downloaded (live, upcoming).
     */
    void updateDownloadPill() {
        if (mWatchDownload == null) {
            return;
        }
        mActivity.runOnUiThread(() -> {
            Video video = mActivity.getVideo();
            DownloadItem item = currentDownload();
            boolean offered = VideoDownloads.canDownload(video) || (video != null && video.isLocal()) || item != null;
            mWatchDownload.setVisibility(offered ? View.VISIBLE : View.GONE);
            if (!offered) {
                return;
            }
            if (item != null && item.isDone()) {
                mWatchDownloadIcon.setImageResource(R.drawable.ic_watch_downloaded);
                mWatchDownloadLabel.setText(R.string.mobile_download_pill_downloaded);
            } else if (item != null && item.state == DownloadItem.STATE_DOWNLOADING && item.progressPercent() >= 0) {
                mWatchDownloadIcon.setImageResource(R.drawable.ic_watch_download);
                mWatchDownloadLabel.setText(item.progressPercent() + "%");
            } else if (item != null && item.isActive()) {
                mWatchDownloadIcon.setImageResource(R.drawable.ic_watch_download);
                mWatchDownloadLabel.setText(R.string.mobile_download_badge_queued);
            } else {
                mWatchDownloadIcon.setImageResource(R.drawable.ic_watch_download);
                mWatchDownloadLabel.setText(R.string.dialog_download);
            }
        });
    }
}
