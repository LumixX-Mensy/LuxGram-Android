/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.widget.LinearLayout;

import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.telegram.messenger.AndroidUtilities.dp;

/** Real message bubbles on the user's wallpaper: they are drawn by the same code as in a chat. */
@SuppressLint("ViewConstructor")
public class LuxMessages extends LuxPreview {

    /** One message of the picture. */
    public static final class Line {
        String text, name;
        boolean out, deleted, edited;
        int color, minutesAgo;
        String[] reactions;

        public static Line in(String name, int color, int minutesAgo, String text) {
            final Line line = new Line();
            line.name = name;
            line.color = color;
            line.minutesAgo = minutesAgo;
            line.text = text;
            return line;
        }

        public static Line out(int minutesAgo, String text) {
            final Line line = in(null, 5, minutesAgo, text);
            line.out = true;
            return line;
        }

        public Line deleted() { deleted = true; return this; }
        public Line edited() { edited = true; return this; }
        public Line reactions(String... emoji) { reactions = emoji; return this; }
    }

    private final Consumer<List<Line>> source;
    private final LinearLayout list;
    private final int now = (int) (System.currentTimeMillis() / 1000);

    /** @param source is asked for the messages again after every change of the options */
    public LuxMessages(Context context, Theme.ResourcesProvider resources, Consumer<List<Line>> source) {
        super(context, resources, 0);
        this.source = source;
        Theme.createChatResources(context, false); // until a chat is opened there are no bubbles to draw with
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        addView(list, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 10, 0, 10));
        update();
    }

    @Override
    public void update() {
        final ArrayList<Line> lines = new ArrayList<>();
        source.accept(lines);
        while (list.getChildCount() > lines.size()) list.removeViewAt(list.getChildCount() - 1);
        for (int i = 0; i < lines.size(); i++) {
            Cell cell = (Cell) list.getChildAt(i);
            if (cell == null) {
                cell = new Cell(getContext(), resources);
                list.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }
            cell.setMessageObject(message(lines.get(i)), null, false, false, false);
            cell.requestLayout();
            cell.invalidate();
        }
        super.update();
    }

    private MessageObject message(Line line) {
        final int account = UserConfig.selectedAccount;
        final TLRPC.Message message = new TLRPC.TL_message();
        message.message = line.text;
        message.date = now - line.minutesAgo * 60;
        message.dialog_id = 1;
        message.flags = 259;
        message.id = 1;
        message.from_id = new TLRPC.TL_peerUser();
        message.from_id.user_id = UserConfig.getInstance(account).getClientUserId();
        message.peer_id = new TLRPC.TL_peerUser();
        message.peer_id.user_id = 0;
        message.media = new TLRPC.TL_messageMediaEmpty();
        message.out = line.out;
        message.ayuDeleted = line.deleted;
        if (line.edited) {
            message.edit_date = message.date + 60;
            message.flags |= TLRPC.MESSAGE_FLAG_EDITED;
        }
        if (line.reactions != null) {
            message.reactions = new TLRPC.TL_messageReactions();
            for (int i = 0; i < line.reactions.length; i++) {
                final TLRPC.TL_reactionCount count = new TLRPC.TL_reactionCount();
                final TLRPC.TL_reactionEmoji emoji = new TLRPC.TL_reactionEmoji();
                emoji.emoticon = line.reactions[i];
                count.reaction = emoji;
                count.count = 5 - 2 * i;
                message.reactions.results.add(count);
            }
        }
        final MessageObject object = new MessageObject(account, message, true, false);
        object.eventId = 1;
        object.overrideLinkColor = line.color;
        object.overrideLinkEmoji = 0;
        if (line.name != null) {
            object.customName = line.name;
            final TLRPC.User user = new TLRPC.TL_user();
            user.first_name = line.name;
            final AvatarDrawable avatar = new AvatarDrawable(user, false);
            avatar.setColor(color(Theme.keys_avatar_background[line.color]), color(Theme.keys_avatar_background2[line.color]));
            object.customAvatarDrawable = avatar;
        }
        object.resetLayout();
        return object;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        wallpaper(canvas);
    }

    private static class Cell extends ChatMessageCell {

        Cell(Context context, Theme.ResourcesProvider resources) {
            super(context, UserConfig.selectedAccount, false, null, resources);
            isChat = true;
            setFullyDraw(true);
            setDelegate(new ChatMessageCellDelegate() {
                @Override
                public boolean canPerformActions() {
                    return false;
                }
            });
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            final ImageReceiver avatar = getAvatarImage();
            if (avatar != null && avatar.getImageHeight() != 0 && getMessageObject() != null && !getMessageObject().isOutOwner()) {
                avatar.setImageCoords(avatar.getImageX(), getMeasuredHeight() - avatar.getImageHeight() - dp(4), avatar.getImageWidth(), avatar.getImageHeight());
                avatar.setRoundRadius((int) LuxShape.radius(avatar.getImageHeight()));
                avatar.setAlpha(LuxLook.messageAlpha(getMessageObject()));
                avatar.draw(canvas);
            }
            super.dispatchDraw(canvas);
        }
    }
}
