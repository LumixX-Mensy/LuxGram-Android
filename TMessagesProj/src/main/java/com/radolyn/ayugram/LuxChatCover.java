/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.MediaActivity;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.ProfileActivity;

/** Lies over a chat with a password, its profile and its media until it is typed. */
@SuppressLint("ViewConstructor")
public final class LuxChatCover extends FrameLayout {

    private final BaseFragment page;
    private final long dialogId;
    private AlertDialog question;
    private boolean asked;

    /** Puts the cover on or takes it off. */
    public static void update(BaseFragment page) {
        if (page == null || !(page.getFragmentView() instanceof ViewGroup)) return;
        final ViewGroup root = (ViewGroup) page.getFragmentView();
        LuxChatCover cover = null;
        for (int i = root.getChildCount() - 1; i >= 0 && cover == null; i--) {
            if (root.getChildAt(i) instanceof LuxChatCover) cover = (LuxChatCover) root.getChildAt(i);
        }
        final long dialogId = dialogOf(page);
        if (dialogId == 0 || !LuxChatRules.isLocked(dialogId)) {
            if (cover != null) cover.leave();
            return;
        }
        if (cover == null) {
            cover = new LuxChatCover(root.getContext(), page, dialogId);
            root.addView(cover, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            AndroidUtilities.hideKeyboard(root);
        } else {
            cover.bringToFront();
        }
        cover.asked = false;
    }

    /** @return 0 for a page that belongs to no chat. The own profile and stories are not a part of Saved Messages. */
    private static long dialogOf(BaseFragment page) {
        if (page instanceof ChatActivity) return ((ChatActivity) page).getDialogId();
        final long self = page.getUserConfig().getClientUserId();
        if (page instanceof ProfileActivity) {
            final ProfileActivity profile = (ProfileActivity) page;
            return profile.getDialogId() == self && !profile.saved ? 0 : profile.getDialogId();
        }
        if (page instanceof MediaActivity) {
            final long dialogId = ((MediaActivity) page).getDialogId();
            return dialogId == self && page.getArguments().getInt("type", MediaActivity.TYPE_MEDIA) != MediaActivity.TYPE_MEDIA ? 0 : dialogId;
        }
        return 0;
    }

    /** The page under the cover must not feel the fingers. */
    public static boolean covers(ViewGroup root) {
        final View last = root.getChildAt(root.getChildCount() - 1);
        return last instanceof LuxChatCover && last.getTag() == null;
    }

    /** The page is on the screen now: the question comes by itself, once. */
    public static void appeared(BaseFragment page) {
        update(page);
        if (!(page.getFragmentView() instanceof ViewGroup)) return;
        final ViewGroup root = (ViewGroup) page.getFragmentView();
        for (int i = 0; i < root.getChildCount(); i++) {
            if (root.getChildAt(i) instanceof LuxChatCover) {
                final LuxChatCover cover = (LuxChatCover) root.getChildAt(i);
                if (!cover.asked && !page.isInPreviewMode() && !page.isPaused()) {
                    cover.asked = true;
                    cover.ask();
                }
                return;
            }
        }
    }

    private LuxChatCover(Context context, BaseFragment page, long dialogId) {
        super(context);
        this.page = page;
        this.dialogId = dialogId;
        final Theme.ResourcesProvider resources = page.getResourceProvider();
        final int text = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources), accent = Theme.getColor(Theme.key_featuredStickers_addButton, resources);
        setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, resources) | 0xFF000000);
        setClickable(true);

        final LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setGravity(Gravity.CENTER_HORIZONTAL);
        final ImageView lock = new ImageView(context);
        lock.setScaleType(ImageView.ScaleType.CENTER);
        lock.setImageResource(R.drawable.outline_header_lock_24);
        lock.setScaleX(1.5f);
        lock.setScaleY(1.5f);
        lock.setColorFilter(new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN));
        final FrameLayout circle = new FrameLayout(context);
        circle.setBackground(Theme.createCircleDrawable(dp(88), Theme.multAlpha(accent, 0.12f)));
        circle.addView(lock, LayoutHelper.createFrame(48, 48, Gravity.CENTER));
        list.addView(circle, LayoutHelper.createLinear(88, 88));
        final TextView title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(text);
        title.setGravity(Gravity.CENTER);
        title.setText(t("This chat is closed with a password", "Чат закрыт паролем"));
        list.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 32, 18, 32, 18));
        final TextView button = new TextView(context);
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        button.setTypeface(AndroidUtilities.bold());
        button.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText, resources));
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(28), 0, dp(28), 0);
        button.setBackground(Theme.createRoundRectDrawable(dp(24), accent));
        button.setText(t("Enter the password", "Ввести пароль"));
        button.setOnClickListener(v -> ask());
        ScaleStateListAnimator.apply(button);
        list.addView(button, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 48));
        addView(list, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));

        if (!page.isInPreviewMode()) {
            final ImageView back = new ImageView(context);
            back.setScaleType(ImageView.ScaleType.CENTER);
            final BackDrawable arrow = new BackDrawable(false);
            arrow.setColor(text);
            back.setImageDrawable(arrow);
            back.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resources)));
            back.setContentDescription(LocaleController.getString(R.string.AccDescrGoBack));
            back.setOnClickListener(v -> page.finishFragment());
            addView(back, LayoutHelper.createFrame(56, 56, Gravity.TOP | Gravity.LEFT, 0, AndroidUtilities.statusBarHeight / AndroidUtilities.density, 0, 0));
        }
    }

    private void ask() {
        if (question != null && question.isShowing() || page.getParentActivity() == null || page.isInPreviewMode()) return;
        question = LuxPassword.ask(page.getParentActivity(), page.getResourceProvider(), t("Password of the chat", "Пароль чата"), null, t("Open", "Открыть"),
                password -> LuxChatRules.open(dialogId, password), () -> update(page));
    }

    private void leave() {
        if (question != null && question.isShowing()) question.dismiss();
        if (getTag() != null) return;
        setTag(true);
        animate().alpha(0f).setDuration(180).withEndAction(() -> {
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
            if (page instanceof ChatActivity) ((ChatActivity) page).updateMessagesVisiblePart(false); // what was not seen before is read now
        }).start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (question != null && question.isShowing()) question.dismiss();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        super.onTouchEvent(event);
        return true;
    }

    // ---- the menu of the chat

    /** The ghost mode and the password of one chat. */
    public static void showRules(BaseFragment fragment, long dialogId) {
        final Context context = fragment.getParentActivity();
        if (context == null) return;
        final Theme.ResourcesProvider resources = fragment.getResourceProvider();
        final BottomSheet sheet = new BottomSheet(context, false, resources);
        final LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        title(list, t("Ghost mode in this chat", "Призрак в этом чате"), 18, resources);
        final int now = LuxChatRules.ghost(dialogId);
        final int[] values = {LuxChatRules.COMMON, LuxChatRules.ALWAYS, LuxChatRules.NEVER};
        final String[] names = {t("As in the settings", "Как в настройках"), t("Always a ghost here", "Всегда призрак"), t("Never a ghost here", "Без призрака")};
        final String[] infos = {
                t("The common switches of ghost mode decide.", "Решают общие переключатели режима призрака."),
                t("They don't see that you have read, that you are typing and that you watched a story. “Online” can only be hidden from everybody at once.",
                        "Не видно, что ты прочитал(а), что печатаешь и что смотришь истории. «В сети» скрывается только сразу для всех."),
                t("Here everything is as usual, even when ghost mode is on.", "Здесь всё как обычно, даже когда режим призрака включён.")};
        for (int i = 0; i < values.length; i++) {
            final int value = values[i];
            list.addView(LuxRow.view(context, resources, value == now ? R.drawable.msg_select : R.drawable.lux_settings_ghost, names[i], infos[i], () -> {
                LuxChatRules.setGhost(dialogId, value);
                sheet.dismiss();
            }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        title(list, t("Password", "Пароль"), 10, resources);
        final boolean has = LuxChatRules.hasPassword(dialogId);
        list.addView(LuxRow.view(context, resources, R.drawable.msg_pin_code, has ? t("Remove the password", "Убрать пароль") : t("Set a password", "Поставить пароль"),
                has ? t("The chat opens without it again.", "Чат снова будет открываться без него.")
                        : t("LuxGram asks for it when the chat, its profile or its media are opened. The list of chats and notifications show no text of its messages.",
                        "LuxGram спросит его, когда откроешь чат, его профиль или медиа. В списке чатов и уведомлениях не будет текста сообщений."), () -> {
                    sheet.dismiss();
                    if (has) removePassword(fragment, dialogId); else newPassword(fragment, dialogId);
                }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        sheet.setCustomView(list);
        fragment.showDialog(sheet);
    }

    private static void title(LinearLayout list, String text, int top, Theme.ResourcesProvider resources) {
        final TextView title = LuxRow.text(list.getContext(), 18);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resources));
        title.setText(text);
        list.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 18, top, 18, 6));
    }

    private static void newPassword(BaseFragment fragment, long dialogId) {
        LuxPassword.create(fragment.getParentActivity(), fragment.getResourceProvider(), t("Password for this chat", "Пароль на этот чат"),
                t("The chat will open in this LuxGram only with it. Don't forget it: it can't be restored, only LuxGram installed anew opens the chat without it.",
                        "В этом LuxGram чат будет открываться только с ним. Не забудь его: восстановить нельзя, без него чат откроется, только если удалить LuxGram и поставить заново."),
                password -> Utilities.globalQueue.postRunnable(() -> {
                    final boolean done = LuxChatRules.setPassword(dialogId, password);
                    AndroidUtilities.runOnUIThread(() -> changed(fragment, done
                            ? t("The password is set. The chat closes when you leave LuxGram.", "Пароль стоит. Чат закроется, когда свернёшь LuxGram.") : null));
                }));
    }

    private static void removePassword(BaseFragment fragment, long dialogId) {
        LuxPassword.ask(fragment.getParentActivity(), fragment.getResourceProvider(), t("Password of the chat", "Пароль чата"), t("Type it to remove it.", "Введи его, чтобы убрать."),
                t("Remove", "Убрать"), password -> {
                    final String problem = LuxChatRules.open(dialogId, password);
                    if (problem == null) LuxChatRules.removePassword(dialogId);
                    return problem;
                }, () -> changed(fragment, t("The password is removed", "Пароль убран")));
    }

    private static void changed(BaseFragment fragment, String text) {
        for (int a = 0; a < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (org.telegram.messenger.UserConfig.isValidAccount(a)) {
                NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_MESSAGE_TEXT);
            }
        }
        if (fragment.getParentActivity() == null) return;
        if (text == null) {
            BulletinFactory.of(fragment).createErrorBulletin(t("Did not work. Try again.", "Не получилось. Попробуй ещё раз.")).show();
        } else {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.done, text).show();
        }
    }
}
