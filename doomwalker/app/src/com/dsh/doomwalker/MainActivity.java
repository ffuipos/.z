package com.dsh.doomwalker;

import android.app.Activity;
import android.content.SharedPreferences;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * 《末日行者》入口：GLSurfaceView 负责 OpenGL ES 2.0 的 3D 场景，
 * HudView 是叠在上面的透明触控/仪表层。
 */
public class MainActivity extends Activity {

    private static final String PREFS = "doom_walker";
    private static final String KEY_BEST = "best_distance";

    private GLSurfaceView glView;
    private HudView hud;
    private GameEngine engine;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        engine = new GameEngine();
        engine.bestDistance = prefs.getInt(KEY_BEST, 0);

        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(2);
        glView.setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        glView.setPreserveEGLContextOnPause(true);
        glView.setRenderer(new GameRenderer(engine));
        glView.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);

        hud = new HudView(this, engine);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF050403);
        root.addView(glView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(hud, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        hideSystemBars();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (glView != null) glView.onResume();
        hideSystemBars();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (hud != null) hud.releaseAllInputs();
        if (glView != null) glView.onPause();
        if (prefs != null && engine != null) {
            prefs.edit().putInt(KEY_BEST, engine.bestDistance).apply();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    public void onBackPressed() {
        if (hud != null && hud.handleBack()) return;
        super.onBackPressed();
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
}
