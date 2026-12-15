package com.dsh.doomwalker;

import java.util.ArrayList;
import java.util.Random;

/**
 * 《末日行者》的纯 Java 玩法/物理状态。3D 渲染和 Android 界面都只读这个对象。
 * 车辆固定在 z=0 的“相对前方”，路边物资的 z 向 + 方向流过来。
 */
public class GameEngine {

    public static final int STATE_MENU = 0;
    public static final int STATE_PLAY = 1;
    public static final int STATE_OVER = 2;

    public static final int ITEM_FUEL = 0;
    public static final int ITEM_REPAIR = 1;
    public static final int ITEM_WRECK = 2;
    public static final int ITEM_ZOMBIE = 3;

    public static final float ROAD_HALF = 4.5f;
    public static final float CAR_LIMIT = 8.0f;
    public static final float MAX_SPEED = 33f;
    public static final float OFFROAD_SPEED = 18f;
    public static final float FUEL_MAX = 100f;
    public static final float HEALTH_MAX = 100f;

    /** 路面上会动/会撞的物件。z 为相对车辆的位置，负数在前方。 */
    public static class Item {
        public int type;
        public float x, z;
        public float phase;
        public float walk; // 丧尸会朝车辆走，相对流速稍快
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

    // 驾驶输入由 HUD 触摸写入
    public volatile boolean inputLeft, inputRight, inputGas, inputBrake;

    private volatile boolean startRequested;
    private volatile boolean menuRequested;

    private float nextWreckAt;
    private float nextZombieAt;
    private float nextFuelAt;
    private float nextRepairAt;

    public void requestStart() { startRequested = true; }
    public void requestMenu() { menuRequested = true; }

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
        message = "系好安全带，出发";
        messageT = 2.0f;
        runTime = 0f;
        inputLeft = inputRight = inputGas = inputBrake = false;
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
        nextWreckAt = 32f;
        nextZombieAt = 55f;
        nextFuelAt = 180f;
        nextRepairAt = 300f;
    }

    public void goToMenu() {
        state = STATE_MENU;
        inputLeft = inputRight = inputGas = inputBrake = false;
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

    private float aheadZ() {
        return -205f - rnd.nextFloat() * 30f;
    }

    public void update(float dt) {
        if (state != STATE_PLAY) return;
        if (dt <= 0f) return;
        if (dt > 0.06f) dt = 0.06f;
        runTime += dt;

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
        if (hitFlash > 0f) hitFlash = Math.max(0f, hitFlash - dt);
        if (messageT > 0f) {
            messageT -= dt;
            if (messageT <= 0f) message = "";
        }

        distance += speed * dt;

        spawnAhead();
        updateItems(dt);
        int d = (int) distance;
        if (d > bestDistance) bestDistance = d;

        // 失败判定放在碰撞和物品更新之后
        if (health <= 0f) {
            finish("车辆在废土上报废了");
        } else if (fuel <= 0f) {
            finish("燃油耗尽，旅程停在这里");
        }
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
    }

    private void updateItems(float dt) {
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            it.phase += dt;
            // 车辆相对向前，物件 z 往 + 方向流；丧尸会额外朝车走
            float vz = speed + (it.type == ITEM_ZOMBIE ? it.walk : 0f);
            it.z += vz * dt;
            // 车辆碰撞盒（车头 -2.2 到车尾 2.1，半宽约 1.0）
            boolean overlap = it.z > -2.35f && it.z < 2.25f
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
                    default: // WRECK
                        health -= 20f;
                        speed *= 0.50f;
                        hitFlash = 0.55f;
                        setMessage("撞上废车残骸！车体受损", 2.0f);
                        items.remove(i);
                        continue;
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
