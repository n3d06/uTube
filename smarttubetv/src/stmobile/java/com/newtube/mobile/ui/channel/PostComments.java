package com.newtube.mobile.ui.channel;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.liskovsoft.mediaserviceinterfaces.data.CommentGroup;
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.youtubeapi.common.helpers.PostDataHelper;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;
import com.newtube.mobile.ui.common.Json;
import com.newtube.mobile.ui.common.WebApi;
import com.newtube.mobile.ui.playback.PostCommentsService;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import io.reactivex.rxjava3.core.Observable;

/**
 * NEWTUBE(channel-tabs): the comments of a channel's post, for the comments panel. The TV client,
 * which the service asks, has none, so they are the website's, read without the account. A comment
 * is written as the account, with the TV client its sign-in is good for, as {@link PostLikes} are.
 */
final class PostComments implements PostCommentsService {
    private static final String FIELDS = "onResponseReceivedEndpoints("
            + "reloadContinuationItemsCommand.continuationItems(commentThreadRenderer,commentViewModel,continuationItemRenderer),"
            + "appendContinuationItemsAction.continuationItems(commentThreadRenderer,commentViewModel,continuationItemRenderer)),"
            + "frameworkUpdates.entityBatchUpdate.mutations.payload.commentEntityPayload";

    /** Whose posts these are: a post's id alone does not name it. */
    private volatile String mChannelId = "";

    void setChannel(String channelId) {
        mChannelId = channelId;
    }

    /** Where a post's comments start, for {@link #getCommentsObserve}. */
    static String key(String channelId, String postId, boolean newest) {
        WebApi.Proto order = new WebApi.Proto().number(6, newest ? 1 : 0).number(15, 2).number(25, 0)
                .string(29, postId).string(30, channelId);
        WebApi.Proto comments = new WebApi.Proto().string(2, "posts")
                .message(53, new WebApi.Proto().message(4, order).number(7, 1).string(8, "comments-section"));
        WebApi.Proto page = new WebApi.Proto().string(2, "FEcomment_post_detail_page_web_top_level")
                .string(3, comments.base64Url());
        return WebApi.percentEncoded(new WebApi.Proto().message(80226972, page).base64Url());
    }

    @Override
    public Observable<CommentGroup> getCommentsObserve(String key) {
        return RxHelper.fromCallable(() -> parse(WebApi.post("browse", "continuation", key, FIELDS)));
    }

    @VisibleForTesting
    static CommentGroup parse(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        // The rows only name their comments; the words come beside them.
        Map<String, JSONObject> entities = new HashMap<>();
        JSONArray mutations = Json.array(Json.at(root, "frameworkUpdates", "entityBatchUpdate"), "mutations");
        for (int i = 0; i < mutations.length(); i++) {
            JSONObject entity = Json.at(mutations.optJSONObject(i), "payload", "commentEntityPayload");
            if (entity != null) {
                entities.put(entity.optString("key"), entity);
            }
        }
        List<CommentItem> comments = new ArrayList<>();
        String next = null;
        JSONArray received = Json.array(root, "onResponseReceivedEndpoints");
        for (int i = 0; i < received.length(); i++) {
            JSONObject command = Json.at(received.optJSONObject(i), "reloadContinuationItemsCommand");
            if (command == null) {
                command = Json.at(received.optJSONObject(i), "appendContinuationItemsAction");
            }
            JSONArray items = Json.array(command, "continuationItems");
            for (int j = 0; j < items.length(); j++) {
                JSONObject item = items.optJSONObject(j);
                JSONObject thread = Json.at(item, "commentThreadRenderer");
                JSONObject row = thread != null ? Json.at(thread, "commentViewModel", "commentViewModel")
                        : Json.at(item, "commentViewModel"); // a reply
                JSONObject entity = row != null ? entities.get(row.optString("commentKey")) : null;
                if (entity != null) {
                    comments.add(new Comment(row, entity, Json.at(thread, "replies", "commentRepliesRenderer")));
                } else if (Json.at(item, "continuationItemRenderer") != null) {
                    next = token(item);
                }
            }
        }
        return new Page(comments, next);
    }

    /** More of a list loads by itself; more replies hang on a button. */
    @Nullable
    private static String token(@Nullable JSONObject item) {
        JSONObject renderer = Json.at(item, "continuationItemRenderer");
        JSONObject command = Json.at(renderer, "continuationEndpoint", "continuationCommand");
        if (command == null) {
            command = Json.at(renderer, "button", "buttonRenderer", "command", "continuationCommand");
        }
        return command != null ? command.optString("token", null) : null;
    }

    private static final class Page implements CommentGroup {
        private final List<CommentItem> mComments;
        @Nullable private final String mNext;

        Page(List<CommentItem> comments, @Nullable String next) {
            mComments = comments;
            mNext = next;
        }

        @Override
        public List<CommentItem> getComments() {
            return mComments;
        }

        @Nullable
        @Override
        public String getNextCommentsKey() {
            return mNext;
        }
    }

    private static final class Comment implements CommentItem {
        @Nullable private final String mId;
        private final String mMessage;
        private final String mAuthor;
        @Nullable private final String mPhoto;
        private final String mTime;
        private final String mLikes;
        @Nullable private final String mPinned;
        @Nullable private final String mRepliesKey;
        @Nullable private final String mReplyCount;
        @Nullable private final List<Span> mSpans;

        Comment(JSONObject row, JSONObject entity, @Nullable JSONObject replies) {
            JSONObject properties = Json.at(entity, "properties");
            JSONObject content = Json.at(properties, "content");
            JSONObject author = Json.at(entity, "author");
            JSONObject toolbar = Json.at(entity, "toolbar");
            mId = string(properties, "commentId");
            mMessage = string(content, "content");
            mAuthor = string(author, "displayName");
            mPhoto = author != null ? author.optString("avatarThumbnailUrl", null) : null;
            mTime = string(properties, "publishedTime");
            mLikes = string(toolbar, "likeCountNotliked").trim();
            mPinned = row.optString("pinnedText", null);
            mRepliesKey = token(Json.array(replies, "contents").optJSONObject(0));
            String label = Json.text(Json.at(replies, "viewReplies", "buttonRenderer"), "text");
            mReplyCount = label.isEmpty() ? null : label;
            mSpans = spans(content, mMessage.length());
        }

        /** One just written: {@code renderer} is how the TV client is told of it; empty = done, but not told. */
        Comment(JSONObject renderer, String message) {
            mId = renderer.optString("commentId", null);
            mMessage = message;
            mAuthor = Json.text(renderer, "authorText");
            mPhoto = Json.lastUrl(Json.at(renderer, "authorThumbnail"), "thumbnails");
            mTime = Json.text(renderer, "publishedTimeText");
            mLikes = "";
            mPinned = null;
            mRepliesKey = null;
            mReplyCount = null;
            mSpans = null;
        }

        private static String string(@Nullable JSONObject node, String name) {
            return node != null ? node.optString(name) : "";
        }

        @Nullable
        private static List<Span> spans(@Nullable JSONObject content, int length) {
            List<Span> spans = new ArrayList<>();
            JSONArray styles = Json.array(content, "styleRuns");
            for (int i = 0; i < styles.length(); i++) {
                JSONObject run = styles.optJSONObject(i);
                String weight = string(run, "weightLabel");
                if (weight.equals("FONT_WEIGHT_MEDIUM") || weight.equals("FONT_WEIGHT_BOLD")) {
                    add(spans, run, length, true, null, null, -1);
                }
            }
            JSONArray links = Json.array(content, "commandRuns");
            for (int i = 0; i < links.length(); i++) {
                JSONObject run = links.optJSONObject(i);
                JSONObject command = Json.at(run, "onTap", "innertubeCommand");
                JSONObject watch = Json.at(command, "watchEndpoint");
                if (watch != null && watch.has("videoId")) {
                    add(spans, run, length, false, null, watch.optString("videoId"), watch.optInt("startTimeSeconds", -1));
                } else {
                    String url = ChannelPost.url(command);
                    if (url != null) {
                        add(spans, run, length, false, url, null, -1);
                    }
                }
            }
            return spans.isEmpty() ? null : spans;
        }

        private static void add(List<Span> spans, JSONObject run, int length, boolean bold, @Nullable String url,
                @Nullable String videoId, int startTimeSeconds) {
            int start = run.optInt("startIndex");
            int end = Math.min(length, start + run.optInt("length"));
            if (start >= 0 && start < end) {
                spans.add(new Span(start, end, bold, url, videoId, startTimeSeconds));
            }
        }

        @Nullable
        @Override
        public String getId() {
            return mId;
        }

        @Override
        public String getMessage() {
            return mMessage;
        }

        @Override
        public String getAuthorName() {
            return mAuthor;
        }

        @Nullable
        @Override
        public String getAuthorPhoto() {
            return mPhoto;
        }

        @Override
        public String getPublishedDate() {
            return mTime;
        }

        @Nullable
        @Override
        public String getNestedCommentsKey() {
            return mRepliesKey;
        }

        @Override
        public boolean isLiked() {
            return false; // read without the account
        }

        @Override
        public String getLikeCount() {
            return mLikes;
        }

        @Nullable
        @Override
        public String getReplyCount() {
            return mReplyCount;
        }

        @Override
        public boolean isEmpty() {
            return mReplyCount == null || mRepliesKey == null; // as the service's own: no replies
        }

        @Nullable
        @Override
        public String getPinnedLabel() {
            return mPinned;
        }

        @Nullable
        @Override
        public List<Span> getMessageSpans() {
            return mSpans;
        }
    }

    @Override
    public Observable<Void> toggleLikeObserve(String key) {
        return unsupported(); // likeObserve
    }

    @Override
    public Observable<Void> toggleDislikeObserve(String key) {
        return unsupported();
    }

    @Override
    public Observable<CommentItem> createCommentObserve(String postId, String commentText) {
        String channelId = mChannelId;
        return RxHelper.fromCallable(() -> created(send("comment/create_comment", "\"createCommentParams\":\""
                + createParams(channelId, postId, null) + "\",\"commentText\":" + JSONObject.quote(commentText)), commentText));
    }

    @Override
    public Observable<CommentItem> createReplyObserve(String postId, String parentCommentId, String commentText) {
        String channelId = mChannelId;
        return RxHelper.fromCallable(() -> created(send("comment/create_comment_reply", "\"createReplyParams\":\""
                + createParams(channelId, postId, parentCommentId) + "\",\"commentText\":"
                + JSONObject.quote(commentText)), commentText));
    }

    @Override
    public Observable<Void> likeObserve(String postId, String commentId, boolean liked) {
        return act(actionParams(5, liked ? 0 : 1, mChannelId, postId, commentId));
    }

    @Override
    public Observable<Void> deleteCommentObserve(String postId, String commentId) {
        return act(actionParams(6, -1, mChannelId, postId, commentId));
    }

    private static Observable<Void> act(String action) {
        return RxHelper.fromCallable(() -> {
            if (!checkDone(new JSONObject(send("comment/perform_comment_action", "\"actions\":[\"" + action + "\"]")))) {
                throw new IOException("no result in the answer");
            }
            return true;
        }).ignoreElements().toObservable();
    }

    private static String send(String endpoint, String data) throws IOException {
        YouTubeSignInService.instance().checkAuth();
        if (!YouTubeSignInService.instance().isSigned()) {
            throw new IOException("signed out");
        }
        return WebApi.postSigned(endpoint, PostDataHelper.createQueryTV(data), null);
    }

    /**
     * As the website's comment box on a post (also in bot-jonas/youtube-community-tab, post.py). A
     * reply's are not written down anywhere: field 4 names the comment, as it does under a video.
     */
    @VisibleForTesting
    static String createParams(String channelId, String postId, @Nullable String parentId) {
        WebApi.Proto params = new WebApi.Proto();
        if (parentId != null) {
            params.string(4, parentId);
        }
        return WebApi.percentEncoded(params.message(5, new WebApi.Proto().number(1, 0)).number(10, 1)
                .string(20, postId).string(21, channelId).base64Url());
    }

    /**
     * As the website's "Delete" (6) and like (5; {@code undo}: 0 = like, 1 = take it back, -1 = not a
     * like) on a post's comment (comment.py there, without its author's own id).
     */
    @VisibleForTesting
    static String actionParams(int type, int undo, String channelId, String postId, String commentId) {
        WebApi.Proto params = new WebApi.Proto().number(1, type).number(2, 7).string(3, commentId).number(6, 0);
        if (undo >= 0) {
            params.number(7, undo);
        }
        return WebApi.percentEncoded(params.number(10, 0).number(21, 1).string(22, postId).string(23, channelId).number(30, 1).base64Url());
    }

    /**
     * The new comment. YouTube can say it is done without describing it: an item with no id then,
     * never an error, or a retry would post it twice.
     */
    @VisibleForTesting
    static CommentItem created(String json, String text) throws IOException, JSONException {
        JSONObject answer = new JSONObject(json);
        boolean done = checkDone(answer);
        JSONObject renderer = find(answer, "commentRenderer", "commentId");
        if (renderer == null && !done) {
            throw new IOException("no comment in the answer");
        }
        return new Comment(renderer != null ? renderer : new JSONObject(), text);
    }

    /** Throws YouTube's refusal, in the service's form; false when the answer does not say. */
    private static boolean checkDone(JSONObject answer) throws IOException {
        JSONObject result = find(answer, "actionResult", "status");
        if (result == null) {
            return false;
        }
        String status = result.optString("status");
        if (!status.equals("STATUS_SUCCEEDED")) {
            String reason = Json.text(result, "feedbackText");
            throw new IOException("ErrorResponse: " + (reason.isEmpty() ? status : reason));
        }
        return true;
    }

    /** The first object called {@code name}, however deep, that has a {@code key}. */
    @Nullable
    private static JSONObject find(@Nullable Object node, String name, String key) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject named = object.optJSONObject(name);
            if (named != null && named.has(key)) {
                return named;
            }
            for (Iterator<String> names = object.keys(); names.hasNext(); ) {
                JSONObject found = find(object.opt(names.next()), name, key);
                if (found != null) {
                    return found;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                JSONObject found = find(array.opt(i), name, key);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static <T> Observable<T> unsupported() {
        return Observable.error(new UnsupportedOperationException());
    }
}
