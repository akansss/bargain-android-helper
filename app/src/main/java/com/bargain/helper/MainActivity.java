package com.bargain.helper;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;

public class MainActivity extends Activity {
    private EditText ruleEdit;
    private TextView dumpView;
    private TextView statusView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        android.widget.LinearLayout root = new android.widget.LinearLayout(this);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        root.setPadding(40, 40, 40, 40);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("定金助手 · 使用说明");
        title.setTextSize(20);
        title.setPadding(0, 0, 0, 24);
        root.addView(title);

        String guide = "1. 点下面「开启无障碍」，找到「定金助手」打开开关。\n"
                + "2. 页面上出现一个绿色悬浮球。\n"
                + "3. 长按悬浮球 = 抓屏，把当前页面文字存下来发给我。\n"
                + "4. 短点悬浮球 = 按下面规则依次点击。\n"
                + "5. 一旦跳到微信支付，助手立刻停下并交还给你输密码。";
        TextView guideView = new TextView(this);
        guideView.setText(guide);
        guideView.setTextSize(14);
        guideView.setLineSpacing(4, 1.15f);
        guideView.setPadding(0, 0, 0, 24);
        root.addView(guideView);

        statusView = new TextView(this);
        statusView.setTextSize(14);
        root.addView(statusView);

        Button btnA11y = new Button(this);
        btnA11y.setText("开启无障碍设置");
        btnA11y.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(btnA11y);

        TextView ruleLabel = new TextView(this);
        ruleLabel.setText("点击规则（每行一条）：\n点:关键词  → 点含该文字的按钮\n等:毫秒  → 等待\n返回  → 按返回键\n# 开头为注释");
        ruleLabel.setTextSize(13);
        ruleLabel.setPadding(0, 24, 0, 8);
        root.addView(ruleLabel);

        ruleEdit = new EditText(this);
        ruleEdit.setMinHeight(220);
        ruleEdit.setTextSize(14);
        ruleEdit.setGravity(android.view.Gravity.TOP);
        ruleEdit.setHint("点:还价\n等:600\n点:确认");
        String saved = getSharedPreferences("cfg", Context.MODE_PRIVATE).getString("steps", "");
        if (!TextUtils.isEmpty(saved)) ruleEdit.setText(saved);
        root.addView(ruleEdit);

        Button btnSave = new Button(this);
        btnSave.setText("保存规则");
        btnSave.setOnClickListener(v -> {
            String s = ruleEdit.getText().toString();
            getSharedPreferences("cfg", Context.MODE_PRIVATE).edit().putString("steps", s).apply();
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
        });
        root.addView(btnSave);

        Button btnDump = new Button(this);
        btnDump.setText("读取抓屏结果");
        btnDump.setOnClickListener(v -> loadDump());
        root.addView(btnDump);

        TextView dumpLabel = new TextView(this);
        dumpLabel.setText("当前页面文字（长按悬浮球抓屏后点上面按钮读取）：");
        dumpLabel.setTextSize(13);
        dumpLabel.setPadding(0, 20, 0, 8);
        root.addView(dumpLabel);

        dumpView = new TextView(this);
        dumpView.setTextSize(11);
        dumpView.setTextIsSelectable(true);
        root.addView(dumpView);

        setContentView(scroll);
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void refreshStatus() {
        boolean on = isServiceEnabled();
        statusView.setText(on ? "无障碍状态：已开启 ✓" : "无障碍状态：未开启 ✗");
    }

    private boolean isServiceEnabled() {
        try {
            String flat = Settings.Secure.getString(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED);
            if (TextUtils.isEmpty(flat)) return false;
            String[] parts = flat.split(":");
            String target = getPackageName() + "/" + BargainService.class.getName();
            for (String p : parts) {
                if (p.equals(target)) return true;
                if (p.contains(getPackageName()) && p.contains("BargainService")) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void loadDump() {
        try {
            File f = new File(getExternalFilesDir(null), "screen_dump.txt");
            if (!f.exists()) {
                dumpView.setText("还没有抓屏文件。先长按悬浮球抓屏。");
                return;
            }
            StringBuilder sb = new StringBuilder();
            BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            int n = 0;
            while ((line = br.readLine()) != null && n < 400) {
                sb.append(line).append('\n');
                n++;
            }
            br.close();
            dumpView.setText(sb.toString());
        } catch (Exception e) {
            dumpView.setText("读取失败：" + e.getMessage());
        }
    }
}
