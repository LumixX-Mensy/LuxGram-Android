/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.view.View;

import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/** A screen of the settings: rounded cards, a glass header, pictures that follow the switches. */
public abstract class LuxFragment extends UniversalFragment {

    private static final int VIEWS = 9000;

    private final ArrayList<View> views = new ArrayList<>();

    protected static String t(String en, String ru) {
        return AyuStrings.get(new String[]{en, ru});
    }

    /** Creates the pictures and the pickers of the screen. */
    protected abstract void createViews(Context context);

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        views.clear();
        createViews(context);
        fragmentView = super.createView(context);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        return fragmentView;
    }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    protected <V extends View> V own(V view) {
        views.add(view);
        return view;
    }

    protected UItem card(View view) {
        return UItem.asCustom(VIEWS + views.indexOf(view), view);
    }

    protected static void gap(ArrayList<UItem> items) {
        items.add(UItem.asShadow(null));
    }

    protected static void header(ArrayList<UItem> items, String en, String ru) {
        items.add(UItem.asHeader(t(en, ru)));
    }

    protected static void info(ArrayList<UItem> items, String en, String ru) {
        items.add(UItem.asShadow(t(en, ru)));
    }

    /** After every change: the pictures, then the rows. */
    protected void changed() {
        for (View view : views) {
            if (view instanceof LuxPreview) {
                ((LuxPreview) view).update();
            }
        }
        if (listView != null) {
            listView.adapter.update(true);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        for (View view : views) {
            if (view instanceof LuxPreview) {
                ((LuxPreview) view).update();
            }
        }
        if (listView != null) {
            listView.adapter.update(false);
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
