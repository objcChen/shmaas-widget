package com.k100.shmaaswidget;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

public class LaunchProxyActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String uriString = getIntent().getStringExtra(Constants.EXTRA_TARGET_URI);
        String label = getIntent().getStringExtra(Constants.EXTRA_ACTION_LABEL);
        if (label == null || label.isEmpty()) {
            label = "随申行";
        }
        if (uriString == null || uriString.isEmpty()) {
            finishSilently();
            return;
        }

        // 仅在当前未处于亮度监控状态时记录原始亮度，防止覆盖为已被拉高的亮度
        if (!BrightnessGuardService.isMonitoring()) {
            BrightnessStore.captureBeforeLaunch(this, label);
        }

        // 启动前台监控服务，监听随申行退出或退到后台
        Intent guardIntent = new Intent(this, BrightnessGuardService.class);
        guardIntent.putExtra(Constants.EXTRA_ACTION_LABEL, label);
        try {
            startForegroundService(guardIntent);
        } catch (Exception e) {
            BrightnessStore.appendLog(this, "启动监控服务失败: " + e.getMessage());
        }

        // 拉起目标深链
        boolean launched = launchDeepLink(uriString);
        if (!launched) {
            Toast.makeText(this, "未找到随申行 (cn.shmaas.maas)", Toast.LENGTH_SHORT).show();
            stopService(new Intent(this, BrightnessGuardService.class));
            BrightnessStore.restoreSavedBrightness(this, "启动失败");
        }

        finishSilently();
    }

    private boolean launchDeepLink(String uriString) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(uriString));
        intent.setPackage(Constants.TARGET_PACKAGE);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
            return true;
        } catch (Exception e) {
            // 兜底：不限定 package 再尝试一次
            try {
                Intent fallback = new Intent(Intent.ACTION_VIEW, Uri.parse(uriString));
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(fallback);
                return true;
            } catch (Exception ignored) {
                BrightnessStore.appendLog(this, "深链拉起失败: " + e.getMessage());
                return false;
            }
        }
    }

    private void finishSilently() {
        finish();
        overridePendingTransition(0, 0);
    }
}
