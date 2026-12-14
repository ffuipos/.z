package com.dsh.zombiesiege;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Window;
import android.view.WindowManager;

/**
 * 僵尸围城 —— 俯视 2D 塔防 + 走位射击。
 * 全部画面由 GameView 用 Canvas 直接绘制，不加载任何网页。
 */
public class MainActivity extends Activity {
    private GameView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new GameView(this);
        setContentView(view);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (view != null) {
            view.onShow();
            view.autoCheckUpdate();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (view != null) view.onHide();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) view.hideSystemBars();
    }

    @Override
    protected void onDestroy() {
        if (view != null) view.destroyUpdater();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (!view.handleBack()) super.onBackPressed();
    }

    SharedPreferences prefs() {
        return getSharedPreferences("zombie_siege", MODE_PRIVATE);
    }
}
