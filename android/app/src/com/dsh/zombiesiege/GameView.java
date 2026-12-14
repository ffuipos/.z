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
    private Bitmap sprShadow, sprBase, sprTurret, sprFarm, sprWall, sprSite;
    private final Bitmap[] sprWarrior = new Bitmap[2];
    private final Bitmap[] sprArcher = new Bitmap[2];
    private final Bitmap[] sprBuilder = new Bitmap[2];
    private final Bitmap[][] sprZombie = new Bitmap[3][2];

    private long lastFrame;
    private boolean running;
    private float density;

    // 布局
    private float arenaLeft, arenaTop, arenaW, arenaH, scale;
    private final RectF startBtn = new RectF();
    private final RectF updateBtn = new RectF();
    private final RectF newBtn = new RectF();
    private final RectF panelRect = new RectF();
    private final RectF[] actionBtns = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final Updater updater;
    private final SharedPreferences prefs;

    // 存档 / 格子建造
    private static final String PREF_SAVE = "save_state";
    private boolean hasSave;
    private long lastSaveTime;
    private int lastMode = Game.MODE_MENU;
    private int panelMode;            // 0 无 / 1 选建筑 / 2 基地维修
    private int selCol = -1, selRow = -1;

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
        sprBase = loadSprite(R.drawable.spr_base, opts);
        sprTurret = loadSprite(R.drawable.spr_turret, opts);
        sprFarm = loadSprite(R.drawable.spr_farm, opts);
        sprWall = loadSprite(R.drawable.spr_wall, opts);
        sprSite = loadSprite(R.drawable.spr_site, opts);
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

    // ---- 布局 ----
    private void layoutArena(int w, int h) {
        float topBar = dp(44);
        float availW = w - dp(16);
        float availH = h - topBar - dp(10);
        scale = Math.min(availW / Game.W, availH / Game.H);
        arenaW = Game.W * scale;
        arenaH = Game.H * scale;
        arenaLeft = (w - arenaW) / 2f;
        arenaTop = topBar + Math.max(0f, (availH - arenaH) / 2f);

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

    private Bitmap loadSprite(int res, BitmapFactory.Options opts) {
        return BitmapFactory.decodeResource(getResources(), res, opts);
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

    private float wx(float vx) { return arenaLeft + vx * scale; }
    private float wy(float vy) { return arenaTop + vy * scale; }

    private boolean toWorld(float vx, float vy, float[] out) {
        float fx = (vx - arenaLeft) / scale, fy = (vy - arenaTop) / scale;
        out[0] = fx; out[1] = fy;
        return fx >= 0 && fx <= Game.W && fy >= 0 && fy <= Game.H;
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
        c.translate(shakeX, shakeY);
        drawArena(c);
        drawSelection(c);
        drawSites(c);
        drawStructures(c);
        drawZombies(c);
        drawUnits(c);
        drawBuilders(c);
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
        p.setColor(SURFACE);
        c.drawRoundRect(rect, dp(14), dp(14), p);

        c.save();
        c.clipRect(rect);

        float cellPx = Game.CELL * scale;
        // 草地：用贴图平铺，每张贴图铺满 2x2 个格子；入夜后整体压暗
        if (grassTile != null) {
            float tilePx = cellPx * 2f;
            grassMatrix.setScale(tilePx / grassTile.getWidth(), tilePx / grassTile.getHeight());
            grassMatrix.postTranslate(arenaLeft, arenaTop);
            grassShader.setLocalMatrix(grassMatrix);
            c.drawRect(arenaLeft, arenaTop, arenaLeft + arenaW, arenaTop + arenaH, grassPaint);
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF2E4A32);
            c.drawRect(arenaLeft, arenaTop, arenaLeft + arenaW, arenaTop + arenaH, p);
        }
        if (game.night) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x990B160B);
            c.drawRect(arenaLeft, arenaTop, arenaLeft + arenaW, arenaTop + arenaH, p);
        }

        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(dp(1));
        stroke.setColor(0x33FFFFFF);
        for (int col = 0; col <= Game.GRID_COLS; col++) {
            float x = arenaLeft + col * cellPx;
            c.drawLine(x, arenaTop, x, arenaTop + arenaH, stroke);
        }
        for (int row = 0; row <= Game.GRID_ROWS; row++) {
            float y = arenaTop + row * cellPx;
            c.drawLine(arenaLeft, y, arenaLeft + arenaW, y, stroke);
        }

        // 基地（像素画）
        float bx = wx(game.base.x), by = wy(game.base.y);
        drawShadow(c, game.base.x, game.base.y, 60f);
        drawSprite(c, sprBase, game.base.x, game.base.y, 60f, 60f, false);
        float ratio = game.base.hp / game.base.maxHp;
        progressBar(c, bx, by - 34f * scale, 40f, ratio, ratio > 0.5f ? OK : DANGER);
        c.restore();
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
            drawShadow(c, s.x, s.y, 44f);
            drawSprite(c, sprFarm, s.x, s.y, 44f, 44f, false);
            if (s.hp < s.maxHp) hpPip(c, wx(s.x), wy(s.y) - 25f * scale, s.r * 2f, s.hp / s.maxHp);
        }
        for (Game.Wall s : game.walls) {
            drawShadow(c, s.x, s.y, 44f);
            drawSprite(c, sprWall, s.x, s.y, 44f, 44f, false);
            if (s.hp < s.maxHp) hpPip(c, wx(s.x), wy(s.y) - 25f * scale, s.r * 2f, s.hp / s.maxHp);
        }
        for (Game.Turret t : game.turrets) {
            drawShadow(c, t.x, t.y, 44f);
            drawSpriteRotated(c, sprTurret, t.x, t.y, 44f, (float) Math.toDegrees(t.aim));
            if (t.hp < t.maxHp) hpPip(c, wx(t.x), wy(t.y) - 25f * scale, t.r * 2f, t.hp / t.maxHp);
        }
    }

    private void drawSites(Canvas c) {
        for (Game.Site s : game.sites) {
            drawShadow(c, s.x, s.y, 44f);
            drawSprite(c, sprSite, s.x, s.y, 44f, 44f, false);
            progressBar(c, wx(s.x), wy(s.y) - 26f * scale, 32f, s.progress,
                    s.flash > 0.1f ? ACCENT : TEXT3);
        }
    }

    private void drawBuilders(Canvas c) {
        for (Game.Builder b : game.builders) {
            boolean working = b.target != null
                    && Math.hypot(b.x - b.target.x, b.y - b.target.y) <= Game.CELL * 0.5f;
            int frame = ((int) (b.phase * (working ? 0.9f : 0.6f)) & 1);
            boolean flip = (float) Math.cos(b.aim) < 0f;
            drawShadow(c, b.x, b.y, 24f);
            drawSprite(c, sprBuilder[frame], b.x, b.y, 24f, 24f, flip);
        }
    }

    private void drawZombies(Canvas c) {
        for (Game.Zombie z : game.zombies) {
            if (z.dead) continue;
            int type = z.type < 0 ? 0 : (z.type > 2 ? 2 : z.type);
            float size = type == 0 ? 30f : (type == 1 ? 26f : 44f);
            float cadence = type == 1 ? 1.4f : 0.8f;
            int frame = ((int) (z.wob * cadence)) & 1;
            boolean flip = z.x > game.base.x;
            drawShadow(c, z.x, z.y, size);
            drawSprite(c, sprZombie[type][frame], z.x, z.y, size, size, flip);
            if (z.hp < z.maxHp) {
                hpPip(c, wx(z.x), wy(z.y) - size * 0.55f * scale, z.r * 2f, z.hp / z.maxHp);
            }
        }
    }

    private void drawUnits(Canvas c) {
        for (Game.Unit u : game.units) {
            if (u.dead) continue;
            boolean warrior = u.kind == Game.UNIT_WARRIOR;
            float size = warrior ? 32f : 30f;
            boolean moving = u.pathIdx < u.path.length;
            boolean inRange = false;
            if (u.target != null) {
                float dx = u.target.x - u.x, dy = u.target.y - u.y;
                float reach = u.range + u.target.r;
                inRange = dx * dx + dy * dy <= reach * reach;
            }
            int frame = (moving || inRange) ? ((int) (game.base.pulse * 6f) & 1) : 0;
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
                    + " · 基地 " + (int) game.base.hp + "/" + (int) game.base.maxHp,
                    x, dp(16), p);

            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            p.setTextSize(dp(11));
            p.setColor(TEXT2);
            c.drawText("废料 " + (int) game.scrap
                    + " · 人口 " + game.population + "/" + Game.POP_CAP
                    + " · 粮食 " + (int) game.food
                    + " · 战士 " + game.warriorCount()
                    + " 弓手 " + game.archerCount()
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
        float cellPx = Game.CELL * scale;
        float x1 = arenaLeft + selCol * cellPx, y1 = arenaTop + selRow * cellPx;
        float x2 = x1 + cellPx, y2 = y1 + cellPx;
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
        int n = panelMode == 1 ? 4 : 2;
        float pw = Math.min(dp(380), Math.max(dp(220), arenaW - dp(16)));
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

    private int siteCount(int kind) {
        int n = 0;
        for (int i = 0; i < game.sites.size(); i++) {
            if (game.sites.get(i).kind == kind) n++;
        }
        return n;
    }

    private void drawBuildPanel(Canvas c) {
        updatePanelLayout();
        p.setStyle(Paint.Style.FILL);
        p.setColor(SURFACE);
        c.drawRoundRect(panelRect, dp(12), dp(12), p);
        stroke.setColor(LINE);
        stroke.setStrokeWidth(dp(1));
        c.drawRoundRect(panelRect, dp(12), dp(12), stroke);

        int content = panelMode == 3 ? game.cellContent(selCol, selRow) : Game.CELL_EMPTY;
        String label;
        if (panelMode == 1) label = "选择建筑";
        else if (panelMode == 2) label = "修复基地";
        else label = content == Game.CELL_SITE ? "取消施工" : "拆除建筑";

        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(11.5f));
        p.setColor(TEXT2);
        c.drawText(label, panelRect.left + dp(12), panelRect.top + dp(15), p);

        int n = panelMode == 1 ? 4 : 2;
        String[] names;
        String[] subs;
        if (panelMode == 1) {
            names = new String[]{"炮塔", "农田", "路障", "取消"};
            subs = new String[]{
                    Game.COST_TURRET + " 废料",
                    Game.COST_FARM + " 废料",
                    Game.COST_WALL + " 废料",
                    ""
            };
        } else if (panelMode == 2) {
            names = new String[]{"修基地", "取消"};
            subs = new String[]{Game.COST_REPAIR + " 废料", ""};
        } else if (content == Game.CELL_EMPTY || content == Game.CELL_BASE) {
            names = new String[]{"无建筑", "取消"};
            subs = new String[]{"", ""};
        } else {
            int refund = game.demolishRefund(selCol, selRow);
            names = new String[]{content == Game.CELL_SITE ? "取消施工" : "摧毁", "取消"};
            subs = new String[]{"+" + refund + " 废料", ""};
        }

        for (int i = 0; i < n; i++) {
            RectF r = actionBtns[i];
            boolean cancel = (panelMode == 1 && i == 3)
                    || ((panelMode == 2 || panelMode == 3) && i == 1);
            boolean dis = false;
            if (panelMode == 1 && !cancel) {
                int cost = i == 0 ? Game.COST_TURRET : i == 1 ? Game.COST_FARM : Game.COST_WALL;
                dis = game.scrap < cost;
                if (i == 0 && game.turrets.size() + siteCount(Game.BUILD_TURRET) >= Game.MAX_TURRETS) dis = true;
                if (i == 1 && game.farms.size() + siteCount(Game.BUILD_FARM) >= Game.MAX_FARMS) dis = true;
                if (i == 2 && game.walls.size() + siteCount(Game.BUILD_WALL) >= Game.MAX_WALLS) dis = true;
            } else if (panelMode == 2 && i == 0) {
                dis = game.scrap < Game.COST_REPAIR || game.base.hp >= game.base.maxHp;
            } else if (panelMode == 3 && i == 0) {
                dis = content == Game.CELL_EMPTY || content == Game.CELL_BASE;
            }

            p.setStyle(Paint.Style.FILL);
            p.setColor(SURFACE);
            c.drawRoundRect(r, dp(10), dp(10), p);
            int border = cancel ? LINE : (dis ? LINE : (panelMode == 3 ? DANGER : ACCENT));
            stroke.setColor(border);
            stroke.setStrokeWidth(dp(1));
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
                "点击格子选建筑，点已有建筑可拆除",
                "战士和弓手会自动寻路迎敌",
                "每天 3 分钟，进度会自动保存"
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
        selCol = -1;
        selRow = -1;
        lastMode = Game.MODE_PLAY;
        lastSaveTime = 0;
        saveGameNow();
        invalidate();
    }

    private void continueGame() {
        game.mode = Game.MODE_PLAY;
        panelMode = 0;
        lastMode = Game.MODE_PLAY;
        lastFrame = System.nanoTime();
        invalidate();
    }

    // ---- 触控 ----
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
        float x = e.getX(), y = e.getY();
        if (game.mode != Game.MODE_PLAY) {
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
            return true;
        }

        updatePanelLayout();
        if (panelMode != 0) {
            int n = panelMode == 1 ? 4 : 2;
            for (int i = 0; i < n; i++) {
                if (!actionBtns[i].contains(x, y)) continue;
                if (panelMode == 1) {
                    int kind = i == 0 ? Game.BUILD_TURRET
                            : i == 1 ? Game.BUILD_FARM
                            : i == 2 ? Game.BUILD_WALL : -1;
                    if (kind >= 0) game.buildAt(selCol, selRow, kind);
                } else if (panelMode == 2 && i == 0) {
                    game.build(Game.BUILD_REPAIR);
                } else if (panelMode == 3 && i == 0) {
                    game.demolishAt(selCol, selRow);
                }
                panelMode = 0;
                return true;
            }
            if (panelRect.contains(x, y)) return true;
        }

        float[] w = new float[2];
        if (toWorld(x, y, w)) {
            int col = Game.cellCol(w[0]), row = Game.cellRow(w[1]);
            if (col == Game.cellCol(game.base.x) && row == Game.cellRow(game.base.y)) {
                if (game.base.hp < game.base.maxHp) {
                    selCol = col;
                    selRow = row;
                    panelMode = 2;
                } else {
                    panelMode = 0;
                    game.hint("基地完好");
                }
            } else if (game.cellContent(col, row) != Game.CELL_EMPTY) {
                selCol = col;
                selRow = row;
                panelMode = 3;
            } else if (game.cellBuildable(col, row)) {
                selCol = col;
                selRow = row;
                panelMode = 1;
            } else {
                panelMode = 0;
                game.hint("超出建造范围");
            }
        } else {
            panelMode = 0;
        }
        return true;
    }
}
