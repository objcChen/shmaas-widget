package com.k100.shmaaswidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class ShmaasWidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId);
        }
    }

    public static void updateWidget(Context context, AppWidgetManager appWidgetManager, int appWidgetId) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.shmaas_widget);

        // 点击顶部标题进入主界面（可查看权限状态和恢复记录）
        Intent mainIntent = new Intent(context, MainActivity.class);
        mainIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent mainPi = PendingIntent.getActivity(
                context,
                100,
                mainIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_header, mainPi);

        // 乘车码按钮
        Intent transitIntent = new Intent(context, LaunchProxyActivity.class);
        transitIntent.setAction("com.k100.shmaaswidget.ACTION_TRANSIT");
        transitIntent.putExtra(Constants.EXTRA_TARGET_URI, Constants.URI_TRANSIT_CODE);
        transitIntent.putExtra(Constants.EXTRA_ACTION_LABEL, "乘车码");
        transitIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent transitPi = PendingIntent.getActivity(
                context,
                101,
                transitIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.btn_transit_code, transitPi);

        // 停车缴费按钮
        Intent parkingIntent = new Intent(context, LaunchProxyActivity.class);
        parkingIntent.setAction("com.k100.shmaaswidget.ACTION_PARKING");
        parkingIntent.putExtra(Constants.EXTRA_TARGET_URI, Constants.URI_PARKING_PAY);
        parkingIntent.putExtra(Constants.EXTRA_ACTION_LABEL, "停车缴费");
        parkingIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent parkingPi = PendingIntent.getActivity(
                context,
                102,
                parkingIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.btn_parking_pay, parkingPi);

        appWidgetManager.updateAppWidget(appWidgetId, views);
    }
}
