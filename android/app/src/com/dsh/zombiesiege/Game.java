package com.dsh.zombiesiege;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * 纯逻辑层：不引用任何 Android API，方便在 JVM 上直接跑模拟测试。
 * 世界坐标固定为 360 x 360 的方阵，渲染时等比缩放。
 */
public class Game {

    // 地图：11 x 17 个正方形格子，每格 50 单位；基地在正中间的格子里
    public static final float CELL = 50f;
    public static final int GRID_COLS = 11;
    public static final int GRID_ROWS = 17;
    public static final float W = CELL * GRID_COLS;
    public static final float H = CELL * GRID_ROWS;

    public static final int MODE_MENU = 0;
    public static final int MODE_PLAY = 1;
    public static final int MODE_OVER = 2;

    // ---- 数值 ----
    private static final float HERO_R = 10f;
    private static final float HERO_SPEED = 132f;
    private static final float HERO_HP = 100f;
    private static final float HERO_DMG = 10f;
    private static final float HERO_RATE = 0.28f;
    private static final float HERO_RANGE = 160f;
    private static final float HERO_RESPAWN = 3f;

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

    public static class Hero {
        public float x, y, r = HERO_R, hp = HERO_HP, maxHp = HERO_HP;
        public float cd, dead, aim = -1.5708f, flash;
    }

    public final Random rnd = new Random();
    public final ArrayList<Zombie> zombies = new ArrayList<>();
    public final ArrayList<Wall> walls = new ArrayList<>();
    public final ArrayList<Turret> turrets = new ArrayList<>();
    public final ArrayList<Farm> farms = new ArrayList<>();
    public final ArrayList<Site> sites = new ArrayList<>();
    public final ArrayList<Builder> builders = new ArrayList<>();
    public final ArrayList<Particle> particles = new ArrayList<>();
    public final ArrayList<FloatText> texts = new ArrayList<>();
    public final ArrayList<Tracer> tracers = new ArrayList<>();
    private final ArrayList<float[]> queue = new ArrayList<>(); // {type, hpMul, spMul, delay}

    public Base base = new Base();
    public Hero hero = new Hero();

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
        hero = new Hero();
        hero.x = base.x + 34f;
        hero.y = base.y + 30f;
        zombies.clear(); walls.clear(); turrets.clear(); farms.clear();
        sites.clear(); builders.clear();
        particles.clear(); texts.clear(); tracers.clear(); queue.clear();
        scrap = 18f; kills = 0; score = 0; day = 1;
        population = START_POP; food = START_FOOD; starveT = 0f;
        overTitle = "基地陷落";
        dayT = 0f; night = false; builderCount = START_BUILDERS; spawnAcc = 0f;
        buildMode = -1; mode = MODE_MENU; shake = 0f;
        for (int i = 0; i < builderCount; i++) {
            Builder b = new Builder();
            b.x = base.x + rnd(-18f, 18f);
            b.y = base.y + 34f + rnd(-8f, 8f);
            b.phase = rnd(0f, 6.28f);
            builders.add(b);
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

    private void hurtHero(float dmg) {
        if (hero.dead > 0) return;
        hero.hp -= dmg;
        hero.flash = 1f;
        burst(hero.x, hero.y, COL_ACCENT, 4);
        if (hero.hp <= 0) {
            hero.hp = 0; hero.dead = HERO_RESPAWN;
            burst(hero.x, hero.y, COL_DANGER, 12);
            say("英雄阵亡");
        }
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
        updateHero(dt);
        updateBuilders(dt);
        updateZombies(dt);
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

    // 由视图传入：摇杆方向（单位向量，可能为 0）与力度
    public float moveX, moveY, movePower;

    private void updateHero(float dt) {
        if (hero.dead > 0) { hero.dead -= dt; return; }
        hero.flash = Math.max(0f, hero.flash - dt * 4f);
        hero.x = clamp(hero.x + moveX * HERO_SPEED * movePower * dt, hero.r + 2f, W - hero.r - 2f);
        hero.y = clamp(hero.y + moveY * HERO_SPEED * movePower * dt, hero.r + 2f, H - hero.r - 2f);

        Zombie best = null;
        float bd = HERO_RANGE;
        for (int i = 0; i < zombies.size(); i++) {
            Zombie z = zombies.get(i);
            if (z.dead) continue;
            float d = dist(z.x, z.y, hero.x, hero.y);
            if (d < bd) { bd = d; best = z; }
        }
        hero.cd -= dt;
        if (best != null) {
            hero.aim = (float) Math.atan2(best.y - hero.y, best.x - hero.x);
            if (hero.cd <= 0) {
                hero.cd = HERO_RATE;
                fire(hero.x, hero.y, best, HERO_DMG);
            }
        } else if (hero.cd < 0) {
            hero.cd = 0;
        }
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
            if (hero.dead <= 0 && dist(hero.x, hero.y, z.x, z.y) < z.r + hero.r + 2f) {
                if (z.cd <= 0) { z.cd = z.rate; hurtHero(z.dmg); }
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

    /** 点击战场：吸附到所在格子并放置当前选中的建筑。 */
    public boolean place(float x, float y) {
        if (mode != MODE_PLAY || buildMode < 0) return false;
        int col = cellCol(x), row = cellRow(y);
        if (col < 0 || col >= GRID_COLS || row < 0 || row >= GRID_ROWS) { say("点到地图外"); return false; }
        float cx = (col + 0.5f) * CELL, cy = (row + 0.5f) * CELL;
        int cost = buildMode == BUILD_TURRET ? COST_TURRET
                : buildMode == BUILD_FARM ? COST_FARM : COST_WALL;
        if (!canAfford(cost)) { say("废料不够"); return false; }
        if (cellOccupied(col, row)) { say("这格已经有东西"); return false; }
        float d = dist(cx, cy, base.x, base.y);
        if (d < 42f) { say("离基地太近"); return false; }
        if (d > BUILD_RADIUS) { say("超出建造范围"); return false; }
        if (buildMode == BUILD_TURRET && turrets.size() + countSites(BUILD_TURRET) >= MAX_TURRETS) { say("炮塔已满 " + MAX_TURRETS); return false; }
        if (buildMode == BUILD_FARM && farms.size() + countSites(BUILD_FARM) >= MAX_FARMS) { say("农田已满 " + MAX_FARMS); return false; }
        if (buildMode == BUILD_WALL && walls.size() + countSites(BUILD_WALL) >= MAX_WALLS) { say("路障已满 " + MAX_WALLS); return false; }

        Site s = new Site();
        s.kind = buildMode;
        s.col = col; s.row = row;
        s.x = cx; s.y = cy;
        s.work = buildMode == BUILD_TURRET ? WORK_TURRET
                : buildMode == BUILD_FARM ? WORK_FARM : WORK_WALL;
        sites.add(s);
        scrap -= cost;
        buildMode = -1;
        say("工人前往施工");
        return true;
    }

    private int countSites(int kind) {
        int n = 0;
        for (int i = 0; i < sites.size(); i++) if (sites.get(i).kind == kind) n++;
        return n;
    }

    public float dayProgress() { return dayT / DAY_LENGTH; }

    // 配色（渲染层与粒子共用）
    public static final int COL_DANGER = 0xFFE0574C;
    public static final int COL_WARN = 0xFFF2A93B;
    public static final int COL_ACCENT = 0xFF4EA1FF;
    public static final int COL_OK = 0xFF3FBF7F;
    public static final int COL_DIM = 0xFF6B7A8C;
}
