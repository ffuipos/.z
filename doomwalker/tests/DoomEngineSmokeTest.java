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

        // 转向
        float x0 = g.carX;
        g.inputRight = true;
        for (int i = 0; i < 60; i++) g.update(1f / 60f);
        g.inputRight = false;
        check(g.carX > x0, "right steering increases x");
        float x1 = g.carX;
        g.inputLeft = true;
        for (int i = 0; i < 60; i++) g.update(1f / 60f);
        g.inputLeft = false;
        check(g.carX < x1, "left steering decreases x");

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

        // 耐久归零结束
        GameEngine d = new GameEngine();
        d.startNewRun();
        d.items.clear();
        d.health = 0.01f;
        d.carX = 6f;
        d.update(1f / 60f);
        check(d.state == GameEngine.STATE_OVER, "over when health reaches zero");
        check(d.bestDistance >= 0, "best distance tracked");
        System.out.println("DoomEngineSmokeTest OK");
    }
}
