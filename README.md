# 僵尸围城（Zombie Siege）

横版 2D 像素塔防 + 自动守军。安卓原生 Java 版（`Canvas` 逐帧绘制，不用 WebView、不引入第三方库），
另附一份网页试玩版 `zombie-siege.html`。

## 玩法

- **100 × 101 格大地图**（每格 50 单位，共 5000 × 5050），底面是像素草地贴图；基地在地图中央。默认镜头显示基地附近约 17 × 11 格的视野。
- **镜头**：单指拖动平移地图，双指捏合缩放；最远可以缩到看见整张地图，最近可放大约 3 倍。地形会跟着镜头滚动。
- 界面左上角显示天数、昼夜、基地血量、僵尸数、木材、石材、人口、粮食、守军和击杀。
- **时间按天计**：一天 3 分钟，前 68% 是白天（僵尸零星来袭），之后入夜（攻势约 2.2 倍）。天亮不清场，没死透的僵尸会继续围攻。
- **建筑工人**：开局 2 名，最多 6 名。放下建筑后先变成工地，工人会在地图上寻路走过去施工，进度条满了才真正建成。
- 游戏内角色、僵尸、农田、路障、炮塔、基地和工地全部使用 2D 像素画精灵，带两帧行走动画、最近邻缩放和落地阴影。
- **战士与弓箭手**：开局 2 战士 + 2 弓手，会自动用 A* 格子寻路绕过路障、农田、炮塔、树木和石头，迎击进入基地 1500 单位范围内的僵尸；战士近战扛线，弓手远程放箭。每天天亮存活者回满血，并按天数补齐守军（最多 24 名，战士弓手各半）。
- **自动存档**：游戏中每 2 秒、暂停和返回菜单时保存；重开应用后主菜单可「继续游戏」或「新游戏」。（v1.10 修改了地图和资源，旧存档不兼容会被重置。）
- **树木和石头**：地图上随机分布，占满一格并挡住移动和建造。点树木可以「砍伐」得到 6 木材，点石头可以「开采」得到 6 石材；采集后地块清空，僵尸的寻路也会更新。僵尸会绕过树木石头（不会主动拆它们）。
- **先点地图上的空格子，再在弹出面板里选择要造的建筑**；整张地图的空地都可以建，建筑吸附到格子中心，等待工人施工。
- 点中央基地格子可花 12 石材修基地（+30 血量）；点已有建筑可拆除并返还一半材料（炮塔 8木+4石、农田 6木、路障 4木），点工地可取消施工并全额返还。树木石头要先采集，不能直接拆。
- 建筑会占据整格并挡住僵尸。**木材和石材**来自采集树木石头、每天结算奖励；开局有 60 木材和 30 石材。炮塔花费 16木+8石，农田 12木，路障 8木。
- **人口**：开局 6 人，上限 40。每人每秒吃 0.1 粮食；不再自动产出资源。
- **粮食**：开局 25。每块农田每秒产 0.8 粮食；每天结束 +5 粮食，并从当天结算获得木材（4+2×天数）和石材（2+天数）；粮食够就收留 1 名幸存者（+1 人口）。
- 粮食见底会断粮，每 5 秒走掉 1 人；人口归零则「无人幸存」失败（基地被拆则「基地陷落」）。
- 农田、路障、炮塔都会被僵尸攻击，农田被拆也会停产。僵尸和守军寻路都会绕开自然障碍；僵尸无视玩家建筑寻路，碰到路障/建筑就停下来拆。

## 目录

```
android/                 安卓工程
  app/src/...            Java 源码（Game 逻辑 / GameView 绘制 / Updater 自动更新）
  app/res/               图标、主题、字符串
  app/version.properties 版本号（唯一来源）
  update-repo.txt        GitHub 仓库：owner/repo
  build.sh               无 Gradle 打包脚本
.github/workflows/       打 tag 自动构建并发布 Release
zombie-siege.html        网页版（浏览器试玩，旧 17×11 版本）
```

## 自动更新怎么工作

1. 应用启动（主菜单）时，请求
   `https://api.github.com/repos/<update-repo.txt>/releases/latest`，
   结果 6 小时内不重复请求；主菜单的「检查更新」按钮可随时手动触发。
2. 把 Release 的 `tag_name`（去掉 `v`）和当前版本号比较，更高就弹窗提示更新。
3. 用户点「立即更新」后下载 Release 里的 `.apk` 附件（任意 `.apk`，优先 `zombie-siege.apk`），
   下载完成用系统安装器安装；Android 8+ 会先引导授权「安装未知应用」。
4. 更新只在主菜单自动提示；游戏里不会弹窗打断。

> 仓库必须 **Public**（脚本不调用需要登录的 GitHub API）。
> 第一次从 v1.0 升级到 v1.1 需要手动安装 v1.1，因为 v1.0 还没有更新器；之后才会自动提示。

## 发布新版本

### 方式 A：GitHub Actions 自动发布（推荐）

1. 把仓库推到 GitHub 并设为 Public。
2. 在仓库 **Settings → Secrets and variables → Actions** 添加：
   - `ANDROID_KEYSTORE_BASE64`：签名 keystore 的 base64（`base64 -w0 android/keystore.jks`）
   - `ANDROID_KEYSTORE_PASS`：keystore 密码
   - `ANDROID_KEY_ALIAS`：key 别名（默认 `game`）
   - `ANDROID_KEY_PASS`：key 密码
3. 升级版本：改 `android/app/version.properties`，`versionCode` 必须每次 +1，`versionName` 与 tag 一致。
4. 提交并打 tag 推送：

   ```bash
   git add -A && git commit -m "release v1.2"
   git tag v1.2
   git push && git push --tags
   ```

5. Actions 会构建 APK 并创建 Release（tag `v1.2`，附件 `zombie-siege.apk`）。

### 方式 B：手动发布

1. 本地构建：`cd android && ./build.sh`，产物 `android/build/zombie-siege.apk`。
2. GitHub 仓库 **Releases → Draft a new release**：tag 填 `v<versionName>`（如 `v1.2`），
   上传 APK 附件即可。应用下次启动就会检测到。

## 本地构建

依赖：JDK 17、Android SDK 的 `platforms;android-34` 与 `build-tools;34.0.0`，以及 `zip`。

```bash
cd android
./build.sh                    # 读取 update-repo.txt
UPDATE_REPO=owner/repo ./build.sh
```

默认用同目录 `keystore.jks` 签名；**同一个 App 的所有版本必须用同一份 keystore 签名**，
否则系统安装器会拒绝覆盖安装。keystore 不要提交到仓库（已在 `.gitignore`）。

各版本号修改点只有 `android/app/version.properties`；脚本会注入 APK 清单。

## 免责

个人自用项目，素材均为代码生成；无特殊授权要求。
