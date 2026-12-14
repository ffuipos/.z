package com.dsh.zombiesiege;

import android.content.Context;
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
    private final Matrix grassMatrix = new Matrix();
    private Bitmap grassTile;
    private BitmapShader grassShader;
    private final RectF rect = new RectF();

    private long lastFrame;
    private boolean running;
    private float density;

    // 布局
    private float arenaLeft, arenaTop, arenaW, arenaH, scale;
    private final RectF[] btns = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final RectF startBtn = new RectF();
    private final RectF updateBtn = new RectF();
    private final Updater updater;

    // 触控
    private int pointerId = -1;
    private float downX, downY, dragX, dragY;
    private boolean dragging;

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
        grassTile = BitmapFactory.decodeResource(getResources(), R.drawable.grass_tile);
        if (grassTile != null) {
            grassShader = new BitmapShader(grassTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            grassPaint.setShader(grassShader);
            grassPaint.setFilterBitmap(false);   // 像素画用最近邻，保持硬边
            grassPaint.setAntiAlias(false);
        }
        game.listener = (wave, kills, score) -> {
            MainActivity a = (MainActivity) getContext();
            int best = a.prefs().getInt("best", 0);
            if (score > best) a.prefs().edit().putInt("best", score).apply();
        };
        game.best = ((MainActivity) getContext()).prefs().getInt("best", 0);
        setBackgroundColor(BG);
        updater = new Updater((MainActivity) getContext());
        updater.setCallback(() -> postInvalidateOnAnimation());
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

    /** 返回键：玩的时候回到菜单，返回 true 表示已处理。 */
    public boolean handleBack() {
        if (game.mode == Game.MODE_PLAY) {
            game.mode = Game.MODE_MENU;
            game.buildMode = -1;
            invalidate();
            return true;
        }
        return false;
    }

    // ---- 布局 ----
    private void layoutArena(int w, int h) {
        float topBar = dp(76), botBar = dp(76);
        float availW = w - dp(16);
        float availH = h - topBar - botBar;
        scale = Math.min(availW / Game.W, availH / Game.H);
        arenaW = Game.W * scale;
        arenaH = Game.H * scale;
        arenaLeft = (w - arenaW) / 2f;
        arenaTop = topBar + Math.max(0, (availH - arenaH) / 2f);

        int n = btns.length;
        float gap = dp(6);
        float bw = (arenaW - dp(16) - (n - 1) * gap) / n;
        float by = h - botBar + dp(10);
        float bh = dp(52);
        for (int i = 0; i < n; i++) {
            float bx = arenaLeft + dp(8) + i * (bw + gap);
            btns[i].set(bx, by, bx + bw, by + bh);
        }
        float sw = Math.min(dp(196), arenaW - dp(48)), sh = dp(52);
        float sy = arenaTop + arenaH * 0.60f;
        startBtn.set((w - sw) / 2f, sy, (w - sw) / 2f + sw, sy + sh);
        float uw = Math.min(dp(220), arenaW - dp(48)), uh = dp(40);
        float uy = startBtn.bottom + dp(10);
        updateBtn.set((w - uw) / 2f, uy, (w - uw) / 2f + uw, uy + uh);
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

        // 摇杆输入换算成世界方向
        if (game.mode == Game.MODE_PLAY && dragging) {
            float dx = dragX - downX, dy = dragY - downY;
            float len = (float) Math.hypot(dx, dy);
            if (len > dp(7)) {
                float k = Math.min(len, dp(44)) / dp(44);
                game.moveX = dx / len; game.moveY = dy / len; game.movePower = k;
            } else {
                game.moveX = 0; game.moveY = 0; game.movePower = 0;
            }
        } else {
            game.moveX = 0; game.moveY = 0; game.movePower = 0;
        }

        game.update(dt);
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
        drawSites(c);
        drawStructures(c);
        drawZombies(c);
        drawBuilders(c);
        drawHero(c);
        drawEffects(c);
        c.restore();

        drawStick(c);
        drawHud(c, w, h);
        drawDock(c);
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

        if (game.buildMode >= 0) {
            // 可建造的格子淡淡高亮
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x1A4EA1FF);
            for (int row = 0; row < Game.GRID_ROWS; row++) {
                for (int col = 0; col < Game.GRID_COLS; col++) {
                    if (!game.cellBuildable(col, row)) continue;
                    c.drawRect(arenaLeft + col * cellPx + dp(1), arenaTop + row * cellPx + dp(1),
                            arenaLeft + (col + 1) * cellPx - dp(1), arenaTop + (row + 1) * cellPx - dp(1), p);
                }
            }
            // 建造范围
            p.setColor(0x154EA1FF);
            c.drawCircle(wx(game.base.x), wy(game.base.y), Game.BUILD_RADIUS * scale, p);
            stroke.setColor(0x664EA1FF);
            stroke.setStrokeWidth(dp(1));
            c.drawCircle(wx(game.base.x), wy(game.base.y), Game.BUILD_RADIUS * scale, stroke);
            c.drawCircle(wx(game.base.x), wy(game.base.y), 42f * scale, stroke);
        }

        // 基地
        float bx = wx(game.base.x), by = wy(game.base.y);
        float pulse = 1f + (float) Math.sin(game.base.pulse * 2.6f) * 0.05f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x1F4EA1FF);
        c.drawCircle(bx, by, 30f * scale * pulse, p);
        p.setColor(game.base.flash > 0.4f ? DANGER : ACCENT);
        c.drawCircle(bx, by, game.base.r * scale, p);
        p.setColor(0xD9FFFFFF);
        c.drawCircle(bx, by, game.base.r * scale * 0.42f, p);
        stroke.setColor(0x804EA1FF);
        stroke.setStrokeWidth(dp(1));
        c.drawCircle(bx, by, (game.base.r + 4f) * scale, stroke);

        float ratio = game.base.hp / game.base.maxHp;
        stroke.setColor(ratio > 0.5f ? OK : DANGER);
        stroke.setStrokeWidth(dp(2.5f));
        rect.set(bx - (game.base.r + 8f) * scale, by - (game.base.r + 8f) * scale,
                bx + (game.base.r + 8f) * scale, by + (game.base.r + 8f) * scale);
        c.drawArc(rect, -90f, 360f * ratio, false, stroke);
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
            float x = wx(s.x), y = wy(s.y), r = s.r * scale;
            p.setStyle(Paint.Style.FILL);
            p.setColor(s.flash > 0.4f ? TEXT2 : OK);
            rect.set(x - r, y - r, x + r, y + r);
            c.drawRoundRect(rect, dp(3), dp(3), p);
            p.setColor(0x990E1520);
            float lw = dp(2);
            c.drawRect(x - r * 0.55f, y - r * 0.72f, x - r * 0.55f + lw, y + r * 0.72f, p);
            c.drawRect(x - lw / 2f, y - r * 0.72f, x + lw / 2f, y + r * 0.72f, p);
            c.drawRect(x + r * 0.55f - lw, y - r * 0.72f, x + r * 0.55f, y + r * 0.72f, p);
            if (s.hp < s.maxHp) hpPip(c, x, y + r + dp(3), s.r * 2f, s.hp / s.maxHp);
        }
        for (Game.Wall s : game.walls) {
            float x = wx(s.x), y = wy(s.y), r = s.r * scale;
            p.setStyle(Paint.Style.FILL);
            p.setColor(s.flash > 0.4f ? TEXT2 : 0xC0A9B7C6);
            rect.set(x - r, y - r, x + r, y + r);
            c.drawRoundRect(rect, dp(4), dp(4), p);
            stroke.setColor(0x59EDF2F7);
            stroke.setStrokeWidth(dp(1));
            c.drawRoundRect(rect, dp(4), dp(4), stroke);
            if (s.hp < s.maxHp) hpPip(c, x, y + r + dp(3), s.r * 2f, s.hp / s.maxHp);
        }
        for (Game.Turret t : game.turrets) {
            float x = wx(t.x), y = wy(t.y), r = t.r * scale;
            p.setStyle(Paint.Style.FILL);
            p.setColor(t.flash > 0.4f ? TEXT2 : 0xFF2C3A4B);
            rect.set(x - r, y - r, x + r, y + r);
            c.drawRoundRect(rect, dp(5), dp(5), p);
            stroke.setColor(0x664EA1FF);
            stroke.setStrokeWidth(dp(1));
            c.drawRoundRect(rect, dp(5), dp(5), stroke);
            c.save();
            c.rotate((float) Math.toDegrees(t.aim), x, y);
            p.setColor(ACCENT);
            c.drawRect(x - r * 0.15f, y - dp(2.5f), x + r * 1.15f, y + dp(2.5f), p);
            c.restore();
            p.setColor(ACCENT);
            c.drawCircle(x, y, r * 0.42f, p);
            p.setColor(SURFACE);
            c.drawCircle(x, y, r * 0.18f, p);
            if (t.hp < t.maxHp) hpPip(c, x, y - r - dp(5), t.r * 2f, t.hp / t.maxHp);
        }
    }

    private void drawSites(Canvas c) {
        for (Game.Site s : game.sites) {
            float x = wx(s.x), y = wy(s.y), r = s.r * scale;
            p.setStyle(Paint.Style.FILL);
            p.setColor(withAlpha(SITE, 0.55f));
            rect.set(x - r, y - r, x + r, y + r);
            c.drawRoundRect(rect, dp(5), dp(5), p);
            stroke.setColor(s.flash > 0.1f ? ACCENT : 0x66FFFFFF);
            stroke.setStrokeWidth(dp(1.2f));
            c.drawRoundRect(rect, dp(5), dp(5), stroke);

            // 进度环
            stroke.setColor(ACCENT);
            stroke.setStrokeWidth(dp(3));
            rect.set(x - r * 0.62f, y - r * 0.62f, x + r * 0.62f, y + r * 0.62f);
            c.drawArc(rect, -90f, 360f * clamp01(s.progress), false, stroke);

            // 小图标：炮塔 / 农田 / 路障
            p.setColor(0xCCFFFFFF);
            if (s.kind == Game.BUILD_TURRET) {
                c.drawCircle(x, y, dp(4), p);
            } else if (s.kind == Game.BUILD_FARM) {
                rect.set(x - dp(5), y - dp(5), x + dp(5), y + dp(5));
                c.drawRect(rect, p);
            } else {
                rect.set(x - dp(6), y - dp(2), x + dp(6), y + dp(2));
                c.drawRect(rect, p);
            }
        }
    }

    private void drawBuilders(Canvas c) {
        for (Game.Builder b : game.builders) {
            float x = wx(b.x), y = wy(b.y), r = b.r * scale;
            boolean working = b.target != null
                    && Math.hypot(b.x - b.target.x, b.y - b.target.y) <= Game.CELL * 0.5f;
            float bob = working ? (float) Math.abs(Math.sin(b.phase * 2.2f)) * dp(1.6f) : 0f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x33F2A93B);
            c.drawCircle(x, y - bob, r + dp(3), p);
            p.setColor(WARN);
            c.drawCircle(x, y - bob, r, p);
            p.setColor(0xFF3A2E12);
            c.drawCircle(x, y - bob, r * 0.38f, p);
            if (working) {
                stroke.setColor(0x99F2A93B);
                stroke.setStrokeWidth(dp(1));
                c.drawCircle(x, y - bob, r + dp(6), stroke);
            }
        }
    }

    private void drawZombies(Canvas c) {
        for (Game.Zombie z : game.zombies) {
            float x = wx(z.x), y = wy(z.y), r = z.r * scale;
            int col = z.type == 1 ? WARN : DANGER;
            p.setStyle(Paint.Style.FILL);
            p.setColor(z.flash > 0.4f ? blend(col, Color.WHITE, 0.5f) : col);
            c.drawCircle(x, y, r, p);
            if (z.type == 2) {
                stroke.setColor(0xB3FFFFFF);
                stroke.setStrokeWidth(dp(2.5f));
                c.drawCircle(x, y, r - dp(1), stroke);
            }
            float ex = (float) Math.cos(z.wob) * dp(2), ey = (float) Math.sin(z.wob) * dp(2);
            p.setColor(0xE6FFFFFF);
            c.drawCircle(x - r * 0.32f + ex, y - r * 0.2f + ey, dp(1.6f), p);
            c.drawCircle(x + r * 0.32f + ex, y - r * 0.2f + ey, dp(1.6f), p);
            if (z.hp < z.maxHp) hpPip(c, x, y - r - dp(5), z.r * 2f, z.hp / z.maxHp);
        }
    }

    private void drawHero(Canvas c) {
        float bx = wx(game.base.x), by = wy(game.base.y);
        if (game.hero.dead > 0) {
            stroke.setColor(0x804EA1FF);
            stroke.setStrokeWidth(dp(1.5f));
            c.drawCircle(bx, by, (30f + (float) Math.sin(game.hero.dead * 6) * 4f) * scale, stroke);
            return;
        }
        float x = wx(game.hero.x), y = wy(game.hero.y), r = game.hero.r * scale;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x264EA1FF);
        c.drawCircle(x, y, r + dp(5), p);
        p.setColor(game.hero.flash > 0.3f ? Color.WHITE : ACCENT);
        c.drawCircle(x, y, r, p);
        c.save();
        c.rotate((float) Math.toDegrees(game.hero.aim), x, y);
        p.setColor(0xF2FFFFFF);
        c.drawRect(x + r * 0.2f, y - dp(1.5f), x + r + dp(8), y + dp(1.5f), p);
        c.restore();
        p.setColor(0xF2FFFFFF);
        c.drawCircle(x, y, dp(2.4f), p);
        if (game.hero.hp < game.hero.maxHp) {
            hpPip(c, x, y - r - dp(6), game.hero.r * 2f + 4f, game.hero.hp / game.hero.maxHp);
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

    private void drawStick(Canvas c) {
        if (!dragging || game.mode != Game.MODE_PLAY || game.hero.dead > 0) return;
        float dx = dragX - downX, dy = dragY - downY;
        float len = (float) Math.hypot(dx, dy), max = dp(44);
        if (len > max) { dx = dx / len * max; dy = dy / len * max; }
        stroke.setColor(0x8C6E7F91);
        stroke.setStrokeWidth(dp(1.5f));
        c.drawCircle(downX, downY, dp(34), stroke);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xBF4EA1FF);
        c.drawCircle(downX + dx, downY + dy, dp(15), p);
    }

    private void drawHud(Canvas c, int w, int h) {
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(16));
        p.setColor(TEXT);
        c.drawText("僵尸围城", arenaLeft + dp(2), arenaTop - dp(50), p);

        p.setTextAlign(Paint.Align.RIGHT);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        p.setTextSize(dp(13));
        p.setColor(TEXT2);
        c.drawText((int) game.scrap + " 废料", arenaLeft + arenaW, arenaTop - dp(50), p);

        // 人口 / 粮食
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(12.5f));
        p.setColor(TEXT);
        c.drawText("人口 " + game.population + "/" + Game.POP_CAP, arenaLeft + dp(2), arenaTop - dp(29), p);

        p.setTextAlign(Paint.Align.RIGHT);
        float food = game.food;
        p.setColor(food <= 1f ? DANGER : (food < game.population ? WARN : TEXT));
        c.drawText("粮食 " + (int) food, arenaLeft + arenaW, arenaTop - dp(29), p);

        // 一天进度（入夜后进度条变色）
        float dayY = arenaTop - dp(17), dayW = arenaW, dayH = dp(3);
        p.setColor(withAlpha(LINE, 0.8f));
        rect.set(arenaLeft, dayY, arenaLeft + dayW, dayY + dayH);
        c.drawRoundRect(rect, dp(2), dp(2), p);
        p.setColor(game.night ? WARN : OK);
        rect.set(arenaLeft, dayY, arenaLeft + dayW * clamp01(game.dayProgress()), dayY + dayH);
        c.drawRoundRect(rect, dp(2), dp(2), p);

        // 基地血条
        float barY = arenaTop - dp(25), barW = arenaW, barH = dp(4);
        p.setColor(LINE);
        rect.set(arenaLeft, barY, arenaLeft + barW, barY + barH);
        c.drawRoundRect(rect, dp(2), dp(2), p);
        float ratio = game.base.hp / game.base.maxHp;
        p.setColor(ratio > 0.5f ? OK : DANGER);
        rect.set(arenaLeft, barY, arenaLeft + barW * clamp01(ratio), barY + barH);
        c.drawRoundRect(rect, dp(2), dp(2), p);

        // 波次标签
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        p.setTextSize(dp(11));
        p.setColor(TEXT3);
        String label;
        if (game.mode == Game.MODE_PLAY) {
            label = "第 " + game.day + " 天 · " + (game.night ? "夜晚" : "白天")
                    + " · 僵尸 " + game.zombies.size();
        } else {
            label = "v" + updater.versionLabel() + " · 最高分 " + game.best;
        }
        c.drawText(label, arenaLeft, arenaTop + arenaH + dp(16), p);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText("击杀 " + game.kills, arenaLeft + arenaW, arenaTop + arenaH + dp(16), p);
    }

    private void drawDock(Canvas c) {
        String[] names = {"炮塔", "农田", "路障", "修基地"};
        int[] costs = {Game.COST_TURRET, Game.COST_FARM, Game.COST_WALL, Game.COST_REPAIR};
        for (int i = 0; i < btns.length; i++) {
            RectF r = btns[i];
            boolean on = game.buildMode == i;
            boolean capped = (i == Game.BUILD_TURRET && game.turrets.size() >= Game.MAX_TURRETS)
                    || (i == Game.BUILD_FARM && game.farms.size() >= Game.MAX_FARMS)
                    || (i == Game.BUILD_WALL && game.walls.size() >= Game.MAX_WALLS);
            boolean dis = game.mode != Game.MODE_PLAY
                    || game.scrap < costs[i]
                    || capped
                    || (i == Game.BUILD_REPAIR && game.base.hp >= game.base.maxHp);
            p.setStyle(Paint.Style.FILL);
            p.setColor(on ? ACCENT : SURFACE);
            c.drawRoundRect(r, dp(10), dp(10), p);
            stroke.setColor(on ? ACCENT : LINE);
            stroke.setStrokeWidth(dp(1));
            c.drawRoundRect(r, dp(10), dp(10), stroke);

            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            p.setTextSize(dp(12.5f));
            p.setColor(on ? 0xFF0E1520 : (dis ? withAlpha(TEXT, 0.35f) : TEXT));
            c.drawText(names[i], r.centerX(), r.centerY() - dp(2), p);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            p.setTextSize(dp(10.5f));
            p.setColor(on ? 0xCC0E1520 : (dis ? withAlpha(TEXT3, 0.5f) : TEXT3));
            c.drawText(String.valueOf(costs[i]), r.centerX(), r.centerY() + dp(13), p);
        }
    }

    private void drawMenu(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE611161D);
        rect.set(arenaLeft, arenaTop, arenaLeft + arenaW, arenaTop + arenaH);
        c.drawRoundRect(rect, dp(14), dp(14), p);

        float cx = arenaLeft + arenaW / 2f;
        float cy = arenaTop + arenaH * 0.26f + dp(8);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(24));
        p.setColor(TEXT);
        c.drawText("僵尸围城", cx, cy, p);

        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        p.setTextSize(dp(12.5f));
        p.setColor(TEXT2);
        String[] lines = {
                "拖动画布走位，英雄自动开火",
                "选建筑点草地格子，工人会来施工",
                "一天 3 分钟，入夜后僵尸变多",
                "农田产粮，人口吃粮并产废料"
        };
        for (int i = 0; i < lines.length; i++) {
            c.drawText(lines[i], cx, cy + dp(28 + i * 19), p);
        }

        p.setStyle(Paint.Style.FILL);
        p.setColor(ACCENT);
        c.drawRoundRect(startBtn, dp(26), dp(26), p);
        p.setColor(0xFF0E1520);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(15));
        c.drawText("开始防守", startBtn.centerX(), startBtn.centerY() + dp(5), p);

        p.setStyle(Paint.Style.FILL);
        p.setColor(SURFACE);
        c.drawRoundRect(updateBtn, dp(12), dp(12), p);
        stroke.setColor(updater.hasUpdate() ? ACCENT : LINE);
        stroke.setStrokeWidth(dp(1));
        c.drawRoundRect(updateBtn, dp(12), dp(12), stroke);
        p.setColor(updater.hasUpdate() ? ACCENT : TEXT2);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        p.setTextSize(dp(12.5f));
        c.drawText(updater.statusLabel(), updateBtn.centerX(), updateBtn.centerY() + dp(4.5f), p);
    }

    private void drawOver(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xEA11161D);
        rect.set(arenaLeft, arenaTop, arenaLeft + arenaW, arenaTop + arenaH);
        c.drawRoundRect(rect, dp(14), dp(14), p);

        float cx = arenaLeft + arenaW / 2f;
        float cy = arenaTop + arenaH * 0.24f + dp(8);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(22));
        p.setColor(DANGER);
        c.drawText(game.overTitle, cx, cy, p);

        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        p.setTextSize(dp(13));
        p.setColor(TEXT2);
        c.drawText("坚持到第 " + game.day + " 天", cx, cy + dp(28), p);
        c.drawText("击杀 " + game.kills + " · 人口 " + game.population, cx, cy + dp(50), p);
        p.setColor(TEXT3);
        p.setTextSize(dp(12));
        c.drawText("得分 " + (int) game.score + " · 最高分 " + game.best, cx, cy + dp(72), p);

        p.setStyle(Paint.Style.FILL);
        p.setColor(ACCENT);
        c.drawRoundRect(startBtn, dp(26), dp(26), p);
        p.setColor(0xFF0E1520);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(15));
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

    // ---- 触控 ----
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                pointerId = e.getPointerId(0);
                downX = dragX = x; downY = dragY = y;
                dragging = true;
                if (game.mode != Game.MODE_PLAY) {
                    if (game.mode == Game.MODE_MENU && updateBtn.contains(x, y)) {
                        updater.tap();
                        return true;
                    }
                    if (startBtn.contains(x, y)) game.start();
                    return true;
                }
                for (int i = 0; i < btns.length; i++) {
                    if (btns[i].contains(x, y)) {
                        game.build(i);
                        return true;
                    }
                }
                if (game.buildMode >= 0) {
                    float[] w = new float[2];
                    if (toWorld(x, y, w)) game.place(w[0], w[1]);
                    dragging = false;
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (e.getPointerId(0) != pointerId) return true;
                dragX = x; dragY = y;
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                dragging = false;
                pointerId = -1;
                return true;
            }
        }
        return true;
    }
}
