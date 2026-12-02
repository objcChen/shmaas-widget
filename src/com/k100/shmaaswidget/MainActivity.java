package com.k100.shmaaswidget;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private TextView tvWriteSettingsStatus;
    private TextView tvUsageStatsStatus;
    private TextView tvLastLog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvWriteSettingsStatus = findViewById(R.id.tv_write_settings_status);
        tvUsageStatsStatus = findViewById(R.id.tv_usage_stats_status);
        tvLastLog = findViewById(R.id.tv_last_log);

        findViewById(R.id.row_write_settings).setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        });

        findViewById(R.id.row_usage_stats).setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            startActivity(intent);
        });

        findViewById(R.id.btn_pin_widget).setOnClickListener(v -> requestPinWidget());

        findViewById(R.id.btn_test_transit).setOnClickListener(v ->
                openViaProxy(Constants.URI_TRANSIT_CODE, "乘车码"));

        findViewById(R.id.btn_test_parking).setOnClickListener(v ->
                openViaProxy(Constants.URI_PARKING_PAY, "停车缴费"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void refreshStatus() {
        boolean canWrite = Constants.canWriteSettings(this);
        tvWriteSettingsStatus.setText(canWrite ? "已授权" : "去授权");
        tvWriteSettingsStatus.setTextColor(getColor(canWrite ? R.color.status_ok : R.color.status_warn));

        boolean hasUsage = Constants.hasUsageStatsPermission(this);
        tvUsageStatsStatus.setText(hasUsage ? "已授权" : "去授权");
        tvUsageStatsStatus.setTextColor(getColor(hasUsage ? R.color.status_ok : R.color.status_warn));

        tvLastLog.setText(BrightnessStore.getLog(this));
    }

    private void requestPinWidget() {
        AppWidgetManager awm = AppWidgetManager.getInstance(this);
        ComponentName provider = new ComponentName(this, ShmaasWidgetProvider.class);
        if (awm.isRequestPinAppWidgetSupported()) {
            awm.requestPinAppWidget(provider, null, null);
        } else {
            Toast.makeText(this, "请在桌面长按空白处 -> 添加小组件 -> 搜索「随申行快捷」", Toast.LENGTH_LONG).show();
        }
    }

    private void openViaProxy(String uri, String label) {
        Intent intent = new Intent(this, LaunchProxyActivity.class);
        intent.putExtra(Constants.EXTRA_TARGET_URI, uri);
        intent.putExtra(Constants.EXTRA_ACTION_LABEL, label);
        startActivity(intent);
    }
}
