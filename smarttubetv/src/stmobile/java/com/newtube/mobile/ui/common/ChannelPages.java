package com.newtube.mobile.ui.common;

import android.content.Context;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;

/** NEWTUBE(channel-page): opens a channel that is known by its id or "@handle", with no video at hand. */
public final class ChannelPages {
    private ChannelPages() {
    }

    /**
     * The page opens at once and loads in place, as from an avatar on the watch page.
     * chooseChannelPresenter would do that only for a card with a video: for a bare channel it loads
     * the rows first (~0.6 s with nothing on screen) to learn what kind of page to open, which an id
     * already tells.
     */
    public static void open(Context context, Video channel) {
        if (channel.channelId != null) {
            ChannelPresenter.instance(context).openChannel(channel);
        } else {
            MediaServiceManager.chooseChannelPresenter(context, channel);
        }
    }

    public static void open(Context context, String channelId) {
        Video channel = new Video();
        channel.channelId = channelId;
        open(context, channel);
    }
}
