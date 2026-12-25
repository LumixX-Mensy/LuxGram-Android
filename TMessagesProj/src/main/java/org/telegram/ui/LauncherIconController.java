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
            this.key = key;
            this.background = background;
            this.foreground = foreground;
            this.title = title;
        }
    }
}
