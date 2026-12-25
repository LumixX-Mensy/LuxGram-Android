/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManagerFixed;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagePreviewParams;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SizeNotifierFrameLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Over the menu of a held "Send" button: the forwarded messages, photos too, as the others will get them. It is made of
 * the same cells as a chat and changes at once with "Hide the sender's name" and "Hide the caption".
 */
@SuppressLint("ViewConstructor")
public final class LuxForwardPreview extends FrameLayout {

    private static final long SERVICE = 777000;

    private final int account;
    private final MessagePreviewParams.Messages messages;
    private final ArrayList<MessageObject> shown = new ArrayList<>();
    private final MessageObject comment;
    private final Theme.ResourcesProvider resources;
    private final SizeNotifierFrameLayout chat;
    private final RecyclerListView list;
    private final LuxListen listen;
    private final Cells adapter = new Cells();
    private final ArrayList<MessageObject.GroupedMessages> drawn = new ArrayList<>();
    private final int width, height;
    private final float scale;

    /**
     * @param chats who gets them
     * @param comment what was written for the forwarded messages, or null
     * @param maxHeight in pixels
     * @return null when there is nothing to show
     */
    public static LuxForwardPreview create(Context context, int account, ArrayList<MessageObject> forwarded, List<Long> chats, CharSequence comment, int maxHeight, Theme.ResourcesProvider resources) {
        if (forwarded == null || forwarded.isEmpty() || maxHeight < dp(90)) {
            return null;
        }
        try {
            // In Saved Messages and secret chats a cell never draws "Forwarded from", then any other chat will do.
            long to = SERVICE;
            for (long chat : chats) {
                if (chat != UserConfig.getInstance(account).getClientUserId() && !DialogObject.isEncryptedDialog(chat)) {
                    to = chat;
                    break;
                }
            }
            final MessagePreviewParams params = new MessagePreviewParams(false, false, false);
            params.updateForward(new ArrayList<>(forwarded), to);
            return params.forwardMessages == null ? null : new LuxForwardPreview(context, account, params.forwardMessages, comment, maxHeight, resources);
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    private LuxForwardPreview(Context context, int account, MessagePreviewParams.Messages messages, CharSequence text, int maxHeight, Theme.ResourcesProvider resources) {
        super(context);
        this.account = account;
        this.messages = messages;
        this.resources = resources;
        comment = comment(account, text);
        shown.addAll(messages.previewMessages);
        if (comment != null) {
            shown.add(comment); // the list goes from the bottom to the top, and the comment is sent first
        }

        boolean pictures = shown.size() > 2;
        for (MessageObject message : messages.previewMessages) {
            pictures |= message.type != MessageObject.TYPE_TEXT && !message.isMusic() && !message.isVoice();
        }
        final int screen = Math.min(AndroidUtilities.displaySize.x, AndroidUtilities.displaySize.y), wanted = dp(pictures ? 480 : 210);
        width = Math.min(screen - dp(40), dp(330));
        // as much smaller as it takes to see a whole photo
        final float narrow = width / (float) screen;
        height = (int) Math.min(maxHeight, wanted * narrow);
        scale = Math.max(.45f, Math.min(narrow, height / (float) wanted));

        chat = new SizeNotifierFrameLayout(context) {
            @Override
            protected Drawable getNewDrawable() {
                final Drawable drawable = Theme.getCachedWallpaperNonBlocking();
                return drawable != null ? drawable : super.getNewDrawable();
            }
        };
        chat.setBackgroundImage(Theme.getCachedWallpaper(), Theme.isWallpaperMotion());
        chat.setOccupyStatusBar(false);
        chat.setPivotX(0);
        chat.setPivotY(0);
        chat.setScaleX(scale);
        chat.setScaleY(scale);
        list = new Chat(context);
        listen = new LuxListen(account, list);
        chat.addView(list, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        addView(chat);

        final TextView title = LuxRow.text(context, 12);
        title.setText(t("This is how it will arrive", "Так придёт сообщение"));
        title.setTextColor(0xffffffff);
        title.setPadding(dp(9), dp(3), dp(9), dp(3));
        title.setBackground(Theme.createRoundRectDrawable(dp(11), 0x66000000));
        addView(title, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 6, 0, 0));

        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(10));
            }
        });
        setClipToOutline(true);
        hide(false, false);
        list.scrollToPosition(shown.size() - 1); // the name is at the top
    }

    public int width() {
        return width;
    }

    private static MessageObject comment(int account, CharSequence text) {
        if (TextUtils.isEmpty(text) || TextUtils.getTrimmedLength(text) == 0) {
            return null;
        }
        final CharSequence[] parts = {AndroidUtilities.getTrimmedString(new android.text.SpannableStringBuilder(text))};
        final TLRPC.TL_message message = new TLRPC.TL_message();
        message.peer_id = new TLRPC.TL_peerUser();
        message.from_id = new TLRPC.TL_peerUser();
        message.peer_id.user_id = message.from_id.user_id = UserConfig.getInstance(account).getClientUserId();
        message.entities = MediaDataController.getInstance(account).getEntities(parts, true);
        message.message = parts[0].toString();
        message.date = ConnectionsManager.getInstance(account).getCurrentTime();
        message.out = true;
        return new MessageObject(account, message, true, false);
    }

    /** The same that is done with the messages when they are sent. */
    public void hide(boolean name, boolean caption) {
        for (MessageObject message : messages.previewMessages) {
            message.forceUpdate = true;
            message.hideSendersName = name;
            if (name) {
                message.messageOwner.flags &= ~TLRPC.MESSAGE_FLAG_FWD;
            } else if (message.messageOwner.fwd_from != null) {
                message.messageOwner.flags |= TLRPC.MESSAGE_FLAG_FWD;
            }
            if (caption) {
                message.caption = null;
            } else {
                message.generateCaption();
            }
        }
        adapter.notifyDataSetChanged();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        chat.measure(MeasureSpec.makeMeasureSpec((int) Math.ceil(width / scale), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((int) Math.ceil(height / scale), MeasureSpec.EXACTLY));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true); // the finger scrolls the messages, not the menu
        }
        super.dispatchTouchEvent(event);
        return true;
    }

    private MessageObject.GroupedMessages group(MessageObject message) {
        final MessageObject.GroupedMessages group = message.getGroupId() == 0 ? null : messages.groupedMessagesMap.get(message.getGroupId());
        return group == null || group.messages.size() <= 1 || group.getPosition(message) == null ? null : group;
    }

    /** What the list of a chat does for albums, without its animations. */
    private final class Chat extends RecyclerListView {

        Chat(Context context) {
            super(context, resources);
            setItemAnimator(null);
            setClipToPadding(false);
            setPadding(0, dp(34), 0, dp(6));
            setAdapter(adapter);
            final GridLayoutManagerFixed layout = new GridLayoutManagerFixed(context, 1000, LinearLayoutManager.VERTICAL, true) {
                @Override
                public boolean shouldLayoutChildFromOpositeSide(View child) {
                    return false;
                }

                @Override
                protected boolean hasSiblingChild(int position) {
                    final MessageObject message = shown.get(position);
                    final MessageObject.GroupedMessages group = group(message);
                    if (group == null) {
                        return false;
                    }
                    final MessageObject.GroupedMessagePosition own = group.getPosition(message);
                    if (own.minX == own.maxX || own.minY != own.maxY || own.minY == 0) {
                        return false;
                    }
                    for (MessageObject.GroupedMessagePosition other : group.posArray) {
                        if (other != own && other.minY <= own.minY && other.maxY >= own.minY) {
                            return true;
                        }
                    }
                    return false;
                }
            };
            layout.setSpanSizeLookup(new GridLayoutManagerFixed.SpanSizeLookup() {
                @Override
                public int getSpanSize(int position) {
                    if (position >= 0 && position < shown.size()) {
                        final MessageObject message = shown.get(position);
                        final MessageObject.GroupedMessages group = group(message);
                        if (group != null) {
                            return group.getPosition(message).spanSize;
                        }
                    }
                    return 1000;
                }
            });
            setLayoutManager(layout);
            addItemDecoration(new RecyclerView.ItemDecoration() {
                @Override
                public void getItemOffsets(@NonNull Rect out, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                    out.set(0, 0, 0, 0);
                    final ChatMessageCell cell = (ChatMessageCell) view;
                    final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();
                    final MessageObject.GroupedMessagePosition own = cell.getCurrentPosition();
                    if (group == null || own == null || own.siblingHeights == null) {
                        return;
                    }
                    final float most = Math.max(AndroidUtilities.displaySize.x, AndroidUtilities.displaySize.y) * .5f;
                    int h = cell.getExtraInsetHeight();
                    for (float part : own.siblingHeights) {
                        h += (int) Math.ceil(most * part);
                    }
                    h += (own.maxY - own.minY) * Math.round(7 * AndroidUtilities.density);
                    for (MessageObject.GroupedMessagePosition other : group.posArray) {
                        if (other.minY != own.minY || other.minX == own.minX && other.maxX == own.maxX && other.maxY == own.maxY) {
                            continue;
                        }
                        h -= (int) Math.ceil(most * other.ph) - dp(4);
                        break;
                    }
                    out.bottom = -h;
                }
            });
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            for (int i = 0; i < getChildCount(); i++) {
                ((ChatMessageCell) getChildAt(i)).setParentViewSize(chat.getMeasuredWidth(), chat.getBackgroundSizeY());
            }
            drawAlbums(canvas);
            super.dispatchDraw(canvas);
        }

        /** The bubble behind an album is one for all its photos. */
        private void drawAlbums(Canvas canvas) {
            drawn.clear();
            for (int i = 0; i < getChildCount(); i++) {
                final ChatMessageCell cell = (ChatMessageCell) getChildAt(i);
                final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();
                if (group == null || group.messages.size() == 1 || cell.getCurrentPosition() == null) {
                    continue;
                }
                int left = cell.getLeft() + cell.getBackgroundDrawableLeft(), right = cell.getLeft() + cell.getBackgroundDrawableRight();
                int top = cell.getTop() + cell.getPaddingTop() + cell.getBackgroundDrawableTop(), bottom = cell.getTop() + cell.getPaddingTop() + cell.getBackgroundDrawableBottom();
                if ((cell.getCurrentPosition().flags & MessageObject.POSITION_FLAG_TOP) == 0) {
                    top -= dp(10);
                }
                if ((cell.getCurrentPosition().flags & MessageObject.POSITION_FLAG_BOTTOM) == 0) {
                    bottom += dp(10);
                }
                if (!drawn.contains(group)) {
                    drawn.add(group);
                    group.transitionParams.left = left;
                    group.transitionParams.top = top;
                    group.transitionParams.right = right;
                    group.transitionParams.bottom = bottom;
                } else {
                    group.transitionParams.left = Math.min(left, group.transitionParams.left);
                    group.transitionParams.top = Math.min(top, group.transitionParams.top);
                    group.transitionParams.right = Math.max(right, group.transitionParams.right);
                    group.transitionParams.bottom = Math.max(bottom, group.transitionParams.bottom);
                }
                group.transitionParams.cell = cell;
                group.transitionParams.pinnedTop = cell.isPinnedTop();
                group.transitionParams.pinnedBotton = cell.isPinnedBottom();
            }
            for (MessageObject.GroupedMessages group : drawn) {
                group.transitionParams.cell.drawBackground(canvas, (int) group.transitionParams.left, (int) group.transitionParams.top,
                        (int) group.transitionParams.right, (int) group.transitionParams.bottom, group.transitionParams.pinnedTop, group.transitionParams.pinnedBotton, false, 0);
                group.transitionParams.cell = null;
                group.transitionParams.drawCaptionLayout = group.hasCaption;
            }
        }

        @Override
        public boolean drawChild(Canvas canvas, View child, long drawingTime) {
            final ChatMessageCell cell = (ChatMessageCell) child;
            final boolean result = super.drawChild(canvas, child, drawingTime);
            canvas.save();
            canvas.translate(cell.getX(), cell.getY());
            cell.drawContent(canvas, true);
            cell.layoutTextXY(true);
            cell.drawMessageText(canvas);
            final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();
            final MessageObject.GroupedMessagePosition own = cell.getCurrentPosition();
            if (group == null || own != null && (own.flags & cell.captionFlag()) != 0 && (own.flags & MessageObject.POSITION_FLAG_LEFT) != 0 || group.isDocuments) {
                cell.drawCaptionLayout(canvas, false, cell.getAlpha());
                cell.drawReactionsLayout(canvas, cell.getAlpha(), null);
                cell.drawCommentLayout(canvas, cell.getAlpha());
            }
            if (group != null) {
                cell.drawNamesLayout(canvas, cell.getAlpha());
            }
            if (own != null && own.last) {
                cell.drawTime(canvas, cell.getAlpha(), true);
            }
            cell.drawOverlays(canvas);
            canvas.restore();
            cell.getTransitionParams().recordDrawingStatePreview();
            return result;
        }
    }

    private final class Cells extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private org.telegram.messenger.ChatMessageSharedResources shared;

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            if (shared == null) {
                shared = new org.telegram.messenger.ChatMessageSharedResources(parent.getContext());
            }
            final ChatMessageCell cell = new ChatMessageCell(parent.getContext(), account, false, shared, resources) {
                @Override
                public void invalidate() {
                    super.invalidate();
                    if (list != null) list.invalidate();
                }

                @Override
                public void invalidate(int l, int t, int r, int b) {
                    super.invalidate(l, t, r, b);
                    if (list != null) list.invalidate();
                }
            };
            cell.setClipChildren(false);
            cell.setClipToPadding(false);
            cell.setDelegate(new ChatMessageCell.ChatMessageCellDelegate() {
                @Override
                public boolean canPerformActions() {
                    return LuxListen.possible(cell);
                }

                @Override
                public boolean needPlayMessage(ChatMessageCell cell, MessageObject message, boolean muted) {
                    return listen.play(cell, message, muted);
                }
            });
            return new RecyclerListView.Holder(cell);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            final ChatMessageCell cell = (ChatMessageCell) holder.itemView;
            final MessageObject message = shown.get(position);
            cell.setInvalidateSpoilersParent(messages.hasSpoilers);
            cell.setParentViewSize(chat.getMeasuredWidth(), chat.getMeasuredHeight());
            cell.setMessageObject(message, group(message), true, true, false);
        }

        @Override
        public int getItemCount() {
            return shown.size();
        }
    }
}
