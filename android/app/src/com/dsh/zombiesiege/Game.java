package com.dsh.zombiesiege;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * 纯逻辑层：不引用任何 Android API，方便在 JVM 上直接跑模拟测试。
 * 横版世界 17 x 11 个格子（850 x 550），渲染时等比缩放到屏幕。
 */
public class Game {

    // 地图：横版 17 x 11 个正方形格子，每格 50 单位；基地在正中间的格子里
    public static final float CELL = 50f;
    public static final int GRID_COLS = 17;
    public static final int GRID_ROWS = 11;
    public static final float W = CELL * GRID_COLS;
    public static final float H = CELL * GRID_ROWS;

    public static final int MODE_MENU = 0;
    public static final int MODE_PLAY = 1;
    public static final int MODE_OVER = 2;

    // ---- 数值 ----
    // 战士（近战，血厚）与弓箭手（远程，血薄）会自动寻路迎敌
    public static final int UNIT_WARRIOR = 0;
    public static final int UNIT_ARCHER = 1;

    private static final float WARRIOR_R = 9f;
    private static final float WARRIOR_SPEED = 80f;
    private static final float WARRIOR_HP = 140f;
    private static final float WARRIOR_DMG = 16f;
    private static final float WARRIOR_RATE = 0.75f;
    private static final float WARRIOR_RANGE = 34f;

    private static final float ARCHER_R = 8f;
    private static final float ARCHER_SPEED = 74f;
    private static final float ARCHER_HP = 72f;
    private static final float ARCHER_DMG = 10f;
    private static final float ARCHER_RATE = 0.65f;
    private static final float ARCHER_RANGE = 190f;

    public static final int MAX_DEFENDERS = 12;
    private static final float REPATH_INTERVAL = 0.45f;

    // 基地周围 12 个待命点（格子偏移，相对于基地所在格）
    private static final int[][] UNIT_POSTS = {
            {0, -2}, {2, 0}, {0, 2}, {-2, 0},
            {1, -2}, {2, -1}, {1, 2}, {2, 1},
            {-1, 2}, {-2, 1}, {-1, -2}, {-2, -1}
    };

    private static final float BASE_R = 24f;
    private static final float BASE_HP = 200f;
    public static final float BUILD_RADIUS = 220f;
    private static final float STRUCT_R = 23f;

    public static final int COST_TURRET = 18;
    public static final int COST_FARM = 16;
    public static final int COST_WALL = 10;
    public static final int COST_REPAIR = 24;

    public static final int MAX_WALLS = 6;
    public static final int MAX_TURRETS = 8;
    public static final int MAX_FARMS = 4;

    public static final int BUILD_TURRET = 0;
    public static final int BUILD_FARM = 1;
    public static final int BUILD_WALL = 2;
    public static final int BUILD_REPAIR = 3;

    // 格子里的内容
    public static final int CELL_EMPTY = -1;
    public static final int CELL_BASE = 0;
    public static final int CELL_WALL = 1;
    public static final int CELL_TURRET = 2;
    public static final int CELL_FARM = 3;
    public static final int CELL_SITE = 4;

    // 一天 3 分钟：白天僵尸零星来袭，最后一段时间入夜，攻势加强
    public static final float DAY_LENGTH = 180f;
    public static final float NIGHT_START = 0.68f;   // 一天的 68% 后入夜

    private static final float DAY_HEAL = 30f;       // 每天结算修复基地
    private static final float SCRAP_RATE = 1.0f;    // 每秒基础废料

    // 建筑工人：会把材料搬到位并施工，建筑需要时间才能建成
    public static final int START_BUILDERS = 2;
    public static final int MAX_BUILDERS = 4;
    public static final float BUILDER_SPEED = 92f;
    public static final float WORK_WALL = 7f;      // 工人工时
    public static final float WORK_FARM = 10f;
    public static final float WORK_TURRET = 12f;

    // ---- 人口 / 粮食 ----
    public static final int START_POP = 6;
    public static final int POP_CAP = 20;
    public static final float START_FOOD = 25f;
    public static final float FOOD_PER_POP = 0.10f;   // 每人每秒吃粮
    public static final float SCRAP_PER_POP = 0.10f;  // 每人每秒产废料
    public static final float FARM_FOOD = 0.8f;       // 每块农田每秒产粮
    public static final float STARVE_INTERVAL = 5f;   // 断粮后每 5 秒走一人
    private static final float CLEAR_FOOD = 5f;       // 清场奖励粮食

    public static class Zombie {
        public int type;            // 0 walker / 1 runner / 2 brute
        public float x, y, r, hp, maxHp, speed, dmg, rate, cd, flash, wob;
        public int scrap;
        public boolean dead;
    }

    public static class Wall {
        public float x, y, r = STRUCT_R, hp, maxHp = 65f, flash;
        public boolean dead;
    }

    public static class Turret {
        public float x, y, r = STRUCT_R, hp, maxHp = 48f, flash;
        public float range = 130f, dmg = 7.5f, rate = 0.5f, cd, aim = -1.5708f;
        public boolean dead;
    }

    public static class Farm {
        public float x, y, r = STRUCT_R, hp, maxHp = 38f, flash;
        public boolean dead;
    }

    /** 工地：工人到位后按工时推进，进度满了才变成真正的建筑。 */
    public static class Site {
        public int kind;
        public int col, row;
        public float x, y, r = STRUCT_R;
        public float progress;     // 0..1
        public float work;         // 需要的工人工时
        public float flash;
    }

    public static class Builder {
        public float x, y, r = 7f, aim;
        public float phase;
        public Site target;
    }

    public static class Particle {
        public float x, y, vx, vy, t, max, size;
        public int color;
    }

    public static class FloatText {
        public float x, y, t, max;
        public String text;
    }

    public static class Tracer {
        public float x1, y1, x2, y2, t, max;
    }

    public static class Base {
        public float x = W / 2f, y = H / 2f, r = BASE_R, hp = BASE_HP, maxHp = BASE_HP;
        public float pulse, flash;
    }

    public static class Unit {
        public int kind;            // UNIT_WARRIOR / UNIT_ARCHER
        public float x, y, r, hp, maxHp, speed, dmg, rate, range;
        public float cd, aim, flash;
        public boolean dead;
        public int[] path = new int[0];
        public int pathIdx, pathGoal = -1;
        public float repathT;
        public int postCol, postRow;
        public Zombie target;
    }

    public final Random rnd = new Random();
    public final ArrayList<Zombie> zombies = new ArrayList<>();
    public final ArrayList<Wall> walls = new ArrayList<>();
    public final ArrayList<Turret> turrets = new ArrayList<>();
    public final ArrayList<Farm> farms = new ArrayList<>();
    public final ArrayList<Site> sites = new ArrayList<>();
    public final ArrayList<Builder> builders = new ArrayList<>();
    public final ArrayList<Unit> units = new ArrayList<>();
    public final ArrayList<Particle> particles = new ArrayList<>();
    public final ArrayList<FloatText> texts = new ArrayList<>();
    public final ArrayList<Tracer> tracers = new ArrayList<>();
    private final ArrayList<float[]> queue = new ArrayList<>(); // {type, hpMul, spMul, delay}

    public Base base = new Base();

    public int mode = MODE_MENU;
    public float scrap = 18f;
    public int kills, day, best;
    public int population = START_POP;
    public float food = START_FOOD;
    public float starveT;
    public String overTitle = "基地陷落";
    public float score;
    public float dayT;              // 当天已过秒数
    public boolean night;
    public int builderCount = START_BUILDERS;
    private float spawnAcc;
    private float spawnRate;
    public int buildMode = -1;   // -1 无 / 0 炮塔 / 1 农田 / 2 路障
    private int spawnCounter = 0;
    public float shake;

    public interface Listener {
        void onBaseDestroyed(int day, int kills, int score);
    }

    public Listener listener;

    public Game() {
        reset();
    }

    public void reset() {
        base = new Base();
        zombies.clear(); walls.clear(); turrets.clear(); farms.clear();
        sites.clear(); builders.clear(); units.clear();
        particles.clear(); texts.clear(); tracers.clear(); queue.clear();
        scrap = 18f; kills = 0; score = 0; day = 1;
        population = START_POP; food = START_FOOD; starveT = 0f;
        overTitle = "基地陷落";
        dayT = 0f; night = false; builderCount = START_BUILDERS; spawnAcc = 0f;
        buildMode = -1; mode = MODE_MENU; shake = 0f; spawnCounter = 0;
        for (int i = 0; i < builderCount; i++) {
            Builder b = new Builder();
            b.x = base.x + rnd(-18f, 18f);
            b.y = base.y + 34f + rnd(-8f, 8f);
            b.phase = rnd(0f, 6.28f);
            builders.add(b);
        }
        // 初始守军：2 战士 + 2 弓手
        spawnUnit(UNIT_WARRIOR);
        spawnUnit(UNIT_ARCHER);
        spawnUnit(UNIT_WARRIOR);
        spawnUnit(UNIT_ARCHER);
    }

    public void start() {
        reset();
        mode = MODE_PLAY;
    }

    public float clamp(float v, float a, float b) {
        return v < a ? a : (v > b ? b : v);
    }

    private float rnd(float a, float b) {
        return a + rnd.nextFloat() * (b - a);
    }

    private void say(String s) {
        FloatText t = new FloatText();
        t.text = s; t.x = base.x; t.y = base.y - 44f; t.t = 1.5f; t.max = 1.5f;
        texts.add(t);
    }

    /** 给界面调用：在基地上方飘一条提示。 */
    public void hint(String s) { say(s); }

    private void burst(float x, float y, int color, int n) {
        for (int i = 0; i < n; i++) {
            float a = rnd(0f, 6.2832f), s = rnd(30f, 110f);
            Particle p = new Particle();
            p.x = x; p.y = y; p.vx = (float) Math.cos(a) * s; p.vy = (float) Math.sin(a) * s;
            p.t = rnd(0.25f, 0.5f); p.max = 0.5f; p.size = rnd(1.5f, 3f); p.color = color;
            particles.add(p);
        }
    }

    // ---- 僵尸 ----
    private void dayPlan(int d) {
        int count = Math.round(7 + d * 7f);
        float hpMul = 1f + (d - 1) * 0.18f;
        float spMul = Math.min(1f + (d - 1) * 0.03f, 1.5f);
        queue.clear();
        for (int i = 0; i < count; i++) {
            int t = 0;
            if (d >= 2 && rnd.nextFloat() < Math.min(0.12f + d * 0.05f, 0.42f)) t = 1;
            if (d >= 3 && rnd.nextFloat() < Math.min(0.05f + d * 0.04f, 0.28f)) t = 2;
            queue.add(new float[]{t, hpMul, spMul, rnd(0.25f, 0.9f)});
        }
        spawnRate = count / DAY_LENGTH;
    }

    private void addZombie(float[] q) {
        Zombie z = new Zombie();
        z.type = (int) q[0];
        float hpMul = q[1], spMul = q[2];
        int edge = rnd.nextInt(4);
        float m = 30f, x, y;
        if (edge == 0) { x = rnd(0f, W); y = -m; }
        else if (edge == 1) { x = W + m; y = rnd(0f, H); }
        else if (edge == 2) { x = rnd(0f, W); y = H + m; }
        else { x = -m; y = rnd(0f, H); }
        z.x = x; z.y = y;
        float hp, speed, dmg, rate;
        int scr;
        if (z.type == 0) { hp = 24f; speed = 36f; dmg = 9f; rate = 1.0f; z.r = 11f; scr = 3; }
        else if (z.type == 1) { hp = 15f; speed = 68f; dmg = 7f; rate = 0.7f; z.r = 9f; scr = 2; }
        else { hp = 88f; speed = 23f; dmg = 20f; rate = 1.2f; z.r = 16f; scr = 8; }
        z.maxHp = hp * hpMul; z.hp = z.maxHp;
        z.speed = speed * spMul;
        z.dmg = dmg * (1f + (day - 1) * 0.04f);
        z.rate = rate;
        z.scrap = scr;
        z.cd = rnd(0.2f, 0.9f);
        z.wob = rnd(0f, 6.28f);
        zombies.add(z);
    }

    private void damageZombie(Zombie z, float dmg) {
        z.hp -= dmg;
        z.flash = 1f;
        if (z.hp <= 0 && !z.dead) {
            z.dead = true;
            kills++;
            scrap += z.scrap;
            score += z.scrap;
            burst(z.x, z.y, COL_DANGER, z.type == 2 ? 10 : 5);
        }
    }

    private void hurtUnit(Unit u, float dmg) {
        if (u.dead) return;
        u.hp -= dmg;
        u.flash = 1f;
        burst(u.x, u.y, u.kind == UNIT_WARRIOR ? COL_ACCENT : COL_ARCHER, 3);
        if (u.hp <= 0) {
            u.hp = 0;
            u.dead = true;
            burst(u.x, u.y, COL_DANGER, 8);
            say(u.kind == UNIT_WARRIOR ? "战士阵亡" : "弓手阵亡");
        }
    }

    public int warriorCount() {
        int n = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (!u.dead && u.kind == UNIT_WARRIOR) n++;
        }
        return n;
    }

    public int archerCount() {
        int n = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (!u.dead && u.kind == UNIT_ARCHER) n++;
        }
        return n;
    }

    private void damageBase(float dmg) {
        base.hp -= dmg;
        base.flash = 1f;
        shake = Math.min(6f, shake + 2.5f);
        burst(base.x + rnd(-12f, 12f), base.y + rnd(-12f, 12f), COL_DANGER, 3);
        if (base.hp <= 0) {
            base.hp = 0;
            gameOver("基地陷落");
        }
    }

    private void losePopulation() {
        if (population <= 0) return;
        population--;
        burst(base.x, base.y, COL_WARN, 8);
        say("断粮 -1 人");
        if (population <= 0) {
            population = 0;
            gameOver("无人幸存");
        }
    }

    private void fire(float fx, float fy, Zombie target, float dmg) {
        damageZombie(target, dmg);
        Tracer t = new Tracer();
        t.x1 = fx; t.y1 = fy; t.x2 = target.x; t.y2 = target.y;
        t.t = 0.1f; t.max = 0.1f;
        tracers.add(t);
        burst(target.x, target.y, COL_WARN, 2);
    }

    private void gameOver(String title) {
        if (mode != MODE_PLAY) return;
        mode = MODE_OVER;
        buildMode = -1;
        overTitle = title;
        if ((int) score > best) best = (int) score;
        if (listener != null) listener.onBaseDestroyed(day, kills, (int) score);
    }

    // ---- 每帧 ----
    public void update(float dt) {
        base.pulse += dt;
        base.flash = Math.max(0f, base.flash - dt * 4f);
        shake = Math.max(0f, shake - dt * 12f);
        if (mode != MODE_PLAY) {
            updateEffects(dt);
            return;
        }
        scrap += dt * (SCRAP_RATE + population * SCRAP_PER_POP);
        updateFood(dt);
        updateDay(dt);
        updateUnits(dt);
        updateBuilders(dt);
        updateZombies(dt);
        cleanupUnits();
        updateSites(dt);
        updateTurrets(dt);
        updateEffects(dt);
    }

    private void updateEffects(float dt) {
        for (int i = tracers.size() - 1; i >= 0; i--) {
            Tracer t = tracers.get(i);
            t.t -= dt;
            if (t.t <= 0) tracers.remove(i);
        }
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.x += p.vx * dt; p.y += p.vy * dt;
            p.vx *= 0.92f; p.vy *= 0.92f;
            p.t -= dt;
            if (p.t <= 0) particles.remove(i);
        }
        for (int i = texts.size() - 1; i >= 0; i--) {
            FloatText t = texts.get(i);
            t.y -= dt * 16f;
            t.t -= dt;
            if (t.t <= 0) texts.remove(i);
        }
    }

    private void updateFood(float dt) {
        if (population <= 0) return;
        float gain = farms.size() * FARM_FOOD;
        float cost = population * FOOD_PER_POP;
        food += (gain - cost) * dt;
        if (food <= 0f) {
            food = 0f;
            starveT += dt;
            if (starveT >= STARVE_INTERVAL) {
                starveT = 0f;
                losePopulation();
            }
        } else {
            starveT = Math.max(0f, starveT - dt);
        }
    }

    private void updateDay(float dt) {
        if (queue.isEmpty() && dayT <= 0f) {
            dayPlan(day);          // 新的一天：排好当天的僵尸
        }
        dayT += dt;
        float p = dayT / DAY_LENGTH;
        night = p >= NIGHT_START;

        // 白天零星，入夜后密度明显变高
        float mult = night ? 2.2f : 1f;
        spawnAcc += spawnRate * mult * dt;
        while (spawnAcc >= 1f && !queue.isEmpty() && zombies.size() < 110) {
            spawnAcc -= 1f;
            addZombie(queue.remove(0));
        }

        if (dayT >= DAY_LENGTH) {
            endDay();
        }
    }

    private void endDay() {
        // 天亮：当天的僵尸潮结束，但没清掉的僵尸会留下来继续围攻
        queue.clear();
        spawnAcc = 0f;
        dayT = 0f;
        night = false;

        int bonus = 8 + day * 3;
        scrap += bonus;
        food += CLEAR_FOOD;
        score += day * 12;
        base.hp = Math.min(base.maxHp, base.hp + DAY_HEAL);

        boolean grew = false;
        if (population < POP_CAP && food >= 12f) {
            population++;
            grew = true;
            if (builderCount < MAX_BUILDERS && builderCount < population) {
                builderCount++;
                Builder b = new Builder();
                b.x = base.x + rnd(-18f, 18f);
                b.y = base.y + 30f;
                b.phase = rnd(0f, 6.28f);
                builders.add(b);
            }
        }
        // 天亮补齐守军，存活者恢复生命
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (!u.dead) {
                u.hp = u.maxHp;
                u.path = new int[0];
                u.pathIdx = 0;
                u.pathGoal = -1;
            }
        }
        cleanupUnits();
        int nextDay = day + 1;
        int targetDefenders = Math.min(MAX_DEFENDERS, 3 + nextDay);
        int guard = 0;
        while (units.size() < targetDefenders && guard++ < MAX_DEFENDERS) {
            int kind = warriorCount() <= archerCount() ? UNIT_WARRIOR : UNIT_ARCHER;
            spawnUnit(kind);
        }
        say("第 " + day + " 天结束 +" + bonus + (grew ? " · 收留 1 人" : ""));
        day++;
    }

    // ---- 建造：工人施工 ----
    private void updateBuilders(float dt) {
        for (int i = 0; i < builders.size(); i++) {
            Builder b = builders.get(i);
            b.phase += dt * 4f;
            Site best = null;
            float bd = Float.MAX_VALUE;
            for (int j = 0; j < sites.size(); j++) {
                Site s = sites.get(j);
                float d = dist(b.x, b.y, s.x, s.y);
                if (d < bd) { bd = d; best = s; }
            }
            b.target = best;
            float tx, ty;
            if (best != null && bd > CELL * 0.45f) {
                tx = best.x; ty = best.y;
            } else if (best == null) {
                // 没活儿就回基地附近待命
                double a = b.phase * 0.25 + i * 1.7;
                tx = base.x + (float) Math.cos(a) * 30f;
                ty = base.y + 34f + (float) Math.sin(a) * 10f;
            } else {
                continue;   // 已在工地，工作站着干
            }
            float dx = tx - b.x, dy = ty - b.y;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d > 1f) {
                b.aim = (float) Math.atan2(dy, dx);
                b.x += dx / d * BUILDER_SPEED * dt;
                b.y += dy / d * BUILDER_SPEED * dt;
            }
        }
    }

    private void updateSites(float dt) {
        for (int i = sites.size() - 1; i >= 0; i--) {
            Site s = sites.get(i);
            int workers = 0;
            for (int j = 0; j < builders.size(); j++) {
                Builder b = builders.get(j);
                if (dist(b.x, b.y, s.x, s.y) <= CELL * 0.5f) workers++;
            }
            if (workers > 0) {
                s.progress += dt * workers / s.work;
                s.flash = Math.min(1f, s.flash + dt * 3f);
            } else {
                s.flash = Math.max(0f, s.flash - dt * 3f);
            }
            if (s.progress >= 1f) {
                completeSite(s);
                sites.remove(i);
            }
        }
    }

    private void completeSite(Site s) {
        if (s.kind == BUILD_TURRET) {
            Turret t = new Turret();
            t.x = s.x; t.y = s.y; t.hp = t.maxHp;
            turrets.add(t);
        } else if (s.kind == BUILD_FARM) {
            Farm f = new Farm();
            f.x = s.x; f.y = s.y; f.hp = f.maxHp;
            farms.add(f);
        } else {
            Wall w = new Wall();
            w.x = s.x; w.y = s.y; w.hp = w.maxHp;
            walls.add(w);
        }
        burst(s.x, s.y, COL_OK, 8);
        say(s.kind == BUILD_TURRET ? "炮塔建成" : s.kind == BUILD_FARM ? "农田建成" : "路障建成");
    }

    // ---- 守军：战士 / 弓箭手（自动寻路） ----
    private void spawnUnit(int kind) {
        Unit u = new Unit();
        u.kind = kind;
        if (kind == UNIT_WARRIOR) {
            u.r = WARRIOR_R; u.speed = WARRIOR_SPEED; u.maxHp = WARRIOR_HP;
            u.dmg = WARRIOR_DMG; u.rate = WARRIOR_RATE; u.range = WARRIOR_RANGE;
        } else {
            u.r = ARCHER_R; u.speed = ARCHER_SPEED; u.maxHp = ARCHER_HP;
            u.dmg = ARCHER_DMG; u.rate = ARCHER_RATE; u.range = ARCHER_RANGE;
        }
        u.hp = u.maxHp;
        int baseCol = cellCol(base.x), baseRow = cellRow(base.y);
        int chosen = -1;
        for (int attempt = 0; attempt < UNIT_POSTS.length; attempt++) {
            int postIndex = (spawnCounter + attempt) % UNIT_POSTS.length;
            int[] post = UNIT_POSTS[postIndex];
            int wantCol = clampInt(baseCol + post[0], 0, GRID_COLS - 1);
            int wantRow = clampInt(baseRow + post[1], 0, GRID_ROWS - 1);
            int c = nearestFreeCell(wantCol, wantRow);
            if (c < 0) continue;
            float cx = (c % GRID_COLS + 0.5f) * CELL;
            float cy = (c / GRID_COLS + 0.5f) * CELL;
            boolean taken = false;
            for (int i = 0; i < units.size(); i++) {
                Unit o = units.get(i);
                if (!o.dead && dist(o.x, o.y, cx, cy) < CELL * 0.4f) { taken = true; break; }
            }
            if (taken) continue;
            chosen = c;
            spawnCounter = postIndex + 1;
            break;
        }
        if (chosen < 0) chosen = nearestFreeCell(baseCol, baseRow);
        if (chosen < 0) chosen = nearestFreeCell(baseCol + 2, baseRow);
        if (chosen < 0) chosen = baseRow * GRID_COLS + baseCol;
        u.postCol = chosen % GRID_COLS;
        u.postRow = chosen / GRID_COLS;
        u.x = (u.postCol + 0.5f) * CELL;
        u.y = (u.postRow + 0.5f) * CELL;
        u.aim = -1.5708f;
        u.repathT = rnd(0f, REPATH_INTERVAL);
        units.add(u);
    }

    private void cleanupUnits() {
        for (int i = units.size() - 1; i >= 0; i--) {
            if (units.get(i).dead) units.remove(i);
        }
    }

    private void updateUnits(float dt) {
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.dead) continue;
            u.cd = Math.max(-1f, u.cd - dt);
            u.repathT -= dt;
            u.flash = Math.max(0f, u.flash - dt * 4f);

            Zombie target = pickTarget(u);
            u.target = target;

            if (target != null) {
                float td = dist(u.x, u.y, target.x, target.y);
                if (td <= u.range + target.r) {
                    u.aim = (float) Math.atan2(target.y - u.y, target.x - u.x);
                    if (u.cd <= 0f) {
                        u.cd = u.rate;
                        if (u.kind == UNIT_WARRIOR) {
                            damageZombie(target, u.dmg);
                            burst(target.x, target.y, COL_ACCENT, 2);
                        } else {
                            fire(u.x, u.y, target, u.dmg);
                        }
                    }
                    continue;
                }
                int goal = nearestFreeCell(
                        clampInt(cellCol(target.x), 0, GRID_COLS - 1),
                        clampInt(cellRow(target.y), 0, GRID_ROWS - 1));
                if (goal >= 0) {
                    if (u.repathT <= 0f || u.pathGoal != goal || u.pathIdx >= u.path.length) {
                        u.path = findPath(u.x, u.y, goal);
                        u.pathIdx = 0;
                        u.pathGoal = goal;
                        u.repathT = REPATH_INTERVAL;
                    }
                    followPath(u, dt);
                }
            } else {
                // 没有僵尸：回到待命格
                int goal = nearestFreeCell(u.postCol, u.postRow);
                if (goal >= 0) {
                    int gc = goal % GRID_COLS, gr = goal / GRID_COLS;
                    float gx = (gc + 0.5f) * CELL, gy = (gr + 0.5f) * CELL;
                    if (dist(u.x, u.y, gx, gy) > 6f) {
                        if (u.repathT <= 0f || u.pathGoal != goal || u.pathIdx >= u.path.length) {
                            u.path = findPath(u.x, u.y, goal);
                            u.pathIdx = 0;
                            u.pathGoal = goal;
                            u.repathT = REPATH_INTERVAL;
                        }
                        followPath(u, dt);
                    } else {
                        u.path = new int[0];
                        u.pathIdx = 0;
                        u.aim = -1.5708f;
                    }
                }
            }
        }
        // 守军之间轻微推开，避免完全重叠
        for (int i = 0; i < units.size(); i++) {
            Unit a = units.get(i);
            if (a.dead) continue;
            for (int j = i + 1; j < units.size(); j++) {
                Unit b = units.get(j);
                if (b.dead) continue;
                float dx = b.x - a.x, dy = b.y - a.y;
                float min = a.r + b.r - 2f;
                float d2 = dx * dx + dy * dy;
                if (d2 > 0.0001f && d2 < min * min) {
                    float d = (float) Math.sqrt(d2);
                    float push = (min - d) * 0.5f;
                    float ux = dx / d, uy = dy / d;
                    a.x -= ux * push; a.y -= uy * push;
                    b.x += ux * push; b.y += uy * push;
                }
            }
        }
    }

    private Zombie pickTarget(Unit u) {
        Zombie best = null;
        float bestScore = Float.MAX_VALUE;
        for (int i = 0; i < zombies.size(); i++) {
            Zombie z = zombies.get(i);
            if (z.dead) continue;
            // 优先打离自己近、又接近基地的僵尸
            float s = dist(u.x, u.y, z.x, z.y) + 0.5f * dist(z.x, z.y, base.x, base.y);
            if (s < bestScore) { bestScore = s; best = z; }
        }
        return best;
    }

    private void followPath(Unit u, float dt) {
        // 本帧最多走 3 个路点，避免来回抖动
        for (int step = 0; step < 3 && u.pathIdx < u.path.length; step++) {
            int cell = u.path[u.pathIdx];
            int col = cell % GRID_COLS, row = cell / GRID_COLS;
            if (cellOccupied(col, row) && cell != cellRow(u.y) * GRID_COLS + cellCol(u.x)) {
                u.pathIdx = u.path.length;   // 路被新建筑挡住，下一帧重寻
                u.repathT = 0f;
                return;
            }
            float tx = (col + 0.5f) * CELL, ty = (row + 0.5f) * CELL;
            float dx = tx - u.x, dy = ty - u.y;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < 3f) { u.pathIdx++; continue; }
            u.aim = (float) Math.atan2(dy, dx);
            float move = u.speed * dt;
            if (move >= d) {
                u.x = tx; u.y = ty;
                u.pathIdx++;
                dt -= d / u.speed;
                if (dt <= 0f) return;
            } else {
                u.x += dx / d * move;
                u.y += dy / d * move;
                return;
            }
        }
    }

    // ---- A* 格子寻路 ----
    private static final float SQRT2 = 1.41421356f;
    private static final int[] NDX = {1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] NDY = {0, 0, 1, -1, 1, -1, 1, -1};

    private int cellIndex(float x, float y) {
        int c = clampInt(cellCol(x), 0, GRID_COLS - 1);
        int r = clampInt(cellRow(y), 0, GRID_ROWS - 1);
        return r * GRID_COLS + c;
    }

    private int nearestFreeCell(int col, int row) {
        col = clampInt(col, 0, GRID_COLS - 1);
        row = clampInt(row, 0, GRID_ROWS - 1);
        if (!cellOccupied(col, row)) return row * GRID_COLS + col;
        int total = GRID_COLS * GRID_ROWS;
        int[] queue = new int[total];
        boolean[] seen = new boolean[total];
        int qh = 0, qt = 0;
        int start = row * GRID_COLS + col;
        queue[qt++] = start;
        seen[start] = true;
        while (qh < qt) {
            int cur = queue[qh++];
            int cc = cur % GRID_COLS, cr = cur / GRID_COLS;
            for (int d = 0; d < 4; d++) {
                int nc = cc + NDX[d], nr = cr + NDY[d];
                if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
                int ni = nr * GRID_COLS + nc;
                if (seen[ni]) continue;
                seen[ni] = true;
                if (!cellOccupied(nc, nr)) return ni;
                queue[qt++] = ni;
            }
        }
        return -1;
    }

    /** 从当前位置寻路到目标格，返回格子序列（不含起点，含终点）。 */
    private int[] findPath(float sx, float sy, int goal) {
        int total = GRID_COLS * GRID_ROWS;
        int start = cellIndex(sx, sy);
        if (goal < 0 || goal >= total) return new int[0];
        if (start == goal) return new int[0];

        float[] g = new float[total];
        int[] parent = new int[total];
        boolean[] closed = new boolean[total];
        int[] open = new int[total];
        boolean[] inOpen = new boolean[total];
        for (int i = 0; i < total; i++) { g[i] = Float.MAX_VALUE; parent[i] = -1; }
        int openCount = 0;
        g[start] = 0f;
        open[openCount++] = start;
        inOpen[start] = true;

        int goalC = goal % GRID_COLS, goalR = goal / GRID_COLS;
        boolean found = false;

        while (openCount > 0) {
            int bi = 0;
            float bestF = Float.MAX_VALUE;
            for (int i = 0; i < openCount; i++) {
                int c = open[i];
                int cc = c % GRID_COLS, cr = c / GRID_COLS;
                int ddx = Math.abs(cc - goalC), ddy = Math.abs(cr - goalR);
                float h = Math.max(ddx, ddy) + (SQRT2 - 1f) * Math.min(ddx, ddy);
                float f = g[c] + h;
                if (f < bestF) { bestF = f; bi = i; }
            }
            int cur = open[bi];
            open[bi] = open[--openCount];
            inOpen[cur] = false;
            if (cur == goal) { found = true; break; }
            closed[cur] = true;

            int cc = cur % GRID_COLS, cr = cur / GRID_COLS;
            for (int d = 0; d < 8; d++) {
                int nc = cc + NDX[d], nr = cr + NDY[d];
                if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
                int ni = nr * GRID_COLS + nc;
                if (closed[ni]) continue;
                if (ni != start && cellOccupied(nc, nr)) continue;
                if (NDX[d] != 0 && NDY[d] != 0) {
                    // 斜着走时不允许穿墙角
                    if (cellOccupied(cc + NDX[d], cr) || cellOccupied(cc, cr + NDY[d])) continue;
                }
                float stepCost = (NDX[d] != 0 && NDY[d] != 0) ? SQRT2 : 1f;
                float ng = g[cur] + stepCost;
                if (ng < g[ni]) {
                    g[ni] = ng;
                    parent[ni] = cur;
                    if (!inOpen[ni]) {
                        open[openCount++] = ni;
                        inOpen[ni] = true;
                    }
                }
            }
        }

        if (!found) return new int[0];
        int len = 0;
        for (int c = goal; c != start && c != -1; c = parent[c]) len++;
        int[] path = new int[len];
        int idx = len - 1;
        for (int c = goal; c != start && c != -1; c = parent[c]) path[idx--] = c;
        return path;
    }

    private static int clampInt(int v, int a, int b) {
        return v < a ? a : (v > b ? b : v);
    }

    private float dist(float ax, float ay, float bx, float by) {
        float dx = ax - bx, dy = ay - by;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private void updateZombies(float dt) {
        for (int i = 0; i < zombies.size(); i++) {
            Zombie z = zombies.get(i);
            if (z.dead) continue;
            z.cd -= dt;
            z.flash = Math.max(0f, z.flash - dt * 4f);
            z.wob += dt * 6f;

            if (dist(base.x, base.y, z.x, z.y) < z.r + base.r + 4f) {
                if (z.cd <= 0) { z.cd = z.rate; damageBase(z.dmg); }
                continue;
            }
            Unit hitUnit = null;
            float hitDist = Float.MAX_VALUE;
            for (int u = 0; u < units.size(); u++) {
                Unit camp = units.get(u);
                if (camp.dead) continue;
                float ud = dist(camp.x, camp.y, z.x, z.y);
                if (ud < z.r + camp.r + 2f && ud < hitDist) {
                    hitDist = ud;
                    hitUnit = camp;
                }
            }
            if (hitUnit != null) {
                if (z.cd <= 0) { z.cd = z.rate; hurtUnit(hitUnit, z.dmg); }
                continue;
            }
            boolean blocked = false;
            for (int w = 0; w < walls.size(); w++) {
                Wall s = walls.get(w);
                if (s.dead) continue;
                if (dist(s.x, s.y, z.x, z.y) < z.r + s.r + 2f) {
                    blocked = true;
                    if (z.cd <= 0) {
                        z.cd = z.rate;
                        s.hp -= z.dmg;
                        s.flash = 1f;
                        if (s.hp <= 0) s.dead = true;
                    }
                    break;
                }
            }
            if (!blocked) {
                for (int t = 0; t < turrets.size(); t++) {
                    Turret s = turrets.get(t);
                    if (s.dead) continue;
                    if (dist(s.x, s.y, z.x, z.y) < z.r + s.r + 2f) {
                        blocked = true;
                        if (z.cd <= 0) {
                            z.cd = z.rate;
                            s.hp -= z.dmg;
                            s.flash = 1f;
                            if (s.hp <= 0) s.dead = true;
                        }
                        break;
                    }
                }
            }
            if (!blocked) {
                for (int f = 0; f < farms.size(); f++) {
                    Farm s = farms.get(f);
                    if (s.dead) continue;
                    if (dist(s.x, s.y, z.x, z.y) < z.r + s.r + 2f) {
                        blocked = true;
                        if (z.cd <= 0) {
                            z.cd = z.rate;
                            s.hp -= z.dmg;
                            s.flash = 1f;
                            if (s.hp <= 0) s.dead = true;
                        }
                        break;
                    }
                }
            }
            if (blocked) continue;

            float dx = base.x - z.x, dy = base.y - z.y;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < 0.001f) d = 0.001f;
            z.x += dx / d * z.speed * dt;
            z.y += dy / d * z.speed * dt;
        }

        // 相互推开，避免叠成一个点
        for (int i = 0; i < zombies.size(); i++) {
            Zombie a = zombies.get(i);
            if (a.dead) continue;
            for (int j = i + 1; j < zombies.size(); j++) {
                Zombie b = zombies.get(j);
                if (b.dead) continue;
                float dx = b.x - a.x, dy = b.y - a.y;
                float min = a.r + b.r;
                float d2 = dx * dx + dy * dy;
                if (d2 > 0.0001f && d2 < min * min) {
                    float d = (float) Math.sqrt(d2);
                    float push = (min - d) / 2f;
                    float ux = dx / d, uy = dy / d;
                    a.x -= ux * push; a.y -= uy * push;
                    b.x += ux * push; b.y += uy * push;
                }
            }
        }

        for (int i = 0; i < zombies.size(); i++) {
            Zombie z = zombies.get(i);
            z.x = clamp(z.x, -40f, W + 40f);
            z.y = clamp(z.y, -40f, H + 40f);
        }

        for (Iterator<Zombie> it = zombies.iterator(); it.hasNext(); ) {
            if (it.next().dead) it.remove();
        }
        cleanStructures();
    }

    private void cleanStructures() {
        for (int i = 0; i < walls.size(); i++) {
            Wall s = walls.get(i);
            if (s.dead) burst(s.x, s.y, COL_DIM, 8);
            else s.flash = Math.max(0f, s.flash - 0.08f);
        }
        for (Iterator<Wall> it = walls.iterator(); it.hasNext(); ) {
            if (it.next().dead) it.remove();
        }
        for (int i = 0; i < turrets.size(); i++) {
            Turret s = turrets.get(i);
            if (s.dead) burst(s.x, s.y, COL_DIM, 8);
            else s.flash = Math.max(0f, s.flash - 0.08f);
        }
        for (Iterator<Turret> it = turrets.iterator(); it.hasNext(); ) {
            if (it.next().dead) it.remove();
        }
        for (int i = 0; i < farms.size(); i++) {
            Farm s = farms.get(i);
            if (s.dead) burst(s.x, s.y, COL_DIM, 8);
            else s.flash = Math.max(0f, s.flash - 0.08f);
        }
        for (Iterator<Farm> it = farms.iterator(); it.hasNext(); ) {
            if (it.next().dead) it.remove();
        }
    }

    private void updateTurrets(float dt) {
        for (int i = 0; i < turrets.size(); i++) {
            Turret t = turrets.get(i);
            t.cd -= dt;
            Zombie best = null;
            float bd = t.range;
            for (int j = 0; j < zombies.size(); j++) {
                Zombie z = zombies.get(j);
                if (z.dead) continue;
                float d = dist(z.x, z.y, t.x, t.y);
                if (d < bd) { bd = d; best = z; }
            }
            if (best != null) {
                t.aim = (float) Math.atan2(best.y - t.y, best.x - t.x);
                if (t.cd <= 0) {
                    t.cd = t.rate;
                    fire(t.x, t.y, best, t.dmg);
                }
            }
        }
    }

    // ---- 建造 ----
    public boolean canAfford(int cost) { return scrap >= cost; }

    public void build(int kind) {
        if (mode != MODE_PLAY) return;
        if (kind == BUILD_REPAIR) {
            if (!canAfford(COST_REPAIR)) { say("废料不够"); return; }
            if (base.hp >= base.maxHp) { say("基地完好"); return; }
            scrap -= COST_REPAIR;
            base.hp = Math.min(base.maxHp, base.hp + 30f);
            burst(base.x, base.y, COL_OK, 8);
            say("基地 +30");
            return;
        }
        if (kind != BUILD_TURRET && kind != BUILD_FARM && kind != BUILD_WALL) return;
        buildMode = (buildMode == kind) ? -1 : kind;
    }

    public static int cellCol(float x) { return (int) Math.floor(x / CELL); }
    public static int cellRow(float y) { return (int) Math.floor(y / CELL); }

    /** 该格子上是否已有建筑（或基地）。 */
    public boolean cellOccupied(int col, int row) {
        float cx = (col + 0.5f) * CELL, cy = (row + 0.5f) * CELL;
        if (col == cellCol(base.x) && row == cellRow(base.y)) return true;
        for (int i = 0; i < walls.size(); i++) {
            if (cellCol(walls.get(i).x) == col && cellRow(walls.get(i).y) == row) return true;
        }
        for (int i = 0; i < turrets.size(); i++) {
            if (cellCol(turrets.get(i).x) == col && cellRow(turrets.get(i).y) == row) return true;
        }
        for (int i = 0; i < farms.size(); i++) {
            if (cellCol(farms.get(i).x) == col && cellRow(farms.get(i).y) == row) return true;
        }
        for (int i = 0; i < sites.size(); i++) {
            if (sites.get(i).col == col && sites.get(i).row == row) return true;
        }
        return false;
    }

    /** 格子是否在可建造范围内（含空格判断）。 */
    public boolean cellBuildable(int col, int row) {
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return false;
        if (cellOccupied(col, row)) return false;
        float cx = (col + 0.5f) * CELL, cy = (row + 0.5f) * CELL;
        return dist(cx, cy, base.x, base.y) <= BUILD_RADIUS;
    }

    /** 在指定格子上直接建造（先选格子再选建筑用）。 */
    public boolean buildAt(int col, int row, int kind) {
        if (mode != MODE_PLAY) return false;
        if (kind != BUILD_TURRET && kind != BUILD_FARM && kind != BUILD_WALL) return false;
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) { say("点到地图外"); return false; }
        int cost = kind == BUILD_TURRET ? COST_TURRET
                : kind == BUILD_FARM ? COST_FARM : COST_WALL;
        if (!canAfford(cost)) { say("废料不够"); return false; }
        if (cellOccupied(col, row)) { say("这格已经有东西"); return false; }
        float cx = (col + 0.5f) * CELL, cy = (row + 0.5f) * CELL;
        float d = dist(cx, cy, base.x, base.y);
        if (d < 42f) { say("离基地太近"); return false; }
        if (d > BUILD_RADIUS) { say("超出建造范围"); return false; }
        if (kind == BUILD_TURRET && turrets.size() + countSites(BUILD_TURRET) >= MAX_TURRETS) { say("炮塔已满 " + MAX_TURRETS); return false; }
        if (kind == BUILD_FARM && farms.size() + countSites(BUILD_FARM) >= MAX_FARMS) { say("农田已满 " + MAX_FARMS); return false; }
        if (kind == BUILD_WALL && walls.size() + countSites(BUILD_WALL) >= MAX_WALLS) { say("路障已满 " + MAX_WALLS); return false; }

        Site s = new Site();
        s.kind = kind;
        s.col = col; s.row = row;
        s.x = cx; s.y = cy;
        s.work = kind == BUILD_TURRET ? WORK_TURRET
                : kind == BUILD_FARM ? WORK_FARM : WORK_WALL;
        sites.add(s);
        scrap -= cost;
        say("工人前往施工");
        return true;
    }

    public int cellContent(int col, int row) {
        if (col == cellCol(base.x) && row == cellRow(base.y)) return CELL_BASE;
        for (int i = 0; i < walls.size(); i++) {
            Wall w = walls.get(i);
            if (!w.dead && cellCol(w.x) == col && cellRow(w.y) == row) return CELL_WALL;
        }
        for (int i = 0; i < turrets.size(); i++) {
            Turret t = turrets.get(i);
            if (!t.dead && cellCol(t.x) == col && cellRow(t.y) == row) return CELL_TURRET;
        }
        for (int i = 0; i < farms.size(); i++) {
            Farm f = farms.get(i);
            if (!f.dead && cellCol(f.x) == col && cellRow(f.y) == row) return CELL_FARM;
        }
        for (int i = 0; i < sites.size(); i++) {
            Site s = sites.get(i);
            if (s.col == col && s.row == row) return CELL_SITE;
        }
        return CELL_EMPTY;
    }

    public int demolishRefund(int col, int row) {
        int content = cellContent(col, row);
        if (content == CELL_WALL) return COST_WALL / 2;
        if (content == CELL_TURRET) return COST_TURRET / 2;
        if (content == CELL_FARM) return COST_FARM / 2;
        if (content == CELL_SITE) {
            for (int i = 0; i < sites.size(); i++) {
                Site s = sites.get(i);
                if (s.col == col && s.row == row) {
                    return s.kind == BUILD_TURRET ? COST_TURRET
                            : s.kind == BUILD_FARM ? COST_FARM : COST_WALL;
                }
            }
        }
        return 0;
    }

    /** 拆除已有建筑；工地则取消施工并全额返还。 */
    public boolean demolishAt(int col, int row) {
        if (mode != MODE_PLAY) return false;
        if (cellContent(col, row) == CELL_BASE) { say("基地不能拆"); return false; }
        for (int i = 0; i < walls.size(); i++) {
            Wall w = walls.get(i);
            if (cellCol(w.x) == col && cellRow(w.y) == row) {
                walls.remove(i);
                scrap += COST_WALL / 2;
                burst(w.x, w.y, COL_DIM, 8);
                say("路障已拆除 +" + (COST_WALL / 2));
                return true;
            }
        }
        for (int i = 0; i < turrets.size(); i++) {
            Turret t = turrets.get(i);
            if (cellCol(t.x) == col && cellRow(t.y) == row) {
                turrets.remove(i);
                scrap += COST_TURRET / 2;
                burst(t.x, t.y, COL_DIM, 8);
                say("炮塔已拆除 +" + (COST_TURRET / 2));
                return true;
            }
        }
        for (int i = 0; i < farms.size(); i++) {
            Farm f = farms.get(i);
            if (cellCol(f.x) == col && cellRow(f.y) == row) {
                farms.remove(i);
                scrap += COST_FARM / 2;
                burst(f.x, f.y, COL_DIM, 8);
                say("农田已拆除 +" + (COST_FARM / 2));
                return true;
            }
        }
        for (int i = 0; i < sites.size(); i++) {
            Site s = sites.get(i);
            if (s.col == col && s.row == row) {
                int refund = s.kind == BUILD_TURRET ? COST_TURRET
                        : s.kind == BUILD_FARM ? COST_FARM : COST_WALL;
                sites.remove(i);
                scrap += refund;
                burst(s.x, s.y, COL_DIM, 8);
                say("已取消施工 +" + refund);
                return true;
            }
        }
        say("这里没有可拆的建筑");
        return false;
    }

    /** 兼容旧接口：吸附到格子并放置当前选中的建筑。 */
    public boolean place(float x, float y) {
        if (mode != MODE_PLAY || buildMode < 0) return false;
        int kind = buildMode;
        boolean ok = buildAt(cellCol(x), cellRow(y), kind);
        if (ok) buildMode = -1;
        return ok;
    }

    private int countSites(int kind) {
        int n = 0;
        for (int i = 0; i < sites.size(); i++) if (sites.get(i).kind == kind) n++;
        return n;
    }

    public float dayProgress() { return dayT / DAY_LENGTH; }

    // ---- 存档 ----
    private static final int SAVE_MAGIC = 0x5A534147;   // "ZSAG"
    private static final int SAVE_VERSION = 1;

    public byte[] saveState() {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeInt(SAVE_MAGIC);
            out.writeInt(SAVE_VERSION);
            out.writeFloat(scrap);
            out.writeInt(kills);
            out.writeInt(day);
            out.writeFloat(score);
            out.writeInt(population);
            out.writeFloat(food);
            out.writeFloat(starveT);
            out.writeInt(builderCount);
            out.writeInt(spawnCounter);
            out.writeFloat(dayT);
            out.writeInt(night ? 1 : 0);
            out.writeFloat(spawnAcc);
            out.writeFloat(spawnRate);
            out.writeFloat(base.hp);

            out.writeInt(walls.size());
            for (int i = 0; i < walls.size(); i++) {
                Wall w = walls.get(i);
                out.writeFloat(w.x); out.writeFloat(w.y); out.writeFloat(w.hp);
            }
            out.writeInt(turrets.size());
            for (int i = 0; i < turrets.size(); i++) {
                Turret t = turrets.get(i);
                out.writeFloat(t.x); out.writeFloat(t.y); out.writeFloat(t.hp);
                out.writeFloat(t.cd); out.writeFloat(t.aim);
            }
            out.writeInt(farms.size());
            for (int i = 0; i < farms.size(); i++) {
                Farm f = farms.get(i);
                out.writeFloat(f.x); out.writeFloat(f.y); out.writeFloat(f.hp);
            }
            out.writeInt(sites.size());
            for (int i = 0; i < sites.size(); i++) {
                Site s = sites.get(i);
                out.writeInt(s.kind); out.writeInt(s.col); out.writeInt(s.row);
                out.writeFloat(s.progress); out.writeFloat(s.work);
            }
            out.writeInt(builders.size());
            for (int i = 0; i < builders.size(); i++) {
                Builder b = builders.get(i);
                out.writeFloat(b.x); out.writeFloat(b.y); out.writeFloat(b.phase);
            }
            out.writeInt(units.size());
            for (int i = 0; i < units.size(); i++) {
                Unit u = units.get(i);
                out.writeInt(u.kind);
                out.writeFloat(u.x); out.writeFloat(u.y); out.writeFloat(u.hp);
                out.writeFloat(u.cd); out.writeFloat(u.aim);
                out.writeInt(u.postCol); out.writeInt(u.postRow);
            }
            out.writeInt(zombies.size());
            for (int i = 0; i < zombies.size(); i++) {
                Zombie z = zombies.get(i);
                out.writeInt(z.type);
                out.writeFloat(z.x); out.writeFloat(z.y);
                out.writeFloat(z.hp); out.writeFloat(z.maxHp);
                out.writeFloat(z.speed); out.writeFloat(z.dmg); out.writeFloat(z.rate);
                out.writeFloat(z.cd); out.writeInt(z.scrap); out.writeFloat(z.wob);
            }
            out.writeInt(queue.size());
            for (int i = 0; i < queue.size(); i++) {
                float[] q = queue.get(i);
                out.writeFloat(q[0]); out.writeFloat(q[1]);
                out.writeFloat(q[2]); out.writeFloat(q[3]);
            }
            out.flush();
            return bos.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    public boolean loadState(byte[] data) {
        if (data == null || data.length < 8) return false;
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            int magic = in.readInt();
            int ver = in.readInt();
            if (magic != SAVE_MAGIC || ver != SAVE_VERSION) return false;
            reset();
            // reset 会生成初始守军和工人，这里清空后按存档恢复
            zombies.clear(); walls.clear(); turrets.clear(); farms.clear();
            sites.clear(); builders.clear(); units.clear();
            queue.clear(); particles.clear(); texts.clear(); tracers.clear();

            scrap = in.readFloat();
            kills = in.readInt();
            day = in.readInt();
            score = in.readFloat();
            population = in.readInt();
            food = in.readFloat();
            starveT = in.readFloat();
            builderCount = in.readInt();
            spawnCounter = in.readInt();
            dayT = in.readFloat();
            night = in.readInt() != 0;
            spawnAcc = in.readFloat();
            spawnRate = in.readFloat();

            base = new Base();
            base.hp = in.readFloat();

            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                Wall w = new Wall();
                w.x = in.readFloat(); w.y = in.readFloat(); w.hp = in.readFloat();
                walls.add(w);
            }
            n = in.readInt();
            for (int i = 0; i < n; i++) {
                Turret t = new Turret();
                t.x = in.readFloat(); t.y = in.readFloat(); t.hp = in.readFloat();
                t.cd = in.readFloat(); t.aim = in.readFloat();
                turrets.add(t);
            }
            n = in.readInt();
            for (int i = 0; i < n; i++) {
                Farm f = new Farm();
                f.x = in.readFloat(); f.y = in.readFloat(); f.hp = in.readFloat();
                farms.add(f);
            }
            n = in.readInt();
            for (int i = 0; i < n; i++) {
                Site s = new Site();
                s.kind = in.readInt(); s.col = in.readInt(); s.row = in.readInt();
                s.progress = in.readFloat(); s.work = in.readFloat();
                s.x = (s.col + 0.5f) * CELL;
                s.y = (s.row + 0.5f) * CELL;
                sites.add(s);
            }
            n = in.readInt();
            for (int i = 0; i < n; i++) {
                Builder b = new Builder();
                b.x = in.readFloat(); b.y = in.readFloat(); b.phase = in.readFloat();
                builders.add(b);
            }
            n = in.readInt();
            for (int i = 0; i < n; i++) {
                Unit u = new Unit();
                u.kind = in.readInt();
                if (u.kind == UNIT_WARRIOR) {
                    u.r = WARRIOR_R; u.speed = WARRIOR_SPEED; u.maxHp = WARRIOR_HP;
                    u.dmg = WARRIOR_DMG; u.rate = WARRIOR_RATE; u.range = WARRIOR_RANGE;
                } else {
                    u.r = ARCHER_R; u.speed = ARCHER_SPEED; u.maxHp = ARCHER_HP;
                    u.dmg = ARCHER_DMG; u.rate = ARCHER_RATE; u.range = ARCHER_RANGE;
                }
                u.x = in.readFloat(); u.y = in.readFloat(); u.hp = in.readFloat();
                u.cd = in.readFloat(); u.aim = in.readFloat();
                u.postCol = in.readInt(); u.postRow = in.readInt();
                u.repathT = rnd(0f, REPATH_INTERVAL);
                units.add(u);
            }
            n = in.readInt();
            for (int i = 0; i < n; i++) {
                Zombie z = new Zombie();
                z.type = in.readInt();
                z.x = in.readFloat(); z.y = in.readFloat();
                z.hp = in.readFloat(); z.maxHp = in.readFloat();
                z.speed = in.readFloat(); z.dmg = in.readFloat(); z.rate = in.readFloat();
                z.cd = in.readFloat(); z.scrap = in.readInt(); z.wob = in.readFloat();
                z.r = z.type == 0 ? 11f : (z.type == 1 ? 9f : 16f);
                zombies.add(z);
            }
            n = in.readInt();
            for (int i = 0; i < n; i++) {
                queue.add(new float[]{
                        in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()
                });
            }
            buildMode = -1;
            mode = MODE_PLAY;
            shake = 0f;
            return true;
        } catch (Exception e) {
            reset();
            return false;
        }
    }

    // 配色（渲染层与粒子共用）
    public static final int COL_DANGER = 0xFFE0574C;
    public static final int COL_WARN = 0xFFF2A93B;
    public static final int COL_ACCENT = 0xFF4EA1FF;
    public static final int COL_OK = 0xFF3FBF7F;
    public static final int COL_DIM = 0xFF6B7A8C;
    public static final int COL_ARCHER = 0xFFB58CFF;
}
