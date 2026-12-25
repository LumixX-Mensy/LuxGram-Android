package org.telegram.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import com.radolyn.ayugram.AyuStrings;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;

public class LauncherIconController {
    public static void tryFixLauncherIconIfNeeded() {
        for (LauncherIcon icon : LauncherIcon.values()) {
            if (isEnabled(icon)) {
                return;
            }
        }

        setIcon(LauncherIcon.DEFAULT);
    }

    public static boolean isEnabled(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        int i = ctx.getPackageManager().getComponentEnabledSetting(icon.getComponentName(ctx));
        return i == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || i == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == LauncherIcon.DEFAULT;
    }

    public static void setIcon(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        PackageManager pm = ctx.getPackageManager();
        for (LauncherIcon i : LauncherIcon.values()) {
            pm.setComponentEnabledSetting(i.getComponentName(ctx), i == icon ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED :
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        }
    }

    public enum LauncherIcon {
        // The names of the components stay the ones of Telegram: a phone remembers which of them is switched on.
        DEFAULT("DefaultIcon", R.drawable.ayu_ic_background, R.drawable.ayu_ic_foreground, AyuStrings.ICON_VIOLET),
        PLANE("PlaneIcon", R.drawable.ayu_ic_background, R.drawable.lux_icon_plane_foreground, AyuStrings.ICON_PLANE),
        // The foxes: every one of them with all the backgrounds, in the order of LuxFoxIcons.
        SPY_VIOLET("FoxSpyVioletIcon", R.drawable.ayu_ic_background, R.drawable.lux_fox_spy, AyuStrings.ICON_SPY, 1),
        SPY_NIGHT("FoxSpyNightIcon", R.drawable.lux_icon_night_background, R.drawable.lux_fox_spy, AyuStrings.ICON_SPY, 1),
        SPY_BLUE("FoxSpyBlueIcon", R.drawable.lux_icon_blue_background, R.drawable.lux_fox_spy, AyuStrings.ICON_SPY, 1),
        SPY_GREEN("FoxSpyGreenIcon", R.drawable.lux_icon_green_background, R.drawable.lux_fox_spy, AyuStrings.ICON_SPY, 1),
        SPY_PINK("FoxSpyPinkIcon", R.drawable.lux_icon_pink_background, R.drawable.lux_fox_spy, AyuStrings.ICON_SPY, 1),
        SPY_ORANGE("FoxSpyOrangeIcon", R.drawable.lux_icon_orange_background, R.drawable.lux_fox_spy, AyuStrings.ICON_SPY, 1),
        SPY_RED("FoxSpyRedIcon", R.drawable.lux_icon_red_background, R.drawable.lux_fox_spy, AyuStrings.ICON_SPY, 1),
        SPY_BLACK("FoxSpyBlackIcon", R.drawable.lux_icon_black_background, R.drawable.lux_fox_spy, AyuStrings.ICON_SPY, 1),
        SPY_WHITE("FoxSpyWhiteIcon", R.drawable.lux_icon_white_background, R.drawable.lux_fox_spy, AyuStrings.ICON_SPY, 1),
        BANDIT_VIOLET("FoxBanditVioletIcon", R.drawable.ayu_ic_background, R.drawable.lux_fox_bandit, AyuStrings.ICON_BANDIT, 2),
        BANDIT_NIGHT("FoxBanditNightIcon", R.drawable.lux_icon_night_background, R.drawable.lux_fox_bandit, AyuStrings.ICON_BANDIT, 2),
        BANDIT_BLUE("FoxBanditBlueIcon", R.drawable.lux_icon_blue_background, R.drawable.lux_fox_bandit, AyuStrings.ICON_BANDIT, 2),
        BANDIT_GREEN("FoxBanditGreenIcon", R.drawable.lux_icon_green_background, R.drawable.lux_fox_bandit, AyuStrings.ICON_BANDIT, 2),
        BANDIT_PINK("FoxBanditPinkIcon", R.drawable.lux_icon_pink_background, R.drawable.lux_fox_bandit, AyuStrings.ICON_BANDIT, 2),
        BANDIT_ORANGE("FoxBanditOrangeIcon", R.drawable.lux_icon_orange_background, R.drawable.lux_fox_bandit, AyuStrings.ICON_BANDIT, 2),
        BANDIT_RED("FoxBanditRedIcon", R.drawable.lux_icon_red_background, R.drawable.lux_fox_bandit, AyuStrings.ICON_BANDIT, 2),
        BANDIT_BLACK("FoxBanditBlackIcon", R.drawable.lux_icon_black_background, R.drawable.lux_fox_bandit, AyuStrings.ICON_BANDIT, 2),
        BANDIT_WHITE("FoxBanditWhiteIcon", R.drawable.lux_icon_white_background, R.drawable.lux_fox_bandit, AyuStrings.ICON_BANDIT, 2),
        SIGN_VIOLET("FoxSignVioletIcon", R.drawable.ayu_ic_background, R.drawable.lux_fox_sign, AyuStrings.ICON_SIGN, 3),
        SIGN_NIGHT("FoxSignNightIcon", R.drawable.lux_icon_night_background, R.drawable.lux_fox_sign, AyuStrings.ICON_SIGN, 3),
        SIGN_BLUE("FoxSignBlueIcon", R.drawable.lux_icon_blue_background, R.drawable.lux_fox_sign, AyuStrings.ICON_SIGN, 3),
        SIGN_GREEN("FoxSignGreenIcon", R.drawable.lux_icon_green_background, R.drawable.lux_fox_sign, AyuStrings.ICON_SIGN, 3),
        SIGN_PINK("FoxSignPinkIcon", R.drawable.lux_icon_pink_background, R.drawable.lux_fox_sign, AyuStrings.ICON_SIGN, 3),
        SIGN_ORANGE("FoxSignOrangeIcon", R.drawable.lux_icon_orange_background, R.drawable.lux_fox_sign, AyuStrings.ICON_SIGN, 3),
        SIGN_RED("FoxSignRedIcon", R.drawable.lux_icon_red_background, R.drawable.lux_fox_sign, AyuStrings.ICON_SIGN, 3),
        SIGN_BLACK("FoxSignBlackIcon", R.drawable.lux_icon_black_background, R.drawable.lux_fox_sign, AyuStrings.ICON_SIGN, 3),
        SIGN_WHITE("FoxSignWhiteIcon", R.drawable.lux_icon_white_background, R.drawable.lux_fox_sign_white, AyuStrings.ICON_SIGN, 3),
        BLUE("VintageIcon", R.drawable.lux_icon_blue_background, R.drawable.lux_icon_blue_foreground, AyuStrings.ICON_BLUE),
        GREEN("AquaIcon", R.drawable.lux_icon_green_background, R.drawable.lux_icon_green_foreground, AyuStrings.ICON_GREEN),
        PINK("PremiumIcon", R.drawable.lux_icon_pink_background, R.drawable.lux_icon_pink_foreground, AyuStrings.ICON_PINK),
        ORANGE("TurboIcon", R.drawable.lux_icon_orange_background, R.drawable.lux_icon_orange_foreground, AyuStrings.ICON_ORANGE),
        RED("RedIcon", R.drawable.lux_icon_red_background, R.drawable.lux_icon_red_foreground, AyuStrings.ICON_RED),
        BLACK("NoxIcon", R.drawable.lux_icon_black_background, R.drawable.lux_icon_black_foreground, AyuStrings.ICON_BLACK),
        WHITE("WhiteIcon", R.drawable.lux_icon_white_background, R.drawable.lux_icon_white_foreground, AyuStrings.ICON_WHITE);

        public final String key;
        public final int background;
        public final int foreground;
        /** In LuxGram every icon is free. */
        public final boolean premium = false;
        private final String[] title;
        /** 0 for a ghost, the number of the fox for the others. */
        public final int fox;

        private ComponentName componentName;

        public ComponentName getComponentName(Context ctx) {
            if (componentName == null) {
                componentName = new ComponentName(ctx.getPackageName(), "org.telegram.messenger." + key);
            }
            return componentName;
        }

        public String getTitle() {
            return AyuStrings.get(title);
        }

        LauncherIcon(String key, int background, int foreground, String[] title) {
            this(key, background, foreground, title, 0);
        }

        LauncherIcon(String key, int background, int foreground, String[] title, int fox) {
            this.fox = fox;
            this.key = key;
            this.background = background;
            this.foreground = foreground;
            this.title = title;
        }
    }
}
