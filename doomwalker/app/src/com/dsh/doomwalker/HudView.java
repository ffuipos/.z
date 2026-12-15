package com.dsh.doomwalker;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * 透明 HUD 覆盖层：仪表、按钮、开始/结束面板。3D 场景由下面的 GLSurfaceView 绘制。
 */
public class HudView extends View {

    private static final String PREFS = "doom_walker";
    private static final String KEY_BEST = "best_distance";

    private static final int C_TEXT = 0xFFFFF2DD;
    private static final int C_DIM = 0xFFD4BFA0;
    private static final int C_FAINT = 0xFF9C8A72;
    private static final int C_AMBER = 0xFFFFB45C;
    private static final int C_RED = 0xFFFF6B5B;
    private static final int C_GREEN = 0xFF9CE287;
    private static final int C_PANEL = 0xCC16110E;
    private static final int C_BORDER = 0x66FFC07A;

    private final GameEngine engine;
    private final SharedPreferences prefs;
    private float density;
    private float w, h;
    private int lastState = -1;
    private String versionName = "0.7.0";

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface condensed = Typeface.create("sans-serif-condensed", Typeface.BOLD);

    private float steerR, steerY, leftX, rightX;
    private float gasR, gasX, gasY;
    private float brakeR, brakeX, brakeY;
    private float modeR, modeX, modeY;
    private float joyBaseX, joyBaseY, joyR, joyKnobX, joyKnobY;
    private float attackR, attackX, attackY;
    private float viewR, viewX, viewY;
    private float eatR, eatX, eatY;
    private float drinkR, drinkX, drinkY;
    private boolean lastOnFoot;

    private final RectF menuPanel = new RectF();
    private final RectF overPanel = new RectF();
    private final RectF startBtn = new RectF();
    private final RectF retryBtn = new RectF();
    private final RectF menuBtn = new RectF();
    private final RectF tmp = new RectF();

    private int leftPointer = -1, rightPointer = -1, gasPointer = -1, brakePointer = -1;
    private int joyPointerId = -1;
    private int cameraPointerId = -1;
    private float lastCamScreenX;

    public HudView(Context context, GameEngine engine) {
        super(context);
        this.engine = engine;
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        density = getResources().getDisplayMetrics().density;
        try {
            versionName = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
            if (versionName == null) versionName = "0.7.0";
        } catch (Exception ignored) {
            versionName = "0.7.0";
        }
        setFocusable(true);
        setClickable(true);
        setBackgroundColor(Color.TRANSPARENT);
        lastState = engine.state;
        lastOnFoot = engine.onFoot;
    }

    private float dp(float v) { return v * density; }

    private void ensureLayout() {
        int vw = getWidth(), vh = getHeight();
        if (vw <= 0 || vh <= 0) return;
        if ((float) vw == w && (float) vh == h) return;
        w = vw; h = vh;

        steerR = dp(35f);
        steerY = h - dp(64f);
        leftX = dp(56f);
        rightX = dp(136f);
        gasR = dp(42f);
        gasX = w - dp(70f);
        gasY = h - dp(68f);
        brakeR = dp(29f);
        brakeX = w - dp(152f);
        brakeY = h - dp(63f);
        modeR = dp(27f);
        modeX = w - dp(70f);
        modeY = h - dp(164f);
        joyR = dp(46f);
        joyBaseX = dp(104f);
        joyBaseY = h - dp(74f);
        joyKnobX = joyBaseX;
        joyKnobY = joyBaseY;
        attackR = dp(40f);
        attackX = w - dp(70f);
        attackY = h - dp(68f);
        viewR = dp(24f);
        viewX = w - dp(70f);
        viewY = h - dp(112f);
        eatR = dp(22f);
        eatX = w - dp(190f);
        eatY = h - dp(88f);
        drinkR = dp(22f);
        drinkX = w - dp(136f);
        drinkY = h - dp(88f);

        float mw = Math.min(dp(520f), w - dp(32f));
        float mh = Math.min(dp(300f), h - dp(24f));
        menuPanel.set((w - mw) / 2f, (h - mh) / 2f, (w + mw) / 2f, (h + mh) / 2f);
        float bw = Math.min(dp(246f), mw - dp(60f));
        startBtn.set(w / 2f - bw / 2f, menuPanel.bottom - dp(82f),
                w / 2f + bw / 2f, menuPanel.bottom - dp(34f));

        float oh = Math.min(dp(300f), h - dp(24f));
        overPanel.set((w - mw) / 2f, (h - oh) / 2f, (w + mw) / 2f, (h + oh) / 2f);
        float bw2 = Math.min(dp(190f), (mw - dp(64f)) / 2f);
        float by = overPanel.bottom - dp(82f);
        retryBtn.set(w / 2f - bw2 - dp(6f), by, w / 2f - dp(6f), by + dp(44f));
        menuBtn.set(w / 2f + dp(6f), by, w / 2f + dp(6f) + bw2, by + dp(44f));
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        ensureLayout();
        if (w <= 0f || h <= 0f) return;

        int state = engine.state;
        if (state != lastState) {
            if (state == GameEngine.STATE_OVER) {
                prefs.edit().putInt(KEY_BEST, engine.bestDistance).apply();
            }
            // 进入 PLAY 时不要清掉玩家刚按下的控制键（此时开始按钮的手指已抬起）
            if (state != GameEngine.STATE_PLAY) clearInputs();
            lastState = state;
        }
        if (state == GameEngine.STATE_PLAY) {
            if (engine.onFoot != lastOnFoot) {
                clearInputs();
                lastOnFoot = engine.onFoot;
            }
        } else {
            lastOnFoot = engine.onFoot;
        }

        if (state == GameEngine.STATE_MENU) {
            drawMenu(c);
        } else if (state == GameEngine.STATE_PLAY) {
            drawGameHud(c);
        } else {
            drawOver(c);
        }
        postInvalidateOnAnimation();
    }

    // ---------------------------------------------------------------
    // 菜单 / HUD / 结算
    // ---------------------------------------------------------------
    private void drawMenu(Canvas c) {
        c.drawColor(Color.argb(168, 7, 5, 4));
        drawPanel(c, menuPanel, 18f, 0xE615110E, C_BORDER);
        float cx = w / 2f;
        float top = menuPanel.top;
        drawTitleCentered(c, "末日行者", cx, top + dp(68f), 40f, C_AMBER);
        drawText(c, "废土驾驶 · 无尽公路", cx, top + dp(98f), 14f, C_DIM, Paint.Align.CENTER, false);
        drawText(c, "按住「油门」出发，左右转向；撞残骸掉耐久，冲出公路会伤车。",
                cx, top + dp(134f), 10.5f, C_DIM, Paint.Align.CENTER, false);
        drawText(c, "停车按「下车」，步行搜刮路边物资箱；油桶/维修箱能救命，丧尸会咬人。",
                cx, top + dp(156f), 10.5f, C_DIM, Paint.Align.CENTER, false);
        drawText(c, "最佳里程  " + Math.max(engine.bestDistance, (int) engine.distance) + " m",
                cx, top + dp(190f), 13f, C_AMBER, Paint.Align.CENTER, true);
        drawRectButton(c, startBtn, "开始驾驶", true);
        drawText(c, "v" + versionName, menuPanel.right - dp(16f), menuPanel.top + dp(22f), 10f,
                C_FAINT, Paint.Align.RIGHT, false);
    }

    private void drawGameHud(Canvas c) {
        float flash = engine.hitFlash;
        if (flash > 0f) {
            int a = (int) Math.min(80f, flash * 150f);
            c.drawColor(Color.argb(a, 255, 40, 30));
        }

        float left = dp(12f), top = dp(10f), ph = dp(122f);
        float leftW = Math.min(dp(320f), Math.max(dp(190f), w * 0.38f));
        tmp.set(left, top, left + leftW, top + ph);
        drawPanel(c, tmp, 13f, C_PANEL, C_BORDER);
        drawText(c, "末日公路 · " + phaseLabel(), left + dp(12f), top + dp(17f), 10f, C_DIM, Paint.Align.LEFT, false);
        if (engine.onFoot) {
            drawTitle(c, "徒步搜索", left + dp(12f), top + dp(45f), 21f, C_AMBER);
            float cdx = engine.footX - engine.carX;
            int carDist = (int) Math.sqrt(cdx * cdx + engine.footZ * engine.footZ);
            drawText(c, "离车 " + carDist + " m",
                    left + dp(12f), top + dp(64f), 9f, C_DIM, Paint.Align.LEFT, false);
        } else {
            String speedStr = String.valueOf((int) (engine.speed * 3.6f));
            drawTitle(c, speedStr, left + dp(12f), top + dp(48f), 34f, C_TEXT);
            float sw = textWidth(speedStr, 34f, true);
            drawText(c, "km/h", left + dp(12f) + sw + dp(4f), top + dp(47f), 10f,
                    C_DIM, Paint.Align.LEFT, false);
            drawText(c, "击杀 " + engine.kills,
                    left + dp(12f), top + dp(64f), 9.5f, C_DIM, Paint.Align.LEFT, false);
        }

        float rightW = Math.min(dp(265f), Math.max(dp(175f), w * 0.34f));
        float rx = w - dp(12f) - rightW;
        tmp.set(rx, top, w - dp(12f), top + ph);
        drawPanel(c, tmp, 13f, C_PANEL, C_BORDER);
        drawBar(c, rx + dp(12f), top + dp(24f), rightW - dp(24f), dp(9f),
                engine.fuel / GameEngine.FUEL_MAX, 0xFFFFC857);
        drawText(c, "燃油", rx + dp(12f), top + dp(18f), 10f, C_DIM, Paint.Align.LEFT, false);
        drawText(c, (int) engine.fuel + "%", rx + rightW - dp(12f), top + dp(18f), 10f,
                C_AMBER, Paint.Align.RIGHT, false);
        if (engine.onFoot) {
            drawBar(c, rx + dp(12f), top + dp(51f), rightW - dp(24f), dp(9f),
                    engine.playerHealth / GameEngine.PLAYER_HEALTH_MAX, 0xFFFF8A6B);
            drawText(c, "生命", rx + dp(12f), top + dp(45f), 10f, C_DIM, Paint.Align.LEFT, false);
            drawText(c, (int) Math.max(0f, engine.playerHealth) + "%", rx + rightW - dp(12f), top + dp(45f), 10f,
                    C_RED, Paint.Align.RIGHT, false);
        } else {
            drawBar(c, rx + dp(12f), top + dp(51f), rightW - dp(24f), dp(9f),
                    engine.health / GameEngine.HEALTH_MAX, 0xFF9CE287);
            drawText(c, "车体耐久", rx + dp(12f), top + dp(45f), 10f, C_DIM, Paint.Align.LEFT, false);
            drawText(c, (int) Math.max(0f, engine.health) + "%", rx + rightW - dp(12f), top + dp(45f), 10f,
                    C_GREEN, Paint.Align.RIGHT, false);
        }
        // 饥饿/口渴（生存）条：满值 100，低于 30 时条和数字变红提示
        drawBar(c, rx + dp(12f), top + dp(78f), rightW - dp(24f), dp(9f),
                engine.hunger / GameEngine.HUNGER_MAX,
                engine.hunger > 30f ? 0xFFE8B45C : 0xFFFF6B5B);
        drawText(c, "饱食", rx + dp(12f), top + dp(72f), 10f, C_DIM, Paint.Align.LEFT, false);
        drawText(c, (int) Math.max(0f, engine.hunger) + "%",
                rx + rightW - dp(12f), top + dp(72f), 10f,
                engine.hunger > 30f ? C_AMBER : C_RED, Paint.Align.RIGHT, false);
        drawBar(c, rx + dp(12f), top + dp(105f), rightW - dp(24f), dp(9f),
                engine.thirst / GameEngine.THIRST_MAX,
                engine.thirst > 30f ? 0xFF7CC8F0 : 0xFFFF6B5B);
        drawText(c, "口渴", rx + dp(12f), top + dp(99f), 10f, C_DIM, Paint.Align.LEFT, false);
        drawText(c, (int) Math.max(0f, engine.thirst) + "%",
                rx + rightW - dp(12f), top + dp(99f), 10f,
                engine.thirst > 30f ? C_AMBER : C_RED, Paint.Align.RIGHT, false);

        if (engine.messageT > 0f && engine.message != null && !engine.message.isEmpty()) {
            drawPill(c, engine.message, w / 2f, top + ph + dp(24f), 0xD9140F0C, C_BORDER, C_TEXT);
        }
        if (engine.hunger <= 20f || engine.thirst <= 20f) {
            drawPill(c, "又饿又渴！快下车找食物和水", w / 2f, top + ph + dp(54f),
                    0xD93A1612, 0xCCFF6B5B, 0xFFFFD7D1);
        } else if (engine.offRoad) {
            drawPill(c, "已冲出公路！正在减速并损伤底盘", w / 2f, top + ph + dp(54f),
                    0xD93A1612, 0xCCFF6B5B, 0xFFFFD7D1);
        }
        if (engine.onFoot) {
            drawCarCompass(c);
            drawText(c, "拖动轮盘移动 · 手指滑动转视角 · 靠近物资自动拾取 · 攻击键打丧尸",
                    w / 2f, h - dp(122f), 9.0f, C_FAINT, Paint.Align.CENTER, false);
        } else if (engine.runTime < 8f) {
            drawText(c, "油门前进 · 左右转向可掉头 · 路边物资箱可下车搜",
                    w / 2f, h - dp(122f), 9.0f, C_FAINT, Paint.Align.CENTER, false);
        }

        boolean foot = engine.onFoot;
        if (foot) {
            // 步行：虚拟轮盘控制 360° 移动
            drawJoystick(c);
            drawAttackButton(c);
            drawEatDrinkButtons(c);
        } else {
            drawSteerButton(c, leftX, steerY, steerR, -1, leftPointer >= 0, "左转");
            drawSteerButton(c, rightX, steerY, steerR, 1, rightPointer >= 0, "右转");
            drawPedal(c, brakeX, brakeY, brakeR, "刹车", false, brakePointer >= 0);
            drawPedal(c, gasX, gasY, gasR, "油门", true, gasPointer >= 0);
        }
        // 下车/上车
        drawModeButton(c, foot, engine.nearCar);
        // 视角切换
        drawViewButton(c);
    }

    private String phaseLabel() {
        float t = engine.timeOfDay;
        if (t < 0.05f) return "日出";
        else if (t < 0.30f) return "白天";
        else if (t < 0.45f) return "下午";
        else if (t < 0.55f) return "日落";
        else if (t < 0.80f) return "夜晚";
        else if (t < 0.95f) return "深夜";
        else return "黎明";
    }

    private void drawOver(Canvas c) {
        c.drawColor(Color.argb(178, 7, 5, 4));
        drawPanel(c, overPanel, 18f, 0xEC15110E, 0x99FF7A68);
        float cx = w / 2f, top = overPanel.top;
        drawTitleCentered(c, "旅程结束", cx, top + dp(60f), 32f, C_AMBER);
        drawText(c, engine.overReason == null ? "" : engine.overReason,
                cx, top + dp(92f), 13f, 0xFFFFB8A8, Paint.Align.CENTER, false);
        drawText(c, "击杀丧尸  " + engine.kills + " 只", cx, top + dp(136f), 16f,
                C_DIM, Paint.Align.CENTER, false);
        drawText(c, "最佳里程  " + engine.bestDistance + " m", cx, top + dp(166f), 14f,
                C_AMBER, Paint.Align.CENTER, true);
        drawRectButton(c, retryBtn, "再试一次", true);
        drawRectButton(c, menuBtn, "返回标题", false);
    }

    // ---------------------------------------------------------------
    // 控件
    // ---------------------------------------------------------------
    private void drawSteerButton(Canvas c, float cx, float cy, float r, int dir, boolean pressed, String label) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(pressed ? 0xCC6B3E22 : 0xAA1B1512);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.6f));
        p.setColor(pressed ? 0xFFFFC06B : 0x88FFBA75);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(C_TEXT);
        float s = dp(12f);
        path.reset();
        if (dir < 0) {
            path.moveTo(cx + s * 0.65f, cy - s);
            path.lineTo(cx - s * 0.75f, cy);
            path.lineTo(cx + s * 0.65f, cy + s);
        } else {
            path.moveTo(cx - s * 0.65f, cy - s);
            path.lineTo(cx + s * 0.75f, cy);
            path.lineTo(cx - s * 0.65f, cy + s);
        }
        path.close();
        c.drawPath(path, p);
        drawText(c, label, cx, cy + r + dp(17f), 9f,
                pressed ? C_AMBER : C_DIM, Paint.Align.CENTER, false);
    }

    private void drawPedal(Canvas c, float cx, float cy, float r, String label, boolean gas, boolean pressed) {
        p.setStyle(Paint.Style.FILL);
        if (pressed) p.setColor(gas ? 0xCCB96A23 : 0xCC8B2D25);
        else p.setColor(gas ? 0xB02A1C11 : 0xA61C1211);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2f));
        p.setColor(gas ? 0xFFFFC16B : 0xFFF27968);
        c.drawCircle(cx, cy, r, p);
        drawText(c, label, cx, cy + (gas ? dp(6f) : dp(5f)), gas ? 16f : 12f,
                pressed ? 0xFF20140C : C_TEXT, Paint.Align.CENTER, true);
    }

    /** 步行时屏幕下方的小罗盘箭头，指向停着的车（上=车在前方，下=车在身后）。 */
    private void drawCarCompass(Canvas c) {
        float dx = engine.carX - engine.footX;
        float dz = -engine.footZ; // 车的 z=0，角色 z=footZ；+z 是屏幕下方
        float angle = (float) Math.toDegrees(Math.atan2(dx, -dz));
        float cx = w / 2f;
        float cy = h - dp(172f);
        float r = dp(21f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xAA130F0D);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.5f));
        p.setColor(0xCCFFC16B);
        c.drawCircle(cx, cy, r, p);
        c.save();
        c.rotate(angle, cx, cy);
        p.setStyle(Paint.Style.FILL);
        p.setColor(C_AMBER);
        path.reset();
        path.moveTo(cx, cy - dp(12f));
        path.lineTo(cx + dp(8.5f), cy + dp(9f));
        path.lineTo(cx, cy + dp(4f));
        path.lineTo(cx - dp(8.5f), cy + dp(9f));
        path.close();
        c.drawPath(path, p);
        c.restore();
        drawText(c, "车", cx, cy + r + dp(13f), 9f, C_AMBER, Paint.Align.CENTER, true);
    }

    /** 步行虚拟轮盘：外圈 + 随手指移动的内圈，方向即角色移动方向。 */
    private void drawJoystick(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xAA1B1512);
        c.drawCircle(joyBaseX, joyBaseY, joyR, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.6f));
        p.setColor(0x88FFBA75);
        c.drawCircle(joyBaseX, joyBaseY, joyR, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(joyPointerId >= 0 ? 0xCCB96A23 : 0x996B3E22);
        c.drawCircle(joyKnobX, joyKnobY, dp(21f), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.4f));
        p.setColor(joyPointerId >= 0 ? 0xFFFFC16B : 0x88FFBA75);
        c.drawCircle(joyKnobX, joyKnobY, dp(21f), p);
        drawText(c, "移动", joyBaseX, joyBaseY + joyR + dp(17f), 9f, C_DIM, Paint.Align.CENTER, false);
    }

    /** 步行攻击按钮：点一下挥击一次，冷却时变暗。 */
    private void drawAttackButton(Canvas c) {
        boolean ready = engine.attackCooldown <= 0f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(ready ? 0xCC5A3A28 : 0x992A1C14);
        c.drawCircle(attackX, attackY, attackR, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2f));
        p.setColor(ready ? 0xFFFF8A6B : 0x55B0655A);
        c.drawCircle(attackX, attackY, attackR, p);
        drawText(c, "攻击", attackX, attackY + dp(6f), 16f,
                ready ? C_TEXT : 0x99B0655A, Paint.Align.CENTER, true);
    }

    /** 吃/喝按钮（仅步行时显示），按钮上直接显示背包里的食物/水数量。 */
    private void drawEatDrinkButtons(Canvas c) {
        // 吃（罐头）
        p.setStyle(Paint.Style.FILL);
        p.setColor(engine.foodStock > 0 && engine.hunger < GameEngine.HUNGER_MAX ? 0xCC6B4A2B : 0x991B1512);
        c.drawCircle(eatX, eatY, eatR, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.6f));
        p.setColor(engine.foodStock > 0 ? 0xFFFFD28A : 0x557F7466);
        c.drawCircle(eatX, eatY, eatR, p);
        drawText(c, "吃", eatX, eatY + dp(3f), 11f,
                engine.foodStock > 0 ? C_TEXT : 0x997F7466, Paint.Align.CENTER, true);
        drawText(c, "x" + engine.foodStock, eatX, eatY + eatR + dp(13f), 9f,
                engine.foodStock > 0 ? C_AMBER : 0x667F7466, Paint.Align.CENTER, false);
        // 喝（水瓶）
        p.setStyle(Paint.Style.FILL);
        p.setColor(engine.waterStock > 0 && engine.thirst < GameEngine.THIRST_MAX ? 0xCC2A4A5D : 0x991B1512);
        c.drawCircle(drinkX, drinkY, drinkR, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.6f));
        p.setColor(engine.waterStock > 0 ? 0xFF7CC8F0 : 0x557F7466);
        c.drawCircle(drinkX, drinkY, drinkR, p);
        drawText(c, "喝", drinkX, drinkY + dp(3f), 11f,
                engine.waterStock > 0 ? C_TEXT : 0x997F7466, Paint.Align.CENTER, true);
        drawText(c, "x" + engine.waterStock, drinkX, drinkY + eatR + dp(13f), 9f,
                engine.waterStock > 0 ? C_AMBER : 0x667F7466, Paint.Align.CENTER, false);
    }

    private void drawModeButton(Canvas c, boolean foot, boolean nearCar) {
        float cx = modeX, cy = modeY, r = modeR;
        boolean enabled = !foot || nearCar;
        p.setStyle(Paint.Style.FILL);
        p.setColor(!enabled ? 0x99130F0D : (foot ? 0xCC2A5D42 : 0xCC6B3E22));
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.8f));
        p.setColor(!enabled ? 0x557F7466 : (foot ? 0xCC9CE287 : 0xFFFFC16B));
        c.drawCircle(cx, cy, r, p);
        drawText(c, foot ? "上车" : "下车", cx, cy + dp(4.5f), 12f,
                enabled ? C_TEXT : 0x997F7466, Paint.Align.CENTER, true);
    }

    private void drawViewButton(Canvas c) {
        float cx = viewX, cy = viewY, r = viewR;
        boolean fp = engine.firstPerson;
        p.setStyle(Paint.Style.FILL);
        p.setColor(fp ? 0xCC2A5D42 : 0x991B1512);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.6f));
        p.setColor(fp ? 0xCC9CE287 : 0x88FFBA75);
        c.drawCircle(cx, cy, r, p);
        drawText(c, fp ? "1P" : "3P", cx, cy + dp(4f), 11f, C_TEXT, Paint.Align.CENTER, true);
    }

    private void drawRectButton(Canvas c, RectF r, String label, boolean primary) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(primary ? 0xCCB56324 : 0x99171210);
        c.drawRoundRect(r, dp(11f), dp(11f), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.4f));
        p.setColor(primary ? 0xFFFFD28A : 0x88D8B38C);
        c.drawRoundRect(r, dp(11f), dp(11f), p);
        drawText(c, label, r.centerX(), r.centerY() + dp(5f), 14f,
                primary ? 0xFF23140A : C_TEXT, Paint.Align.CENTER, true);
    }

    private void drawBar(Canvas c, float x, float y, float width, float height, float ratio, int color) {
        if (ratio < 0f) ratio = 0f;
        if (ratio > 1f) ratio = 1f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x99100C0A);
        c.drawRoundRect(x, y, x + width, y + height, height / 2f, height / 2f, p);
        if (ratio > 0.004f) {
            p.setColor(color);
            c.drawRoundRect(x, y, x + Math.max(height, width * ratio), y + height,
                    height / 2f, height / 2f, p);
        }
    }

    private void drawPill(Canvas c, String text, float cx, float cy, int bg, int border, int color) {
        tp.setStyle(Paint.Style.FILL);
        tp.setTextSize(dp(11.5f));
        tp.setTypeface(bold);
        float tw = tp.measureText(text);
        float pw = Math.min(w - dp(20f), tw + dp(28f));
        float ph = dp(27f);
        tmp.set(cx - pw / 2f, cy - ph / 2f, cx + pw / 2f, cy + ph / 2f);
        drawPanel(c, tmp, 14f, bg, border);
        drawText(c, text, cx, cy + dp(4f), 11.5f, color, Paint.Align.CENTER, true);
    }

    private void drawPanel(Canvas c, RectF r, float radius, int fill, int border) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        c.drawRoundRect(r, dp(radius), dp(radius), p);
        if (border != 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1f));
            p.setColor(border);
            c.drawRoundRect(r, dp(radius), dp(radius), p);
        }
    }

    private void drawTitle(Canvas c, String text, float x, float y, float size, int color) {
        drawTitleAligned(c, text, x, y, size, color, Paint.Align.LEFT);
    }

    private void drawTitleCentered(Canvas c, String text, float x, float y, float size, int color) {
        drawTitleAligned(c, text, x, y, size, color, Paint.Align.CENTER);
    }

    private void drawTitleAligned(Canvas c, String text, float x, float y, float size, int color,
                                  Paint.Align align) {
        tp.setStyle(Paint.Style.FILL);
        tp.setTypeface(condensed);
        tp.setTextAlign(align);
        tp.setTextSize(dp(size));
        tp.setColor(0xAA000000);
        c.drawText(text, x + dp(1.6f), y + dp(2f), tp);
        tp.setColor(color);
        c.drawText(text, x, y, tp);
    }

    private void drawText(Canvas c, String text, float x, float y, float size, int color,
                          Paint.Align align, boolean boldFont) {
        tp.setStyle(Paint.Style.FILL);
        tp.setTextSize(dp(size));
        tp.setColor(color);
        tp.setTextAlign(align);
        tp.setTypeface(boldFont ? bold : regular);
        c.drawText(text, x, y, tp);
    }

    private float textWidth(String text, float size, boolean boldFont) {
        tp.setStyle(Paint.Style.FILL);
        tp.setTextSize(dp(size));
        tp.setTypeface(boldFont ? bold : regular);
        return tp.measureText(text);
    }

    // ---------------------------------------------------------------
    // 触摸
    // ---------------------------------------------------------------
    /** 暂停/失去窗口时调用，避免恢复后油门或方向被卡在按下状态。 */
    public void releaseAllInputs() {
        clearInputs();
        postInvalidateOnAnimation();
    }

    private void clearInputs() {
        engine.inputLeft = false;
        engine.inputRight = false;
        engine.inputGas = false;
        engine.inputBrake = false;
        engine.walkAxisX = engine.walkAxisY = 0f;
        leftPointer = rightPointer = gasPointer = brakePointer = -1;
        joyPointerId = -1;
        cameraPointerId = -1;
        joyKnobX = joyBaseX;
        joyKnobY = joyBaseY;
    }

    private void updateJoystick(float x, float y) {
        float dx = x - joyBaseX;
        float dy = y - joyBaseY;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        float max = joyR;
        if (len > max && len > 0.001f) {
            dx = dx / len * max;
            dy = dy / len * max;
            len = max;
        }
        joyKnobX = joyBaseX + dx;
        joyKnobY = joyBaseY + dy;
        if (max > 0.001f) {
            engine.walkAxisX = dx / max;
            engine.walkAxisY = -dy / max; // 屏幕上移 = 前进
        } else {
            engine.walkAxisX = engine.walkAxisY = 0f;
        }
    }

    private boolean hit(float x, float y, float cx, float cy, float r) {
        float dx = x - cx, dy = y - cy;
        float rr = r + dp(5f);
        return dx * dx + dy * dy <= rr * rr;
    }

    private boolean pressButton(int id, float x, float y) {
        if (gasPointer < 0 && hit(x, y, gasX, gasY, gasR)) {
            gasPointer = id;
            engine.inputGas = true;
            return true;
        }
        if (brakePointer < 0 && hit(x, y, brakeX, brakeY, brakeR)) {
            brakePointer = id;
            engine.inputBrake = true;
            return true;
        }
        if (leftPointer < 0 && hit(x, y, leftX, steerY, steerR)) {
            leftPointer = id;
            engine.inputLeft = true;
            return true;
        }
        if (rightPointer < 0 && hit(x, y, rightX, steerY, steerR)) {
            rightPointer = id;
            engine.inputRight = true;
            return true;
        }
        return false;
    }

    private void releaseButton(int id) {
        if (id == leftPointer) { leftPointer = -1; engine.inputLeft = false; }
        if (id == rightPointer) { rightPointer = -1; engine.inputRight = false; }
        if (id == gasPointer) { gasPointer = -1; engine.inputGas = false; }
        if (id == brakePointer) { brakePointer = -1; engine.inputBrake = false; }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        ensureLayout();
        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        float x = e.getX(idx), y = e.getY(idx);
        int state = engine.state;
        if (state == GameEngine.STATE_MENU) {
            if (action == MotionEvent.ACTION_DOWN && startBtn.contains(x, y)) {
                engine.requestStart();
            }
            return true;
        }
        if (state == GameEngine.STATE_OVER) {
            if (action == MotionEvent.ACTION_DOWN) {
                if (retryBtn.contains(x, y)) {
                    engine.requestStart();
                } else if (menuBtn.contains(x, y)) {
                    engine.requestMenu();
                }
            }
            return true;
        }
        // STATE_PLAY
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (hit(x, y, modeX, modeY, modeR)) {
                engine.requestToggleVehicle();
                return true;
            }
            if (hit(x, y, viewX, viewY, viewR)) {
                engine.requestToggleView();
                return true;
            }
            if (engine.onFoot && hit(x, y, attackX, attackY, attackR)) {
                engine.requestAttack();
                return true;
            }
            if (engine.onFoot && hit(x, y, eatX, eatY, eatR)) {
                engine.requestEat();
                return true;
            }
            if (engine.onFoot && hit(x, y, drinkX, drinkY, drinkR)) {
                engine.requestDrink();
                return true;
            }
            if (engine.onFoot && joyPointerId < 0 && hit(x, y, joyBaseX, joyBaseY, joyR * 1.4f)) {
                joyPointerId = e.getPointerId(idx);
                updateJoystick(x, y);
                return true;
            }
            if (engine.onFoot && cameraPointerId < 0) {
                cameraPointerId = e.getPointerId(idx);
                lastCamScreenX = x;
                return true;
            }
            pressButton(e.getPointerId(idx), x, y);
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (engine.onFoot && joyPointerId >= 0) {
                int pi = e.findPointerIndex(joyPointerId);
                if (pi >= 0) updateJoystick(e.getX(pi), e.getY(pi));
            }
            if (engine.onFoot && cameraPointerId >= 0) {
                int pi = e.findPointerIndex(cameraPointerId);
                if (pi >= 0) {
                    float curX = e.getX(pi);
                    float dx = curX - lastCamScreenX;
                    lastCamScreenX = curX;
                    engine.camYaw -= dx / density * 0.35f; // 手指右滑，镜头右转
                    if (engine.camYaw > 180f) engine.camYaw -= 360f;
                    if (engine.camYaw <= -180f) engine.camYaw += 360f;
                }
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            int pid = e.getPointerId(idx);
            if (pid == joyPointerId) {
                joyPointerId = -1;
                engine.walkAxisX = engine.walkAxisY = 0f;
                joyKnobX = joyBaseX;
                joyKnobY = joyBaseY;
                return true;
            }
            if (pid == cameraPointerId) {
                cameraPointerId = -1;
                return true;
            }
            releaseButton(pid);
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            clearInputs();
            return true;
        }
        return true;
    }

    public boolean handleBack() {
        if (engine.state == GameEngine.STATE_OVER) {
            engine.requestMenu();
            return true;
        }
        return false;
    }
}
