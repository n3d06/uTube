package com.newtube.mobile.ui.playback;

import com.liskovsoft.mediaserviceinterfaces.CommentsService;

import io.reactivex.rxjava3.core.Observable;

/** The comments of a channel's post: their "videoId" is the post's id, and a like names its comment. */
public interface PostCommentsService extends CommentsService {
    /** Completes once YouTube took it. */
    Observable<Void> likeObserve(String postId, String commentId, boolean liked);
}
