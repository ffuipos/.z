# 末日行者（Doom Walker）

独立安卓 APK：**OpenGL ES 2.0 的 3D 无尽废土驾驶求生**。玩家驾驶一辆改装越野车，在落日、废墟和丧尸出没的公路上往前开，尽可能活得更久、开得更远。

- 包名：`com.dsh.doomwalker`
- 应用名：`末日行者`
- 当前版本：`0.1.0`（versionCode 1）
- 发行标签：`doomwalker-v*`，与《僵尸围城》完全独立，不占用仓库的 Latest 更新通道
- 最低系统：Android 6.0（API 23），需要 OpenGL ES 2.0，横屏

## 玩法

- **驾驶**：越野车沿废土公路自动向前；按住「油门」加速，按住「刹车」减速，左下左右按钮转向。松开油门会慢慢滑行，速度越快转向越明显。
- **燃油**：开局 60 油；行驶、踩油门和冲出公路都会慢慢耗油。路面上的红色油桶可拾取，每个 **+30 油**；油量归零旅程结束。
- **车体耐久**：开局 100。撞上公路上的废车残骸会 **-20 耐久**并立刻大幅掉速；碾过丧尸会 **-3 耐久**并计入击杀；冲出公路（跑道外）会限速并持续掉耐久。耐久归零车辆报废。
- **奖励**：白色红十字符号是维修箱，**+24 耐久**。公路上的东西需要主动转向去撞/捡。
- **速度与里程**：公路最高约 33 单位/秒（HUD 显示 km/h，约 118 km/h）；冲出公路限速 18 单位/秒。行驶距离就是分数。
- **结束与记录**：耐久为 0 或燃油为 0 结束本次旅程；结算显示本次距离、击杀、最佳里程。**最佳里程**通过 SharedPreferences 长期保存；进行中的本次驾驶不存档，退出/重开会重新开始。
- **难度**：随着里程增加，路上会不断生成废车残骸、丧尸、油桶（约每 230~350 米）和维修箱；随机车道上。没有终点，也没有胜利条件，只有更远的里程。

## 操作

横屏，多点触控：

- 左下两个圆形按钮：`◀` 左转 / `▶` 右转。
- 右下小圆：刹车；右下大圆：油门。
- 可以同时按油门 + 转向，也可以同时按刹车 + 转向。
- HUD 顶部显示速度、行驶距离、击杀、燃油和车体耐久条；弹出提示会显示在顶部中间。
- 菜单「开始驾驶」开始；结算「再试一次」重开；结算「返回标题」回菜单。
- 手机返回键：结算页回到标题；菜单/驾驶中退出应用。切到后台时所有按住的按钮会自动释放，不会卡油门。

## 3D 画面

- 真正的 **OpenGL ES 2.0** 渲染：`GLSurfaceView` + 自写着色器（GLSL ES 1.00），没有 Canvas 伪 3D。
- 追尾第三人称镜头，随车横向偏移；车速提高时视野轻微拉宽。
- 天空渐变 + 落日/尘霾 + 热浪光晕（全屏 GL 着色器）；低多边形车辆/丧尸/拾取物/残骸/枯树/石块/电线杆/沙丘/远处建筑剪影全部由单位立方体和圆柱几何组合。逐顶点法线光照 + 距离雾。
- 无尽公路：中间虚线按里程滚动，路旁道具按 24 米分段由哈希决定；路面/路肩/沙地都是实时 3D 几何。无贴图、无第三方库。
- HUD 是叠在 `GLSurfaceView` 上的透明原生 Android View（Canvas 绘制），与 3D 画面分离。

## 工程结构

```
doomwalker/
├── app/
│   ├── AndroidManifest.xml
│   ├── version.properties
│   ├── res/                  图标、主题、字符串
│   └── src/com/dsh/doomwalker/
│       ├── MainActivity.java  GLSurfaceView + HudView 入口与生命周期
│       ├── GameEngine.java    纯 Java 驾驶/碰撞/物资/结算逻辑
│       ├── GameRenderer.java  OpenGL ES 2.0 3D 渲染
│       └── HudView.java       仪表、菜单、结算、触摸按钮
├── tests/DoomEngineSmokeTest.java
├── test.sh                    纯 JVM 玩法冒烟测试
├── build.sh                   aapt2 → javac → d8 → zipalign → apksigner
└── README.md
```

## 构建与测试

无 Gradle，和《僵尸围城》一样：

```bash
cd doomwalker
./build.sh          # 产物 build/doomwalker.apk
./test.sh           # 纯 JVM 引擎测试
```

需要 JDK 17、Android SDK platform 34 与 build-tools 34.0.0。arm64 主机上 `aapt2`/`zipalign` 通过 `/usr/bin/qemu-x86_64-static` 运行。`build.sh` 默认使用 `doomwalker/keystore.jks`（未生成时会做本地自签证书）；CI 使用仓库已有的 Android 签名 Secrets。

## 发行

推标签 `doomwalker-v0.1.0` 会触发 `.github/workflows/doomwalker-release.yml`：

1. 校验标签里的版本号和 `version.properties` 的 `versionName` 一致；
2. 运行 `test.sh`；
3. 构建并签名 `doomwalker/build/doomwalker.apk`；
4. 创建 GitHub Release，`make_latest: false`，不会抢走《僵尸围城》的自动更新通道。

## 当前限制

- 只有一辆车、一条直线废土公路和一种丧尸；没有下车步行、武器、商店或存档式关卡。
- 没有音效/BGM；没有画质/灵敏度设置。
- 所有画面是低多边形无贴图风格；真机 GPU 表现和触控手感需要实机验证。
