package com.dsh.zombiesiege;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Random;

/**
 * 纯逻辑层：不引用任何 Android API，方便在 JVM 上直接跑模拟测试。
 * 大地图 100 x 101 个格子（5000 x 5050），由视图层负责相机移动和缩放。
 */
public class Game {

    // 地图：100 x 101 个正方形格子，每格 50 单位；基地在正中间的格子里
    public static final float CELL = 50f;
    public static final int GRID_COLS = 100;
    public static final int GRID_ROWS = 101;
    public static final int BASE_COL = GRID_COLS / 2;
    public static final int BASE_ROW = GRID_ROWS / 2;
    public static final float W = CELL * GRID_COLS;
    public static final float H = CELL * GRID_ROWS;
    public static final float BASE_X = (BASE_COL + 0.5f) * CELL;
    public static final float BASE_Y = (BASE_ROW + 0.5f) * CELL;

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

    public static final int MAX_DEFENDERS = 24;
    private static final float REPATH_INTERVAL = 0.8f;
    private static final float DEFEND_RADIUS = 1500f;

    // 基地周围 12 个待命点（格子偏移，相对于基地所在格）
    private static final int[][] UNIT_POSTS = {
            {0, -2}, {2, 0}, {0, 2}, {-2, 0},
            {1, -2}, {2, -1}, {1, 2}, {2, 1},
            {-1, 2}, {-2, 1}, {-1, -2}, {-2, -1}
    };

    private static final float BASE_R = 24f;
    private static final float BASE_HP = 200f;
    private static final float STRUCT_R = 23f;

    // 资源：木材 / 石材
    public static final int START_WOOD = 60;
    public static final int START_STONE = 30;
    public static final int TREE_WOOD = 6;
    public static final int ROCK_STONE = 6;

    public static final int COST_TURRET_WOOD = 16;
    public static final int COST_TURRET_STONE = 8;
    public static final int COST_FARM_WOOD = 12;
    public static final int COST_FARM_STONE = 0;
    public static final int COST_WALL_WOOD = 8;
    public static final int COST_WALL_STONE = 0;
    public static final int COST_REPAIR_STONE = 12;

    public static final int MAX_WALLS = 100;
    public static final int MAX_TURRETS = 40;
    public static final int MAX_FARMS = 20;

    public static final int BUILD_TURRET = 0;
    public static final int BUILD_FARM = 1;
    public static final int BUILD_WALL = 2;
    public static final int BUILD_REPAIR = 3;

    // 格子里的内容（同时作为 cellGrid 里的编号）
    public static final int CELL_EMPTY = 0;
    public static final int CELL_BASE = 1;
    public static final int CELL_WALL = 2;
    public static final int CELL_TURRET = 3;
    public static final int CELL_FARM = 4;
    public static final int CELL_SITE = 5;
    public static final int CELL_TREE = 6;
    public static final int CELL_ROCK = 7;

    public static final int OBSTACLE_TREE = 0;
    public static final int OBSTACLE_ROCK = 1;

    // 一天 3 分钟：白天僵尸零星来袭，最后一段时间入夜，攻势加强
    public static final float DAY_LENGTH = 180f;
    public static final float NIGHT_START = 0.68f;   // 一天的 68% 后入夜

    private static final float DAY_HEAL = 30f;       // 每天结算修复基地

    // 建筑工人：会把材料搬到位并施工，建筑需要时间才能建成
    public static final int START_BUILDERS = 2;
    public static final int MAX_BUILDERS = 6;
    public static final float BUILDER_SPEED = 92f;
    private static final float WORK_REACH = CELL * 1.5f;
    public static final float WORK_WALL = 7f;      // 工人工时
    public static final float WORK_FARM = 10f;
    public static final float WORK_TURRET = 12f;

    // ---- 人口 / 粮食 ----
    public static final int START_POP = 6;
    public static final int POP_CAP = 40;
    public static final float START_FOOD = 25f;
    public static final float FOOD_PER_POP = 0.10f;   // 每人每秒吃粮
    public static final float FARM_FOOD = 0.8f;       // 每块农田每秒产粮
    public static final float STARVE_INTERVAL = 5f;   // 断粮后每 5 秒走一人
    private static final float CLEAR_FOOD = 5f;       // 清场奖励粮食

    public static class Zombie {
        public int type;            // 0 walker / 1 runner / 2 brute
        public float x, y, r, hp, maxHp, speed, dmg, rate, cd, flash, wob;
        public int scoreValue;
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
        public int approachCol = -1, approachRow = -1;
        public float x, y, r = STRUCT_R;
        public float progress;     // 0..1
        public float work;         // 需要的工人工时
        public float flash;
    }

    public static class Builder {
        public float x, y, r = 7f, aim;
        public float phase;
        public Site target;
        public int[] path = new int[0];
        public int pathIdx, pathGoal = -1;
        public float repathT;
    }

    /** 自然障碍：树或石头，占满一格，可以点击采集。 */
    public static class Obstacle {
        public int kind;        // OBSTACLE_TREE / OBSTACLE_ROCK
        public int col, row, variant;
        public float x, y;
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
        public float x = BASE_X, y = BASE_Y, r = BASE_R, hp = BASE_HP, maxHp = BASE_HP;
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
    public final ArrayList<Obstacle> obstacles = new ArrayList<>();
    public final ArrayList<Particle> particles = new ArrayList<>();
    public final ArrayList<FloatText> texts = new ArrayList<>();
    public final ArrayList<Tracer> tracers = new ArrayList<>();
    private final ArrayList<float[]> queue = new ArrayList<>(); // {type, hpMul, spMul, delay}

    public Base base = new Base();

    public int mode = MODE_MENU;
    public float wood = START_WOOD;
    public float stone = START_STONE;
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

    // 每格内容与僵尸流场
    private final byte[] cellGrid = new byte[GRID_COLS * GRID_ROWS];
    private final int[] flowDist = new int[GRID_COLS * GRID_ROWS];
    private static final int FLOW_INF = 1_000_000_000;
    private boolean flowDirty = true;

    // 寻路复用缓冲区
    private final int[] bfsQueue = new int[GRID_COLS * GRID_ROWS];
    private final boolean[] bfsSeen = new boolean[GRID_COLS * GRID_ROWS];
    private final float[] pfG = new float[GRID_COLS * GRID_ROWS];
    private final float[] pfF = new float[GRID_COLS * GRID_ROWS];
    private final int[] pfParent = new int[GRID_COLS * GRID_ROWS];
    private final boolean[] pfClosed = new boolean[GRID_COLS * GRID_ROWS];
    private final int[] pfHeap = new int[GRID_COLS * GRID_ROWS];
    private final int[] pfHeapPos = new int[GRID_COLS * GRID_ROWS];
    private int pfHeapCount;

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
        sites.clear(); builders.clear(); units.clear(); obstacles.clear();
        particles.clear(); texts.clear(); tracers.clear(); queue.clear();
        Arrays.fill(cellGrid, (byte) 0);
        cellGrid[cellRow(base.y) * GRID_COLS + cellCol(base.x)] = (byte) CELL_BASE;
        wood = START_WOOD; stone = START_STONE;
        kills = 0; score = 0; day = 1;
        population = START_POP; food = START_FOOD; starveT = 0f;
        overTitle = "基地陷落";
        dayT = 0f; night = false; builderCount = START_BUILDERS; spawnAcc = 0f;
        buildMode = -1; mode = MODE_MENU; shake = 0f; spawnCounter = 0;
        generateObstacles();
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
        recomputeFlowField();
    }

    private void generateObstacles() {
        int baseCol = cellCol(base.x), baseRow = cellRow(base.y);
        for (int row = 0; row < GRID_ROWS; row++) {
            for (int col = 0; col < GRID_COLS; col++) {
                int dx = col - baseCol, dy = row - baseRow;
                if (dx * dx + dy * dy <= 4 * 4) continue;     // 基地周围留一小块空地
                float roll = rnd.nextFloat();
                int code = CELL_EMPTY;
                if (roll < 0.055f) code = CELL_TREE;
                else if (roll < 0.085f) code = CELL_ROCK;
                if (code == CELL_EMPTY) continue;
                Obstacle o = new Obstacle();
                o.kind = code == CELL_TREE ? OBSTACLE_TREE : OBSTACLE_ROCK;
                o.col = col; o.row = row;
                o.variant = rnd.nextInt(2);
                o.x = (col + 0.5f) * CELL;
                o.y = (row + 0.5f) * CELL;
                obstacles.add(o);
                cellGrid[row * GRID_COLS + col] = (byte) code;
            }
        }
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
        z.scoreValue = scr;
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
            score += z.scoreValue;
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
        updateFood(dt);
        updateDay(dt);
        if (flowDirty) recomputeFlowField();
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

        int woodBonus = 4 + day * 2;
        int stoneBonus = 2 + day;
        wood += woodBonus;
        stone += stoneBonus;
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
        say("第 " + day + " 天结束 · 木+" + woodBonus + " 石+" + stoneBonus
                + (grew ? " · 收留 1 人" : ""));
        day++;
    }

    // ---- 建造：工人施工 ----
    private void updateBuilders(float dt) {
        for (int i = 0; i < builders.size(); i++) {
            Builder b = builders.get(i);
            b.phase += dt * 4f;
            b.repathT -= dt;

            Site best = null;
            float bd = Float.MAX_VALUE;
            for (int j = 0; j < sites.size(); j++) {
                Site s = sites.get(j);
                float d = dist(b.x, b.y, s.x, s.y);
                if (d < bd) { bd = d; best = s; }
            }
            b.target = best;

            int goal;
            if (best != null) {
                if (bd <= WORK_REACH) {
                    b.path = new int[0];
                    b.pathIdx = 0;
                    b.aim = (float) Math.atan2(best.y - b.y, best.x - b.x);
                    continue;
                }
                if (best.approachCol < 0 || cellOccupied(best.approachCol, best.approachRow)) {
                    int idx = nearestFreeCell(best.col, best.row);
                    if (idx >= 0) {
                        best.approachCol = idx % GRID_COLS;
                        best.approachRow = idx / GRID_COLS;
                    }
                }
                goal = best.approachCol >= 0
                        ? best.approachRow * GRID_COLS + best.approachCol : -1;
            } else {
                // 没活儿就回基地附近待命
                int baseCol = cellCol(base.x), baseRow = cellRow(base.y);
                int idleCol = baseCol + (i % 4 - 2);
                int idleRow = baseRow + 2;
                goal = nearestFreeCell(idleCol, idleRow);
            }
            if (goal < 0) continue;
            int gc = goal % GRID_COLS, gr = goal / GRID_COLS;
            float gx = (gc + 0.5f) * CELL, gy = (gr + 0.5f) * CELL;
            if (best == null && dist(b.x, b.y, gx, gy) <= 6f) {
                b.path = new int[0];
                b.pathIdx = 0;
                continue;
            }
            if (b.repathT <= 0f || b.pathGoal != goal || b.pathIdx >= b.path.length) {
                b.path = findPath(b.x, b.y, goal);
                b.pathIdx = 0;
                b.pathGoal = goal;
                b.repathT = REPATH_INTERVAL;
            }
            followBuilderPath(b, dt);
        }
    }

    private void followBuilderPath(Builder b, float dt) {
        for (int step = 0; step < 3 && b.pathIdx < b.path.length; step++) {
            int cell = b.path[b.pathIdx];
            int col = cell % GRID_COLS, row = cell / GRID_COLS;
            if (cellOccupied(col, row) && cell != cellIndex(b.x, b.y)) {
                b.pathIdx = b.path.length;   // 路被新建筑挡住，下一帧重寻
                b.repathT = 0f;
                return;
            }
            float tx = (col + 0.5f) * CELL, ty = (row + 0.5f) * CELL;
            float dx = tx - b.x, dy = ty - b.y;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < 3f) { b.pathIdx++; continue; }
            b.aim = (float) Math.atan2(dy, dx);
            float move = BUILDER_SPEED * dt;
            if (move >= d) {
                b.x = tx; b.y = ty;
                b.pathIdx++;
                dt -= d / BUILDER_SPEED;
                if (dt <= 0f) return;
            } else {
                b.x += dx / d * move;
                b.y += dy / d * move;
                return;
            }
        }
    }

    private void updateSites(float dt) {
        for (int i = sites.size() - 1; i >= 0; i--) {
            Site s = sites.get(i);
            int workers = 0;
            for (int j = 0; j < builders.size(); j++) {
                Builder b = builders.get(j);
                if (dist(b.x, b.y, s.x, s.y) <= WORK_REACH) workers++;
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
            setCell(s.col, s.row, CELL_TURRET);
        } else if (s.kind == BUILD_FARM) {
            Farm f = new Farm();
            f.x = s.x; f.y = s.y; f.hp = f.maxHp;
            farms.add(f);
            setCell(s.col, s.row, CELL_FARM);
        } else {
            Wall w = new Wall();
            w.x = s.x; w.y = s.y; w.hp = w.maxHp;
            walls.add(w);
            setCell(s.col, s.row, CELL_WALL);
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
            if (dist(z.x, z.y, base.x, base.y) > DEFEND_RADIUS) continue;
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
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int d = 0; d < 8; d++) {
            int nc = col + NDX[d], nr = row + NDY[d];
            if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
            if (cellOccupied(nc, nr)) continue;
            float dx = NCENTERX(nc) - NCENTERX(col);
            float dy = NCENTERY(nr) - NCENTERY(row);
            float dd = dx * dx + dy * dy;
            if (dd < bestD) { bestD = dd; best = nr * GRID_COLS + nc; }
        }
        if (best >= 0) return best;
        Arrays.fill(bfsSeen, false);
        int head = 0, tail = 0;
        int start = row * GRID_COLS + col;
        bfsQueue[tail++] = start;
        bfsSeen[start] = true;
        while (head < tail) {
            int cur = bfsQueue[head++];
            int cc = cur % GRID_COLS, cr = cur / GRID_COLS;
            for (int d = 0; d < 4; d++) {
                int nc = cc + NDX[d], nr = cr + NDY[d];
                if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
                int ni = nr * GRID_COLS + nc;
                if (bfsSeen[ni]) continue;
                bfsSeen[ni] = true;
                if (!cellOccupied(nc, nr)) return ni;
                bfsQueue[tail++] = ni;
            }
        }
        return -1;
    }

    private static float NCENTERX(int col) { return (col + 0.5f) * CELL; }
    private static float NCENTERY(int row) { return (row + 0.5f) * CELL; }

    /** 从当前位置寻路到目标格，返回格子序列（不含起点，含终点）。 */
    private int[] findPath(float sx, float sy, int goal) {
        int total = GRID_COLS * GRID_ROWS;
        int start = cellIndex(sx, sy);
        if (goal < 0 || goal >= total) return new int[0];
        if (start == goal) return new int[0];

        Arrays.fill(pfG, Float.MAX_VALUE);
        Arrays.fill(pfParent, -1);
        Arrays.fill(pfClosed, false);
        Arrays.fill(pfHeapPos, -1);
        pfHeapCount = 0;

        int goalC = goal % GRID_COLS, goalR = goal / GRID_COLS;
        pfG[start] = 0f;
        pfParent[start] = -1;
        int sdx = start % GRID_COLS - goalC;
        int sdy = start / GRID_COLS - goalR;
        sdx = Math.abs(sdx); sdy = Math.abs(sdy);
        pfF[start] = Math.max(sdx, sdy) + (SQRT2 - 1f) * Math.min(sdx, sdy);
        heapPush(start);

        boolean found = false;
        while (pfHeapCount > 0) {
            int cur = heapPop();
            if (pfClosed[cur]) continue;
            if (cur == goal) { found = true; break; }
            pfClosed[cur] = true;

            int cc = cur % GRID_COLS, cr = cur / GRID_COLS;
            for (int d = 0; d < 8; d++) {
                int nc = cc + NDX[d], nr = cr + NDY[d];
                if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
                int ni = nr * GRID_COLS + nc;
                if (pfClosed[ni]) continue;
                if (ni != start && cellOccupied(nc, nr)) continue;
                if (NDX[d] != 0 && NDY[d] != 0) {
                    // 斜着走时不允许穿墙角
                    if (cellOccupied(cc + NDX[d], cr) || cellOccupied(cc, cr + NDY[d])) continue;
                }
                float stepCost = (NDX[d] != 0 && NDY[d] != 0) ? SQRT2 : 1f;
                float ng = pfG[cur] + stepCost;
                if (ng < pfG[ni]) {
                    pfG[ni] = ng;
                    pfParent[ni] = cur;
                    int ddx = Math.abs(nc - goalC), ddy = Math.abs(nr - goalR);
                    float h = Math.max(ddx, ddy) + (SQRT2 - 1f) * Math.min(ddx, ddy);
                    pfF[ni] = ng + h;
                    if (pfHeapPos[ni] >= 0) heapDecrease(ni);
                    else heapPush(ni);
                }
            }
        }

        if (!found) return new int[0];
        int len = 0;
        for (int c = goal; c != start && c != -1; c = pfParent[c]) len++;
        int[] path = new int[len];
        int idx = len - 1;
        for (int c = goal; c != start && c != -1; c = pfParent[c]) path[idx--] = c;
        return path;
    }

    private void heapPush(int cell) {
        int i = pfHeapCount++;
        pfHeap[i] = cell;
        pfHeapPos[cell] = i;
        heapSiftUp(i);
    }

    private void heapDecrease(int cell) {
        int i = pfHeapPos[cell];
        if (i >= 0) heapSiftUp(i);
    }

    private void heapSiftUp(int i) {
        int cell = pfHeap[i];
        while (i > 0) {
            int p = (i - 1) >> 1;
            int pc = pfHeap[p];
            if (pfF[pc] <= pfF[cell]) break;
            pfHeap[i] = pc;
            pfHeapPos[pc] = i;
            i = p;
        }
        pfHeap[i] = cell;
        pfHeapPos[cell] = i;
    }

    private int heapPop() {
        int top = pfHeap[0];
        pfHeapPos[top] = -1;
        pfHeapCount--;
        if (pfHeapCount > 0) {
            int cell = pfHeap[pfHeapCount];
            pfHeap[0] = cell;
            pfHeapPos[cell] = 0;
            heapSiftDown(0);
        }
        return top;
    }

    private void heapSiftDown(int i) {
        int cell = pfHeap[i];
        int n = pfHeapCount;
        while (true) {
            int left = i * 2 + 1;
            if (left >= n) break;
            int right = left + 1;
            int best = left;
            if (right < n && pfF[pfHeap[right]] < pfF[pfHeap[left]]) best = right;
            int bc = pfHeap[best];
            if (pfF[cell] <= pfF[bc]) break;
            pfHeap[i] = bc;
            pfHeapPos[bc] = i;
            i = best;
        }
        pfHeap[i] = cell;
        pfHeapPos[cell] = i;
    }

    private static int clampInt(int v, int a, int b) {
        return v < a ? a : (v > b ? b : v);
    }

    private float dist(float ax, float ay, float bx, float by) {
        float dx = ax - bx, dy = ay - by;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private boolean naturalBlocked(int col, int row) {
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return true;
        int c = cellGrid[row * GRID_COLS + col];
        return c == CELL_TREE || c == CELL_ROCK;
    }

    private void steerZombie(Zombie z, float dt) {
        float dx = base.x - z.x, dy = base.y - z.y;
        float dlen = (float) Math.sqrt(dx * dx + dy * dy);
        if (dlen < 0.001f) return;
        // 靠近基地时直接冲基地，保证能攻击到基地
        if (dlen < CELL * 1.5f) {
            z.x += dx / dlen * z.speed * dt;
            z.y += dy / dlen * z.speed * dt;
            return;
        }
        int col = cellCol(z.x), row = cellRow(z.y);
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) {
            // 出生在地图外时直接朝基地走，进入地图后再跟随流场
            z.x += dx / dlen * z.speed * dt;
            z.y += dy / dlen * z.speed * dt;
            return;
        }
        int cur = row * GRID_COLS + col;
        int curDist = flowDist[cur];
        if (curDist >= FLOW_INF) {
            z.x += dx / dlen * z.speed * dt;
            z.y += dy / dlen * z.speed * dt;
            return;
        }
        int best = -1, bestDist = curDist;
        for (int k = 0; k < 8; k++) {
            int nc = col + NDX[k], nr = row + NDY[k];
            if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
            if (naturalBlocked(nc, nr)) continue;
            if (NDX[k] != 0 && NDY[k] != 0) {
                if (naturalBlocked(col + NDX[k], row) || naturalBlocked(col, row + NDY[k])) continue;
            }
            int nd = flowDist[nr * GRID_COLS + nc];
            if (nd < bestDist) {
                bestDist = nd;
                best = nr * GRID_COLS + nc;
            }
        }
        if (best < 0) {
            z.x += dx / dlen * z.speed * dt;
            z.y += dy / dlen * z.speed * dt;
            return;
        }
        int bc = best % GRID_COLS, br = best / GRID_COLS;
        float tx = (bc + 0.5f) * CELL, ty = (br + 0.5f) * CELL;
        float mx = tx - z.x, my = ty - z.y;
        float ml = (float) Math.sqrt(mx * mx + my * my);
        if (ml < 0.001f) {
            z.x += dx / dlen * z.speed * dt;
            z.y += dy / dlen * z.speed * dt;
            return;
        }
        z.x += mx / ml * z.speed * dt;
        z.y += my / ml * z.speed * dt;
    }

    private void rebuildCellGrid() {
        Arrays.fill(cellGrid, (byte) 0);
        setCell(cellCol(base.x), cellRow(base.y), CELL_BASE);
        for (int i = 0; i < obstacles.size(); i++) {
            Obstacle o = obstacles.get(i);
            setCell(o.col, o.row, o.kind == OBSTACLE_TREE ? CELL_TREE : CELL_ROCK);
        }
        for (int i = 0; i < walls.size(); i++) {
            Wall w = walls.get(i);
            setCell(cellCol(w.x), cellRow(w.y), CELL_WALL);
        }
        for (int i = 0; i < turrets.size(); i++) {
            Turret t = turrets.get(i);
            setCell(cellCol(t.x), cellRow(t.y), CELL_TURRET);
        }
        for (int i = 0; i < farms.size(); i++) {
            Farm f = farms.get(i);
            setCell(cellCol(f.x), cellRow(f.y), CELL_FARM);
        }
        for (int i = 0; i < sites.size(); i++) {
            Site s = sites.get(i);
            setCell(s.col, s.row, CELL_SITE);
        }
    }

    private void recomputeFlowField() {
        Arrays.fill(flowDist, FLOW_INF);
        int total = GRID_COLS * GRID_ROWS;
        int[] queue = new int[total];
        int baseCol = cellCol(base.x), baseRow = cellRow(base.y);
        int start = baseRow * GRID_COLS + baseCol;
        int head = 0, tail = 0;
        flowDist[start] = 0;
        queue[tail++] = start;
        while (head < tail) {
            int cur = queue[head++];
            int cc = cur % GRID_COLS, cr = cur / GRID_COLS;
            int cd = flowDist[cur];
            for (int k = 0; k < 8; k++) {
                int nc = cc + NDX[k], nr = cr + NDY[k];
                if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
                if (naturalBlocked(nc, nr)) continue;
                if (NDX[k] != 0 && NDY[k] != 0) {
                    if (naturalBlocked(cc + NDX[k], cr) || naturalBlocked(cc, cr + NDY[k])) continue;
                }
                int ni = nr * GRID_COLS + nc;
                if (flowDist[ni] != FLOW_INF) continue;
                flowDist[ni] = cd + 1;
                queue[tail++] = ni;
            }
        }
        flowDirty = false;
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

            steerZombie(z, dt);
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
        for (Iterator<Wall> it = walls.iterator(); it.hasNext(); ) {
            Wall s = it.next();
            if (s.dead) {
                burst(s.x, s.y, COL_DIM, 8);
                setCell(cellCol(s.x), cellRow(s.y), CELL_EMPTY);
                it.remove();
            } else {
                s.flash = Math.max(0f, s.flash - 0.08f);
            }
        }
        for (Iterator<Turret> it = turrets.iterator(); it.hasNext(); ) {
            Turret s = it.next();
            if (s.dead) {
                burst(s.x, s.y, COL_DIM, 8);
                setCell(cellCol(s.x), cellRow(s.y), CELL_EMPTY);
                it.remove();
            } else {
                s.flash = Math.max(0f, s.flash - 0.08f);
            }
        }
        for (Iterator<Farm> it = farms.iterator(); it.hasNext(); ) {
            Farm s = it.next();
            if (s.dead) {
                burst(s.x, s.y, COL_DIM, 8);
                setCell(cellCol(s.x), cellRow(s.y), CELL_EMPTY);
                it.remove();
            } else {
                s.flash = Math.max(0f, s.flash - 0.08f);
            }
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

    // ---- 建造 / 采集 ----
    public static int costWood(int kind) {
        if (kind == BUILD_TURRET) return COST_TURRET_WOOD;
        if (kind == BUILD_FARM) return COST_FARM_WOOD;
        if (kind == BUILD_WALL) return COST_WALL_WOOD;
        return 0;
    }

    public static int costStone(int kind) {
        if (kind == BUILD_TURRET) return COST_TURRET_STONE;
        if (kind == BUILD_REPAIR) return COST_REPAIR_STONE;
        return 0;
    }

    public void build(int kind) {
        if (mode != MODE_PLAY) return;
        if (kind == BUILD_REPAIR) {
            if (stone < COST_REPAIR_STONE) { say("石材不够"); return; }
            if (base.hp >= base.maxHp) { say("基地完好"); return; }
            stone -= COST_REPAIR_STONE;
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

    private void setCell(int col, int row, int code) {
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return;
        cellGrid[row * GRID_COLS + col] = (byte) code;
    }

    /** 该格子的内容（基地 / 建筑 / 工地 / 树 / 石头 / 空地）。 */
    public int cellContent(int col, int row) {
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return CELL_EMPTY;
        return cellGrid[row * GRID_COLS + col];
    }

    /** 该格子上是否已有东西（建筑、基地、工地、树或石头）。 */
    public boolean cellOccupied(int col, int row) {
        return cellContent(col, row) != CELL_EMPTY;
    }

    /** 空地才可以选建筑；现在整张地图都可以建造。 */
    public boolean cellBuildable(int col, int row) {
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return false;
        return cellContent(col, row) == CELL_EMPTY;
    }

    /** 在指定格子上放置工地。 */
    public boolean buildAt(int col, int row, int kind) {
        if (mode != MODE_PLAY) return false;
        if (kind != BUILD_TURRET && kind != BUILD_FARM && kind != BUILD_WALL) return false;
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) { say("点到地图外"); return false; }
        if (cellOccupied(col, row)) { say("这格已经有东西"); return false; }
        int cw = costWood(kind), cs = costStone(kind);
        if (wood < cw || stone < cs) { say("材料不够"); return false; }
        if (kind == BUILD_TURRET && turrets.size() + countSites(BUILD_TURRET) >= MAX_TURRETS) { say("炮塔已满 " + MAX_TURRETS); return false; }
        if (kind == BUILD_FARM && farms.size() + countSites(BUILD_FARM) >= MAX_FARMS) { say("农田已满 " + MAX_FARMS); return false; }
        if (kind == BUILD_WALL && walls.size() + countSites(BUILD_WALL) >= MAX_WALLS) { say("路障已满 " + MAX_WALLS); return false; }

        Site s = new Site();
        s.kind = kind;
        s.col = col; s.row = row;
        s.x = (col + 0.5f) * CELL;
        s.y = (row + 0.5f) * CELL;
        s.work = kind == BUILD_TURRET ? WORK_TURRET
                : kind == BUILD_FARM ? WORK_FARM : WORK_WALL;
        sites.add(s);
        setCell(col, row, CELL_SITE);
        wood -= cw;
        stone -= cs;
        say("工人前往施工");
        return true;
    }

    /** 点击树木或石头采集资源。 */
    public boolean harvestAt(int col, int row) {
        if (mode != MODE_PLAY) return false;
        int content = cellContent(col, row);
        if (content != CELL_TREE && content != CELL_ROCK) {
            say("这里没有可采集的资源");
            return false;
        }
        for (int i = 0; i < obstacles.size(); i++) {
            Obstacle o = obstacles.get(i);
            if (o.col != col || o.row != row) continue;
            obstacles.remove(i);
            setCell(col, row, CELL_EMPTY);
            if (content == CELL_TREE) {
                wood += TREE_WOOD;
                burst(o.x, o.y, COL_OK, 8);
                say("木材 +" + TREE_WOOD);
            } else {
                stone += ROCK_STONE;
                burst(o.x, o.y, COL_DIM, 8);
                say("石材 +" + ROCK_STONE);
            }
            flowDirty = true;
            return true;
        }
        return false;
    }

    public int refundWood(int col, int row) {
        int content = cellContent(col, row);
        if (content == CELL_WALL) return COST_WALL_WOOD / 2;
        if (content == CELL_TURRET) return COST_TURRET_WOOD / 2;
        if (content == CELL_FARM) return COST_FARM_WOOD / 2;
        if (content == CELL_SITE) {
            for (int i = 0; i < sites.size(); i++) {
                Site s = sites.get(i);
                if (s.col == col && s.row == row) return costWood(s.kind);
            }
        }
        return 0;
    }

    public int refundStone(int col, int row) {
        int content = cellContent(col, row);
        if (content == CELL_TURRET) return COST_TURRET_STONE / 2;
        if (content == CELL_SITE) {
            for (int i = 0; i < sites.size(); i++) {
                Site s = sites.get(i);
                if (s.col == col && s.row == row) return costStone(s.kind);
            }
        }
        return 0;
    }

    /** 拆除已有建筑；工地则取消施工并全额返还。 */
    public boolean demolishAt(int col, int row) {
        if (mode != MODE_PLAY) return false;
        int content = cellContent(col, row);
        if (content == CELL_BASE) { say("基地不能拆"); return false; }
        if (content == CELL_TREE || content == CELL_ROCK) { say("树木石头请先采集"); return false; }
        for (int i = 0; i < walls.size(); i++) {
            Wall w = walls.get(i);
            if (cellCol(w.x) == col && cellRow(w.y) == row) {
                walls.remove(i);
                setCell(col, row, CELL_EMPTY);
                int rw = COST_WALL_WOOD / 2;
                wood += rw;
                burst(w.x, w.y, COL_DIM, 8);
                say("路障已拆除 +木" + rw);
                return true;
            }
        }
        for (int i = 0; i < turrets.size(); i++) {
            Turret t = turrets.get(i);
            if (cellCol(t.x) == col && cellRow(t.y) == row) {
                turrets.remove(i);
                setCell(col, row, CELL_EMPTY);
                int rw = COST_TURRET_WOOD / 2, rs = COST_TURRET_STONE / 2;
                wood += rw; stone += rs;
                burst(t.x, t.y, COL_DIM, 8);
                say("炮塔已拆除 +木" + rw + " 石" + rs);
                return true;
            }
        }
        for (int i = 0; i < farms.size(); i++) {
            Farm f = farms.get(i);
            if (cellCol(f.x) == col && cellRow(f.y) == row) {
                farms.remove(i);
                setCell(col, row, CELL_EMPTY);
                int rw = COST_FARM_WOOD / 2;
                wood += rw;
                burst(f.x, f.y, COL_DIM, 8);
                say("农田已拆除 +木" + rw);
                return true;
            }
        }
        for (int i = 0; i < sites.size(); i++) {
            Site s = sites.get(i);
            if (s.col == col && s.row == row) {
                int rw = costWood(s.kind), rs = costStone(s.kind);
                sites.remove(i);
                setCell(col, row, CELL_EMPTY);
                wood += rw; stone += rs;
                burst(s.x, s.y, COL_DIM, 8);
                say("已取消施工 +木" + rw + (rs > 0 ? " 石" + rs : ""));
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
    private static final int SAVE_VERSION = 2;

    public byte[] saveState() {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeInt(SAVE_MAGIC);
            out.writeInt(SAVE_VERSION);
            out.writeFloat(wood);
            out.writeFloat(stone);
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

            out.writeInt(obstacles.size());
            for (int i = 0; i < obstacles.size(); i++) {
                Obstacle o = obstacles.get(i);
                out.writeInt(o.row * GRID_COLS + o.col);
                out.writeByte(o.kind);
                out.writeByte(o.variant);
            }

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
                out.writeFloat(z.cd); out.writeInt(z.scoreValue); out.writeFloat(z.wob);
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
            sites.clear(); builders.clear(); units.clear(); obstacles.clear();
            queue.clear(); particles.clear(); texts.clear(); tracers.clear();

            wood = in.readFloat();
            stone = in.readFloat();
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
                int idx = in.readInt();
                int kind = in.readByte();
                int variant = in.readByte();
                Obstacle o = new Obstacle();
                o.kind = kind;
                o.variant = variant;
                o.col = idx % GRID_COLS;
                o.row = idx / GRID_COLS;
                o.x = (o.col + 0.5f) * CELL;
                o.y = (o.row + 0.5f) * CELL;
                obstacles.add(o);
            }

            n = in.readInt();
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
                z.cd = in.readFloat(); z.scoreValue = in.readInt(); z.wob = in.readFloat();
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
            rebuildCellGrid();
            recomputeFlowField();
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
