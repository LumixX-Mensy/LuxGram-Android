/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import org.telegram.messenger.ApplicationLoader;

import java.io.File;

/** A new version that is made of the installed one and of a small file with what has changed. */
final class LuxPatch {

    private LuxPatch() {}

    /** the APK that is installed now, exactly as it was published */
    static File installed() {
        return new File(ApplicationLoader.applicationContext.getApplicationInfo().sourceDir);
    }

    static boolean apply(File patch, File to) {
        return nApply(installed().getPath(), patch.getPath(), to.getPath());
    }

    private static native boolean nApply(String old, String patch, String to);
}
