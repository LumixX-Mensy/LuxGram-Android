/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.Components.glass.GlassTabView;

import java.util.ArrayList;

/** The tabs at the bottom of the main screen: which of them are there, and in what order. Until something is chosen they are the ones of Telegram. */
public final class LuxTabs {

    /** The same numbers as in MainTabsActivity. */
    public static final int CHATS = 0, NEWS = 1, CONTACTS = 2, SETTINGS = 3, CALLS = 4, PROFILE = 5;
    public static final int COUNT = 6;
    /** With fewer there is nothing to switch between. */
    public static final int FEWEST = 2;

    static final String KEY = "mainTabs";
    private static final int[] USUAL = {NEWS, CHATS, CONTACTS, SETTINGS, CALLS, PROFILE};
    private static final String[] NAMES = {"chats", "news", "contacts", "settings", "calls", "profile"};

    /** All tabs from left to right, a minus in front of a hidden one; empty while nothing was chosen. */
    private static volatile String chosen = store().getString(KEY, "");

    private LuxTabs() {}

    private static SharedPreferences store() {
        return ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    static boolean isValid(String value) {
        return value.isEmpty() || parse(value).size() == COUNT;
    }

    public static boolean isChosen() {
        return !chosen.isEmpty();
    }

    /** Tab numbers, those of hidden tabs as -1 - number. What a later version added goes to the end. */
    private static ArrayList<Integer> parse(String value) {
        final ArrayList<Integer> tabs = new ArrayList<>(COUNT);
        for (String word : value.split(",")) {
            final boolean hidden = word.startsWith("-");
            final String name = hidden ? word.substring(1) : word;
            for (int tab = 0; tab < COUNT; tab++) {
                if (NAMES[tab].equals(name) && !tabs.contains(tab) && !tabs.contains(-1 - tab)) {
                    tabs.add(hidden && tab != CHATS ? -1 - tab : tab);
                }
            }
        }
        return tabs;
    }

    private static ArrayList<Integer> current(int account) {
        final ArrayList<Integer> tabs = parse(chosen);
        if (tabs.isEmpty()) {
            final boolean news = MessagesController.getInstance(account).newsFeedAllowed();
            final boolean calls = UserConfig.getInstance(account).showCallsTab && !news;
            for (int tab : USUAL) {
                final boolean on = tab == NEWS ? news : tab == CONTACTS ? !news : tab == CALLS ? calls : tab != SETTINGS || !calls;
                tabs.add(on ? tab : -1 - tab);
            }
        }
        for (int tab : USUAL) {
            if (!tabs.contains(tab) && !tabs.contains(-1 - tab)) {
                tabs.add(tab == CHATS ? tab : -1 - tab);
            }
        }
        return tabs;
    }

    /** News are there only when Telegram gives them to this account. */
    private static boolean exists(int account, int tab) {
        return tab != NEWS || MessagesController.getInstance(account).newsFeedAllowed();
    }

    /** Those on the screen, from left to right. */
    public static int[] shown(int account) {
        final int[] result = new int[COUNT];
        int count = 0;
        for (int tab : current(account)) {
            if (tab >= 0 && exists(account, tab)) result[count++] = tab;
        }
        return java.util.Arrays.copyOf(result, count);
    }

    public static boolean isShown(int account, int tab) {
        return exists(account, tab) && current(account).contains(tab);
    }

    /** Those the user can choose from, hidden ones too. */
    static ArrayList<Integer> all(int account) {
        final ArrayList<Integer> tabs = new ArrayList<>(COUNT);
        for (int tab : current(account)) {
            final int number = tab < 0 ? -1 - tab : tab;
            if (exists(account, number)) tabs.add(number);
        }
        return tabs;
    }

    /** @param order what all() gave, in the new order */
    static void setOrder(int account, ArrayList<Integer> order) {
        final ArrayList<Integer> old = current(account), tabs = new ArrayList<>(COUNT);
        for (int tab : order) {
            tabs.add(old.contains(tab) ? tab : -1 - tab);
        }
        for (int tab : old) { // News of an account that has none now
            if (!tabs.contains(tab)) tabs.add(Math.min(old.indexOf(tab), tabs.size()), tab);
        }
        save(tabs);
    }

    /** @return false when it has to stay */
    public static boolean turn(int account, int tab, boolean on) {
        if (!on && (tab == CHATS || shown(account).length <= FEWEST)) {
            return false;
        }
        final ArrayList<Integer> tabs = current(account);
        final int at = tabs.indexOf(on ? -1 - tab : tab);
        if (at >= 0) {
            tabs.set(at, on ? tab : -1 - tab);
            save(tabs);
        }
        return true;
    }

    /** @return the account after this one in the order of the menu of accounts, or -1 when there is no other */
    public static int nextAccount(int account) {
        final ArrayList<Integer> accounts = new ArrayList<>();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                accounts.add(a);
            }
        }
        accounts.sort((a, b) -> Integer.compare(UserConfig.getInstance(a).loginTime, UserConfig.getInstance(b).loginTime));
        return accounts.size() < 2 ? -1 : accounts.get((accounts.indexOf(account) + 1) % accounts.size());
    }

    static void reset() {
        chosen = "";
        store().edit().remove(KEY).apply();
        tell();
    }

    private static void save(ArrayList<Integer> tabs) {
        final StringBuilder text = new StringBuilder();
        for (int tab : tabs) {
            if (text.length() > 0) text.append(',');
            text.append(tab < 0 ? "-" + NAMES[-1 - tab] : NAMES[tab]);
        }
        chosen = text.toString();
        store().edit().putString(KEY, chosen).apply();
        tell();
    }

    private static void tell() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (UserConfig.getInstance(account).isClientActivated()) {
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.callTabsVisibleToggled);
            }
        }
    }

    // ---- how they look in the editor

    static String title(int tab) {
        switch (tab) {
            case CHATS: return LocaleController.getString(R.string.MainTabsChats);
            case NEWS: return LocaleController.getString(R.string.NewsTitle);
            case CONTACTS: return LocaleController.getString(R.string.MainTabsContacts);
            case SETTINGS: return LocaleController.getString(R.string.Settings);
            case CALLS: return LocaleController.getString(R.string.MainTabsCalls);
            default: return LocaleController.getString(R.string.MainTabsProfile);
        }
    }

    static int icon(int tab) {
        switch (tab) {
            case CHATS: return R.drawable.msg_discussion;
            case NEWS: return R.drawable.tabs_news_24;
            case CONTACTS: return R.drawable.msg_contacts;
            case SETTINGS: return R.drawable.msg_settings;
            case CALLS: return R.drawable.msg_calls;
            default: return R.drawable.msg_openprofile;
        }
    }

    static GlassTabView view(Context context, org.telegram.ui.ActionBar.Theme.ResourcesProvider resources, int account, int tab) {
        switch (tab) {
            case CHATS: return GlassTabView.createMainTab(context, resources, GlassTabView.TabAnimation.CHATS, R.string.MainTabsChats);
            case NEWS: return GlassTabView.createMainTab(context, resources, GlassTabView.TabAnimation.NEWS, R.string.NewsTitle);
            case CONTACTS: return GlassTabView.createMainTab(context, resources, GlassTabView.TabAnimation.CONTACTS, R.string.MainTabsContacts);
            case SETTINGS: return GlassTabView.createMainTab(context, resources, GlassTabView.TabAnimation.SETTINGS, R.string.Settings);
            case CALLS: return GlassTabView.createMainTab(context, resources, GlassTabView.TabAnimation.CALLS, R.string.MainTabsCalls);
            default: return GlassTabView.createAvatar(context, resources, account, R.string.MainTabsProfile);
        }
    }
}
