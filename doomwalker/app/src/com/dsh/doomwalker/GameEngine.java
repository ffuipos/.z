package com.dsh.doomwalker;

import java.util.ArrayList;
import java.util.Random;

/**
 * 《末日行者》的纯 Java 玩法/物理状态。3D 渲染和 Android 界面都只读这个对象。
 * 车辆固定在 z=0 的“相对前方”，路边物资的 z 向 + 方向流过来。
 * 下车后角色在车辆附近的世界坐标 (footX, footZ) 行走，物资静止、可被捡起。
 */
public class GameEngine {

    public static final int STATE_MENU = 0;
    public static final int STATE_PLAY = 1;
    public static final int STATE_OVER = 2;

    public static final int ITEM_FUEL = 0;
    public static final int ITEM_REPAIR = 1;
    public static final int ITEM_WRECK = 2;
    public static final int ITEM_ZOMBIE = 3;
    public static final int ITEM_CACHE = 4;

    public static final float ROAD_HALF = 4.5f;
    public static final float CAR_LIMIT = 8.0f;
    public static final float MAX_SPEED = 33f;
    public static final float OFFROAD_SPEED = 18f;
    public static final float FUEL_MAX = 100f;
    public static final float HEALTH_MAX = 100f;

    // 下车步行
    public static final float WALK_SPEED = 4.6f;
    public static final float FOOT_MIN_Z = -26f;
    public static final float FOOT_MAX_Z = 6f;
    public static final float FOOT_LIMIT_X = 10f;
    public static final float ENTER_RADIUS = 3.4f;
    public static final float PICKUP_RADIUS = 1.55f;

    /** 路面上会动/会撞的物件。z 为相对车辆的位置，负数在前方。 */
    public static class Item {
        public int type;
        public float x, z;
        public float phase;
        public float walk; // 丧尸会朝车辆/角色走
    }

    public final ArrayList<Item> items = new ArrayList<>();
    private final Random rnd = new Random();

    public volatile int state = STATE_MENU;
    public volatile float carX;
    public volatile float speed;
    public volatile float fuel = 60f;
    public volatile float health = HEALTH_MAX;
    public volatile float distance;
    public volatile int kills;
    public volatile int bestDistance;
    public volatile boolean offRoad;
    public volatile float hitFlash;
    public volatile String message = "";
    public volatile String overReason = "";
    public volatile float messageT;
    public volatile float runTime;

    // 步行角色状态
    public volatile boolean onFoot;
    public volatile float footX;
    public volatile float footZ;
    public volatile float footYaw;
    public volatile boolean nearCar;

    // 驾驶输入由 HUD 触摸写入；下车后同一组按钮控制步行（左/右/前进/后退）
    public volatile boolean inputLeft, inputRight, inputGas, inputBrake;
    // 步行轮盘输入（-1..1 的连续方向向量），由 HUD 虚拟摇杆写入；长度即速度倍率
    public volatile float walkAxisX;
    public volatile float walkAxisY;

    private volatile boolean startRequested;
    private volatile boolean menuRequested;
    private volatile boolean toggleVehicleRequested;

    private float nextWreckAt;
    private float nextZombieAt;
    private float nextFuelAt;
    private float nextRepairAt;
    private float nextCacheAt;

    public void requestStart() { startRequested = true; }
    public void requestMenu() { menuRequested = true; }
    public void requestToggleVehicle() { toggleVehicleRequested = true; }

    public boolean consumeStartRequest() {
        boolean b = startRequested;
        startRequested = false;
        return b;
    }

    public boolean consumeMenuRequest() {
        boolean b = menuRequested;
        menuRequested = false;
        return b;
    }

    public void startNewRun() {
        state = STATE_PLAY;
        carX = 0f;
        speed = 10f;
        fuel = 60f;
        health = HEALTH_MAX;
        distance = 0f;
        kills = 0;
        offRoad = false;
        hitFlash = 0f;
        overReason = "";
        message = "出发！路边物资箱可以下车搜刮";
        messageT = 3.0f;
        runTime = 0f;
        inputLeft = inputRight = inputGas = inputBrake = false;
        walkAxisX = walkAxisY = 0f;
        onFoot = false;
        footX = 0f;
        footZ = 0f;
        footYaw = 0f;
        nearCar = false;
        toggleVehicleRequested = false;
        items.clear();
        // 开局在前方布置一小组可读的遭遇
        addItem(ITEM_WRECK, -1.9f, -62f);
        addItem(ITEM_FUEL, 2.2f, -80f);
        addItem(ITEM_ZOMBIE, 0.4f, -98f);
        addItem(ITEM_WRECK, 2.0f, -130f);
        addItem(ITEM_FUEL, -2.3f, -154f);
        addItem(ITEM_ZOMBIE, -1.7f, -177f);
        addItem(ITEM_REPAIR, 1.2f, -206f);
        addItem(ITEM_ZOMBIE, 2.8f, -224f);
        // 路肩上的物资箱：只有下车步行才能搜到
        addItem(ITEM_CACHE, 5.8f, -22f);
        addItem(ITEM_CACHE, -6.3f, -122f);
        nextWreckAt = 32f;
        nextZombieAt = 55f;
        nextFuelAt = 180f;
        nextRepairAt = 300f;
        nextCacheAt = 110f;
    }

    public void goToMenu() {
        state = STATE_MENU;
        inputLeft = inputRight = inputGas = inputBrake = false;
        walkAxisX = walkAxisY = 0f;
        onFoot = false;
        footX = 0f;
        footZ = 0f;
        footYaw = 0f;
        nearCar = false;
        toggleVehicleRequested = false;
        carX = 0f;
        speed = 0f;
        fuel = 60f;
        health = HEALTH_MAX;
        distance = 0f;
        kills = 0;
        offRoad = false;
        hitFlash = 0f;
        overReason = "";
        message = "";
        messageT = 0f;
        runTime = 0f;
        items.clear();
    }

    private Item addItem(int type, float x, float z) {
        Item it = new Item();
        it.type = type;
        it.x = x;
        it.z = z;
        it.phase = rnd.nextFloat() * 6.28318f;
        it.walk = type == ITEM_ZOMBIE ? 1.2f + rnd.nextFloat() * 0.9f : 0f;
        items.add(it);
        return it;
    }

    private float laneX() {
        float[] lanes = {-3.2f, -1.9f, 0f, 1.9f, 3.2f};
        return lanes[rnd.nextInt(lanes.length)];
    }

    private float pickupX() {
        float[] lanes = {-3.0f, 0f, 3.0f};
        return lanes[rnd.nextInt(lanes.length)];
    }

    /** 物资箱放在路肩外侧，离车再近也要走几十米才够得着。 */
    private float cacheX() {
        float x = 5.7f + rnd.nextFloat() * 2.3f;
        return rnd.nextBoolean() ? x : -x;
    }

    private float aheadZ() {
        return -205f - rnd.nextFloat() * 30f;
    }

    public void update(float dt) {
        if (state != STATE_PLAY) return;
        if (dt <= 0f) return;
        if (dt > 0.06f) dt = 0.06f;

        if (toggleVehicleRequested) {
            toggleVehicleRequested = false;
            toggleVehicle();
        }
        runTime += dt;

        if (hitFlash > 0f) hitFlash = Math.max(0f, hitFlash - dt);
        if (messageT > 0f) {
            messageT -= dt;
            if (messageT <= 0f) message = "";
        }

        if (onFoot) updateOnFoot(dt);
        else updateDriving(dt);

        int d = (int) distance;
        if (d > bestDistance) bestDistance = d;

        // 失败判定放在碰撞和物品更新之后
        if (health <= 0f) {
            finish(onFoot ? "在废土上倒下了" : "车辆在废土上报废了");
        } else if (fuel <= 0f) {
            finish("燃油耗尽，旅程停在这里");
        }
    }

    private void updateDriving(float dt) {
        // 车辆宽度在公路上时正常；冲出公路会明显掉速并吃底盘伤害
        offRoad = Math.abs(carX) > ROAD_HALF - 0.35f;
        float steer = (inputRight ? 1f : 0f) - (inputLeft ? 1f : 0f);
        float steerFactor = Math.min(1f, speed / 12f);
        carX += steer * 8.8f * steerFactor * dt;
        if (carX > CAR_LIMIT) carX = CAR_LIMIT;
        if (carX < -CAR_LIMIT) carX = -CAR_LIMIT;

        float maxSpeed = offRoad ? OFFROAD_SPEED : MAX_SPEED;
        if (fuel > 0f) {
            if (inputGas && !inputBrake) speed += 10.5f * dt;
            if (inputBrake) speed -= 21f * dt;
            if (!inputGas && !inputBrake) speed -= 3.2f * dt;
        } else {
            speed -= 8f * dt;
        }
        // 空气/地面阻力；越小越能滑行
        speed -= speed * (offRoad ? 0.75f : 0.18f) * dt;
        if (speed > maxSpeed) speed -= (speed - maxSpeed) * 5f * dt;
        if (speed < 0f) speed = 0f;

        fuel -= dt * (0.55f + (inputGas ? 0.18f : 0f) + (offRoad ? 0.15f : 0f));
        if (fuel < 0f) fuel = 0f;
        if (offRoad) health -= dt * 1.15f;
        if (health < 0f) health = 0f;

        distance += speed * dt;

        spawnAhead();
        updateItems(dt);
    }

    private boolean hitsCar(float x, float z) {
        return Math.abs(x - carX) < 1.25f && Math.abs(z) < 2.35f;
    }

    private void toggleVehicle() {
        // 按钮只在 PLAY 时出现；这里再防一次非游戏状态
        if (state != STATE_PLAY) return;
        if (onFoot) {
            float cdx = footX - carX;
            boolean close = Math.sqrt(cdx * cdx + footZ * footZ) <= ENTER_RADIUS;
            nearCar = close;
            if (!close) {
                setMessage("先回到车旁才能上车", 1.6f);
                return;
            }
            onFoot = false;
            footYaw = 0f;
            nearCar = false;
            offRoad = false;
            speed = 0f;
            inputLeft = inputRight = inputGas = inputBrake = false;
            walkAxisX = walkAxisY = 0f;
            setMessage("回到车上，继续出发", 1.8f);
        } else {
            speed = 0f;
            offRoad = false;
            onFoot = true;
            // 从靠公路一侧下车
            float side = carX > 3.5f ? -1f : 1f;
            footX = clamp(carX + side * 1.85f, -FOOT_LIMIT_X, FOOT_LIMIT_X);
            footZ = 0.15f;
            footYaw = 0f;
            nearCar = true;
            inputLeft = inputRight = inputGas = inputBrake = false;
            walkAxisX = walkAxisY = 0f;
            setMessage("已下车：靠近物资自动拾取，回车站旁点「上车」", 3.0f);
        }
    }

    private void updateOnFoot(float dt) {
        offRoad = false;
        speed = 0f;

        float mx = walkAxisX;
        // 屏幕前方是 -z：轮盘向上（正 Y）代表前进
        float mz = -walkAxisY;
        if (mx == 0f && mz == 0f) {
            // 兼容旧的按钮输入（无轮盘时）
            mx = (inputRight ? 1f : 0f) - (inputLeft ? 1f : 0f);
            mz = (inputBrake ? 1f : 0f) - (inputGas ? 1f : 0f);
            if (mx != 0f && mz != 0f) {
                mx *= 0.70710678f;
                mz *= 0.70710678f;
            }
        }
        if (mx != 0f || mz != 0f) {
            footYaw = (float) Math.toDegrees(Math.atan2(-mx, -mz));
            float nx = footX + mx * WALK_SPEED * dt;
            float nz = footZ + mz * WALK_SPEED * dt;
            // 车辆是一个不能穿过去的盒子；对角线时允许擦着边绕过
            if (hitsCar(nx, nz)) {
                if (!hitsCar(nx, footZ)) nz = footZ;
                else if (!hitsCar(footX, nz)) nx = footX;
                else { nx = footX; nz = footZ; }
            }
            if (nx > FOOT_LIMIT_X) nx = FOOT_LIMIT_X;
            if (nx < -FOOT_LIMIT_X) nx = -FOOT_LIMIT_X;
            if (nz > FOOT_MAX_Z) nz = FOOT_MAX_Z;
            if (nz < FOOT_MIN_Z) nz = FOOT_MIN_Z;
            footX = nx;
            footZ = nz;
        }
        float cdx = footX - carX;
        nearCar = Math.sqrt(cdx * cdx + footZ * footZ) <= ENTER_RADIUS;
        updateItemsOnFoot(dt);
    }

    private void updateItemsOnFoot(float dt) {
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            it.phase += dt;
            if (it.type == ITEM_ZOMBIE) {
                float dx = footX - it.x;
                float dz = footZ - it.z;
                float dist = (float) Math.sqrt(dx * dx + dz * dz);
                if (dist < 9f && dist > 0.001f) {
                    float chase = 1.1f * dt;
                    if (dist <= chase) {
                        it.x = footX;
                        it.z = footZ;
                    } else {
                        it.x += dx / dist * chase;
                        it.z += dz / dist * chase;
                    }
                    dx = footX - it.x;
                    dz = footZ - it.z;
                    dist = (float) Math.sqrt(dx * dx + dz * dz);
                }
                if (dist < 1.05f) {
                    health -= dt * 15f;
                    if (health < 0f) health = 0f;
                    hitFlash = Math.max(hitFlash, 0.22f);
                    setMessage("丧尸在撕咬你！快回车上", 0.8f);
                }
            } else if (it.type == ITEM_FUEL || it.type == ITEM_REPAIR || it.type == ITEM_CACHE) {
                float dx = footX - it.x;
                float dz = footZ - it.z;
                if (dx * dx + dz * dz <= PICKUP_RADIUS * PICKUP_RADIUS) {
                    if (it.type == ITEM_FUEL) {
                        fuel = Math.min(FUEL_MAX, fuel + 30f);
                        setMessage("捡到油桶：燃油 +30", 1.8f);
                    } else if (it.type == ITEM_REPAIR) {
                        health = Math.min(HEALTH_MAX, health + 24f);
                        setMessage("捡到维修箱：耐久 +24", 1.8f);
                    } else {
                        fuel = Math.min(FUEL_MAX, fuel + 20f);
                        health = Math.min(HEALTH_MAX, health + 12f);
                        setMessage("搜到物资箱：燃油 +20 · 耐久 +12", 2.2f);
                    }
                    items.remove(i);
                }
            }
        }
    }

    private float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private void spawnAhead() {
        if (distance >= nextWreckAt) {
            addItem(ITEM_WRECK, laneX(), aheadZ());
            nextWreckAt = distance + 26f + rnd.nextFloat() * 22f;
        }
        if (distance >= nextZombieAt) {
            addItem(ITEM_ZOMBIE, laneX(), aheadZ());
            nextZombieAt = distance + 34f + rnd.nextFloat() * 28f;
        }
        if (distance >= nextFuelAt) {
            addItem(ITEM_FUEL, pickupX(), aheadZ());
            nextFuelAt = distance + 230f + rnd.nextFloat() * 120f;
        }
        if (distance >= nextRepairAt) {
            addItem(ITEM_REPAIR, pickupX(), aheadZ());
            nextRepairAt = distance + 260f + rnd.nextFloat() * 130f;
        }
        if (distance >= nextCacheAt) {
            addItem(ITEM_CACHE, cacheX(), aheadZ());
            nextCacheAt = distance + 120f + rnd.nextFloat() * 110f;
        }
    }

    private void updateItems(float dt) {
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            it.phase += dt;
            // 车辆相对向前，物件 z 往 + 方向流；丧尸会额外朝车走
            float vz = speed + (it.type == ITEM_ZOMBIE ? it.walk : 0f);
            it.z += vz * dt;
            // 车辆碰撞盒（车头 -2.2 到车尾 2.1，半宽约 1.0）；物资箱只能步行搜
            boolean overlap = it.type != ITEM_CACHE && it.z > -2.35f && it.z < 2.25f
                    && Math.abs(it.x - carX) < 1.42f;
            if (overlap) {
                switch (it.type) {
                    case ITEM_FUEL:
                        fuel = Math.min(FUEL_MAX, fuel + 30f);
                        setMessage("捡到油桶：燃油 +30", 1.8f);
                        items.remove(i);
                        continue;
                    case ITEM_REPAIR:
                        health = Math.min(HEALTH_MAX, health + 24f);
                        setMessage("捡到维修箱：耐久 +24", 1.8f);
                        items.remove(i);
                        continue;
                    case ITEM_ZOMBIE:
                        kills++;
                        health -= 3f;
                        speed *= 0.965f;
                        hitFlash = Math.max(hitFlash, 0.20f);
                        setMessage("碾过一只丧尸", 1.3f);
                        items.remove(i);
                        continue;
                    case ITEM_WRECK:
                        health -= 20f;
                        speed *= 0.50f;
                        hitFlash = 0.55f;
                        setMessage("撞上废车残骸！车体受损", 2.0f);
                        items.remove(i);
                        continue;
                    default:
                        // 物资箱不参与车辆碰撞
                        break;
                }
            }
            if (it.z > 7.5f) items.remove(i);
        }
    }

    private void setMessage(String text, float seconds) {
        message = text;
        messageT = seconds;
    }

    private void finish(String reason) {
        if (state != STATE_PLAY) return;
        if ((int) distance > bestDistance) bestDistance = (int) distance;
        speed = 0f;
        offRoad = false;
        overReason = reason;
        message = "";
        messageT = 0f;
        state = STATE_OVER;
    }
}
