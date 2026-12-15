import com.dsh.doomwalker.GameEngine;

/** JVM 冒烟测试，不依赖 Android：验证驾驶、转向、补给、碰撞和失败条件。 */
public class DoomEngineSmokeTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        GameEngine g = new GameEngine();
        check(g.state == GameEngine.STATE_MENU, "initial state");
        g.requestStart();
        check(g.consumeStartRequest(), "start request consumed");
        check(!g.consumeStartRequest(), "start request cleared");
        g.startNewRun();
        check(g.state == GameEngine.STATE_PLAY, "play state");
        check(g.items.size() >= 6, "opening encounters");

        // 加速前进
        g.items.clear();
        g.inputGas = true;
        float startFuel = g.fuel;
        for (int i = 0; i < 180; i++) g.update(1f / 60f);
        check(g.distance > 30f, "car should travel: " + g.distance);
        check(g.speed > 10f, "gas should accelerate: " + g.speed);
        check(g.fuel < startFuel, "fuel should drain");

        // 前进方向为 -z
        check(g.carZ < 0f, "car moves forward in negative z: " + g.carZ);

        // 转向改变朝向：左转 yaw 增大，右转 yaw 减小
        float yaw0 = g.carYaw;
        g.inputLeft = true;
        for (int i = 0; i < 30; i++) g.update(1f / 60f);
        g.inputLeft = false;
        check(g.carYaw > yaw0, "left steering increases yaw");
        float yaw1 = g.carYaw;
        g.inputRight = true;
        for (int i = 0; i < 30; i++) g.update(1f / 60f);
        g.inputRight = false;
        check(g.carYaw < yaw1, "right steering decreases yaw");

        // 掉头：持续左转，车头转到朝 +z 后反向行驶
        GameEngine u = new GameEngine();
        u.startNewRun();
        u.items.clear();
        u.inputGas = true;
        for (int i = 0; i < 120; i++) u.update(1f / 60f);
        u.inputGas = false;
        u.inputLeft = true;
        for (int i = 0; i < 90; i++) u.update(1f / 60f);
        u.inputLeft = false;
        check(u.carYaw > 120f, "car turned around: yaw=" + u.carYaw);
        float zBefore = u.carZ;
        u.inputGas = true;
        for (int i = 0; i < 60; i++) u.update(1f / 60f);
        u.inputGas = false;
        check(u.carZ > zBefore, "car drives backward after U-turn");

        // 燃油补给
        GameEngine f = new GameEngine();
        f.startNewRun();
        f.items.clear();
        f.fuel = 30f;
        GameEngine.Item can = new GameEngine.Item();
        can.type = GameEngine.ITEM_FUEL;
        can.x = f.carX;
        can.z = 0f;
        f.items.add(can);
        f.update(1f / 60f);
        check(f.fuel > 59f, "fuel pickup: " + f.fuel);

        // 撞残骸掉耐久并掉速
        GameEngine w = new GameEngine();
        w.startNewRun();
        w.items.clear();
        w.speed = 30f;
        float hp = w.health;
        GameEngine.Item wreck = new GameEngine.Item();
        wreck.type = GameEngine.ITEM_WRECK;
        wreck.x = w.carX;
        wreck.z = 0f;
        w.items.add(wreck);
        w.update(1f / 60f);
        check(w.health < hp - 10f, "wreck damages car: " + w.health);
        check(w.speed < 30f, "wreck slows car");
        check(w.items.size() == 1, "wreck stays solid (not removed)");

        // 撞丧尸计击杀
        GameEngine z = new GameEngine();
        z.startNewRun();
        z.items.clear();
        GameEngine.Item zombie = new GameEngine.Item();
        zombie.type = GameEngine.ITEM_ZOMBIE;
        zombie.x = z.carX;
        zombie.z = 0f;
        z.items.add(zombie);
        z.update(1f / 60f);
        check(z.kills == 1, "zombie kill counter");

        // 冲出公路
        GameEngine o = new GameEngine();
        o.startNewRun();
        o.items.clear();
        o.carX = 6f;
        float h0 = o.health;
        o.update(1f / 60f);
        check(o.offRoad, "offroad flag");
        check(o.health < h0, "offroad drains health");

        // ===== 下车步行 =====
        GameEngine foot = new GameEngine();
        foot.startNewRun();
        foot.items.clear();
        foot.requestToggleVehicle();
        foot.update(1f / 60f);
        check(foot.onFoot, "should get out of car");
        check(foot.speed == 0f, "car stops on exit");
        check(foot.nearCar, "exit beside car");
        check(Math.abs(foot.footX - foot.carX) > 1.2f, "exit to side of car");

        // 走路不改里程、不耗油，前进键让 z 变小（向屏幕里走）
        float walkDistance = foot.distance;
        float walkFuel = foot.fuel;
        float walkHealth = foot.health;
        float z0 = foot.footZ;
        foot.inputGas = true;
        for (int i = 0; i < 20; i++) foot.update(1f / 60f);
        foot.inputGas = false;
        check(foot.footZ < z0 - 0.5f, "foot forward reduces z: " + foot.footZ);
        check(foot.distance == walkDistance, "walking does not add driving distance");
        check(foot.fuel == walkFuel, "walking does not burn fuel");
        check(foot.health == walkHealth, "no zombie nearby, no damage");

        // 左右移动
        float fx0 = foot.footX;
        foot.inputLeft = true;
        for (int i = 0; i < 15; i++) foot.update(1f / 60f);
        foot.inputLeft = false;
        check(foot.footX < fx0, "foot left decreases x");
        float fx1 = foot.footX;
        foot.inputRight = true;
        for (int i = 0; i < 15; i++) foot.update(1f / 60f);
        foot.inputRight = false;
        check(foot.footX > fx1, "foot right increases x");

        // 轮盘输入：walkAxisX=右移，walkAxisY=前进（z 减小）
        float rx0 = foot.footX;
        float rz0 = foot.footZ;
        foot.walkAxisX = 1f;
        foot.walkAxisY = 0f;
        for (int i = 0; i < 15; i++) foot.update(1f / 60f);
        foot.walkAxisX = foot.walkAxisY = 0f;
        check(foot.footX > rx0, "joystick right increases x");

        foot.walkAxisX = 0f;
        foot.walkAxisY = 1f;
        float rz1 = foot.footZ;
        for (int i = 0; i < 15; i++) foot.update(1f / 60f);
        foot.walkAxisX = foot.walkAxisY = 0f;
        check(foot.footZ < rz1 - 0.3f, "joystick up reduces z: " + foot.footZ);

        // 斜向 45° 同时改变 x 和 z
        foot.walkAxisX = 0.7071f;
        foot.walkAxisY = 0.7071f;
        float dx0 = foot.footX, dz0 = foot.footZ;
        for (int i = 0; i < 15; i++) foot.update(1f / 60f);
        foot.walkAxisX = foot.walkAxisY = 0f;
        check(foot.footX > dx0 && foot.footZ < dz0, "joystick diagonal moves both axes");

        // 离车太远不能上车
        GameEngine far = new GameEngine();
        far.startNewRun();
        far.requestToggleVehicle();
        far.update(1f / 60f);
        far.footX = -9.5f;
        far.footZ = -20f;
        far.update(1f / 60f);
        check(!far.nearCar, "far from car");
        far.requestToggleVehicle();
        far.update(1f / 60f);
        check(far.onFoot, "cannot enter car from far away");
        check(far.message.contains("先回到车旁"), "distance hint when trying to enter far away");

        // 靠近车辆可重新上车
        GameEngine enter = new GameEngine();
        enter.startNewRun();
        enter.requestToggleVehicle();
        enter.update(1f / 60f);
        enter.requestToggleVehicle();
        enter.update(1f / 60f);
        check(!enter.onFoot, "get back in car when beside it");
        check(enter.speed == 0f, "car stays stopped after entering");

        // 路肩物资箱：只能步行搜
        GameEngine cacheFoot = new GameEngine();
        cacheFoot.startNewRun();
        cacheFoot.requestToggleVehicle();
        cacheFoot.update(1f / 60f);
        cacheFoot.items.clear();
        cacheFoot.fuel = 30f;
        cacheFoot.health = 50f;
        GameEngine.Item cache = new GameEngine.Item();
        cache.type = GameEngine.ITEM_CACHE;
        cache.x = cacheFoot.footX;
        cache.z = cacheFoot.footZ;
        cacheFoot.items.add(cache);
        cacheFoot.update(1f / 60f);
        check(cacheFoot.fuel == 50f, "cache gives +20 fuel on foot: " + cacheFoot.fuel);
        check(cacheFoot.health == 62f, "cache gives +12 health on foot: " + cacheFoot.health);
        check(cacheFoot.items.isEmpty(), "cache removed when searched on foot");

        GameEngine cacheCar = new GameEngine();
        cacheCar.startNewRun();
        cacheCar.items.clear();
        cacheCar.fuel = 30f;
        cacheCar.health = 50f;
        GameEngine.Item cache2 = new GameEngine.Item();
        cache2.type = GameEngine.ITEM_CACHE;
        cache2.x = cacheCar.carX;
        cache2.z = 0f;
        cacheCar.items.add(cache2);
        cacheCar.update(1f / 60f);
        check(cacheCar.fuel < 30f && cacheCar.health == 50f, "cache cannot be collected by car");

        // 步行可以捡油桶
        GameEngine canFoot = new GameEngine();
        canFoot.startNewRun();
        canFoot.requestToggleVehicle();
        canFoot.update(1f / 60f);
        canFoot.items.clear();
        canFoot.fuel = 30f;
        GameEngine.Item can2 = new GameEngine.Item();
        can2.type = GameEngine.ITEM_FUEL;
        can2.x = canFoot.footX;
        can2.z = canFoot.footZ;
        canFoot.items.add(can2);
        canFoot.update(1f / 60f);
        check(canFoot.fuel == 60f, "foot fuel pickup: " + canFoot.fuel);

        // 步行时丧尸会追咬
        GameEngine bite = new GameEngine();
        bite.startNewRun();
        bite.requestToggleVehicle();
        bite.update(1f / 60f);
        bite.items.clear();
        bite.playerHealth = 90f;
        GameEngine.Item biter = new GameEngine.Item();
        biter.type = GameEngine.ITEM_ZOMBIE;
        biter.x = bite.footX;
        biter.z = bite.footZ;
        bite.items.add(biter);
        bite.update(1f / 30f);
        check(bite.playerHealth < 90f, "on-foot zombie attacks player health: " + bite.playerHealth);

        // 医疗包恢复角色生命（仅步行拾取）
        GameEngine med = new GameEngine();
        med.startNewRun();
        med.requestToggleVehicle();
        med.update(1f / 60f);
        med.items.clear();
        med.playerHealth = 40f;
        GameEngine.Item kit = new GameEngine.Item();
        kit.type = GameEngine.ITEM_MEDKIT;
        kit.x = med.footX;
        kit.z = med.footZ;
        med.items.add(kit);
        med.update(1f / 60f);
        check(med.playerHealth == 80f, "medkit restores +40 player health: " + med.playerHealth);
        check(med.items.isEmpty(), "medkit removed on foot pickup");

        // 医疗包不能被车捡到
        GameEngine medCar = new GameEngine();
        medCar.startNewRun();
        medCar.items.clear();
        medCar.playerHealth = 40f;
        GameEngine.Item kit2 = new GameEngine.Item();
        kit2.type = GameEngine.ITEM_MEDKIT;
        kit2.x = medCar.carX;
        kit2.z = medCar.carZ;
        medCar.items.add(kit2);
        medCar.update(1f / 60f);
        check(medCar.playerHealth == 40f, "medkit not collected by car");

        // 近战挥击攻击丧尸：两下打死并计入击杀
        GameEngine atk = new GameEngine();
        atk.startNewRun();
        atk.requestToggleVehicle();
        atk.update(1f / 60f);
        atk.items.clear();
        GameEngine.Item target = new GameEngine.Item();
        target.type = GameEngine.ITEM_ZOMBIE;
        target.hp = 2;
        target.x = atk.footX;
        target.z = atk.footZ - 1.6f;
        atk.items.add(target);
        atk.requestAttack();
        atk.update(1f / 60f);
        check(target.hp == 1, "first melee hit: hp=" + target.hp);
        for (int i = 0; i < 30; i++) atk.update(1f / 60f);
        target.z = atk.footZ - 1.6f;
        atk.requestAttack();
        atk.update(1f / 60f);
        check(atk.items.isEmpty(), "zombie killed after two hits");
        check(atk.kills == 1, "melee kill counted");

        // 镜头旋转：camYaw=90 时，轮盘"前进"应朝世界 -x（左）
        GameEngine cam = new GameEngine();
        cam.startNewRun();
        cam.requestToggleVehicle();
        cam.update(1f / 60f);
        cam.camYaw = 90f;
        float camX0 = cam.footX;
        cam.walkAxisY = 1f;
        for (int i = 0; i < 15; i++) cam.update(1f / 60f);
        cam.walkAxisY = 0f;
        check(cam.footX < camX0, "camYaw 90 makes forward go -x: " + cam.footX);

        // 已取消距离限制：角色能走到离车超过 60 米
        GameEngine range = new GameEngine();
        range.startNewRun();
        range.requestToggleVehicle();
        range.update(1f / 60f);
        range.walkAxisY = 1f;
        for (int i = 0; i < 60 * 20; i++) range.update(1f / 60f);
        range.walkAxisY = 0f;
        float cdx = range.footX - range.carX;
        float cdz = range.footZ - range.carZ;
        float rdist = (float) Math.sqrt(cdx * cdx + cdz * cdz);
        check(rdist > 61f, "no distance limit, foot walks beyond 60m: " + rdist);

        // 视角切换：第三/第一人称来回切换
        GameEngine vp = new GameEngine();
        vp.startNewRun();
        check(!vp.firstPerson, "starts third person");
        vp.requestToggleView();
        vp.update(1f / 60f);
        check(vp.firstPerson, "toggle to first person");
        vp.requestToggleView();
        vp.update(1f / 60f);
        check(!vp.firstPerson, "toggle back to third person");

        // 昼夜时间与太阳高度
        GameEngine dn = new GameEngine();
        dn.startNewRun();
        check(Math.abs(dn.timeOfDay - 0f) < 0.001f, "starts at dawn");
        dn.timeOfDay = 0.25f;
        check(Math.abs(dn.sunHeight() - 1f) < 0.01f, "sun highest at noon: " + dn.sunHeight());
        dn.timeOfDay = 0f;
        check(Math.abs(dn.sunHeight()) < 0.01f, "sun at horizon at dawn/sunset: " + dn.sunHeight());
        dn.timeOfDay = 0.75f;
        check(Math.abs(dn.sunHeight() + 1f) < 0.01f, "sun lowest at midnight: " + dn.sunHeight());
        // 时间推进
        GameEngine dnt = new GameEngine();
        dnt.startNewRun();
        dnt.items.clear();
        float t0 = dnt.timeOfDay;
        dnt.update(1f);
        check(dnt.timeOfDay > t0, "time advances: " + dnt.timeOfDay);

        // 耐久归零结束
        GameEngine d = new GameEngine();
        d.startNewRun();
        d.items.clear();
        d.health = 0.01f;
        d.carX = 6f;
        d.update(1f / 60f);
        check(d.state == GameEngine.STATE_OVER, "over when health reaches zero");
        check(d.bestDistance >= 0, "best distance tracked");

        // ===== 生存：饥饿/口渴/食物/水 =====
        // 开局自带食物和水各 1
        GameEngine s = new GameEngine();
        s.startNewRun();
        check(s.hunger == GameEngine.HUNGER_MAX, "starts full hunger");
        check(s.thirst == GameEngine.THIRST_MAX, "starts full thirst");
        check(s.foodStock == 1 && s.waterStock == 1, "starts with 1 food, 1 water");

        // 随时间消耗；口渴比饥饿快
        float hunger0 = s.hunger;
        float thirst0 = s.thirst;
        for (int i = 0; i < 120; i++) s.update(1f / 60f);
        check(s.hunger < hunger0, "hunger drains over time: " + s.hunger);
        check(s.thirst < thirst0, "thirst drains over time: " + s.thirst);

        // 吃/喝恢复并消耗库存
        s.hunger = 30f;
        s.thirst = 20f;
        s.requestEat();
        s.requestDrink();
        s.update(1f / 60f);
        check(s.hunger > 65f, "eat restores hunger: " + s.hunger);
        check(s.thirst > 60f, "drink restores thirst: " + s.thirst);
        check(s.foodStock == 0 && s.waterStock == 0, "eat/drink consume stock");

        // 没食物时吃无效
        float noFoodHunger = s.hunger;
        s.requestEat();
        s.update(1f / 60f);
        check(s.hunger <= noFoodHunger, "no food, no hunger restore: " + s.hunger);

        // 饥饿/口渴归零持续扣生命
        GameEngine starve = new GameEngine();
        starve.startNewRun();
        starve.items.clear();
        starve.hunger = 0f;
        starve.thirst = 0f;
        starve.playerHealth = 100f;
        starve.update(1f);
        check(starve.playerHealth < 100f, "zero hunger/thirst drains health: " + starve.playerHealth);

        // 驾驶时捡食物/水（库存 +1）
        GameEngine foodCar = new GameEngine();
        foodCar.startNewRun();
        foodCar.items.clear();
        foodCar.foodStock = 0;
        foodCar.waterStock = 0;
        GameEngine.Item canFood = new GameEngine.Item();
        canFood.type = GameEngine.ITEM_FOOD;
        canFood.x = foodCar.carX;
        canFood.z = 0f;
        foodCar.items.add(canFood);
        GameEngine.Item bot = new GameEngine.Item();
        bot.type = GameEngine.ITEM_WATER;
        bot.x = foodCar.carX;
        bot.z = 0f;
        foodCar.items.add(bot);
        foodCar.update(1f / 60f);
        check(foodCar.foodStock == 1, "car picks up food: " + foodCar.foodStock);
        check(foodCar.waterStock == 1, "car picks up water: " + foodCar.waterStock);

        // 步行捡食物/水
        GameEngine foodFoot = new GameEngine();
        foodFoot.startNewRun();
        foodFoot.requestToggleVehicle();
        foodFoot.update(1f / 60f);
        foodFoot.items.clear();
        foodFoot.foodStock = 0;
        GameEngine.Item walkCan = new GameEngine.Item();
        walkCan.type = GameEngine.ITEM_FOOD;
        walkCan.x = foodFoot.footX;
        walkCan.z = foodFoot.footZ;
        foodFoot.items.add(walkCan);
        foodFoot.update(1f / 60f);
        check(foodFoot.foodStock == 1, "on foot picks up food: " + foodFoot.foodStock);

        // 库存满时不再加（上限 5）
        GameEngine cap = new GameEngine();
        cap.startNewRun();
        cap.items.clear();
        cap.foodStock = GameEngine.STOCK_MAX;
        GameEngine.Item capCan = new GameEngine.Item();
        capCan.type = GameEngine.ITEM_FOOD;
        capCan.x = cap.carX;
        capCan.z = 0f;
        cap.items.add(capCan);
        cap.update(1f / 60f);
        check(cap.foodStock == GameEngine.STOCK_MAX, "stock capped at max: " + cap.foodStock);
        check(cap.items.isEmpty(), "full-stock food still picked up and removed");

        // 食物/水会随里程生成
        GameEngine spawn = new GameEngine();
        spawn.startNewRun();
        spawn.items.clear();
        spawn.distance = 0f;
        GameEngine.Item canSpawn = new GameEngine.Item();
        canSpawn.type = GameEngine.ITEM_FOOD;
        canSpawn.x = spawn.carX;
        canSpawn.z = -80f;
        spawn.items.add(canSpawn);
        GameEngine.Item botSpawn = new GameEngine.Item();
        botSpawn.type = GameEngine.ITEM_WATER;
        botSpawn.x = spawn.carX;
        botSpawn.z = -80f;
        spawn.items.add(botSpawn);
        spawn.update(1f / 60f);
        boolean hasFood = false, hasWater = false;
        for (GameEngine.Item it : spawn.items) {
            if (it.type == GameEngine.ITEM_FOOD) hasFood = true;
            if (it.type == GameEngine.ITEM_WATER) hasWater = true;
        }
        check(hasFood && hasWater, "food and water spawn ahead");

        // 饥饿归零扣血 → 最终倒下
        GameEngine dead = new GameEngine();
        dead.startNewRun();
        dead.items.clear();
        dead.hunger = 0f;
        dead.thirst = 0f;
        dead.playerHealth = 0.1f;
        dead.update(1f);
        check(dead.state == GameEngine.STATE_OVER, "starving player falls");

        // 重开重置生存状态
        GameEngine reset = new GameEngine();
        reset.startNewRun();
        reset.hunger = 10f;
        reset.thirst = 10f;
        reset.foodStock = 0;
        reset.waterStock = 0;
        reset.requestStart();
        reset.consumeStartRequest();
        reset.startNewRun();
        check(reset.hunger == GameEngine.HUNGER_MAX && reset.thirst == GameEngine.THIRST_MAX,
                "restart resets hunger/thirst");
        check(reset.foodStock == 1 && reset.waterStock == 1, "restart resets stock");

        System.out.println("DoomEngineSmokeTest OK");
    }
}
