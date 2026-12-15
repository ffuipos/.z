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

    // 地图：100 x 101 个正方形格子，每格 50 单位；初始营地在正中间
    public static final float CELL = 50f;
    public static final int GRID_COLS = 100;
    public static final int GRID_ROWS = 101;
    public static final int CAMP_COL = GRID_COLS / 2;
    public static final int CAMP_ROW = GRID_ROWS / 2;
    public static final float W = CELL * GRID_COLS;
    public static final float H = CELL * GRID_ROWS;
    public static final float CAMP_X = (CAMP_COL + 0.5f) * CELL;
    public static final float CAMP_Y = (CAMP_ROW + 0.5f) * CELL;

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
    private static final float DEFEND_RADIUS = 950f;

    // 营地 / 中央政府周围 12 个待命点（格子偏移）
    private static final int[][] UNIT_POSTS = {
            {0, -2}, {2, 0}, {0, 2}, {-2, 0},
            {1, -2}, {2, -1}, {1, 2}, {2, 1},
            {-1, 2}, {-2, 1}, {-1, -2}, {-2, -1}
    };

    private static final float GOV_R = 25f;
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
    public static final int COST_CITY_WALL_WOOD = 8;
    public static final int COST_CITY_WALL_STONE = 6;
    public static final int COST_GATE_WOOD = 10;
    public static final int COST_GATE_STONE = 6;

    public static final float CITY_WALL_HP = 160f;
    public static final float GATE_HP = 110f;

    public static final int BUILD_TURRET = 0;
    public static final int BUILD_FARM = 1;
    public static final int BUILD_CITY_WALL = 2;
    public static final int BUILD_GATE = 3;
    public static final int BUILD_GOVERNMENT = 4;

    // 格子里的内容（同时作为 cellGrid 里的编号）
    public static final int CELL_EMPTY = 0;
    public static final int CELL_GOV = 1;
    public static final int CELL_WALL = 2;
    public static final int CELL_TURRET = 3;
    public static final int CELL_FARM = 4;
    public static final int CELL_SITE = 5;
    public static final int CELL_TREE = 6;
    public static final int CELL_ROCK = 7;
    public static final int CELL_RIVER = 8;
    public static final int CELL_MOUNTAIN = 9;
    public static final int CELL_BRIDGE = 10;
    public static final int CELL_GATE = 11;

    public static final int OBSTACLE_TREE = 0;
    public static final int OBSTACLE_ROCK = 1;

    public static final int TERRAIN_RIVER = 0;
    public static final int TERRAIN_BRIDGE = 1;
    public static final int TERRAIN_MOUNTAIN = 2;

    // 僵尸 AI 状态 / 目标类型
    public static final int AI_WANDER = 0;
    public static final int AI_CHASE = 1;
    public static final int TARGET_NONE = 0;
    public static final int TARGET_GOV = 1;
    public static final int TARGET_UNIT = 2;
    public static final int TARGET_BUILDER = 3;

    private static final int MAX_ZOMBIES = 140;
    private static final int INITIAL_ZOMBIES = 10;
    private static final int HORDE_MIN_DAYS = 7;
    private static final int HORDE_MAX_DAYS = 12;
    private static final int HORDE_BASE_SIZE = 22;
    private static final float ZOMBIE_SIGHT = 390f;
    private static final float SCREAM_RADIUS = 700f;
    private static final float SCREAM_COOLDOWN = 6f;
    public static final float SCREAM_TIME = 0.85f;
    private static final float ZOMBIE_LOSE_MULT = 2.2f;
    private static final float ZOMBIE_MEMORY = 3.5f;
    private static final float BUILDER_HP = 60f;

    // 一天 3 分钟：白天僵尸零星来袭，最后一段时间入夜，攻势加强
    public static final float DAY_LENGTH = 180f;
    public static final float NIGHT_START = 0.68f;   // 一天的 68% 后入夜

    // 建筑工人：会把材料搬到位并施工，建筑需要时间才能建成
    public static final int START_BUILDERS = 2;
    public static final int MAX_BUILDERS = 6;
    public static final float BUILDER_SPEED = 92f;
    private static final float WORK_REACH = CELL * 1.5f;
    public static final float WORK_CITY_WALL = 8f;   // 工人工时
    public static final float WORK_GATE = 9f;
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
        // AI
        public int aiState = AI_WANDER;
        public int targetKind = TARGET_NONE;
        public Unit targetUnit;
        public Builder targetBuilder;
        public boolean horde;
        public float sightT;
        public float screamT;
        public float screamCd;
        public float loseT;
        public int[] path = new int[0];
        public int pathIdx, pathGoal = -1;
        public float repathT;
        public int wanderGoal = -1;
        public float wanderT;
    }

    /** 城墙 / 城门：kind 区分。城门允许己方人物通过，僵尸仍会撞上并攻击。 */
    public static class Wall {
        public float x, y, r = STRUCT_R, hp, maxHp = CITY_WALL_HP, flash;
        public int kind = BUILD_CITY_WALL;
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
        public float hp = BUILDER_HP, maxHp = BUILDER_HP, flash;
        public boolean dead;
        public Site target;
        public int[] path = new int[0];
        public int pathIdx, pathGoal = -1;
        public float repathT;
        public boolean manualOrder;
        public int orderGoal = -1;
    }

    /** 地形格：河流、石桥或山地。 */
    public static class TerrainCell {
        public int kind;        // TERRAIN_RIVER / TERRAIN_BRIDGE / TERRAIN_MOUNTAIN
        public int col, row, variant;
        public float x, y;
    }

    /** 中央政府：唯一、玩家选址、建成后不可摧毁。 */
    public static class Government {
        public float x, y, r = GOV_R;
        public int col, row;
        public float pulse;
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
        public boolean manualOrder;
        public int orderGoal = -1;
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
    public final ArrayList<TerrainCell> terrain = new ArrayList<>();
    public final ArrayList<Particle> particles = new ArrayList<>();
    public final ArrayList<FloatText> texts = new ArrayList<>();
    public final ArrayList<Tracer> tracers = new ArrayList<>();
    private final ArrayList<float[]> queue = new ArrayList<>(); // {type, hpMul, spMul, delay}

    public Government government;
    public float clock;
    public int nextHordeDay = 7;
    public float hordeFlash;

    public int mode = MODE_MENU;
    public float wood = START_WOOD;
    public float stone = START_STONE;
    public int kills, day, best;
    public int population = START_POP;
    public float food = START_FOOD;
    public float starveT;
    public String overTitle = "无人幸存";
    public float score;
    public float dayT;              // 当天已过秒数
    public boolean night;
    public int builderCount = START_BUILDERS;
    private float spawnAcc;
    private float spawnRate;
    public int buildMode = -1;   // -1 无 / 0 炮塔 / 1 农田 / 2 城墙 / 3 城门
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
        government = null;
        zombies.clear(); walls.clear(); turrets.clear(); farms.clear();
        sites.clear(); builders.clear(); units.clear(); obstacles.clear();
        terrain.clear();
        particles.clear(); texts.clear(); tracers.clear(); queue.clear();
        Arrays.fill(cellGrid, (byte) 0);
        wood = START_WOOD; stone = START_STONE;
        kills = 0; score = 0; day = 1;
        population = START_POP; food = START_FOOD; starveT = 0f;
        overTitle = "无人幸存";
        dayT = 0f; night = false; builderCount = START_BUILDERS; spawnAcc = 0f;
        buildMode = -1; mode = MODE_MENU; shake = 0f; spawnCounter = 0;
        clock = 0f; hordeFlash = 0f;
        nextHordeDay = HORDE_MIN_DAYS + rnd.nextInt(HORDE_MAX_DAYS - HORDE_MIN_DAYS + 1);
        generateTerrain();
        generateObstacles();
        for (int i = 0; i < builderCount; i++) {
            Builder b = new Builder();
            b.x = CAMP_X + rnd(-18f, 18f);
            b.y = CAMP_Y + 34f + rnd(-8f, 8f);
            b.phase = rnd(0f, 6.28f);
            builders.add(b);
        }
        // 初始守军：2 战士 + 2 弓手，先在中央营地集结
        spawnUnit(UNIT_WARRIOR);
        spawnUnit(UNIT_ARCHER);
        spawnUnit(UNIT_WARRIOR);
        spawnUnit(UNIT_ARCHER);
        flowDirty = true;
        recomputeFlowField();
    }

    /** 中央政府存在时的位置，否则中央营地位置。 */
    public float settlementX() { return government != null ? government.x : CAMP_X; }
    public float settlementY() { return government != null ? government.y : CAMP_Y; }
    public int settlementCol() { return government != null ? government.col : CAMP_COL; }
    public int settlementRow() { return government != null ? government.row : CAMP_ROW; }

    private boolean inCampClear(int col, int row, int radius) {
        int dx = col - CAMP_COL, dy = row - CAMP_ROW;
        return dx * dx + dy * dy <= radius * radius;
    }

    private void addTerrain(int cellCode, int col, int row, int variant) {
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return;
        int idx = row * GRID_COLS + col;
        if (cellGrid[idx] != CELL_EMPTY) return;
        cellGrid[idx] = (byte) cellCode;
        TerrainCell t = new TerrainCell();
        t.kind = cellCode == CELL_RIVER ? TERRAIN_RIVER
                : cellCode == CELL_BRIDGE ? TERRAIN_BRIDGE : TERRAIN_MOUNTAIN;
        t.col = col; t.row = row; t.variant = variant;
        t.x = (col + 0.5f) * CELL;
        t.y = (row + 0.5f) * CELL;
        terrain.add(t);
    }

    /** 生成一条纵向蜿蜒河流（含石桥）和若干山地。 */
    private void generateTerrain() {
        boolean leftSide = rnd.nextBoolean();
        int count = 4 + rnd.nextInt(2);              // 4~5 座桥
        boolean[] bridgeRows = new boolean[GRID_ROWS];
        int last = -10;
        for (int k = 1; k <= count; k++) {
            int row = (int) ((long) k * GRID_ROWS / (count + 1)) + rnd.nextInt(7) - 3;
            row = clampInt(row, 4, GRID_ROWS - 5);
            while (row - last < 5) row++;
            row = Math.min(row, GRID_ROWS - 5);
            bridgeRows[row] = true;
            last = row;
        }

        int center = leftSide ? 18 + rnd.nextInt(18) : 64 + rnd.nextInt(18);
        int dir = rnd.nextBoolean() ? 1 : -1;
        for (int row = 0; row < GRID_ROWS; row++) {
            if (row > 0 && rnd.nextFloat() < 0.55f) center += dir;
            if (rnd.nextFloat() < 0.16f) dir = -dir;
            if (leftSide) center = clampInt(center, 14, 40);
            else center = clampInt(center, 58, 85);
            for (int dc = 0; dc < 2; dc++) {
                int col = center + dc;
                if (inCampClear(col, row, 7)) continue;
                if (bridgeRows[row]) addTerrain(CELL_BRIDGE, col, row, 0);
                else addTerrain(CELL_RIVER, col, row, rnd.nextInt(2));
            }
        }

        int clusters = 5 + rnd.nextInt(4);          // 5~8 片山地
        for (int k = 0; k < clusters; k++) {
            int cx = 0, cy = 0;
            boolean found = false;
            for (int attempt = 0; attempt < 60; attempt++) {
                cx = rnd.nextInt(GRID_COLS);
                cy = rnd.nextInt(GRID_ROWS);
                if (inCampClear(cx, cy, 9)) continue;
                found = true;
                break;
            }
            if (!found) continue;
            int rx = 2 + rnd.nextInt(4);
            int ry = 2 + rnd.nextInt(4);
            for (int row = cy - ry; row <= cy + ry; row++) {
                for (int col = cx - rx; col <= cx + rx; col++) {
                    if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) continue;
                    if (inCampClear(col, row, 7)) continue;
                    float nx = (col - cx) / (float) rx;
                    float ny = (row - cy) / (float) ry;
                    if (nx * nx + ny * ny > 1.05f) continue;
                    if (rnd.nextFloat() < 0.10f) continue;
                    addTerrain(CELL_MOUNTAIN, col, row, rnd.nextInt(2));
                }
            }
        }
    }

    private void generateObstacles() {
        for (int row = 0; row < GRID_ROWS; row++) {
            for (int col = 0; col < GRID_COLS; col++) {
                if (inCampClear(col, row, 4)) continue;
                int idx = row * GRID_COLS + col;
                if (cellGrid[idx] != CELL_EMPTY) continue;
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
                cellGrid[idx] = (byte) code;
            }
        }
    }

    public void start() {
        reset();
        mode = MODE_PLAY;
        flowDirty = true;
        spawnInitialZombies();
    }

    public float clamp(float v, float a, float b) {
        return v < a ? a : (v > b ? b : v);
    }

    private float rnd(float a, float b) {
        return a + rnd.nextFloat() * (b - a);
    }

    private void say(String s) {
        FloatText t = new FloatText();
        t.text = s; t.x = settlementX(); t.y = settlementY() - 44f; t.t = 1.5f; t.max = 1.5f;
        texts.add(t);
    }

    /** 给界面调用：在营地上方飘一条提示。 */
    public void hint(String s) { say(s); }

    private void sayAt(float x, float y, String s) {
        FloatText t = new FloatText();
        t.text = s; t.x = x; t.y = y - 30f; t.t = 1.5f; t.max = 1.5f;
        texts.add(t);
    }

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
    private int randomZombieType(int d) {
        int t = 0;
        if (d >= 2 && rnd.nextFloat() < Math.min(0.12f + d * 0.05f, 0.42f)) t = 1;
        if (d >= 3 && rnd.nextFloat() < Math.min(0.05f + d * 0.04f, 0.28f)) t = 2;
        return t;
    }

    private float dayHpMul(int d) { return 1f + (d - 1) * 0.18f; }
    private float daySpeedMul(int d) { return Math.min(1f + (d - 1) * 0.03f, 1.5f); }

    private void dayPlan(int d) {
        int count = Math.round(7 + d * 7f);
        float hpMul = dayHpMul(d);
        float spMul = daySpeedMul(d);
        queue.clear();
        for (int i = 0; i < count; i++) {
            int t = randomZombieType(d);
            queue.add(new float[]{t, hpMul, spMul, rnd(0.25f, 0.9f)});
        }
        spawnRate = count / DAY_LENGTH;
    }

    private int randomWalkableCell() {
        for (int attempt = 0; attempt < 800; attempt++) {
            int col = rnd.nextInt(GRID_COLS), row = rnd.nextInt(GRID_ROWS);
            if (cellWalkable(col, row)) return row * GRID_COLS + col;
        }
        return -1;
    }

    private int randomWalkableCellAwayFrom(float cx, float cy, float minDist) {
        for (int attempt = 0; attempt < 900; attempt++) {
            int col = rnd.nextInt(GRID_COLS), row = rnd.nextInt(GRID_ROWS);
            if (!cellWalkable(col, row)) continue;
            float x = (col + 0.5f) * CELL, y = (row + 0.5f) * CELL;
            if (dist(x, y, cx, cy) < minDist) continue;
            return row * GRID_COLS + col;
        }
        return randomWalkableCell();
    }

    private int randomWalkableCellAround(float cx, float cy, float minR, float maxR) {
        for (int attempt = 0; attempt < 220; attempt++) {
            float a = rnd(0f, 6.2832f);
            float rr = rnd(minR, maxR);
            int col = cellCol(cx + (float) Math.cos(a) * rr);
            int row = cellRow(cy + (float) Math.sin(a) * rr);
            if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) continue;
            if (cellWalkable(col, row)) return row * GRID_COLS + col;
        }
        return randomWalkableCellAroundFallback(cx, cy);
    }

    private int randomWalkableCellAroundFallback(float cx, float cy) {
        int cc = clampInt(cellCol(cx), 0, GRID_COLS - 1);
        int cr = clampInt(cellRow(cy), 0, GRID_ROWS - 1);
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int row = 0; row < GRID_ROWS; row++) {
            for (int col = 0; col < GRID_COLS; col++) {
                if (!cellWalkable(col, row)) continue;
                float dx = col - cc, dy = row - cr;
                float dd = dx * dx + dy * dy;
                if (dd < bestD) { bestD = dd; best = row * GRID_COLS + col; }
            }
        }
        return best;
    }

    private int randomWalkableEdgeCell() {
        for (int attempt = 0; attempt < 400; attempt++) {
            int side = rnd.nextInt(4);
            int col, row;
            if (side == 0) { col = rnd.nextInt(GRID_COLS); row = 0; }
            else if (side == 1) { col = GRID_COLS - 1; row = rnd.nextInt(GRID_ROWS); }
            else if (side == 2) { col = rnd.nextInt(GRID_COLS); row = GRID_ROWS - 1; }
            else { col = 0; row = rnd.nextInt(GRID_ROWS); }
            if (cellWalkable(col, row)) return row * GRID_COLS + col;
        }
        return randomWalkableCell();
    }

    private Zombie createZombie(int type, float hpMul, float spMul, float x, float y, boolean horde) {
        Zombie z = new Zombie();
        z.type = type;
        z.x = x; z.y = y;
        z.horde = horde;
        float hp, speed, dmg, rate;
        int scr;
        if (type == 0) { hp = 24f; speed = 36f; dmg = 9f; rate = 1.0f; z.r = 11f; scr = 3; }
        else if (type == 1) { hp = 15f; speed = 68f; dmg = 7f; rate = 0.7f; z.r = 9f; scr = 2; }
        else { hp = 88f; speed = 23f; dmg = 20f; rate = 1.2f; z.r = 16f; scr = 8; }
        z.maxHp = hp * hpMul; z.hp = z.maxHp;
        z.speed = speed * spMul;
        z.dmg = dmg * (1f + (day - 1) * 0.04f);
        z.rate = rate;
        z.scoreValue = scr;
        z.cd = rnd(0.2f, 0.9f);
        z.wob = rnd(0f, 6.28f);
        z.sightT = rnd(0.05f, 0.35f);
        z.screamT = 0f;
        z.screamCd = horde ? rnd(1.5f, 3f) : 0f;
        z.wanderGoal = -1;
        z.wanderT = rnd(0.1f, 1.4f);
        z.aiState = AI_WANDER;
        zombies.add(z);
        return z;
    }

    /** 日常刷怪：在当前中央政府 / 中央营地周围荒野出现。 */
    private void addZombie(float[] q) {
        int type = (int) q[0];
        int cell = randomWalkableCellAround(settlementX(), settlementY(), CELL * 8f, CELL * 26f);
        if (cell < 0) return;
        float x = (cell % GRID_COLS + 0.5f) * CELL;
        float y = (cell / GRID_COLS + 0.5f) * CELL;
        createZombie(type, q[1], q[2], x, y, false);
    }

    /** 新游戏开始时，僵尸随机分布在地图上。 */
    private void spawnInitialZombies() {
        for (int i = 0; i < INITIAL_ZOMBIES; i++) {
            int cell = randomWalkableCellAwayFrom(CAMP_X, CAMP_Y, CELL * 8f);
            if (cell < 0) continue;
            float x = (cell % GRID_COLS + 0.5f) * CELL;
            float y = (cell / GRID_COLS + 0.5f) * CELL;
            createZombie(randomZombieType(day), dayHpMul(day), daySpeedMul(day), x, y, false);
        }
    }

    /** 尸潮：从地图边缘成群出现，并会循着人烟向中央政府 / 人员压来。 */
    private void triggerHorde() {
        int desired = HORDE_BASE_SIZE + day * 2;
        int count = Math.min(desired, MAX_ZOMBIES - zombies.size());
        if (count < 0) count = 0;
        for (int i = 0; i < count; i++) {
            int cell = randomWalkableEdgeCell();
            if (cell < 0) continue;
            float x = (cell % GRID_COLS + 0.5f) * CELL;
            float y = (cell / GRID_COLS + 0.5f) * CELL;
            Zombie z = createZombie(randomZombieType(day), dayHpMul(day), daySpeedMul(day), x, y, true);
            assignHordeTarget(z);
        }
        hordeFlash = 6f;
        shake = 4f;
        say("尸潮爆发！");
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

    private void hurtBuilder(Builder b, float dmg) {
        if (b.dead) return;
        b.hp -= dmg;
        b.flash = 1f;
        burst(b.x, b.y, COL_WARN, 3);
        if (b.hp <= 0) {
            b.hp = 0;
            b.dead = true;
            burst(b.x, b.y, COL_DANGER, 8);
            sayAt(b.x, b.y, "工人阵亡");
        }
    }

    private void cleanupBuilders() {
        for (int i = builders.size() - 1; i >= 0; i--) {
            if (builders.get(i).dead) builders.remove(i);
        }
        builderCount = builders.size();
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

    /** 玩家手动命令单位移动到世界坐标附近的可走格子。 */
    public boolean orderMove(Unit u, float x, float y) {
        if (mode != MODE_PLAY || u == null || u.dead) return false;
        int goal = nearestFreeCell(cellCol(x), cellRow(y));
        if (goal < 0) return false;
        u.manualOrder = true;
        u.orderGoal = goal;
        u.path = new int[0];
        u.pathIdx = 0;
        u.pathGoal = -1;
        u.repathT = 0f;
        u.target = null;
        return true;
    }

    /** 玩家手动命令工人移动到世界坐标附近的可走格子。 */
    public boolean orderMove(Builder b, float x, float y) {
        if (mode != MODE_PLAY || b == null || b.dead) return false;
        int goal = nearestFreeCell(cellCol(x), cellRow(y));
        if (goal < 0) return false;
        b.manualOrder = true;
        b.orderGoal = goal;
        b.path = new int[0];
        b.pathIdx = 0;
        b.pathGoal = -1;
        b.repathT = 0f;
        return true;
    }

    private void losePopulation() {
        if (population <= 0) return;
        population--;
        burst(settlementX(), settlementY(), COL_WARN, 8);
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
        clock += dt;
        if (government != null) government.pulse += dt;
        hordeFlash = Math.max(0f, hordeFlash - dt);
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
        while (spawnAcc >= 1f && !queue.isEmpty() && zombies.size() < MAX_ZOMBIES) {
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

        boolean grew = false;
        if (population < POP_CAP && food >= 12f) {
            population++;
            grew = true;
        }
        // 每天补充一名工人直到上限；工人被僵尸杀死后也能逐渐补回来
        if (builders.size() < MAX_BUILDERS && builders.size() < population) {
            Builder b = new Builder();
            b.x = settlementX() + rnd(-18f, 18f);
            b.y = settlementY() + 30f;
            b.phase = rnd(0f, 6.28f);
            builders.add(b);
            builderCount = builders.size();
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
        for (int i = 0; i < builders.size(); i++) {
            Builder b = builders.get(i);
            if (!b.dead) b.hp = b.maxHp;
        }
        say("第 " + day + " 天结束 · 木+" + woodBonus + " 石+" + stoneBonus
                + (grew ? " · 收留 1 人" : ""));
        day++;
        if (day >= nextHordeDay) {
            triggerHorde();
            nextHordeDay = day + HORDE_MIN_DAYS + rnd.nextInt(HORDE_MAX_DAYS - HORDE_MIN_DAYS + 1);
        }
    }

    // ---- 建造：工人施工 ----
    private void updateBuilders(float dt) {
        for (int i = 0; i < builders.size(); i++) {
            Builder b = builders.get(i);
            if (b.dead) continue;
            b.phase += dt * 4f;
            b.flash = Math.max(0f, b.flash - dt * 4f);
            b.repathT -= dt;

            if (b.manualOrder) {
                int goal = b.orderGoal;
                if (goal < 0) {
                    b.manualOrder = false;
                } else {
                    int gc = goal % GRID_COLS, gr = goal / GRID_COLS;
                    if (cellBlocksUnits(gc, gr)) {
                        int ng = nearestFreeCell(gc, gr);
                        if (ng >= 0) {
                            b.orderGoal = ng;
                            goal = ng;
                            gc = goal % GRID_COLS;
                            gr = goal / GRID_COLS;
                        } else {
                            b.manualOrder = false;
                        }
                    }
                    if (b.manualOrder) {
                        float gx = (gc + 0.5f) * CELL, gy = (gr + 0.5f) * CELL;
                        if (dist(b.x, b.y, gx, gy) <= 6f) {
                            b.manualOrder = false;
                            b.path = new int[0];
                            b.pathIdx = 0;
                            b.pathGoal = -1;
                            continue;
                        }
                        if (b.repathT <= 0f || b.pathGoal != goal || b.pathIdx >= b.path.length) {
                            b.path = findPath(b.x, b.y, goal);
                            if (b.path.length == 0) {
                                b.manualOrder = false;
                                b.pathIdx = 0;
                                b.pathGoal = -1;
                                b.repathT = 0f;
                                continue;
                            }
                            b.pathIdx = 0;
                            b.pathGoal = goal;
                            b.repathT = REPATH_INTERVAL;
                        }
                        followBuilderPath(b, dt);
                        continue;
                    }
                }
            }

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
                // 没活儿就回中央政府 / 中央营地附近待命
                int idleCol = settlementCol() + (i % 4 - 2);
                int idleRow = settlementRow() + 2;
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
            if (cellBlocksUnits(col, row) && cell != cellIndex(b.x, b.y)) {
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
                if (b.dead) continue;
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
            w.kind = s.kind;
            w.x = s.x; w.y = s.y;
            w.maxHp = s.kind == BUILD_GATE ? GATE_HP : CITY_WALL_HP;
            w.hp = w.maxHp;
            walls.add(w);
            setCell(s.col, s.row, s.kind == BUILD_GATE ? CELL_GATE : CELL_WALL);
        }
        burst(s.x, s.y, COL_OK, 8);
        String built = s.kind == BUILD_TURRET ? "炮塔建成"
                : s.kind == BUILD_FARM ? "农田建成"
                : s.kind == BUILD_GATE ? "城门建成" : "城墙建成";
        sayAt(s.x, s.y, built);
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
        int campCol = settlementCol(), campRow = settlementRow();
        int chosen = -1;
        for (int attempt = 0; attempt < UNIT_POSTS.length; attempt++) {
            int postIndex = (spawnCounter + attempt) % UNIT_POSTS.length;
            int[] post = UNIT_POSTS[postIndex];
            int wantCol = clampInt(campCol + post[0], 0, GRID_COLS - 1);
            int wantRow = clampInt(campRow + post[1], 0, GRID_ROWS - 1);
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
        if (chosen < 0) chosen = nearestFreeCell(campCol, campRow);
        if (chosen < 0) chosen = nearestFreeCell(campCol + 2, campRow);
        if (chosen < 0) chosen = campRow * GRID_COLS + campCol;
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

            if (u.manualOrder) {
                int goal = u.orderGoal;
                if (goal < 0) {
                    u.manualOrder = false;
                } else {
                    int gc = goal % GRID_COLS, gr = goal / GRID_COLS;
                    if (cellBlocksUnits(gc, gr)) {
                        int ng = nearestFreeCell(gc, gr);
                        if (ng >= 0) {
                            u.orderGoal = ng;
                            goal = ng;
                            gc = goal % GRID_COLS;
                            gr = goal / GRID_COLS;
                        } else {
                            u.manualOrder = false;
                        }
                    }
                    if (u.manualOrder) {
                        float gx = (gc + 0.5f) * CELL, gy = (gr + 0.5f) * CELL;
                        if (dist(u.x, u.y, gx, gy) <= 6f) {
                            u.manualOrder = false;
                            u.path = new int[0];
                            u.pathIdx = 0;
                            u.pathGoal = -1;
                            u.target = null;
                            continue;
                        }
                        if (u.repathT <= 0f || u.pathGoal != goal || u.pathIdx >= u.path.length) {
                            u.path = findPath(u.x, u.y, goal);
                            if (u.path.length == 0) {
                                u.manualOrder = false;
                                u.pathIdx = 0;
                                u.pathGoal = -1;
                                u.repathT = 0f;
                                continue;
                            }
                            u.pathIdx = 0;
                            u.pathGoal = goal;
                            u.repathT = REPATH_INTERVAL;
                        }
                        followPath(u, dt);
                        u.target = null;
                        continue;
                    }
                }
            }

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
            float d = dist(u.x, u.y, z.x, z.y);
            if (d > DEFEND_RADIUS) continue;
            // 优先打离自己最近的僵尸
            float s = d;
            if (s < bestScore) { bestScore = s; best = z; }
        }
        return best;
    }

    private void followPath(Unit u, float dt) {
        // 本帧最多走 3 个路点，避免来回抖动
        for (int step = 0; step < 3 && u.pathIdx < u.path.length; step++) {
            int cell = u.path[u.pathIdx];
            int col = cell % GRID_COLS, row = cell / GRID_COLS;
            if (cellBlocksUnits(col, row) && cell != cellRow(u.y) * GRID_COLS + cellCol(u.x)) {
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
        if (!cellBlocksUnits(col, row)) return row * GRID_COLS + col;
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int d = 0; d < 8; d++) {
            int nc = col + NDX[d], nr = row + NDY[d];
            if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
            if (cellBlocksUnits(nc, nr)) continue;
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
                if (!cellBlocksUnits(nc, nr)) return ni;
                bfsQueue[tail++] = ni;
            }
        }
        return -1;
    }

    private static float NCENTERX(int col) { return (col + 0.5f) * CELL; }
    private static float NCENTERY(int row) { return (row + 0.5f) * CELL; }

    /** 从当前位置寻路到目标格，返回格子序列（不含起点，含终点）。 */
    private int[] findPath(float sx, float sy, int goal) {
        return findPath(sx, sy, goal, false);
    }

    /** 僵尸寻路：只绕开地形和自然障碍，会穿过玩家建筑并停下来攻击。 */
    private int[] findZombiePath(float sx, float sy, int goal) {
        return findPath(sx, sy, goal, true);
    }

    private int[] findPath(float sx, float sy, int goal, boolean zombieMode) {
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
                if (ni != start && (zombieMode ? cellBlocksZombiePath(nc, nr)
                        : cellBlocksUnits(nc, nr))) continue;
                if (NDX[d] != 0 && NDY[d] != 0) {
                    // 斜着走时不允许穿墙角
                    if (zombieMode
                            ? (cellBlocksZombiePath(cc + NDX[d], cr) || cellBlocksZombiePath(cc, cr + NDY[d]))
                            : (cellBlocksUnits(cc + NDX[d], cr) || cellBlocksUnits(cc, cr + NDY[d]))) continue;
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

    private void steerZombieToGovernment(Zombie z, float dt) {
        if (government == null) return;
        int col = cellCol(z.x), row = cellRow(z.y);
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return;
        int cur = row * GRID_COLS + col;
        int curDist = flowDist[cur];
        if (curDist >= FLOW_INF) return;
        int best = -1, bestDist = curDist;
        for (int k = 0; k < 8; k++) {
            int nc = col + NDX[k], nr = row + NDY[k];
            if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
            int c = cellContent(nc, nr);
            if (cellBlocksZombiePath(nc, nr) && c != CELL_GOV) continue;
            if (NDX[k] != 0 && NDY[k] != 0) {
                if (cellBlocksZombiePath(col + NDX[k], row)
                        || cellBlocksZombiePath(col, row + NDY[k])) continue;
            }
            int nd = flowDist[nr * GRID_COLS + nc];
            if (nd < bestDist) {
                bestDist = nd;
                best = nr * GRID_COLS + nc;
            }
        }
        if (best < 0) return;
        int bc = best % GRID_COLS, br = best / GRID_COLS;
        float tx = (bc + 0.5f) * CELL, ty = (br + 0.5f) * CELL;
        float mx = tx - z.x, my = ty - z.y;
        float ml = (float) Math.sqrt(mx * mx + my * my);
        if (ml < 0.001f) return;
        z.x += mx / ml * z.speed * dt;
        z.y += my / ml * z.speed * dt;
    }

    private void rebuildCellGrid() {
        Arrays.fill(cellGrid, (byte) 0);
        if (government != null) setCell(government.col, government.row, CELL_GOV);
        for (int i = 0; i < terrain.size(); i++) {
            TerrainCell t = terrain.get(i);
            int code = t.kind == TERRAIN_RIVER ? CELL_RIVER
                    : t.kind == TERRAIN_BRIDGE ? CELL_BRIDGE : CELL_MOUNTAIN;
            setCell(t.col, t.row, code);
        }
        for (int i = 0; i < obstacles.size(); i++) {
            Obstacle o = obstacles.get(i);
            setCell(o.col, o.row, o.kind == OBSTACLE_TREE ? CELL_TREE : CELL_ROCK);
        }
        for (int i = 0; i < walls.size(); i++) {
            Wall w = walls.get(i);
            setCell(cellCol(w.x), cellRow(w.y),
                    w.kind == BUILD_GATE ? CELL_GATE : CELL_WALL);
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
        if (government == null) { flowDirty = false; return; }
        int total = GRID_COLS * GRID_ROWS;
        int start = government.row * GRID_COLS + government.col;
        int head = 0, tail = 0;
        flowDist[start] = 0;
        bfsQueue[tail++] = start;
        while (head < tail) {
            int cur = bfsQueue[head++];
            int cc = cur % GRID_COLS, cr = cur / GRID_COLS;
            int cd = flowDist[cur];
            for (int k = 0; k < 8; k++) {
                int nc = cc + NDX[k], nr = cr + NDY[k];
                if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
                if (cellBlocksZombiePath(nc, nr)) continue;
                if (NDX[k] != 0 && NDY[k] != 0) {
                    if (cellBlocksZombiePath(cc + NDX[k], cr)
                            || cellBlocksZombiePath(cc, cr + NDY[k])) continue;
                }
                int ni = nr * GRID_COLS + nc;
                if (flowDist[ni] != FLOW_INF) continue;
                flowDist[ni] = cd + 1;
                bfsQueue[tail++] = ni;
            }
        }
        flowDirty = false;
    }

    private float zombieSight(Zombie z) {
        if (z.type == 1) return ZOMBIE_SIGHT * 1.2f;
        if (z.type == 2) return ZOMBIE_SIGHT * 0.9f;
        return ZOMBIE_SIGHT;
    }

    private boolean zombieTargetValid(Zombie z) {
        switch (z.targetKind) {
            case TARGET_GOV: return government != null;
            case TARGET_UNIT: return z.targetUnit != null && !z.targetUnit.dead;
            case TARGET_BUILDER: return z.targetBuilder != null && !z.targetBuilder.dead;
            default: return false;
        }
    }

    private float zombieTargetDistance(Zombie z) {
        switch (z.targetKind) {
            case TARGET_GOV:
                return government == null ? Float.MAX_VALUE
                        : dist(z.x, z.y, government.x, government.y);
            case TARGET_UNIT:
                return z.targetUnit == null ? Float.MAX_VALUE
                        : dist(z.x, z.y, z.targetUnit.x, z.targetUnit.y);
            case TARGET_BUILDER:
                return z.targetBuilder == null ? Float.MAX_VALUE
                        : dist(z.x, z.y, z.targetBuilder.x, z.targetBuilder.y);
            default:
                return Float.MAX_VALUE;
        }
    }

    private void clearZombieTarget(Zombie z) {
        z.targetKind = TARGET_NONE;
        z.targetUnit = null;
        z.targetBuilder = null;
        z.loseT = 0f;
        z.path = new int[0];
        z.pathIdx = 0;
        z.pathGoal = -1;
        z.repathT = 0f;
        z.wanderGoal = -1;
        z.wanderT = rnd(0.15f, 0.7f);
        z.aiState = AI_WANDER;
    }

    private void acquireZombieTarget(Zombie z, int kind, Unit unit, Builder builder, boolean allowScream) {
        if (kind == TARGET_NONE) return;
        boolean changed = z.targetKind != kind || z.targetUnit != unit || z.targetBuilder != builder;
        z.targetKind = kind;
        z.targetUnit = unit;
        z.targetBuilder = builder;
        z.loseT = 0f;
        z.path = new int[0];
        z.pathIdx = 0;
        z.pathGoal = -1;
        z.repathT = 0f;
        z.wanderGoal = -1;
        z.wanderT = 0f;
        z.aiState = AI_CHASE;
        if (changed && allowScream && z.screamCd <= 0f) {
            z.screamCd = SCREAM_COOLDOWN;
            z.screamT = SCREAM_TIME;
            alertNearbyZombies(z);
        }
    }

    /** 叫声：把附近游荡的僵尸吸引到同一个目标，也把正在围政府的拉去追人。 */
    private void alertNearbyZombies(Zombie source) {
        if (source.targetKind == TARGET_NONE) return;
        int kind = source.targetKind;
        Unit unit = source.targetUnit;
        Builder builder = source.targetBuilder;
        for (int i = 0; i < zombies.size(); i++) {
            Zombie o = zombies.get(i);
            if (o == source || o.dead || o.horde) continue;
            if (dist(o.x, o.y, source.x, source.y) > SCREAM_RADIUS) continue;
            boolean take = false;
            if (o.targetKind == TARGET_NONE) take = true;
            else if (o.targetKind == TARGET_GOV
                    && (kind == TARGET_UNIT || kind == TARGET_BUILDER)) take = true;
            if (!take) continue;
            acquireZombieTarget(o, kind, unit, builder, false);
            o.screamCd = Math.max(o.screamCd, 2.0f);
            o.screamT = Math.max(o.screamT, 0.4f);
        }
    }

    /** 发现附近的人类：优先活人，其次中央政府。 */
    private void scanZombieTargets(Zombie z) {
        float sight = zombieSight(z);
        float bestD = sight;
        Unit bestUnit = null;
        Builder bestBuilder = null;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.dead) continue;
            float d = dist(z.x, z.y, u.x, u.y);
            if (d <= bestD) { bestD = d; bestUnit = u; bestBuilder = null; }
        }
        for (int i = 0; i < builders.size(); i++) {
            Builder b = builders.get(i);
            if (b.dead) continue;
            float d = dist(z.x, z.y, b.x, b.y);
            if (d <= bestD) { bestD = d; bestBuilder = b; bestUnit = null; }
        }
        if (bestUnit != null || bestBuilder != null) {
            boolean switchNow = z.targetKind == TARGET_NONE || z.targetKind == TARGET_GOV;
            if (!switchNow) {
                float curD = zombieTargetDistance(z);
                if (bestD < curD - 10f) switchNow = true;
            }
            if (switchNow) {
                acquireZombieTarget(z, bestUnit != null ? TARGET_UNIT : TARGET_BUILDER,
                        bestUnit, bestBuilder, true);
            }
        } else if (z.targetKind == TARGET_NONE && government != null
                && dist(z.x, z.y, government.x, government.y) <= sight) {
            acquireZombieTarget(z, TARGET_GOV, null, null, true);
        }
    }

    private void assignHordeTarget(Zombie z) {
        if (z == null || z.dead) return;
        if (government != null) {
            acquireZombieTarget(z, TARGET_GOV, null, null, false);
            return;
        }
        float bestD = Float.MAX_VALUE;
        Unit bestUnit = null;
        Builder bestBuilder = null;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.dead) continue;
            float d = dist(z.x, z.y, u.x, u.y);
            if (d < bestD) { bestD = d; bestUnit = u; bestBuilder = null; }
        }
        for (int i = 0; i < builders.size(); i++) {
            Builder b = builders.get(i);
            if (b.dead) continue;
            float d = dist(z.x, z.y, b.x, b.y);
            if (d < bestD) { bestD = d; bestBuilder = b; bestUnit = null; }
        }
        if (bestUnit != null) acquireZombieTarget(z, TARGET_UNIT, bestUnit, null, false);
        else if (bestBuilder != null) acquireZombieTarget(z, TARGET_BUILDER, null, bestBuilder, false);
    }

    private void updateZombieBrain(Zombie z, float dt) {
        z.screamT = Math.max(0f, z.screamT - dt);
        z.screamCd = Math.max(0f, z.screamCd - dt);
        if (z.targetKind != TARGET_NONE && !zombieTargetValid(z)) {
            clearZombieTarget(z);
        }
        z.sightT -= dt;
        if (z.sightT <= 0f) {
            z.sightT = 0.32f + rnd.nextFloat() * 0.18f;
            scanZombieTargets(z);
            if (z.horde && z.targetKind == TARGET_NONE) assignHordeTarget(z);
        }
        if (!z.horde && (z.targetKind == TARGET_UNIT || z.targetKind == TARGET_BUILDER)) {
            if (zombieTargetDistance(z) > zombieSight(z) * ZOMBIE_LOSE_MULT) {
                z.loseT += dt;
                if (z.loseT >= ZOMBIE_MEMORY) clearZombieTarget(z);
            } else {
                z.loseT = 0f;
            }
        } else {
            z.loseT = 0f;
        }
        z.aiState = z.targetKind == TARGET_NONE ? AI_WANDER : AI_CHASE;
    }

    private boolean zombieAttackTarget(Zombie z) {
        if (z.targetKind == TARGET_UNIT) {
            Unit u = z.targetUnit;
            if (u == null || u.dead) return false;
            if (dist(z.x, z.y, u.x, u.y) < z.r + u.r + 2f) {
                if (z.cd <= 0f) { z.cd = z.rate; hurtUnit(u, z.dmg); }
                return true;
            }
        } else if (z.targetKind == TARGET_BUILDER) {
            Builder b = z.targetBuilder;
            if (b == null || b.dead) return false;
            if (dist(z.x, z.y, b.x, b.y) < z.r + b.r + 2f) {
                if (z.cd <= 0f) { z.cd = z.rate; hurtBuilder(b, z.dmg); }
                return true;
            }
        } else if (z.targetKind == TARGET_GOV) {
            if (government == null) return false;
            if (dist(z.x, z.y, government.x, government.y) < z.r + government.r + 4f) {
                if (z.cd <= 0f) z.cd = z.rate;   // 中央政府不可摧毁
                return true;
            }
        }
        return false;
    }

    private int chooseWanderGoal(Zombie z) {
        int c0 = cellCol(z.x), r0 = cellRow(z.y);
        for (int attempt = 0; attempt < 18; attempt++) {
            int rad = 4 + rnd.nextInt(11);
            int nc = c0 + rnd.nextInt(rad * 2 + 1) - rad;
            int nr = r0 + rnd.nextInt(rad * 2 + 1) - rad;
            if (nc < 0 || nc >= GRID_COLS || nr < 0 || nr >= GRID_ROWS) continue;
            if (!cellWalkable(nc, nr)) continue;
            if (nc == c0 && nr == r0) continue;
            return nr * GRID_COLS + nc;
        }
        return -1;
    }

    private void followZombiePath(Zombie z, float dt) {
        for (int step = 0; step < 3 && z.pathIdx < z.path.length; step++) {
            int cell = z.path[z.pathIdx];
            int col = cell % GRID_COLS, row = cell / GRID_COLS;
            if (cellBlocksZombiePath(col, row)) {
                z.pathIdx = z.path.length;
                z.repathT = 0f;
                return;
            }
            float tx = (col + 0.5f) * CELL, ty = (row + 0.5f) * CELL;
            float dx = tx - z.x, dy = ty - z.y;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < 3f) { z.pathIdx++; continue; }
            float move = z.speed * dt;
            if (move >= d) {
                z.x = tx; z.y = ty;
                z.pathIdx++;
                dt -= d / z.speed;
                if (dt <= 0f) return;
            } else {
                z.x += dx / d * move;
                z.y += dy / d * move;
                return;
            }
        }
    }

    private void moveZombieChase(Zombie z, float dt) {
        if (z.targetKind == TARGET_GOV) {
            if (government == null) return;
            int cell = cellIndex(z.x, z.y);
            if (flowDist[cell] < FLOW_INF) {
                steerZombieToGovernment(z, dt);
                return;
            }
            // 政府被地形隔开时，改用普通寻路走到政府旁边的可走格
            int adj = nearestFreeCell(government.col, government.row);
            if (adj < 0) return;
            if (z.repathT <= 0f) {
                z.path = findZombiePath(z.x, z.y, adj);
                z.pathIdx = 0;
                z.pathGoal = adj;
                z.repathT = 1.4f + rnd.nextFloat() * 0.6f;
            }
            if (z.pathIdx < z.path.length) {
                followZombiePath(z, dt);
                if (z.pathIdx >= z.path.length) z.repathT = Math.min(z.repathT, 0.35f);
            }
            return;
        }
        float tx = 0f, ty = 0f;
        if (z.targetKind == TARGET_UNIT) {
            if (z.targetUnit == null || z.targetUnit.dead) return;
            tx = z.targetUnit.x; ty = z.targetUnit.y;
        } else if (z.targetKind == TARGET_BUILDER) {
            if (z.targetBuilder == null || z.targetBuilder.dead) return;
            tx = z.targetBuilder.x; ty = z.targetBuilder.y;
        } else {
            return;
        }
        int goal = clampInt(cellCol(tx), 0, GRID_COLS - 1)
                + clampInt(cellRow(ty), 0, GRID_ROWS - 1) * GRID_COLS;
        if (z.repathT <= 0f) {
            z.path = findZombiePath(z.x, z.y, goal);
            z.pathIdx = 0;
            z.pathGoal = goal;
            z.repathT = 1.4f + rnd.nextFloat() * 0.6f;
        }
        if (z.pathIdx < z.path.length) {
            followZombiePath(z, dt);
            if (z.pathIdx >= z.path.length) z.repathT = Math.min(z.repathT, 0.35f);
        }
    }

    private void moveZombieWander(Zombie z, float dt) {
        if (z.wanderGoal >= 0) {
            if (z.pathIdx >= z.path.length) {
                z.wanderGoal = -1;
                z.wanderT = rnd(0.25f, 1.1f);
                return;
            }
            followZombiePath(z, dt);
            return;
        }
        z.wanderT -= dt;
        if (z.wanderT > 0f) return;
        int goal = chooseWanderGoal(z);
        if (goal < 0) {
            z.wanderT = 0.8f;
            return;
        }
        z.wanderGoal = goal;
        z.path = findZombiePath(z.x, z.y, goal);
        z.pathIdx = 0;
        z.pathGoal = goal;
        if (z.path.length == 0) {
            z.wanderGoal = -1;
            z.wanderT = 0.7f;
        }
    }

    private void updateZombies(float dt) {
        for (int i = 0; i < zombies.size(); i++) {
            Zombie z = zombies.get(i);
            if (z.dead) continue;
            z.cd -= dt;
            z.repathT -= dt;
            z.flash = Math.max(0f, z.flash - dt * 4f);
            z.wob += dt * 6f;

            updateZombieBrain(z, dt);

            if (zombieAttackTarget(z)) continue;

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

            if (z.targetKind == TARGET_GOV) {
                steerZombieToGovernment(z, dt);
            } else if (z.targetKind == TARGET_UNIT || z.targetKind == TARGET_BUILDER) {
                moveZombieChase(z, dt);
            } else {
                moveZombieWander(z, dt);
            }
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
        cleanupBuilders();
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
        if (kind == BUILD_CITY_WALL) return COST_CITY_WALL_WOOD;
        if (kind == BUILD_GATE) return COST_GATE_WOOD;
        return 0;
    }

    public static int costStone(int kind) {
        if (kind == BUILD_TURRET) return COST_TURRET_STONE;
        if (kind == BUILD_CITY_WALL) return COST_CITY_WALL_STONE;
        if (kind == BUILD_GATE) return COST_GATE_STONE;
        return 0;
    }

    public void build(int kind) {
        if (mode != MODE_PLAY) return;
        if (kind != BUILD_TURRET && kind != BUILD_FARM
                && kind != BUILD_CITY_WALL && kind != BUILD_GATE) return;
        buildMode = (buildMode == kind) ? -1 : kind;
    }

    public static int cellCol(float x) { return (int) Math.floor(x / CELL); }
    public static int cellRow(float y) { return (int) Math.floor(y / CELL); }

    private void setCell(int col, int row, int code) {
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return;
        cellGrid[row * GRID_COLS + col] = (byte) code;
    }

    /** 该格子的内容（政府 / 建筑 / 工地 / 树 / 石头 / 地形 / 空地）。 */
    public int cellContent(int col, int row) {
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return CELL_EMPTY;
        return cellGrid[row * GRID_COLS + col];
    }

    /** 该格子上是否已有东西（建筑、政府、工地、树、石头或地形）。 */
    public boolean cellOccupied(int col, int row) {
        return cellContent(col, row) != CELL_EMPTY;
    }

    /** 空地和桥以外都不能建造；桥可以走但不能盖房。 */
    public boolean cellBuildable(int col, int row) {
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return false;
        return cellContent(col, row) == CELL_EMPTY;
    }

    /** 空格和石桥可以自然行走（用于僵尸刷怪/游荡选点）。 */
    public boolean cellWalkable(int col, int row) {
        int c = cellContent(col, row);
        return c == CELL_EMPTY || c == CELL_BRIDGE;
    }

    /** 己方人物可以通过城门，但不能穿过城墙/建筑/地形。 */
    private boolean cellBlocksUnits(int col, int row) {
        int c = cellContent(col, row);
        return c != CELL_EMPTY && c != CELL_BRIDGE && c != CELL_GATE;
    }

    /** 僵尸寻路只避开自然地形、树木石头和中央政府，会撞上玩家建筑并攻击。 */
    private boolean cellBlocksZombiePath(int col, int row) {
        int c = cellContent(col, row);
        return c == CELL_TREE || c == CELL_ROCK || c == CELL_RIVER
                || c == CELL_MOUNTAIN || c == CELL_GOV;
    }

    public boolean hasGovernment() { return government != null; }

    /** 玩家选择位置后立即建立中央政府；全局唯一、免费、不可摧毁。 */
    public boolean placeGovernment(int col, int row) {
        if (mode != MODE_PLAY) return false;
        if (government != null) { say("中央政府只能有一个"); return false; }
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) return false;
        if (!cellBuildable(col, row)) { sayAt((col + 0.5f) * CELL, (row + 0.5f) * CELL, "这里不能建中央政府"); return false; }
        Government g = new Government();
        g.col = col;
        g.row = row;
        g.x = (col + 0.5f) * CELL;
        g.y = (row + 0.5f) * CELL;
        government = g;
        setCell(col, row, CELL_GOV);
        reanchorUnitPosts();
        flowDirty = true;
        // 让游荡路径重新规划，绕开新建的中央政府
        for (int i = 0; i < zombies.size(); i++) {
            Zombie z = zombies.get(i);
            z.path = new int[0];
            z.pathIdx = 0;
            z.pathGoal = -1;
            z.repathT = 0f;
            z.wanderGoal = -1;
            z.wanderT = Math.min(z.wanderT, 0.5f);
        }
        burst(g.x, g.y, COL_OK, 16);
        say("中央政府成立");
        return true;
    }

    /** 政府建立后，把守军待命点重新布置到政府周围。 */
    private void reanchorUnitPosts() {
        if (government == null) return;
        int start = spawnCounter;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.dead) continue;
            int chosen = -1;
            for (int attempt = 0; attempt < UNIT_POSTS.length; attempt++) {
                int postIndex = (start + i + attempt) % UNIT_POSTS.length;
                int[] post = UNIT_POSTS[postIndex];
                int wantCol = clampInt(government.col + post[0], 0, GRID_COLS - 1);
                int wantRow = clampInt(government.row + post[1], 0, GRID_ROWS - 1);
                int c = nearestFreeCell(wantCol, wantRow);
                if (c < 0) continue;
                float cx = (c % GRID_COLS + 0.5f) * CELL;
                float cy = (c / GRID_COLS + 0.5f) * CELL;
                boolean taken = false;
                for (int j = 0; j < units.size(); j++) {
                    if (j == i) continue;
                    Unit o = units.get(j);
                    if (!o.dead && o.postCol == c % GRID_COLS && o.postRow == c / GRID_COLS) {
                        taken = true;
                        break;
                    }
                }
                if (taken) continue;
                chosen = c;
                break;
            }
            if (chosen >= 0) {
                u.postCol = chosen % GRID_COLS;
                u.postRow = chosen / GRID_COLS;
                u.path = new int[0];
                u.pathIdx = 0;
                u.pathGoal = -1;
                u.repathT = 0f;
            }
        }
    }

    /** 在指定格子上放置工地；除了中央政府以外不再限制建筑数量。 */
    public boolean buildAt(int col, int row, int kind) {
        if (mode != MODE_PLAY) return false;
        if (kind != BUILD_TURRET && kind != BUILD_FARM
                && kind != BUILD_CITY_WALL && kind != BUILD_GATE) return false;
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) { say("点到地图外"); return false; }
        if (!cellBuildable(col, row)) { sayAt((col + 0.5f) * CELL, (row + 0.5f) * CELL, "这里不能建造"); return false; }
        int cw = costWood(kind), cs = costStone(kind);
        if (wood < cw || stone < cs) { say("材料不够"); return false; }

        Site s = new Site();
        s.kind = kind;
        s.col = col; s.row = row;
        s.x = (col + 0.5f) * CELL;
        s.y = (row + 0.5f) * CELL;
        s.work = kind == BUILD_TURRET ? WORK_TURRET
                : kind == BUILD_FARM ? WORK_FARM
                : kind == BUILD_GATE ? WORK_GATE : WORK_CITY_WALL;
        sites.add(s);
        setCell(col, row, CELL_SITE);
        wood -= cw;
        stone -= cs;
        sayAt(s.x, s.y, "工人前往施工");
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
                sayAt(o.x, o.y, "木材 +" + TREE_WOOD);
            } else {
                stone += ROCK_STONE;
                burst(o.x, o.y, COL_DIM, 8);
                sayAt(o.x, o.y, "石材 +" + ROCK_STONE);
            }
            flowDirty = true;
            return true;
        }
        return false;
    }

    public int refundWood(int col, int row) {
        int content = cellContent(col, row);
        if (content == CELL_WALL) return COST_CITY_WALL_WOOD / 2;
        if (content == CELL_GATE) return COST_GATE_WOOD / 2;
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
        if (content == CELL_WALL) return COST_CITY_WALL_STONE / 2;
        if (content == CELL_GATE) return COST_GATE_STONE / 2;
        if (content == CELL_TURRET) return COST_TURRET_STONE / 2;
        if (content == CELL_SITE) {
            for (int i = 0; i < sites.size(); i++) {
                Site s = sites.get(i);
                if (s.col == col && s.row == row) return costStone(s.kind);
            }
        }
        return 0;
    }

    private boolean isTerrainCell(int content) {
        return content == CELL_RIVER || content == CELL_MOUNTAIN || content == CELL_BRIDGE;
    }

    /** 拆除已有建筑；工地则取消施工并全额返还。 */
    public boolean demolishAt(int col, int row) {
        if (mode != MODE_PLAY) return false;
        int content = cellContent(col, row);
        if (content == CELL_GOV) { say("中央政府不可拆除"); return false; }
        if (content == CELL_TREE || content == CELL_ROCK) { say("树木石头请先采集"); return false; }
        if (isTerrainCell(content)) { say("地形无法拆除"); return false; }
        for (int i = 0; i < walls.size(); i++) {
            Wall w = walls.get(i);
            if (cellCol(w.x) == col && cellRow(w.y) == row) {
                walls.remove(i);
                setCell(col, row, CELL_EMPTY);
                boolean gate = w.kind == BUILD_GATE;
                int rw = (gate ? COST_GATE_WOOD : COST_CITY_WALL_WOOD) / 2;
                int rs = (gate ? COST_GATE_STONE : COST_CITY_WALL_STONE) / 2;
                wood += rw;
                stone += rs;
                burst(w.x, w.y, COL_DIM, 8);
                sayAt(w.x, w.y, (gate ? "城门" : "城墙") + "已拆除 +木" + rw + " 石" + rs);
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
                sayAt(t.x, t.y, "炮塔已拆除 +木" + rw + " 石" + rs);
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
                sayAt(f.x, f.y, "农田已拆除 +木" + rw);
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
                sayAt(s.x, s.y, "已取消施工 +木" + rw + (rs > 0 ? " 石" + rs : ""));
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
    private static final int SAVE_VERSION = 4;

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
            out.writeInt(nextHordeDay);
            out.writeBoolean(government != null);
            if (government != null) {
                out.writeInt(government.col);
                out.writeInt(government.row);
            }

            out.writeInt(terrain.size());
            for (int i = 0; i < terrain.size(); i++) {
                TerrainCell t = terrain.get(i);
                out.writeInt(t.row * GRID_COLS + t.col);
                out.writeByte(t.kind);
                out.writeByte(t.variant);
            }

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
                out.writeInt(w.kind);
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
                out.writeFloat(b.hp);
                out.writeBoolean(b.manualOrder);
                out.writeInt(b.orderGoal);
            }
            out.writeInt(units.size());
            for (int i = 0; i < units.size(); i++) {
                Unit u = units.get(i);
                out.writeInt(u.kind);
                out.writeFloat(u.x); out.writeFloat(u.y); out.writeFloat(u.hp);
                out.writeFloat(u.cd); out.writeFloat(u.aim);
                out.writeInt(u.postCol); out.writeInt(u.postRow);
                out.writeBoolean(u.manualOrder);
                out.writeInt(u.orderGoal);
            }
            out.writeInt(zombies.size());
            for (int i = 0; i < zombies.size(); i++) {
                Zombie z = zombies.get(i);
                out.writeInt(z.type);
                out.writeFloat(z.x); out.writeFloat(z.y);
                out.writeFloat(z.hp); out.writeFloat(z.maxHp);
                out.writeFloat(z.speed); out.writeFloat(z.dmg); out.writeFloat(z.rate);
                out.writeFloat(z.cd); out.writeInt(z.scoreValue); out.writeFloat(z.wob);
                out.writeBoolean(z.horde);
                out.writeInt(z.targetKind);
                int ti = -1;
                if (z.targetKind == TARGET_UNIT && z.targetUnit != null) {
                    ti = units.indexOf(z.targetUnit);
                } else if (z.targetKind == TARGET_BUILDER && z.targetBuilder != null) {
                    ti = builders.indexOf(z.targetBuilder);
                } else if (z.targetKind == TARGET_GOV) {
                    ti = 0;
                }
                out.writeInt(ti);
                out.writeFloat(z.screamCd);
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
            // reset 会生成地图和初始单位，这里清空后按存档恢复
            zombies.clear(); walls.clear(); turrets.clear(); farms.clear();
            sites.clear(); builders.clear(); units.clear(); obstacles.clear();
            terrain.clear(); queue.clear(); particles.clear(); texts.clear(); tracers.clear();
            government = null;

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
            nextHordeDay = in.readInt();
            boolean hasGov = in.readBoolean();
            int govCol = 0, govRow = 0;
            if (hasGov) {
                govCol = in.readInt();
                govRow = in.readInt();
                Government g = new Government();
                g.col = govCol;
                g.row = govRow;
                g.x = (govCol + 0.5f) * CELL;
                g.y = (govRow + 0.5f) * CELL;
                government = g;
            }

            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                int idx = in.readInt();
                int kind = in.readByte();
                int variant = in.readByte();
                TerrainCell t = new TerrainCell();
                t.kind = kind;
                t.variant = variant;
                t.col = idx % GRID_COLS;
                t.row = idx / GRID_COLS;
                t.x = (t.col + 0.5f) * CELL;
                t.y = (t.row + 0.5f) * CELL;
                terrain.add(t);
            }

            n = in.readInt();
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
                w.kind = in.readInt();
                w.maxHp = w.kind == BUILD_GATE ? GATE_HP : CITY_WALL_HP;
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
                b.hp = in.readFloat();
                b.manualOrder = in.readBoolean();
                b.orderGoal = in.readInt();
                b.repathT = rnd(0f, REPATH_INTERVAL);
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
                u.manualOrder = in.readBoolean();
                u.orderGoal = in.readInt();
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
                z.horde = in.readBoolean();
                z.targetKind = in.readInt();
                int ti = in.readInt();
                z.screamCd = in.readFloat();
                z.r = z.type == 0 ? 11f : (z.type == 1 ? 9f : 16f);
                z.sightT = rnd(0.05f, 0.35f);
                z.screamT = 0f;
                z.wanderGoal = -1;
                z.wanderT = rnd(0.2f, 1.2f);
                z.repathT = 0f;
                if (z.targetKind == TARGET_UNIT) {
                    if (ti >= 0 && ti < units.size()) z.targetUnit = units.get(ti);
                    else z.targetKind = TARGET_NONE;
                } else if (z.targetKind == TARGET_BUILDER) {
                    if (ti >= 0 && ti < builders.size()) z.targetBuilder = builders.get(ti);
                    else z.targetKind = TARGET_NONE;
                } else if (z.targetKind == TARGET_GOV) {
                    if (government == null) z.targetKind = TARGET_NONE;
                } else {
                    z.targetKind = TARGET_NONE;
                }
                z.aiState = z.targetKind == TARGET_NONE ? AI_WANDER : AI_CHASE;
                zombies.add(z);
            }
            n = in.readInt();
            for (int i = 0; i < n; i++) {
                queue.add(new float[]{
                        in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()
                });
            }
            builderCount = builders.size();
            buildMode = -1;
            mode = MODE_PLAY;
            shake = 0f;
            hordeFlash = 0f;
            rebuildCellGrid();
            flowDirty = true;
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
