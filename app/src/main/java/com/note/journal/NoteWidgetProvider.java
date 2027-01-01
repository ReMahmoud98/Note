package com.note.journal;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class NoteWidgetProvider extends AppWidgetProvider {
    private static final String ACTION_NEW_NOTE = "com.note.journal.NEW_NOTE";

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        ComponentName component = new ComponentName(context, NoteWidgetProvider.class);
        int[] widgetIds = ids == null ? manager.getAppWidgetIds(component) : ids;
        Intent launch = new Intent(context, com.note.journal.nativeapp.NativeNoteActivity.class);
        launch.setAction(ACTION_NEW_NOTE);
        launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(
            context, 7101, launch,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        for (int id : widgetIds) {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_note);
            views.setOnClickPendingIntent(R.id.widget_new_note, pending);
            manager.updateAppWidget(id, views);
        }
    }
}
