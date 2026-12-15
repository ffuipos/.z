package com.dsh.zombiesiege;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

/** 渲染 + 触控：整个界面自己画，不依赖任何布局文件。 */
public class GameView extends View {

    private final Game game = new Game();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grassPaint = new Paint();
    private final Paint spritePaint = new Paint();
    private final Matrix grassMatrix = new Matrix();
    private Bitmap grassTile;
    private BitmapShader grassShader;
    private final RectF rect = new RectF();
    private final RectF spriteRect = new RectF();

    // 像素画精灵
    private Bitmap sprShadow, sprGovernment, sprTurretBase, sprTurretGun, sprFarm,
            sprCityWall, sprGate, sprSite;
    private final Bitmap[] sprRiver = new Bitmap[32];
    private final Bitmap[] sprBridge = new Bitmap[8];
    private final Bitmap[] sprMountain = new Bitmap[32];
    private final Bitmap[] sprTree = new Bitmap[2];
    private final Bitmap[] sprRock = new Bitmap[2];
    private final Bitmap[] sprWarrior = new Bitmap[2];
    private final Bitmap[] sprArcher = new Bitmap[2];
    private final Bitmap[] sprBuilder = new Bitmap[2];
    private final Bitmap[][] sprZombie = new Bitmap[3][2];

    private long lastFrame;
    private boolean running;
    private float density;

    // 布局 / 相机
    private float arenaLeft, arenaTop, arenaW, arenaH, scale;
    private float camX, camY;
    private float defaultScale, minScale, maxScale;
    private boolean cameraReady;
    private final RectF startBtn = new RectF();
    private final RectF updateBtn = new RectF();
    private final RectF newBtn = new RectF();
    private final RectF panelRect = new RectF();
    private final RectF buildBtn = new RectF();
    private final RectF[] actionBtns = {new RectF(), new RectF(), new RectF(), new RectF(), new RectF()};
    private final Updater updater;
    private final SharedPreferences prefs;

    // 存档 / 格子建造
    private static final String PREF_SAVE = "save_state";
    private boolean hasSave;
    private long lastSaveTime;
    private int lastMode = Game.MODE_MENU;
    private int panelMode;            // 0 无 / 3 拆除 / 4 采集 / 5 全图建筑面板
    private int selCol = -1, selRow = -1;
    private int placementKind = -1;   // -1 未选 / 炮塔 / 农田 / 城墙 / 城门 / 中央政府

    // 人物选择
    private Game.Unit selectedUnit;
    private Game.Builder selectedBuilder;
    private float markerX, markerY, markerT;

    // 地图手势：单指拖动平移，双指捏合缩放，轻点选格子
    private boolean gestureActive, gestureMoved, pinching, gestureInMap;
    private int gesturePointerId = -1;
    private float touchDownX, touchDownY, lastTouchX, lastTouchY;
    private float pinchLastDist;

    // 配色
    private static final int BG = 0xFF11161D;
    private static final int SURFACE = 0xFF1B2430;
    private static final int LINE = 0xFF25313F;
    private static final int SITE = 0xFF6B5B3A;
    private static final int TEXT = 0xFFEDF2F7;
    private static final int TEXT2 = 0xFFA9B7C6;
    private static final int TEXT3 = 0xFF6E7F91;
    private static final int ACCENT = 0xFF4EA1FF;
    private static final int DANGER = 0xFFE0574C;
    private static final int WARN = 0xFFF2A93B;
    private static final int OK = 0xFF3FBF7F;

    public GameView(Context c) {
        super(c);
        density = getResources().getDisplayMetrics().density;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;   // 像素画按原始像素读入，避免系统按密度预缩放
        grassTile = BitmapFactory.decodeResource(getResources(), R.drawable.grass_tile, opts);
        if (grassTile != null) {
            grassShader = new BitmapShader(grassTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            grassPaint.setShader(grassShader);
            grassPaint.setFilterBitmap(false);   // 像素画用最近邻，保持硬边
            grassPaint.setAntiAlias(false);
        }
        spritePaint.setFilterBitmap(false);
        spritePaint.setAntiAlias(false);
        sprShadow = loadSprite(R.drawable.spr_shadow, opts);
        sprGovernment = loadSprite(R.drawable.spr_government, opts);
        sprTurretBase = loadSprite(R.drawable.spr_turret_base, opts);
        sprTurretGun = loadSprite(R.drawable.spr_turret_gun, opts);
        sprFarm = loadSprite(R.drawable.spr_farm, opts);
        sprCityWall = loadSprite(R.drawable.spr_city_wall, opts);
        sprGate = loadSprite(R.drawable.spr_gate, opts);
        sprSite = loadSprite(R.drawable.spr_site, opts);
        loadAtlasTiles(loadSprite(R.drawable.spr_river_atlas, opts), sprRiver, 8, 32);
        loadAtlasTiles(loadSprite(R.drawable.spr_bridge_atlas, opts), sprBridge, 4, 8);
        loadAtlasTiles(loadSprite(R.drawable.spr_mountain_atlas, opts), sprMountain, 8, 32);
        sprTree[0] = loadSprite(R.drawable.spr_tree_0, opts);
        sprTree[1] = loadSprite(R.drawable.spr_tree_1, opts);
        sprRock[0] = loadSprite(R.drawable.spr_rock_0, opts);
        sprRock[1] = loadSprite(R.drawable.spr_rock_1, opts);
        sprWarrior[0] = loadSprite(R.drawable.spr_warrior_0, opts);
        sprWarrior[1] = loadSprite(R.drawable.spr_warrior_1, opts);
        sprArcher[0] = loadSprite(R.drawable.spr_archer_0, opts);
        sprArcher[1] = loadSprite(R.drawable.spr_archer_1, opts);
        sprBuilder[0] = loadSprite(R.drawable.spr_builder_0, opts);
        sprBuilder[1] = loadSprite(R.drawable.spr_builder_1, opts);
        sprZombie[0][0] = loadSprite(R.drawable.spr_zombie_walker_0, opts);
        sprZombie[0][1] = loadSprite(R.drawable.spr_zombie_walker_1, opts);
        sprZombie[1][0] = loadSprite(R.drawable.spr_zombie_runner_0, opts);
        sprZombie[1][1] = loadSprite(R.drawable.spr_zombie_runner_1, opts);
        sprZombie[2][0] = loadSprite(R.drawable.spr_zombie_brute_0, opts);
        sprZombie[2][1] = loadSprite(R.drawable.spr_zombie_brute_1, opts);
        prefs = ((MainActivity) getContext()).prefs();
        game.listener = (day, kills, score) -> {
            int best = prefs.getInt("best", 0);
            if (score > best) prefs.edit().putInt("best", score).apply();
        };
        game.best = prefs.getInt("best", 0);
        setBackgroundColor(BG);
        updater = new Updater((MainActivity) getContext());
        updater.setCallback(() -> postInvalidateOnAnimation());
        tryLoadSavedGame();
        lastMode = game.mode;
    }

    public void autoCheckUpdate() {
        // 只在主菜单自动检查，避免游戏中弹窗打断操作
        if (game.mode == Game.MODE_MENU) updater.autoCheck();
    }

    public void destroyUpdater() {
        updater.destroy();
    }

    public void onShow() {
        running = true;
        lastFrame = System.nanoTime();
        updater.onResume();
        postInvalidateOnAnimation();
    }

    public void onHide() {
        running = false;
        if (game.mode == Game.MODE_PLAY) saveGameNow();
    }

    public void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindowInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    /** 返回键：玩的时候先存档再回菜单，返回 true 表示已处理。 */
    public boolean handleBack() {
        if (panelMode != 0) {
            panelMode = 0;
            placementKind = -1;
            invalidate();
            return true;
        }
        if (game.mode == Game.MODE_PLAY) {
            saveGameNow();
            game.mode = Game.MODE_MENU;
            game.buildMode = -1;
            panelMode = 0;
            invalidate();
            return true;
        }
        return false;
    }

    // ---- 布局 / 相机 ----
    private void layoutArena(int w, int h) {
        float topBar = dp(44);
        arenaLeft = dp(8);
        arenaTop = topBar + dp(4);
        arenaW = Math.max(1f, w - dp(16));
        arenaH = Math.max(1f, h - arenaTop - dp(8));

        // 默认视野约 17 x 11 格；最小缩放到整张地图；最大放大 3 倍
        defaultScale = Math.min(arenaW / (Game.CELL * 17f), arenaH / (Game.CELL * 11f));
        minScale = Math.min(arenaW / Game.W, arenaH / Game.H);
        maxScale = Math.max(defaultScale * 3f, minScale);
        if (!cameraReady) {
            scale = defaultScale;
            camX = game.settlementX();
            camY = game.settlementY();
            cameraReady = true;
        }
        scale = clampFloat(scale, minScale, maxScale);
        clampCamera();

        float buildW = dp(74), buildH = dp(30);
        buildBtn.set(w - buildW - dp(12), dp(7), w - dp(12), dp(7) + buildH);

        float sw = Math.max(dp(150), Math.min(dp(200), arenaW - dp(48)));
        float sh = dp(44);
        float sy = arenaTop + arenaH * 0.54f;
        startBtn.set((w - sw) / 2f, sy, (w - sw) / 2f + sw, sy + sh);
        float rowY = startBtn.bottom + dp(8);
        float rowH = dp(36);
        if (hasSave) {
            float tw = Math.min(dp(300), arenaW - dp(48));
            float bw = (tw - dp(8)) / 2f;
            float rx = (w - tw) / 2f;
            updateBtn.set(rx, rowY, rx + bw, rowY + rowH);
            newBtn.set(rx + bw + dp(8), rowY, rx + tw, rowY + rowH);
        } else {
            float uw = Math.min(dp(220), arenaW - dp(48));
            updateBtn.set((w - uw) / 2f, rowY, (w - uw) / 2f + uw, rowY + rowH + dp(2));
            newBtn.setEmpty();
        }
        updatePanelLayout();
    }

    private float clampFloat(float v, float a, float b) {
        return v < a ? a : (v > b ? b : v);
    }

    private void clampCamera() {
        float halfW = arenaW / (2f * scale);
        float halfH = arenaH / (2f * scale);
        if (halfW >= Game.W / 2f) camX = Game.W / 2f;
        else camX = clampFloat(camX, halfW, Game.W - halfW);
        if (halfH >= Game.H / 2f) camY = Game.H / 2f;
        else camY = clampFloat(camY, halfH, Game.H - halfH);
    }

    private void resetCamera() {
        cameraReady = false;
        invalidate();
    }

    private void zoomAt(float focusX, float focusY, float factor) {
        float oldScale = scale;
        float ns = clampFloat(scale * factor, minScale, maxScale);
        if (ns == oldScale) return;
        float viewCx = arenaLeft + arenaW / 2f;
        float viewCy = arenaTop + arenaH / 2f;
        float worldX = camX + (focusX - viewCx) / oldScale;
        float worldY = camY + (focusY - viewCy) / oldScale;
        scale = ns;
        camX = worldX - (focusX - viewCx) / ns;
        camY = worldY - (focusY - viewCy) / ns;
        clampCamera();
    }

    private boolean inView(float worldX, float worldY, float worldSize) {
        float sx = wx(worldX), sy = wy(worldY);
        float m = worldSize * scale * 0.85f + dp(12);
        return sx > arenaLeft - m && sx < arenaLeft + arenaW + m
                && sy > arenaTop - m && sy < arenaTop + arenaH + m;
    }

    private Bitmap loadSprite(int res, BitmapFactory.Options opts) {
        return BitmapFactory.decodeResource(getResources(), res, opts);
    }

    /** 把地形自动衔接图集裁成 64×64 的单格素材。 */
    private void loadAtlasTiles(Bitmap atlas, Bitmap[] out, int columns, int count) {
        if (atlas == null) return;
        int tile = 64;
        for (int i = 0; i < count && i < out.length; i++) {
            int tx = (i % columns) * tile;
            int ty = (i / columns) * tile;
            if (tx + tile <= atlas.getWidth() && ty + tile <= atlas.getHeight()) {
                out[i] = Bitmap.createBitmap(atlas, tx, ty, tile, tile);
            }
        }
    }

    private void drawSprite(Canvas c, Bitmap bmp, float worldX, float worldY,
                            float worldW, float worldH, boolean flip) {
        if (bmp == null) return;
        float cx = wx(worldX), cy = wy(worldY);
        float sw = worldW * scale, sh = worldH * scale;
        if (!flip) {
            spriteRect.set(cx - sw / 2f, cy - sh / 2f, cx + sw / 2f, cy + sh / 2f);
            c.drawBitmap(bmp, null, spriteRect, spritePaint);
        } else {
            c.save();
            c.translate(cx, cy);
            c.scale(-1f, 1f);
            spriteRect.set(-sw / 2f, -sh / 2f, sw / 2f, sh / 2f);
            c.drawBitmap(bmp, null, spriteRect, spritePaint);
            c.restore();
        }
    }

    private void drawSpriteRotated(Canvas c, Bitmap bmp, float worldX, float worldY,
                                   float worldSize, float degrees) {
        if (bmp == null) return;
        float cx = wx(worldX), cy = wy(worldY), s = worldSize * scale;
        c.save();
        c.translate(cx, cy);
        c.rotate(degrees);
        spriteRect.set(-s / 2f, -s / 2f, s / 2f, s / 2f);
        c.drawBitmap(bmp, null, spriteRect, spritePaint);
        c.restore();
    }

    private void drawShadow(Canvas c, float worldX, float worldY, float worldSize) {
        if (sprShadow == null) return;
        drawSprite(c, sprShadow, worldX, worldY + worldSize * 0.30f,
                worldSize * 0.82f, worldSize * 0.28f, false);
    }

    private void progressBar(Canvas c, float sx, float sy, float wWorld, float ratio, int color) {
        float w = wWorld * scale;
        float h = dp(2.5f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x8025313F);
        c.drawRect(sx - w / 2f, sy, sx + w / 2f, sy + h, p);
        p.setColor(color);
        c.drawRect(sx - w / 2f, sy, sx - w / 2f + w * clamp01(ratio), sy + h, p);
    }

    private float dp(float v) { return v * density; }

    private float wx(float vx) {
        return arenaLeft + arenaW / 2f + (vx - camX) * scale;
    }

    private float wy(float vy) {
        return arenaTop + arenaH / 2f + (vy - camY) * scale;
    }

    private boolean toWorld(float sx, float sy, float[] out) {
        float fx = camX + (sx - (arenaLeft + arenaW / 2f)) / scale;
        float fy = camY + (sy - (arenaTop + arenaH / 2f)) / scale;
        out[0] = fx; out[1] = fy;
        return sx >= arenaLeft && sx <= arenaLeft + arenaW
                && sy >= arenaTop && sy <= arenaTop + arenaH
                && fx >= 0 && fx <= Game.W && fy >= 0 && fy <= Game.H;
    }

    // ---- 主循环 ----
    @Override
    protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        float dt = Math.min((now - lastFrame) / 1e9f, 0.05f);
        lastFrame = now;

        int w = getWidth(), h = getHeight();
        layoutArena(w, h);

        game.update(dt);
        if (game.mode == Game.MODE_OVER && lastMode != Game.MODE_OVER) {
            clearSavedGame();
        }
        lastMode = game.mode;
        updateHumanSelection(dt);
        if (game.mode == Game.MODE_PLAY) {
            long nowMs = System.currentTimeMillis();
            if (nowMs - lastSaveTime >= 2000) saveGameNow();
        }
        drawGame(c, w, h);

        if (running) postInvalidateOnAnimation();
    }

    private void drawGame(Canvas c, int w, int h) {
        c.drawColor(BG);

        float shakeX = 0, shakeY = 0;
        if (game.shake > 0.05f) {
            shakeX = (float) (Math.random() - 0.5) * game.shake * scale;
            shakeY = (float) (Math.random() - 0.5) * game.shake * scale;
        }

        c.save();
        c.clipRect(arenaLeft, arenaTop, arenaLeft + arenaW, arenaTop + arenaH);
        c.translate(shakeX, shakeY);
        drawArena(c);
        drawObstacles(c);
        drawGovernment(c);
        drawSelection(c);
        drawSites(c);
        drawStructures(c);
        drawZombies(c);
        drawUnits(c);
        drawBuilders(c);
        drawHumanSelection(c);
        drawEffects(c);
        c.restore();

        drawHud(c, w, h);
        if (panelMode != 0 && game.mode == Game.MODE_PLAY) drawBuildPanel(c);
        if (game.mode == Game.MODE_MENU) drawMenu(c);
        if (game.mode == Game.MODE_OVER) drawOver(c);
    }

    private void drawArena(Canvas c) {
        rect.set(arenaLeft, arenaTop, arenaLeft + arenaW, arenaTop + arenaH);
        p.setStyle(Paint.Style.FILL);
        p.setColor(BG);
        c.drawRect(rect, p);

        c.save();
        c.clipRect(rect);

        // 地图和视口的交集：缩到最小时两侧会露出地图边界
        float mapL = Math.max(arenaLeft, wx(0f));
        float mapT = Math.max(arenaTop, wy(0f));
        float mapR = Math.min(arenaLeft + arenaW, wx(Game.W));
        float mapB = Math.min(arenaTop + arenaH, wy(Game.H));

        float cellPx = Game.CELL * scale;
        // 草地贴图跟着相机滚动；每张贴图铺满 8x8 格，重复感更低
        if (mapR > mapL && mapB > mapT) {
            rect.set(mapL, mapT, mapR, mapB);
            if (grassTile != null) {
                float tilePx = cellPx * 8f;
                grassMatrix.setScale(tilePx / grassTile.getWidth(), tilePx / grassTile.getHeight());
                grassMatrix.postTranslate(
                        arenaLeft + arenaW / 2f - camX * scale,
                        arenaTop + arenaH / 2f - camY * scale);
                grassShader.setLocalMatrix(grassMatrix);
                c.drawRect(rect, grassPaint);
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF2E4A32);
                c.drawRect(rect, p);
            }
            drawTerrain(c);
            if (game.night) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x990B160B);
                c.drawRect(rect, p);
            }
        }

        // 平时不画网格，让草地/河岸/山地自然连在一起；只有建筑或采集面板打开时才显示网格方便对齐。
        if (panelMode != 0) {
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(1));
            stroke.setColor(0x3DFFFFFF);
            float worldLeft = camX - arenaW / (2f * scale);
            float worldRight = camX + arenaW / (2f * scale);
            float worldTop = camY - arenaH / (2f * scale);
            float worldBottom = camY + arenaH / (2f * scale);
            int col0 = Math.max(0, (int) Math.floor(worldLeft / Game.CELL));
            int col1 = Math.min(Game.GRID_COLS, (int) Math.ceil(worldRight / Game.CELL));
            int row0 = Math.max(0, (int) Math.floor(worldTop / Game.CELL));
            int row1 = Math.min(Game.GRID_ROWS, (int) Math.ceil(worldBottom / Game.CELL));
            for (int col = col0; col <= col1; col++) {
                float x = wx(col * Game.CELL);
                c.drawLine(x, mapT, x, mapB, stroke);
            }
            for (int row = row0; row <= row1; row++) {
                float y = wy(row * Game.CELL);
                c.drawLine(mapL, y, mapR, y, stroke);
            }
        }

        c.restore();
    }

    private boolean waterAt(int col, int row) {
        int k = game.cellContent(col, row);
        return k == Game.CELL_RIVER || k == Game.CELL_BRIDGE;
    }

    private boolean mountainAt(int col, int row) {
        return game.cellContent(col, row) == Game.CELL_MOUNTAIN;
    }

    private int terrainMask(int col, int row, boolean water) {
        int m = 0;
        boolean n = water ? waterAt(col, row - 1) : mountainAt(col, row - 1);
        boolean e = water ? waterAt(col + 1, row) : mountainAt(col + 1, row);
        boolean s = water ? waterAt(col, row + 1) : mountainAt(col, row + 1);
        boolean w = water ? waterAt(col - 1, row) : mountainAt(col - 1, row);
        if (n) m |= 1;
        if (e) m |= 2;
        if (s) m |= 4;
        if (w) m |= 8;
        return m;
    }

    private void drawTerrain(Canvas c) {
        int frame = ((int) (game.clock * 1.3f)) & 1;
        for (int i = 0; i < game.terrain.size(); i++) {
            Game.TerrainCell t = game.terrain.get(i);
            if (!inView(t.x, t.y, 54f)) continue;
            if (t.kind == Game.TERRAIN_RIVER) {
                int mask = terrainMask(t.col, t.row, true);
                drawSprite(c, sprRiver[frame * 16 + mask],
                        t.x, t.y, Game.CELL, Game.CELL, false);
            } else if (t.kind == Game.TERRAIN_BRIDGE) {
                // 桥头岸边：左侧/右侧是陆地时贴河岸，否则与相邻桥面/河道衔接
                int variant = (waterAt(t.col - 1, t.row) ? 0 : 1)
                        | (waterAt(t.col + 1, t.row) ? 0 : 2);
                drawSprite(c, sprBridge[frame * 4 + variant],
                        t.x, t.y, Game.CELL, Game.CELL, false);
            } else {
                int mask = terrainMask(t.col, t.row, false);
                drawSprite(c, sprMountain[(t.variant & 1) * 16 + mask],
                        t.x, t.y, Game.CELL, Game.CELL, false);
            }
        }
    }

    private void drawGovernment(Canvas c) {
        if (game.government == null) return;
        Game.Government g = game.government;
        if (!inView(g.x, g.y, 64f)) return;
        drawShadow(c, g.x, g.y, 62f);
        drawSprite(c, sprGovernment, g.x, g.y, 60f, 60f, false);
    }

    private void drawObstacles(Canvas c) {
        for (int i = 0; i < game.obstacles.size(); i++) {
            Game.Obstacle o = game.obstacles.get(i);
            boolean tree = o.kind == Game.OBSTACLE_TREE;
            float size = tree ? 48f : 34f;
            if (!inView(o.x, o.y, size)) continue;
            Bitmap bmp = tree ? sprTree[o.variant & 1] : sprRock[o.variant & 1];
            drawShadow(c, o.x, o.y, size * 0.9f);
            drawSprite(c, bmp, o.x, o.y, size, size, false);
        }
    }

    private void hpPip(Canvas c, float x, float y, float wWorld, float ratio) {
        float hpw = wWorld * scale;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x8025313F);
        c.drawRect(x - hpw / 2f, y, x + hpw / 2f, y + dp(2), p);
        p.setColor(ratio > 0.5f ? OK : DANGER);
        c.drawRect(x - hpw / 2f, y, x - hpw / 2f + hpw * clamp01(ratio), y + dp(2), p);
    }

    private static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    private void drawStructures(Canvas c) {
        for (Game.Farm s : game.farms) {
            if (!inView(s.x, s.y, 48f)) continue;
            drawShadow(c, s.x, s.y, 44f);
            drawSprite(c, sprFarm, s.x, s.y, 44f, 44f, false);
            if (s.hp < s.maxHp) hpPip(c, wx(s.x), wy(s.y) - 25f * scale, s.r * 2f, s.hp / s.maxHp);
        }
        for (Game.Wall s : game.walls) {
            if (!inView(s.x, s.y, 48f)) continue;
            drawShadow(c, s.x, s.y, 44f);
            drawSprite(c, s.kind == Game.BUILD_GATE ? sprGate : sprCityWall,
                    s.x, s.y, 44f, 44f, false);
            if (s.hp < s.maxHp) hpPip(c, wx(s.x), wy(s.y) - 25f * scale, s.r * 2f, s.hp / s.maxHp);
        }
        for (Game.Turret t : game.turrets) {
            if (!inView(t.x, t.y, 48f)) continue;
            drawShadow(c, t.x, t.y, 44f);
            drawSprite(c, sprTurretBase, t.x, t.y, 44f, 44f, false);
            drawSpriteRotated(c, sprTurretGun, t.x, t.y, 44f, (float) Math.toDegrees(t.aim));
            if (t.hp < t.maxHp) hpPip(c, wx(t.x), wy(t.y) - 25f * scale, t.r * 2f, t.hp / t.maxHp);
        }
    }

    private void drawSites(Canvas c) {
        for (Game.Site s : game.sites) {
            if (!inView(s.x, s.y, 48f)) continue;
            drawShadow(c, s.x, s.y, 44f);
            drawSprite(c, sprSite, s.x, s.y, 44f, 44f, false);
            progressBar(c, wx(s.x), wy(s.y) - 26f * scale, 32f, s.progress,
                    s.flash > 0.1f ? ACCENT : TEXT3);
        }
    }

    private void drawBuilders(Canvas c) {
        for (Game.Builder b : game.builders) {
            if (b.dead || !inView(b.x, b.y, 28f)) continue;
            boolean working = b.target != null
                    && Math.hypot(b.x - b.target.x, b.y - b.target.y) <= Game.CELL * 1.5f;
            int frame = ((int) (b.phase * (working ? 0.9f : 0.6f)) & 1);
            boolean flip = (float) Math.cos(b.aim) < 0f;
            drawShadow(c, b.x, b.y, 24f);
            drawSprite(c, sprBuilder[frame], b.x, b.y, 24f, 24f, flip);
            if (b.hp < b.maxHp) {
                hpPip(c, wx(b.x), wy(b.y) - 16f * scale, 18f, b.hp / b.maxHp);
            }
        }
    }

    private void drawZombies(Canvas c) {
        for (Game.Zombie z : game.zombies) {
            if (z.dead) continue;
            int type = z.type < 0 ? 0 : (z.type > 2 ? 2 : z.type);
            float size = type == 0 ? 30f : (type == 1 ? 26f : 44f);
            if (!inView(z.x, z.y, size)) continue;
            float cadence = type == 1 ? 1.4f : 0.8f;
            int frame = ((int) (z.wob * cadence)) & 1;
            boolean flip = z.x > game.settlementX();
            drawShadow(c, z.x, z.y, size);
            drawSprite(c, sprZombie[type][frame], z.x, z.y, size, size, flip);
            if (z.hp < z.maxHp) {
                hpPip(c, wx(z.x), wy(z.y) - size * 0.55f * scale, z.r * 2f, z.hp / z.maxHp);
            }
            if (z.screamT > 0f) {
                float a = clamp01(z.screamT / Game.SCREAM_TIME);
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setStrokeWidth(dp(1.4f));
                for (int k = 0; k < 2; k++) {
                    float rr = (z.r + 12f + (1f - a) * 32f + k * 12f) * scale;
                    stroke.setColor(withAlpha(WARN, a * (k == 0 ? 0.7f : 0.4f)));
                    c.drawCircle(wx(z.x), wy(z.y), rr, stroke);
                }
            }
        }
    }

    private void drawUnits(Canvas c) {
        for (Game.Unit u : game.units) {
            if (u.dead) continue;
            boolean warrior = u.kind == Game.UNIT_WARRIOR;
            float size = warrior ? 32f : 30f;
            if (!inView(u.x, u.y, size)) continue;
            boolean moving = u.pathIdx < u.path.length;
            boolean inRange = false;
            if (u.target != null) {
                float dx = u.target.x - u.x, dy = u.target.y - u.y;
                float reach = u.range + u.target.r;
                inRange = dx * dx + dy * dy <= reach * reach;
            }
            int frame = (moving || inRange) ? ((int) (game.clock * 6f) & 1) : 0;
            boolean flip;
            if (u.target != null) flip = u.target.x < u.x;
            else flip = (float) Math.cos(u.aim) < 0f;
            drawShadow(c, u.x, u.y, size);
            drawSprite(c, warrior ? sprWarrior[frame] : sprArcher[frame],
                    u.x, u.y, size, size, flip);
            if (u.hp < u.maxHp) {
                hpPip(c, wx(u.x), wy(u.y) - size * 0.58f * scale, u.r * 2f + 4f, u.hp / u.maxHp);
            }
        }
    }

    private void updateHumanSelection(float dt) {
        if (selectedUnit != null && (selectedUnit.dead || !game.units.contains(selectedUnit))) {
            selectedUnit = null;
        }
        if (selectedBuilder != null && (selectedBuilder.dead || !game.builders.contains(selectedBuilder))) {
            selectedBuilder = null;
        }
        if (markerT > 0f) markerT = Math.max(0f, markerT - dt);
    }

    private void drawSelectionRing(Canvas c, float x, float y, float radiusWorld, int color) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(dp(2f));
        stroke.setColor(withAlpha(color, 0.9f));
        c.drawCircle(wx(x), wy(y), Math.max(dp(7), radiusWorld * scale), stroke);
    }

    private void drawHumanSelection(Canvas c) {
        if (selectedUnit != null) {
            drawSelectionRing(c, selectedUnit.x, selectedUnit.y, selectedUnit.r + 9f, ACCENT);
        }
        if (selectedBuilder != null) {
            drawSelectionRing(c, selectedBuilder.x, selectedBuilder.y, selectedBuilder.r + 9f, OK);
        }
        if (markerT > 0f) {
            float a = clamp01(markerT / 1.2f);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(1.8f));
            stroke.setColor(withAlpha(OK, a));
            c.drawCircle(wx(markerX), wy(markerY), dp(10), stroke);
            c.drawLine(wx(markerX) - dp(6), wy(markerY), wx(markerX) + dp(6), wy(markerY), stroke);
            c.drawLine(wx(markerX), wy(markerY) - dp(6), wx(markerX), wy(markerY) + dp(6), stroke);
        }
    }

    private void drawEffects(Canvas c) {
        stroke.setStrokeWidth(dp(1.5f));
        for (Game.Tracer t : game.tracers) {
            stroke.setColor(withAlpha(WARN, t.t / t.max));
            c.drawLine(wx(t.x1), wy(t.y1), wx(t.x2), wy(t.y2), stroke);
        }
        p.setStyle(Paint.Style.FILL);
        for (Game.Particle q : game.particles) {
            p.setColor(withAlpha(q.color, q.t / q.max));
            float s = q.size * scale;
            c.drawRect(wx(q.x) - s / 2f, wy(q.y) - s / 2f, wx(q.x) + s / 2f, wy(q.y) + s / 2f, p);
        }
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(12));
        for (Game.FloatText t : game.texts) {
            p.setColor(withAlpha(TEXT, Math.min(1f, t.t / t.max * 1.6f)));
            c.drawText(t.text, wx(t.x), wy(t.y), p);
        }
    }

    private void drawHud(Canvas c, int w, int h) {
        float x = dp(12);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        if (game.mode == Game.MODE_PLAY) {
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            p.setTextSize(dp(12.5f));
            p.setColor(TEXT);
            c.drawText("第 " + game.day + " 天 · " + (game.night ? "夜晚" : "白天")
                    + " · 僵尸 " + game.zombies.size()
                    + " · 政府 " + (game.hasGovernment() ? "已设" : "未设")
                    + " · 下次尸潮 第 " + game.nextHordeDay + " 天",
                    x, dp(16), p);

            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            p.setTextSize(dp(11));
            p.setColor(TEXT2);
            c.drawText("木材 " + (int) game.wood
                    + " · 石材 " + (int) game.stone
                    + " · 人口 " + game.population + "/" + Game.POP_CAP
                    + " · 粮食 " + (int) game.food
                    + " · 战士 " + game.warriorCount()
                    + " 弓手 " + game.archerCount()
                    + " · 工人 " + game.builders.size()
                    + " · 击杀 " + game.kills,
                    x, dp(31), p);

            float barW = Math.min(dp(220), w - dp(24));
            float barY = dp(35), barH = dp(3);
            p.setColor(withAlpha(LINE, 0.9f));
            rect.set(x, barY, x + barW, barY + barH);
            c.drawRoundRect(rect, dp(1.5f), dp(1.5f), p);
            p.setColor(game.night ? WARN : OK);
            rect.set(x, barY, x + barW * clamp01(game.dayProgress()), barY + barH);
            c.drawRoundRect(rect, dp(1.5f), dp(1.5f), p);

            // 建筑按钮：点开 / 点收
            boolean active = panelMode == 5;
            p.setStyle(Paint.Style.FILL);
            p.setColor(active ? ACCENT : SURFACE);
            c.drawRoundRect(buildBtn, dp(9), dp(9), p);
            stroke.setColor(active ? ACCENT : LINE);
            stroke.setStrokeWidth(dp(1));
            c.drawRoundRect(buildBtn, dp(9), dp(9), stroke);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            p.setTextSize(dp(12.5f));
            p.setColor(active ? 0xFF0E1520 : TEXT);
            c.drawText("建筑", buildBtn.centerX(), buildBtn.centerY() + dp(4.5f), p);

            // 尸潮提示
            if (game.hordeFlash > 0f) {
                float a = clamp01(game.hordeFlash / 1.5f);
                p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                p.setTextSize(dp(20));
                p.setTextAlign(Paint.Align.CENTER);
                p.setColor(withAlpha(DANGER, a));
                c.drawText("尸潮爆发！", w / 2f, arenaTop + dp(34), p);
            }

            // 人物操作提示
            if (panelMode == 0 && (selectedUnit != null || selectedBuilder != null)) {
                String msg;
                if (selectedUnit != null) {
                    msg = "已选中" + (selectedUnit.kind == Game.UNIT_WARRIOR ? "战士" : "弓手")
                            + " · 点地图移动，再点人物取消";
                } else {
                    msg = "已选中工人 · 点地图移动，再点人物取消";
                }
                p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
                p.setTextSize(dp(11));
                p.setTextAlign(Paint.Align.CENTER);
                float tw = p.measureText(msg);
                float hintY = arenaTop + arenaH - dp(24);
                rect.set(w / 2f - tw / 2f - dp(10), hintY - dp(15),
                        w / 2f + tw / 2f + dp(10), hintY + dp(7));
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xB0121A24);
                c.drawRoundRect(rect, dp(8), dp(8), p);
                p.setColor(TEXT);
                c.drawText(msg, w / 2f, hintY, p);
            }
        } else {
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            p.setTextSize(dp(15));
            p.setColor(TEXT);
            c.drawText("僵尸围城", x, dp(20), p);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            p.setTextSize(dp(11));
            p.setColor(TEXT3);
            c.drawText("v" + updater.versionLabel() + " · 最高分 " + game.best, x, dp(36), p);
        }
    }

    private void drawSelection(Canvas c) {
        if (panelMode == 0 || selCol < 0 || selRow < 0 || game.mode != Game.MODE_PLAY) return;
        float x1 = wx(selCol * Game.CELL), y1 = wy(selRow * Game.CELL);
        float x2 = wx((selCol + 1) * Game.CELL), y2 = wy((selRow + 1) * Game.CELL);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x334EA1FF);
        c.drawRect(x1, y1, x2, y2, p);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(ACCENT);
        stroke.setStrokeWidth(dp(2));
        rect.set(x1 + dp(1), y1 + dp(1), x2 - dp(1), y2 - dp(1));
        c.drawRoundRect(rect, dp(4), dp(4), stroke);
    }

    private void updatePanelLayout() {
        panelRect.setEmpty();
        for (int i = 0; i < actionBtns.length; i++) actionBtns[i].setEmpty();
        if (panelMode == 0) return;
        int n = panelMode == 5 ? 5 : 2;
        float pw = panelMode == 5
                ? Math.min(dp(620), Math.max(dp(300), arenaW - dp(16)))
                : Math.min(dp(380), Math.max(dp(220), arenaW - dp(16)));
        float ph = dp(70);
        float px = arenaLeft + (arenaW - pw) / 2f;
        float py = arenaTop + arenaH - ph - dp(8);
        panelRect.set(px, py, px + pw, py + ph);
        float pad = dp(10), gap = dp(6);
        float bw = (pw - pad * 2 - (n - 1) * gap) / n;
        float by = py + dp(22);
        float bh = dp(42);
        for (int i = 0; i < n; i++) {
            float bx = px + pad + i * (bw + gap);
            actionBtns[i].set(bx, by, bx + bw, by + bh);
        }
    }

    private String costLabel(int kind) {
        int w = Game.costWood(kind), st = Game.costStone(kind);
        if (st > 0) return w + "木 " + st + "石";
        return w + "木";
    }

    private int buildKindForOption(int index) {
        if (index == 0) return Game.BUILD_TURRET;
        if (index == 1) return Game.BUILD_FARM;
        if (index == 2) return Game.BUILD_CITY_WALL;
        if (index == 3) return Game.BUILD_GATE;
        if (index == 4) return Game.BUILD_GOVERNMENT;
        return -1;
    }

    private String buildName(int kind) {
        if (kind == Game.BUILD_TURRET) return "炮塔";
        if (kind == Game.BUILD_FARM) return "农田";
        if (kind == Game.BUILD_CITY_WALL) return "城墙";
        if (kind == Game.BUILD_GATE) return "城门";
        if (kind == Game.BUILD_GOVERNMENT) return "中央政府";
        return "建筑";
    }

    private boolean buildOptionDisabled(int index) {
        if (index < 0 || index > 4) return true;
        if (index == 4) return game.hasGovernment();
        int kind = buildKindForOption(index);
        return game.wood < Game.costWood(kind) || game.stone < Game.costStone(kind);
    }

    private void drawBuildPanel(Canvas c) {
        updatePanelLayout();
        p.setStyle(Paint.Style.FILL);
        p.setColor(SURFACE);
        c.drawRoundRect(panelRect, dp(12), dp(12), p);
        stroke.setColor(LINE);
        stroke.setStrokeWidth(dp(1));
        c.drawRoundRect(panelRect, dp(12), dp(12), stroke);

        int content = (panelMode == 3 || panelMode == 4)
                ? game.cellContent(selCol, selRow) : Game.CELL_EMPTY;
        String label;
        int n;
        String[] names;
        String[] subs;
        if (panelMode == 5) {
            n = 5;
            label = placementKind < 0 ? "选择建筑 · 再点「建筑」按钮收起"
                    : "点击地图放置：" + buildName(placementKind);
            names = new String[]{"炮塔", "农田", "城墙", "城门", "中央政府"};
            subs = new String[]{
                    costLabel(Game.BUILD_TURRET),
                    costLabel(Game.BUILD_FARM),
                    costLabel(Game.BUILD_CITY_WALL),
                    costLabel(Game.BUILD_GATE),
                    game.hasGovernment() ? "已设立" : "免费 · 唯一"
            };
        } else {
            n = 2;
            if (panelMode == 4) label = content == Game.CELL_TREE ? "采集木材" : "采集石材";
            else label = content == Game.CELL_SITE ? "取消施工" : "拆除建筑";
            if (panelMode == 4) {
                boolean tree = content == Game.CELL_TREE;
                names = new String[]{tree ? "砍伐" : "开采", "取消"};
                subs = new String[]{
                        tree ? ("+" + Game.TREE_WOOD + " 木材") : ("+" + Game.ROCK_STONE + " 石材"),
                        ""
                };
            } else {
                int rw = game.refundWood(selCol, selRow);
                int rs = game.refundStone(selCol, selRow);
                String refund = "+" + rw + "木" + (rs > 0 ? " +" + rs + "石" : "");
                names = new String[]{content == Game.CELL_SITE ? "取消施工" : "摧毁", "取消"};
                subs = new String[]{refund, ""};
            }
        }

        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(11.5f));
        p.setColor(TEXT2);
        c.drawText(label, panelRect.left + dp(12), panelRect.top + dp(15), p);

        for (int i = 0; i < n; i++) {
            RectF r = actionBtns[i];
            boolean cancel = (panelMode == 3 || panelMode == 4) && i == 1;
            boolean dis = false;
            boolean selected = false;
            if (panelMode == 5) {
                dis = buildOptionDisabled(i);
                selected = placementKind == buildKindForOption(i);
            } else if (panelMode == 3 && i == 0) {
                dis = !(content == Game.CELL_WALL || content == Game.CELL_GATE
                        || content == Game.CELL_TURRET || content == Game.CELL_FARM
                        || content == Game.CELL_SITE);
            } else if (panelMode == 4 && i == 0) {
                dis = !(content == Game.CELL_TREE || content == Game.CELL_ROCK);
            }

            p.setStyle(Paint.Style.FILL);
            p.setColor(selected ? 0xFF253B52 : SURFACE);
            c.drawRoundRect(r, dp(10), dp(10), p);
            int border = cancel ? LINE : (selected ? ACCENT
                    : (dis ? LINE : (panelMode == 3 ? DANGER : ACCENT)));
            stroke.setColor(border);
            stroke.setStrokeWidth(dp(selected ? 2f : 1f));
            c.drawRoundRect(r, dp(10), dp(10), stroke);

            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            p.setTextSize(dp(12.5f));
            int textCol = dis ? withAlpha(TEXT, 0.35f)
                    : cancel ? TEXT2 : (panelMode == 3 ? DANGER : TEXT);
            p.setColor(textCol);
            c.drawText(names[i], r.centerX(), r.centerY() - dp(2), p);
            if (!subs[i].isEmpty()) {
                p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
                p.setTextSize(dp(10.5f));
                p.setColor(dis ? withAlpha(TEXT3, 0.5f) : TEXT3);
                c.drawText(subs[i], r.centerX(), r.centerY() + dp(13), p);
            }
        }
    }

    private void drawMenu(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE611161D);
        rect.set(arenaLeft, arenaTop, arenaLeft + arenaW, arenaTop + arenaH);
        c.drawRoundRect(rect, dp(14), dp(14), p);

        float cx = arenaLeft + arenaW / 2f;
        float cy = arenaTop + arenaH * 0.16f + dp(8);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(22));
        p.setColor(TEXT);
        c.drawText("僵尸围城", cx, cy, p);

        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        p.setTextSize(dp(11.5f));
        p.setColor(TEXT2);
        String[] lines = {
                "点右上角「建筑」按钮，选择建筑后点地图放置",
                "点人物选中，再点地图移动；点树石可采集",
                "拖动地图、双指缩放；僵尸会游荡、追击和呼救",
                "每隔 7~12 天尸潮爆发，每天 3 分钟，自动存档"
        };
        for (int i = 0; i < lines.length; i++) {
            c.drawText(lines[i], cx, cy + dp(24 + i * 17), p);
        }

        p.setStyle(Paint.Style.FILL);
        p.setColor(ACCENT);
        c.drawRoundRect(startBtn, dp(24), dp(24), p);
        p.setColor(0xFF0E1520);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(14.5f));
        c.drawText(hasSave ? "继续游戏" : "开始防守",
                startBtn.centerX(), startBtn.centerY() + dp(5), p);

        p.setStyle(Paint.Style.FILL);
        p.setColor(SURFACE);
        c.drawRoundRect(updateBtn, dp(10), dp(10), p);
        stroke.setColor(updater.hasUpdate() ? ACCENT : LINE);
        stroke.setStrokeWidth(dp(1));
        c.drawRoundRect(updateBtn, dp(10), dp(10), stroke);
        p.setColor(updater.hasUpdate() ? ACCENT : TEXT2);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        p.setTextSize(dp(11.5f));
        c.drawText(updater.statusLabel(), updateBtn.centerX(), updateBtn.centerY() + dp(4), p);

        if (hasSave) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(SURFACE);
            c.drawRoundRect(newBtn, dp(10), dp(10), p);
            stroke.setColor(LINE);
            stroke.setStrokeWidth(dp(1));
            c.drawRoundRect(newBtn, dp(10), dp(10), stroke);
            p.setColor(TEXT2);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            p.setTextSize(dp(11.5f));
            c.drawText("新游戏", newBtn.centerX(), newBtn.centerY() + dp(4), p);
        }
    }

    private void drawOver(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xEA11161D);
        rect.set(arenaLeft, arenaTop, arenaLeft + arenaW, arenaTop + arenaH);
        c.drawRoundRect(rect, dp(14), dp(14), p);

        float cx = arenaLeft + arenaW / 2f;
        float cy = arenaTop + arenaH * 0.18f + dp(6);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(21));
        p.setColor(DANGER);
        c.drawText(game.overTitle, cx, cy, p);

        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        p.setTextSize(dp(12.5f));
        p.setColor(TEXT2);
        c.drawText("坚持到第 " + game.day + " 天", cx, cy + dp(26), p);
        c.drawText("击杀 " + game.kills + " · 人口 " + game.population, cx, cy + dp(47), p);
        p.setColor(TEXT3);
        p.setTextSize(dp(11.5f));
        c.drawText("得分 " + (int) game.score + " · 最高分 " + game.best, cx, cy + dp(67), p);

        p.setStyle(Paint.Style.FILL);
        p.setColor(ACCENT);
        c.drawRoundRect(startBtn, dp(24), dp(24), p);
        p.setColor(0xFF0E1520);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(14.5f));
        c.drawText("再来一局", startBtn.centerX(), startBtn.centerY() + dp(5), p);
    }

    private int withAlpha(int color, float a) {
        int al = (int) (Math.max(0f, Math.min(1f, a)) * 255f);
        return (al << 24) | (color & 0xFFFFFF);
    }

    private int blend(int c1, int c2, float t) {
        int r = (int) (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t);
        int g = (int) (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t);
        int b = (int) (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t);
        return Color.rgb(r, g, b);
    }

    // ---- 存档 ----
    private void tryLoadSavedGame() {
        String encoded = prefs.getString(PREF_SAVE, null);
        if (encoded == null || encoded.isEmpty()) return;
        try {
            byte[] data = Base64.decode(encoded, Base64.DEFAULT);
            if (game.loadState(data)) {
                game.mode = Game.MODE_MENU;
                hasSave = true;
            } else {
                prefs.edit().remove(PREF_SAVE).apply();
            }
        } catch (Exception e) {
            prefs.edit().remove(PREF_SAVE).apply();
        }
    }

    private void saveGameNow() {
        if (game.mode != Game.MODE_PLAY) return;
        byte[] state = game.saveState();
        if (state == null) return;
        prefs.edit().putString(PREF_SAVE, Base64.encodeToString(state, Base64.NO_WRAP)).apply();
        hasSave = true;
        lastSaveTime = System.currentTimeMillis();
    }

    private void clearSavedGame() {
        prefs.edit().remove(PREF_SAVE).apply();
        hasSave = false;
    }

    private void startNewGame() {
        clearSavedGame();
        game.start();
        panelMode = 0;
        placementKind = -1;
        selCol = -1;
        selRow = -1;
        selectedUnit = null;
        selectedBuilder = null;
        markerT = 0f;
        gestureActive = false;
        pinching = false;
        lastMode = Game.MODE_PLAY;
        lastSaveTime = 0;
        resetCamera();
        game.hint("点右上角「建筑」选择中央政府");
        saveGameNow();
        invalidate();
    }

    private void continueGame() {
        game.mode = Game.MODE_PLAY;
        panelMode = 0;
        placementKind = -1;
        selectedUnit = null;
        selectedBuilder = null;
        markerT = 0f;
        gestureActive = false;
        pinching = false;
        lastMode = Game.MODE_PLAY;
        lastFrame = System.nanoTime();
        invalidate();
    }

    // ---- 触控：地图拖动 / 双指缩放 / 点击格子 ----
    private float pointerDistance(MotionEvent e, int i, int j) {
        float dx = e.getX(i) - e.getX(j);
        float dy = e.getY(i) - e.getY(j);
        return (float) Math.hypot(dx, dy);
    }

    private void handlePanelAction(int index) {
        if (panelMode == 5) {
            if (index < 0 || index > 4 || buildOptionDisabled(index)) return;
            int kind = buildKindForOption(index);
            placementKind = (placementKind == kind) ? -1 : kind;
            return;
        }
        if (panelMode == 3 && index == 0) {
            game.demolishAt(selCol, selRow);
        } else if (panelMode == 4 && index == 0) {
            game.harvestAt(selCol, selRow);
        }
        panelMode = 0;
    }

    private void toggleBuildPanel() {
        if (panelMode == 5) {
            panelMode = 0;
            placementKind = -1;
        } else {
            panelMode = 5;
            placementKind = -1;
            selCol = -1;
            selRow = -1;
            clearSelectedHuman();
        }
        invalidate();
    }

    private void clearSelectedHuman() {
        selectedUnit = null;
        selectedBuilder = null;
        markerT = 0f;
    }

    private boolean handleHumanTap(float sx, float sy, float[] world) {
        float threshold = dp(26);
        Game.Unit hitUnit = null;
        float bestU = threshold;
        for (int i = 0; i < game.units.size(); i++) {
            Game.Unit u = game.units.get(i);
            if (u.dead) continue;
            float d = (float) Math.hypot(wx(u.x) - sx, wy(u.y) - sy);
            if (d < bestU) { bestU = d; hitUnit = u; }
        }
        Game.Builder hitBuilder = null;
        float bestB = threshold;
        for (int i = 0; i < game.builders.size(); i++) {
            Game.Builder b = game.builders.get(i);
            if (b.dead) continue;
            float d = (float) Math.hypot(wx(b.x) - sx, wy(b.y) - sy);
            if (d < bestB) { bestB = d; hitBuilder = b; }
        }
        if (hitUnit != null && hitBuilder != null && bestB < bestU) {
            hitUnit = null;
        } else if (hitUnit != null && hitBuilder != null) {
            hitBuilder = null;
        }

        if (selectedUnit != null || selectedBuilder != null) {
            if (hitUnit == selectedUnit && hitUnit != null) {
                clearSelectedHuman();
                return true;
            }
            if (hitBuilder == selectedBuilder && hitBuilder != null) {
                clearSelectedHuman();
                return true;
            }
            if (hitUnit != null || hitBuilder != null) {
                selectedUnit = hitUnit;
                selectedBuilder = hitBuilder;
                panelMode = 0;
                markerT = 0f;
                return true;
            }
            boolean ok;
            if (selectedUnit != null) {
                ok = game.orderMove(selectedUnit, world[0], world[1]);
            } else {
                ok = game.orderMove(selectedBuilder, world[0], world[1]);
            }
            if (ok) {
                markerX = world[0];
                markerY = world[1];
                markerT = 1.2f;
            }
            return true;
        }
        if (hitUnit != null) {
            selectedUnit = hitUnit;
            selectedBuilder = null;
            panelMode = 0;
            placementKind = -1;
            markerT = 0f;
            return true;
        }
        if (hitBuilder != null) {
            selectedBuilder = hitBuilder;
            selectedUnit = null;
            panelMode = 0;
            placementKind = -1;
            markerT = 0f;
            return true;
        }
        return false;
    }

    private void handleMapTap(float x, float y) {
        float[] w = new float[2];
        if (!toWorld(x, y, w)) {
            panelMode = 0;
            clearSelectedHuman();
            return;
        }
        int col = Game.cellCol(w[0]), row = Game.cellRow(w[1]);
        int content = game.cellContent(col, row);

        if (panelMode == 5) {
            if (placementKind < 0) return;
            if (placementKind == Game.BUILD_GOVERNMENT) {
                if (game.placeGovernment(col, row)) placementKind = -1;
            } else {
                game.buildAt(col, row, placementKind);
            }
            return;
        }

        if (handleHumanTap(x, y, w)) return;

        if (content == Game.CELL_TREE || content == Game.CELL_ROCK) {
            selCol = col;
            selRow = row;
            panelMode = 4;
        } else if (content == Game.CELL_WALL || content == Game.CELL_GATE
                || content == Game.CELL_TURRET || content == Game.CELL_FARM
                || content == Game.CELL_SITE) {
            selCol = col;
            selRow = row;
            panelMode = 3;
        } else if (content == Game.CELL_GOV) {
            panelMode = 0;
            game.hint("中央政府不可拆除");
        } else if (content == Game.CELL_RIVER) {
            panelMode = 0;
            game.hint("河流无法通行");
        } else if (content == Game.CELL_MOUNTAIN) {
            panelMode = 0;
            game.hint("山地无法通行");
        } else if (content == Game.CELL_BRIDGE) {
            panelMode = 0;
            game.hint("石桥可以通行");
        } else {
            panelMode = 0;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        float x = e.getX(), y = e.getY();

        if (game.mode != Game.MODE_PLAY) {
            gestureActive = false;
            pinching = false;
            if (action == MotionEvent.ACTION_DOWN) {
                if (game.mode == Game.MODE_MENU && updateBtn.contains(x, y)) {
                    updater.tap();
                    return true;
                }
                if (game.mode == Game.MODE_MENU && hasSave && newBtn.contains(x, y)) {
                    startNewGame();
                    return true;
                }
                if (startBtn.contains(x, y)) {
                    if (game.mode == Game.MODE_MENU && hasSave) continueGame();
                    else startNewGame();
                    return true;
                }
            }
            return true;
        }

        updatePanelLayout();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                if (buildBtn.contains(x, y)) {
                    toggleBuildPanel();
                    return true;
                }
                if (panelMode != 0) {
                    int n = panelMode == 5 ? 5 : 2;
                    for (int i = 0; i < n; i++) {
                        if (actionBtns[i].contains(x, y)) {
                            handlePanelAction(i);
                            return true;
                        }
                    }
                    if (panelRect.contains(x, y)) return true;
                }
                gestureActive = true;
                gestureMoved = false;
                pinching = false;
                gesturePointerId = e.getPointerId(0);
                touchDownX = lastTouchX = x;
                touchDownY = lastTouchY = y;
                gestureInMap = x >= arenaLeft && x <= arenaLeft + arenaW
                        && y >= arenaTop && y <= arenaTop + arenaH;
                pinchLastDist = 0f;
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (gestureActive && e.getPointerCount() >= 2) {
                    pinching = true;
                    gestureMoved = true;
                    if (panelMode != 5) panelMode = 0;
                    pinchLastDist = pointerDistance(e, 0, 1);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!gestureActive) return true;
                if (e.getPointerCount() >= 2) {
                    pinching = true;
                    gestureMoved = true;
                    if (panelMode != 5) panelMode = 0;
                    float dist = pointerDistance(e, 0, 1);
                    if (pinchLastDist > 0f && dist > 0f) {
                        float factor = clampFloat(dist / pinchLastDist, 0.8f, 1.25f);
                        zoomAt((e.getX(0) + e.getX(1)) / 2f,
                                (e.getY(0) + e.getY(1)) / 2f, factor);
                    }
                    pinchLastDist = dist;
                    return true;
                }
                int idx = e.findPointerIndex(gesturePointerId);
                if (idx < 0) idx = 0;
                float nx = e.getX(idx), ny = e.getY(idx);
                float dx = nx - lastTouchX, dy = ny - lastTouchY;
                lastTouchX = nx;
                lastTouchY = ny;
                if (!gestureMoved) {
                    float totalDx = nx - touchDownX, totalDy = ny - touchDownY;
                    if (Math.hypot(totalDx, totalDy) > dp(8)) {
                        gestureMoved = true;
                        if (panelMode != 5) panelMode = 0;
                    }
                }
                if (gestureMoved && gestureInMap && !pinching) {
                    camX -= dx / scale;
                    camY -= dy / scale;
                    clampCamera();
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                if (gestureActive) {
                    gestureMoved = true;
                    pinching = false;
                    pinchLastDist = 0f;
                    int upIndex = e.getActionIndex();
                    int upId = e.getPointerId(upIndex);
                    int remain = -1;
                    for (int i = 0; i < e.getPointerCount(); i++) {
                        if (e.getPointerId(i) != upId) { remain = i; break; }
                    }
                    if (remain >= 0) {
                        gesturePointerId = e.getPointerId(remain);
                        lastTouchX = e.getX(remain);
                        lastTouchY = e.getY(remain);
                    } else {
                        gestureActive = false;
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (gestureActive) {
                    if (action == MotionEvent.ACTION_UP && !gestureMoved && gestureInMap) {
                        handleMapTap(touchDownX, touchDownY);
                    }
                    gestureActive = false;
                    pinching = false;
                    gesturePointerId = -1;
                    pinchLastDist = 0f;
                }
                return true;
            }
        }
        return true;
    }
}
