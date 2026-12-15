package com.dsh.doomwalker;

import java.util.ArrayList;
import java.util.Random;

/**
 * 《末日行者》的纯 Java 玩法/物理状态。3D 渲染和 Android 界面都只读这个对象。
 * 世界坐标：x 横向（公路中心 0，路宽 ±4.5，可开范围 ±8），z 纵向（车初始朝 -z 前进）。
 * 车辆可自由转向（yaw），持续左转/右转可以掉头反向行驶。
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
    public static final int ITEM_MEDKIT = 5;
    public static final int ITEM_FOOD = 6;
    public static final int ITEM_WATER = 7;

    public static final float ROAD_HALF = 4.5f;
    public static final float CAR_LIMIT = 25.0f;
    public static final float MAX_SPEED = 33f;
    public static final float OFFROAD_SPEED = 18f;
    public static final float FUEL_MAX = 100f;
    public static final float HEALTH_MAX = 100f;
    public static final float PLAYER_HEALTH_MAX = 100f;
    public static final float HUNGER_MAX = 100f;
    public static final float THIRST_MAX = 100f;
    public static final int STOCK_MAX = 5;

    // 昼夜循环：一天 3 分钟，timeOfDay 0=日出，0.25=正午，0.5=日落，0.75=午夜
    public static final float DAY_LENGTH = 180f;

    // 车辆转向（自由驾驶，可掉头）
    public static final float TURN_RATE = 110f; // 度/秒，满速时

    // 下车步行
    public static final float WALK_SPEED = 4.6f;
    public static final float FOOT_RADIUS = 60f;   // 角色以车为圆心的活动半径（去掉不对称空气墙）
    public static final float ENTER_RADIUS = 3.4f;
    public static final float PICKUP_RADIUS = 1.55f;

    // 近战攻击
    public static final float ATTACK_RANGE = 1.9f;
    public static final float ATTACK_ARC = 0.64f; // cos(约 50°)

    /** 世界里的物件。x/z 为世界坐标。 */
    public static class Item {
        public int type;
        public float x, z;
        public float phase;
        public float walk; // 丧尸会朝车辆/角色走
        public int hp;     // 丧尸血量（近战需要多下），其余为 1
    }

    public final ArrayList<Item> items = new ArrayList<>();
    private final Random rnd = new Random();

    public volatile int state = STATE_MENU;
    public volatile float carX;
    public volatile float carZ;
    public volatile float carYaw; // 度，0 = 朝 -z（前方）；左转增大
    public volatile float camYaw; // 步行镜头朝向（度），手指滑动旋转
    public volatile float speed;
    public volatile float fuel = 60f;
    public volatile float health = HEALTH_MAX;
    public volatile float playerHealth = PLAYER_HEALTH_MAX;
    public volatile float hunger = HUNGER_MAX;
    public volatile float thirst = THIRST_MAX;
    public volatile int foodStock = 1;
    public volatile int waterStock = 1;
    public volatile float distance;
    public volatile int kills;
    public volatile int bestDistance;
    public volatile boolean offRoad;
    public volatile float hitFlash;
    public volatile String message = "";
    public volatile String overReason = "";
    public volatile float messageT;
    public volatile float runTime;
    public volatile float timeOfDay; // 0..1

    // 步行角色状态（世界坐标）
    public volatile boolean onFoot;
    public volatile float footX;
    public volatile float footZ;
    public volatile float footYaw;
    public volatile boolean nearCar;

    // 近战攻击状态
    public volatile float attackT;       // >0 表示正在挥击（动画计时）
    public volatile float attackCooldown;

    // 驾驶输入由 HUD 触摸写入
    public volatile boolean inputLeft, inputRight, inputGas, inputBrake;
    // 步行轮盘输入（-1..1 的连续方向向量），由 HUD 虚拟摇杆写入
    public volatile float walkAxisX;
    public volatile float walkAxisY;
    // 视角模式：false=第三人称，true=第一人称
    public volatile boolean firstPerson;

    private volatile boolean startRequested;
    private volatile boolean menuRequested;
    private volatile boolean toggleVehicleRequested;
    private volatile boolean attackRequested;
    private volatile boolean toggleViewRequested;
    private volatile boolean eatRequested;
    private volatile boolean drinkRequested;

    private float nextWreckAt;
    private float nextZombieAt;
    private float nextFuelAt;
    private float nextRepairAt;
    private float nextCacheAt;
    private float nextMedkitAt;
    private float nextFoodAt;
    private float nextWaterAt;

    public void requestStart() { startRequested = true; }
    public void requestMenu() { menuRequested = true; }
    public void requestToggleVehicle() { toggleVehicleRequested = true; }
    public void requestAttack() { attackRequested = true; }
    public void requestToggleView() { toggleViewRequested = true; }
    public void requestEat() { eatRequested = true; }
    public void requestDrink() { drinkRequested = true; }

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

    private float rad(float deg) { return (float) Math.toRadians(deg); }
    /** 车辆前进方向（世界 x/z 单位向量）。 */
    public float forwardX() { return -((float) Math.sin(rad(carYaw))); }
    public float forwardZ() { return -((float) Math.cos(rad(carYaw))); }

    public void startNewRun() {
        state = STATE_PLAY;
        carX = 0f;
        carZ = 0f;
        carYaw = 0f;
        camYaw = 0f;
        speed = 10f;
        fuel = 60f;
        health = HEALTH_MAX;
        playerHealth = PLAYER_HEALTH_MAX;
        hunger = HUNGER_MAX;
        thirst = THIRST_MAX;
        foodStock = 1;
        waterStock = 1;
        distance = 0f;
        kills = 0;
        offRoad = false;
        hitFlash = 0f;
        overReason = "";
        message = "出发！可掉头回去捡错过的物资";
        messageT = 3.0f;
        runTime = 0f;
        timeOfDay = 0f;
        inputLeft = inputRight = inputGas = inputBrake = false;
        walkAxisX = walkAxisY = 0f;
        onFoot = false;
        footX = 0f;
        footZ = 0f;
        footYaw = 0f;
        nearCar = false;
        attackT = 0f;
        attackCooldown = 0f;
        toggleVehicleRequested = false;
        attackRequested = false;
        toggleViewRequested = false;
        firstPerson = false;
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
        nextMedkitAt = 200f;
        nextFoodAt = 80f;
        nextWaterAt = 130f;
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
        attackT = 0f;
        attackCooldown = 0f;
        toggleVehicleRequested = false;
        attackRequested = false;
        toggleViewRequested = false;
        firstPerson = false;
        carX = 0f;
        carZ = 0f;
        carYaw = 0f;
        camYaw = 0f;
        speed = 0f;
        fuel = 60f;
        health = HEALTH_MAX;
        playerHealth = PLAYER_HEALTH_MAX;
        hunger = HUNGER_MAX;
        thirst = THIRST_MAX;
        foodStock = 1;
        waterStock = 1;
        distance = 0f;
        kills = 0;
        offRoad = false;
        hitFlash = 0f;
        overReason = "";
        message = "";
        messageT = 0f;
        runTime = 0f;
        timeOfDay = 0f;
        items.clear();
    }

    private Item addItem(int type, float x, float z) {
        Item it = new Item();
        it.type = type;
        it.x = x;
        it.z = z;
        it.phase = rnd.nextFloat() * 6.28318f;
        it.walk = type == ITEM_ZOMBIE ? 1.2f + rnd.nextFloat() * 0.9f : 0f;
        it.hp = type == ITEM_ZOMBIE ? 2 : 1;
        items.add(it);
        return it;
    }

    private float laneX() {
        return (rnd.nextFloat() * 2f - 1f) * 18f; // 散布在废土上，不只公路
    }

    private float pickupX() {
        return (rnd.nextFloat() * 2f - 1f) * 15f;
    }

    private float cacheX() {
        float x = 10f + rnd.nextFloat() * 8f;
        return rnd.nextBoolean() ? x : -x;
    }

    /** 废弃车分布在公路两侧/荒原，避开车道中心，不挡路。 */
    private float wreckX() {
        float x = 6f + rnd.nextFloat() * 14f;
        return rnd.nextBoolean() ? x : -x;
    }

    private float aheadZ() {
        // 沿当前前进方向，在车前方 205~235 处生成
        return carZ + forwardZ() * (140f + rnd.nextFloat() * 30f);
    }

    /** 太阳高度：1=正午最高，0=日出/日落地平线，-1=午夜最低。 */
    public float sunHeight() {
        return (float) Math.cos((timeOfDay - 0.25f) * Math.PI * 2f);
    }

    public void update(float dt) {
        if (state != STATE_PLAY) return;
        if (dt <= 0f) return;
        if (dt > 0.06f) dt = 0.06f;

        if (toggleVehicleRequested) {
            toggleVehicleRequested = false;
            toggleVehicle();
        }
        if (toggleViewRequested) {
            toggleViewRequested = false;
            firstPerson = !firstPerson;
        }
        runTime += dt;
        timeOfDay = (runTime / DAY_LENGTH) % 1f;

        // 生存：饥饿口渴随时间下降，归零持续扣生命
        hunger -= dt * 0.30f;
        thirst -= dt * 0.45f;
        if (hunger <= 0f) { hunger = 0f; playerHealth -= dt * 2f; }
        if (thirst <= 0f) { thirst = 0f; playerHealth -= dt * 3f; }
        if (playerHealth < 0f) playerHealth = 0f;
        if (eatRequested) {
            eatRequested = false;
            if (foodStock > 0 && hunger < HUNGER_MAX) {
                foodStock--;
                hunger = Math.min(HUNGER_MAX, hunger + 40f);
                setMessage("吃下食物：饱食 +40", 1.5f);
            }
        }
        if (drinkRequested) {
            drinkRequested = false;
            if (waterStock > 0 && thirst < THIRST_MAX) {
                waterStock--;
                thirst = Math.min(THIRST_MAX, thirst + 45f);
                setMessage("喝水：口渴 +45", 1.5f);
            }
        }

        if (attackT > 0f) attackT = Math.max(0f, attackT - dt);
        if (attackCooldown > 0f) attackCooldown = Math.max(0f, attackCooldown - dt);
        if (attackRequested) {
            attackRequested = false;
            if (onFoot && attackCooldown <= 0f) performAttack();
        }

        if (hitFlash > 0f) hitFlash = Math.max(0f, hitFlash - dt);
        if (messageT > 0f) {
            messageT -= dt;
            if (messageT <= 0f) message = "";
        }

        if (onFoot) updateOnFoot(dt);
        else updateDriving(dt);

        int d = (int) distance;
        if (d > bestDistance) bestDistance = d;

        if (playerHealth <= 0f) {
            finish("在废土上倒下了");
        } else if (health <= 0f) {
            finish("车辆在废土上报废了");
        } else if (fuel <= 0f) {
            finish("燃油耗尽，旅程停在这里");
        }
    }

    private void updateDriving(float dt) {
        // 转向：左转 yaw 增大，右转减小；速度越快转向越明显，车停也能原地掉头
        float steer = (inputRight ? 1f : 0f) - (inputLeft ? 1f : 0f);
        float speedFactor = Math.min(1f, (speed + 4f) / 12f);
        carYaw += (-steer) * TURN_RATE * speedFactor * dt;
        // 归一化 yaw 到 (-180, 180]
        if (carYaw > 180f) carYaw -= 360f;
        if (carYaw <= -180f) carYaw += 360f;

        // 沿朝向前进
        carX += forwardX() * speed * dt;
        carZ += forwardZ() * speed * dt;
        if (carX > CAR_LIMIT) carX = CAR_LIMIT;
        if (carX < -CAR_LIMIT) carX = -CAR_LIMIT;

        offRoad = Math.abs(carX) > ROAD_HALF - 0.35f;
        float maxSpeed = offRoad ? OFFROAD_SPEED : MAX_SPEED;
        if (fuel > 0f) {
            if (inputGas && !inputBrake) speed += 10.5f * dt;
            if (inputBrake) speed -= 21f * dt;
            if (!inputGas && !inputBrake) speed -= 3.2f * dt;
        } else {
            speed -= 8f * dt;
        }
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
        return Math.abs(x - carX) < 1.25f && Math.abs(z - carZ) < 2.35f;
    }

    private void toggleVehicle() {
        if (state != STATE_PLAY) return;
        if (onFoot) {
            float cdx = footX - carX;
            boolean close = Math.sqrt(cdx * cdx + (footZ - carZ) * (footZ - carZ)) <= ENTER_RADIUS;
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
            // 从靠公路一侧下车，面朝车头方向
            float side = carX > 3.5f ? -1f : 1f;
            footX = clamp(carX + side * 1.85f, -(CAR_LIMIT + 2f), CAR_LIMIT + 2f);
            footZ = carZ + 0.15f;
            footYaw = carYaw;
            camYaw = carYaw;
            nearCar = true;
            inputLeft = inputRight = inputGas = inputBrake = false;
            walkAxisX = walkAxisY = 0f;
            setMessage("已下车：拖动轮盘移动，按「攻击」打丧尸", 3.0f);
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
            // 把"相对镜头"的移动方向转到世界坐标（镜头朝向由手指滑动控制）
            double a = Math.toRadians(camYaw);
            float worldMx = (float) (mx * Math.cos(a) + mz * Math.sin(a));
            float worldMz = (float) (-mx * Math.sin(a) + mz * Math.cos(a));
            footYaw = (float) Math.toDegrees(Math.atan2(-worldMx, -worldMz));
            float nx = footX + worldMx * WALK_SPEED * dt;
            float nz = footZ + worldMz * WALK_SPEED * dt;
            // 车辆是一个不能穿过去的盒子；对角线时允许擦着边绕过
            if (hitsCar(nx, nz)) {
                if (!hitsCar(nx, footZ)) nz = footZ;
                else if (!hitsCar(footX, nz)) nx = footX;
                else { nx = footX; nz = footZ; }
            }
            // 取消离车距离限制，只留很宽的世界边界，角色可在废土上自由探索
            if (nx > 150f) nx = 150f;
            if (nx < -150f) nx = -150f;
            if (nz > 500f) nz = 500f;
            if (nz < -500f) nz = -500f;
            footX = nx;
            footZ = nz;
        }
        float cdx = footX - carX;
        nearCar = Math.sqrt(cdx * cdx + (footZ - carZ) * (footZ - carZ)) <= ENTER_RADIUS;
        updateItemsOnFoot(dt);
    }

    private void performAttack() {
        attackT = 0.28f;
        attackCooldown = 0.42f;
        float fx = -((float) Math.sin(rad(footYaw)));
        float fz = -((float) Math.cos(rad(footYaw)));
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            if (it.type != ITEM_ZOMBIE) continue;
            float dx = it.x - footX;
            float dz = it.z - footZ;
            float dist = (float) Math.sqrt(dx * dx + dz * dz);
            if (dist < ATTACK_RANGE && dist > 0.001f) {
                float dot = (dx * fx + dz * fz) / dist;
                if (dot > ATTACK_ARC) {
                    it.hp--;
                    if (it.hp <= 0) {
                        kills++;
                        items.remove(i);
                        hitFlash = Math.max(hitFlash, 0.15f);
                        setMessage("击杀一只丧尸", 1.2f);
                    } else {
                        setMessage("丧尸被你击退了", 0.8f);
                    }
                }
            }
        }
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
                    playerHealth -= dt * 15f;
                    if (playerHealth < 0f) playerHealth = 0f;
                    hitFlash = Math.max(hitFlash, 0.22f);
                    setMessage("丧尸在撕咬你！快反击", 0.8f);
                }
            } else if (it.type == ITEM_FUEL || it.type == ITEM_REPAIR
                    || it.type == ITEM_CACHE || it.type == ITEM_MEDKIT
                    || it.type == ITEM_FOOD || it.type == ITEM_WATER) {
                float dx = footX - it.x;
                float dz = footZ - it.z;
                if (dx * dx + dz * dz <= PICKUP_RADIUS * PICKUP_RADIUS) {
                    if (it.type == ITEM_FUEL) {
                        fuel = Math.min(FUEL_MAX, fuel + 30f);
                        setMessage("捡到油桶：燃油 +30", 1.8f);
                    } else if (it.type == ITEM_REPAIR) {
                        health = Math.min(HEALTH_MAX, health + 24f);
                        setMessage("捡到维修箱：耐久 +24", 1.8f);
                    } else if (it.type == ITEM_MEDKIT) {
                        playerHealth = Math.min(PLAYER_HEALTH_MAX, playerHealth + 40f);
                        setMessage("捡到医疗包：生命 +40", 1.8f);
                    } else if (it.type == ITEM_FOOD) {
                        if (foodStock < STOCK_MAX) {
                            foodStock++;
                            setMessage("捡到罐头：食物 +1", 1.5f);
                        } else {
                            setMessage("背包已满，装不下罐头", 1.3f);
                        }
                    } else if (it.type == ITEM_WATER) {
                        if (waterStock < STOCK_MAX) {
                            waterStock++;
                            setMessage("捡到水瓶：饮水 +1", 1.5f);
                        } else {
                            setMessage("背包已满，装不下水瓶", 1.3f);
                        }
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
            addItem(ITEM_WRECK, wreckX(), aheadZ());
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
        if (distance >= nextMedkitAt) {
            addItem(ITEM_MEDKIT, pickupX(), aheadZ());
            nextMedkitAt = distance + 220f + rnd.nextFloat() * 160f;
        }
        if (distance >= nextFoodAt) {
            addItem(ITEM_FOOD, pickupX(), aheadZ());
            nextFoodAt = distance + 160f + rnd.nextFloat() * 90f;
        }
        if (distance >= nextWaterAt) {
            addItem(ITEM_WATER, pickupX(), aheadZ());
            nextWaterAt = distance + 130f + rnd.nextFloat() * 80f;
        }
    }

    private void updateItems(float dt) {
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            it.phase += dt;
            // 车与物件的世界距离碰撞盒
            boolean overlap = it.type != ITEM_CACHE && it.type != ITEM_MEDKIT
                    && Math.abs(it.x - carX) < 1.42f
                    && Math.abs(it.z - carZ) < 2.25f;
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
                    case ITEM_FOOD:
                        if (foodStock < STOCK_MAX) {
                            foodStock++;
                            setMessage("捡到罐头：食物 +1", 1.5f);
                        } else {
                            setMessage("背包已满，装不下罐头", 1.3f);
                        }
                        items.remove(i);
                        continue;
                    case ITEM_WATER:
                        if (waterStock < STOCK_MAX) {
                            waterStock++;
                            setMessage("捡到水瓶：饮水 +1", 1.5f);
                        } else {
                            setMessage("背包已满，装不下水瓶", 1.3f);
                        }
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
                        speed *= 0.25f;
                        hitFlash = 0.55f;
                        setMessage("撞上废弃汽车！车体受损", 2.0f);
                        // 实体障碍：废弃车不消失，车被挡回一点
                        carX -= forwardX() * 2.6f;
                        carZ -= forwardZ() * 2.6f;
                        continue;
                    default:
                        break;
                }
            }
            // 离车太远（前后都算）就回收，掉头回来捡时不会误删
            if (Math.abs(it.z - carZ) > 300f) items.remove(i);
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
