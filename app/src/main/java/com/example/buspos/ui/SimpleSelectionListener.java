package com.example.buspos.ui;

import android.view.View;
import android.widget.AdapterView;

public class SimpleSelectionListener implements AdapterView.OnItemSelectedListener {
    private final Runnable runnable;
    public SimpleSelectionListener(Runnable runnable) { this.runnable = runnable; }
    public static SimpleSelectionListener create(Runnable runnable) { return new SimpleSelectionListener(runnable); }
    @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { runnable.run(); }
    @Override public void onNothingSelected(AdapterView<?> parent) {}
}
