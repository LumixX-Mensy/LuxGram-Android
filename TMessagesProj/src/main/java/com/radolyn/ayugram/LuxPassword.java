/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;

import android.content.Context;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

/** Asks for a password. */
public final class LuxPassword {

    static final int SHORTEST = 4;

    /** Runs beside the main thread. Returns null when the password fits, otherwise what to tell the user. */
    interface Check {
        String run(String password);
    }

    private LuxPassword() {}

    static AlertDialog ask(Context context, Theme.ResourcesProvider resources, String title, String text, String action, Check check, Runnable done) {
        final LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        final EditTextBoldCursor input = new EditTextBoldCursor(context);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resources));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint, resources));
        input.setHintText(t("Password", "Пароль"));
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setTransformationMethod(PasswordTransformationMethod.getInstance());
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, resources));
        input.setLineColors(Theme.getColor(Theme.key_windowBackgroundWhiteInputField, resources), Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, resources), Theme.getColor(Theme.key_text_RedRegular, resources));
        input.setBackground(null);
        input.setPadding(0, AndroidUtilities.dp(6), 0, AndroidUtilities.dp(6));
        list.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 6, 24, 0));
        final TextView problem = new TextView(context);
        problem.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        problem.setTextColor(Theme.getColor(Theme.key_text_RedRegular, resources));
        problem.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        problem.setMinLines(1);
        list.addView(problem, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 4, 24, 4));

        final AlertDialog dialog = new AlertDialog.Builder(context, resources)
                .setTitle(title)
                .setMessage(text)
                .setView(list)
                .setPositiveButton(action, null)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), (d, which) -> d.dismiss())
                .create();
        dialog.setDismissDialogByButtons(false);
        final boolean[] busy = new boolean[1];
        final Runnable go = () -> {
            final String password = input.getText().toString();
            if (busy[0] || password.isEmpty()) return;
            busy[0] = true;
            problem.setText("");
            Utilities.globalQueue.postRunnable(() -> {
                final String answer = check.run(password);
                AndroidUtilities.runOnUIThread(() -> {
                    busy[0] = false;
                    if (!dialog.isShowing()) return;
                    if (answer == null) {
                        AndroidUtilities.hideKeyboard(input);
                        dialog.dismiss();
                        done.run();
                    } else {
                        input.setText("");
                        problem.setText(answer);
                        AndroidUtilities.shakeView(input);
                    }
                });
            });
        };
        input.setOnEditorActionListener((view, id, event) -> {
            go.run();
            return true;
        });
        dialog.setOnShowListener(d -> {
            final View button = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
            if (button != null) button.setOnClickListener(view -> go.run());
            input.requestFocus();
            AndroidUtilities.showKeyboard(input);
        });
        dialog.show();
        return dialog;
    }

    /** A new password, typed twice. `done` gets it on the main thread. */
    static void create(Context context, Theme.ResourcesProvider resources, String title, String text, Utilities.Callback<String> done) {
        final String[] first = new String[1];
        ask(context, resources, title, text, t("Next", "Дальше"), password -> {
            first[0] = password;
            return password.length() < SHORTEST ? t("At least four characters.", "Нужно хотя бы четыре символа.") : null;
        }, () -> ask(context, resources, t("Once more", "Ещё раз"), t("Type the same password again.", "Введи тот же пароль ещё раз."), t("Done", "Готово"),
                password -> password.equals(first[0]) ? null : t("The passwords are different. Try once more.", "Пароли не совпали. Попробуй ещё раз."),
                () -> done.run(first[0])));
    }
}
