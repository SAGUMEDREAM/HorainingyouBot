# HorainingyouBot

基于 Spring Boot 4 + Shiro 的多模块 QQ 机器人，支持插件化扩展与运行时装卸。

---

## 一、模块结构

```
HorainingyouBot
├── Core                    核心：事件总线、命令系统、插件框架、数据层、Web 层
├── App                     启动模块：Spring Boot 入口，聚合全部内置插件
├── EssentialBot            内置插件：签到 / 随机 / 点歌 / 工具类
├── TouhouBot               内置插件：东方 Project 相关
├── Maimai                  内置插件：maimai 成绩查询
├── OtomadHelper            内置插件：音MAD 制作辅助
└── IntelligenceAgencies    内置插件：关键词采集与跨群宣发
```

`Core` 不依赖任何业务模块，业务模块只依赖 `Core`，`App` 负责把它们组装起来。
新增一个功能域 = 新建一个模块 + 实现 `BotPlugin`，无需改动 `Core`。

---

## 二、插件框架

### 2.1 核心概念

| 类型 | 位置 | 职责 |
| --- | --- | --- |
| `BotPlugin` | `Core/plugin` | 插件契约：id、元信息、生命周期 |
| `PluginContext` | `Core/plugin` | 插件运行上下文：注册命令 / 监听 / 定时任务 |
| `PluginDescriptor` | `Core/plugin` | 描述符，可来自代码或 jar 内 `plugin.json` |
| `PluginManager` | `Core/plugin` | 发现、加载、启停、卸载、安装 |
| `PluginContainer` | `Core/plugin` | 运行时容器：实例 + 类加载器 + 状态 + 已注册资源 |
| `PluginClassLoader` | `Core/plugin` | 外部插件类隔离（API 父优先，其余子优先） |
| `ResourceOwners` | `Core/plugin` | 资源归属标记，实现「精确回收」 |

### 2.2 生命周期

```
实例化 → 依赖注入 → onLoad(ctx) → onEnable() → [运行中]
                                          ↓
                                   onDisable() → onUnload() → 类加载器释放
```

- `onLoad(ctx)`：每个实例只调用一次，在这里注册命令与事件；
- `onEnable()` / `onDisable()`：可反复调用，用于开关；
- `onUnload()`：释放插件自己持有的外部资源（线程池、连接、句柄）。

### 2.3 资源归属与自动回收

这是「插件能自由卸载」的关键设计。

插件在 `onLoad` 期间通过 `PluginContext`（或直接调用 `Commands` / `EventKey`）注册的资源，
会被自动打上**插件 id 归属标记**：

```java
public class DemoPlugin implements BotPlugin {
    @Override public String getId() { return "demo"; }

    @Override public void onLoad(PluginContext ctx) {
        // ① 命令 —— 卸载时自动从命令树移除（含别名）
        ctx.registerCommand(CommandNode.createRoot("hello")
                .withExecutor((bot, event, args) -> bot.sendMsg(event, "hi", false)));

        // ② 事件监听 —— 卸载时自动从总线移除
        ctx.listen(EveryEvents.RECEIVE_ANY, event -> {
            // ...
            return EventResult.PASS;
        });

        // ③ 定时任务 —— 卸载时自动取消
        ctx.scheduleAtFixedRate(this::tick, 0, 10, TimeUnit.SECONDS);
    }
}
```

卸载时框架依次执行：取消定时任务 → 注销命令 → 注销监听 → `onUnload()` → 关闭类加载器。
**不会留下任何幽灵命令或幽灵监听。**

停用（`disable`）与卸载（`unload`）的区别：

- `disable`：实例保留，但命令解析与事件派发会被「归属门禁」拦截，立即失效；可 `enable` 恢复；
- `unload`：资源全部回收、类加载器关闭，可再次 `load`。

---

## 三、写一个外部 jar 插件

### 3.1 目录约定

```
plugins/
└── demo-plugin-1.0.0.jar
```

### 3.2 jar 内必须包含 `plugin.json`

```json
{
  "id": "demo_plugin",
  "name": "示例插件",
  "version": "1.0.0",
  "main": "com.example.DemoPlugin",
  "description": "一句话描述",
  "authors": ["someone"],
  "depends": [],
  "apiVersion": 1
}
```

约束：

- `id` 必须匹配 `[a-z0-9][a-z0-9_-]{1,63}`；
- `apiVersion` 不能高于宿主支持的版本（当前为 `1`）；
- `main` 指向的类必须实现 `BotPlugin` 且有无参构造。

### 3.3 最小实现

```java
package com.example;

import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.plugin.BotPlugin;
import cc.thonly.horainingyoubot.plugin.PluginContext;

public class DemoPlugin implements BotPlugin {
    @Override public String getId() { return "demo_plugin"; }

    @Override public void onLoad(PluginContext ctx) {
        ctx.registerCommand(CommandNode.createRoot("demo")
                .withExecutor((bot, event, args) -> bot.sendMsg(event, "外部插件已生效", false)));
        ctx.log().info("demo_plugin 已加载，数据目录 {}", ctx.dataDir());
    }
}
```

### 3.4 类加载隔离

`PluginClassLoader` 采用「API 父优先、其余子优先」策略：

- `java.*` / `jakarta.*` / Spring / Shiro / 日志 / `cc.thonly.horainingyoubot.*`
  一律由宿主提供，保证插件拿到的 `BotPlugin`、`CommandNode` 与宿主是同一个 Class；
- 插件自带的其他依赖优先从插件 jar 内部加载，可与宿主版本共存、互不干扰。

因此插件可以安全地打包自己的第三方库，**但不要打包 `cc.thonly.horainingyoubot` 的类**。

---

## 四、插件管理命令

| 命令 | 权限 | 说明 |
| --- | --- | --- |
| `/plugin`、`/plugin list` | 所有人 | 查看插件列表与状态 |
| `/plugin info <id>` | 所有人 | 查看插件详情（来源、命令数、监听数、错误） |
| `/plugin enable <id>` | 2 | 启用插件（未加载会先加载） |
| `/plugin disable <id>` | 2 | 停用插件（命令与监听立即失效） |
| `/plugin reload <id>` | 2 | 重新加载插件 |
| `/plugin unload <id>` | 2 | 卸载插件（保留 jar） |
| `/plugin install [jar]` | 3 | 扫描并安装 `plugins/` 下的插件 |
| `/plugin uninstall <id>` | 3 | 卸载并删除插件 jar（内置插件为卸载并持久停用） |

启停状态持久化在 `config/plugins.json`，重启后保持。

### 安装流程

1. 把插件 jar 放进运行目录的 `plugins/`；
2. 执行 `/plugin install`（或 `/plugin install 文件名.jar`）；
3. `/plugin list` 确认状态为「已启用」。

### 卸载流程

`/plugin uninstall <id>` 会卸载资源并删除 jar。
Windows 下若 jar 仍被占用，会自动重命名为 `*.jar.removed`，下次启动时清理。

---

## 五、本次重构与修复清单

### 构建

- **修复** Kotlin `jvmTarget` 与 Java `release` 不一致导致 `:Core:compileKotlin` 直接失败；
- **修复** `KotlinUtils.kt` 依赖 JDK 内部 API `sun.security.action.GetPropertyAction`，在新 JDK 上无法编译。

### 架构

- 用 `PluginManager` 取代 `JPluginLoader` + `j-plugins.txt` 的「按类名反射」方案；
- 内置插件改为**类路径自动扫描**，新增模块无需维护清单；
- 引入插件**生命周期**与**资源归属追踪**，支持单个插件精确卸载；
- 引入 `PluginClassLoader` 实现外部插件隔离；
- 抽出 `LocalFileStore`，消除 `DataManagerImpl` / `AssetsManagerImpl` 两份重复代码；
- 引入共享 `PluginScheduler`，取代各插件自建线程池。

### 安全

- **路径穿越**：`DataManagerImpl` / `AssetsManagerImpl` 的 `get()`、`getStream()` 原先未校验路径，
  可读取根目录外任意文件；现统一在 `LocalFileStore.resolve()` 中校验；
- **中间人攻击**：`MsgTool.createHttpClient()` 原先无条件信任所有 TLS 证书，
  现默认使用系统信任库，需显式设置 `-Dhorainingyoubot.insecure-tls=true` 才降级；
- **凭据硬编码**：Shiro `access-token` 与 ws 地址改为可由环境变量
  `SHIRO_ACCESS_TOKEN` / `SHIRO_WS_URL` 覆盖；
- **硬编码开发者 QQ**：`CorePlugin.isDevUser` 改为读取 `bot.owner_id`。

### Bug

| 位置 | 问题 |
| --- | --- |
| `UserManagerImpl.getOrCreate` | 昵称比较条件写反，导致**每条消息都写一次数据库** |
| `MessageHandlerImpl.accept` | `user` 可能为 null 却直接 `hasAcceptedEula()`，NPE |
| `MessageHandlerImpl.accept` | EULA 未同意时直接置为已同意，用户从未真正确认 |
| `EveryEvents.handleBus` | 消息 id 用 `Integer.parseInt`，超范围抛 `NumberFormatException` |
| `Commands.parseForCommand` | 剥离 `@Bot` 后列表为空仍 `getFirst()`，`NoSuchElementException` |
| `MsgTool.getReplyMessageId` | 空消息段未判空；重复判断两次类型 |
| `CommandTree` | 命令不存在时 `node` 为 null 直接调用方法，NPE |
| `CommandOp` | 参数缺失提示后未 `return`，继续执行 |
| `CommandNode.addNode` | 同名子命令只打警告仍然添加，产生重复节点 |
| `EventBus` | 插件注册时传入的优先级被忽略，全部按默认优先级执行 |
| `DeferTask` | 普通 `ArrayList` 被多线程并发读写，可能 `ConcurrentModificationException` |
| `TempFileController` | `HashMap` 非线程安全 + 永不清理导致内存泄漏 |
| `User` / `Group` | `Boolean` 字段为 null 时拆箱 NPE |
| `Group.hasGroupPermission` | `getData()` / `getRole()` 可能为 null |
| `CommandExecute` | 直接修改真实事件的 sender 对象，污染后续逻辑 |
| `PlaywrightManager` | 构造期启动浏览器，浏览器缺失会导致**整个应用启动失败** |
| `StartupRunner` | Playwright 探测无异常兜底，同样会阻断启动 |
| `StaticServiceImpl` | 静态 `HashMap` 在并发下 `computeIfAbsent` 不安全 |
| `CommandHelp all` | 别名与主名指向同一节点，命令被重复列出 |
| `FaithView.init` | 条件写反（`has` 而非 `!has`），**每次构造视图都把信仰值清零** |
| `FaithView.setLevel` | 写到了 `faith_value` 而不是 `faith_level`，等级与数值互相覆盖 |
| `CommandWorship` | 用 `faith.getValue() == 0` 判断升级，永远判不到 |
| `WifeServiceImpl` | `lastDrawDate` 从不更新，每日次数上限形同虚设 |

---

## 六、数据库并发模型

### 6.1 原来的问题

1. **丢失更新（最严重）**
   `User.customData` 是一个 JSON 列，业务方典型写法是
   「读实体 → 改内存 → 整体覆盖保存」：

   ```java
   User user = userManager.getOrCreate(event);   // 事务外读
   EcoView eco = user.getView(EcoView::new);
   eco.addBalance(100);                          // 只改内存
   userManager.save(user);                       // 整行覆盖写
   ```

   两个线程同时读到同一份快照，后提交的会把先提交的改动**整个覆盖**。
   表现为：签到加的钱凭空消失、参拜扣了钱没加信仰。

2. **`synchronized` 锁在错误的位置**
   `UserManagerImpl` / `GroupManagerImpl` / `RecordLogServiceImpl` 的每个方法都加了
   `synchronized`，但读和写是两次独立加锁，中间的修改窗口完全不受保护；
   而且是一把全局锁，所有用户互相阻塞，吞吐极差却仍然丢数据。

3. **SQLite 写锁争用**
   Hikari 默认 10 条连接并发写 SQLite，直接抛 `SQLITE_BUSY`。
   更隐蔽的是：原 `StartupRunner` 用 `JdbcTemplate` 执行
   `PRAGMA busy_timeout=5000`，这只影响当时借出的那一条连接，
   **其余连接根本没有超时保护**（`busy_timeout` 是连接级 PRAGMA）。

4. **没有事务边界**
   整个项目没有 `@Transactional`，「改时间戳」和「加余额」分两次提交，
   中途失败就留下不一致数据。

### 6.2 现在的方案

核心是 `DatabaseWriter`：**单写者 + 事务 + 冲突重试**。

```
读请求 ──────────────────────────► 直接读，可并发（WAL 下读不阻塞写）
写请求 ──► 公平写锁 ──► 事务 ──► 提交 ──► 释放锁
                └── SQLITE_BUSY 时指数退避重试（最多 4 次）
```

| 关注点 | 做法 |
| --- | --- |
| 丢失更新 | 提供 `update(userId, mutator)`，**在锁内重新读取**实体后再修改 |
| 原子性 | 整个 action 包在一个事务里，失败整体回滚 |
| 写冲突 | 全局公平锁串行化，`SQLITE_BUSY` 自动重试 |
| 读性能 | 读不加锁；`getOrCreate` 走「快路径无锁读 + 慢路径加锁再确认」 |
| 连接级 PRAGMA | 写进 JDBC URL（`busy_timeout` / `synchronous`），保证每条连接生效 |
| 无谓写库 | `CustomData` 实现 `equals/hashCode`，内容没变时 Hibernate 判定不脏 |

### 6.3 使用约定（重要）

```java
// ✅ 正确：累加 / 扣减 / 条件修改都用 update，实体在锁内重新读取
userManager.update(userId, user -> {
    EcoView eco = user.getView(EcoView::new);
    eco.addBalance(100);
});

// ✅ 正确：需要根据判断结果决定是否修改
Boolean ok = userManager.updateAndGet(userId, user -> {
    EcoView eco = user.getView(EcoView::new);
    if (!eco.hasBalance(140)) return false;
    eco.deductBalance(140);
    return true;
});

// ✅ 正确：不存在则创建，原子执行
userManager.updateOrCreateAndGet(event, user -> user.getView(SignView::new).sign());

// ❌ 错误：锁外读、锁内写，仍然是 last-write-wins
User u = userManager.getUser(id).orElseThrow();
eco.addBalance(100);
userManager.save(u);
```

`save(entity)` 仍然保留以兼容旧代码，但它的语义是「最后写入者获胜」，
**只适合改权限、封禁、EULA 这类覆盖型字段**，不适合累加。

另外：`DatabaseWriter.write()` 不要放进已开启的 Spring 事务里，
否则锁在事务中途才获取、提交发生在释放之后，串行化保证会被削弱
（框架检测到这种调用会打印警告）。

### 6.4 验证

`Core/src/test/.../UserConcurrencyTest.java` 使用真实 SQLite 文件库验证：

| 用例 | 断言 |
| --- | --- |
| 并发累加不丢更新 | 8 线程 × 25 次累加，最终余额必须精确等于 200 |
| 条件更新只生效一次 | 20 线程抢「今天是否已签到」，只能有 1 个成功 |
| 并发创建同一用户 | 16 线程 `getOrCreate`，数据库只能有 1 行 |
| 事务性 | 写操作抛异常后，改动必须整体回滚 |
| 脏检查 | 内容相同的 `CustomData` 必须 `equals` |

---

## 七、构建与运行

```bash
# 编译
./gradlew :App:compileJava

# 单元测试
./gradlew :Core:test

# 打包可运行 jar（产物在 App/build/libs/）
./gradlew buildProject
```

运行目录需要包含 `config/bot.yml`（首次启动会自动生成模板）：

```yaml
bot:
  self_id: 123456789
  owner_id: 123456789
  bot_group_id: 123456789
```

---

## 八、玩法系统

### 8.1 经济与道具

- 货币为「円」，所有增减都会写入 `economy_transaction` 流水。
- `/商店` 查看商品，`/购买 <商品名>` 购买；`/使用` 查看背包，`/使用 <道具名>` 使用道具。
- 道具效果注册在 `Core/data/shop/ItemEffect`：被动道具由玩法自动消耗，主动道具通过 `/使用` 触发。
- 新增商品：东方抽卡券（150 円）、赛博富婆称号卡（5000 円）。

### 8.2 每日任务

`/每日任务` 查看进度，`/领取 [任务名]` 领取。任务定义在 `Core/data/task/DailyTask`，
包含签到、抽老婆、参拜、群内发言 3 条、购买、使用道具、转账、查看排行榜、东方抽卡、成语接龙。

### 8.3 连签里程碑

连续签到 7 / 30 / 100 / 365 天分别额外奖励 888 / 3000 / 10000 / 50000 円，
定义在 `EssentialBot/view/custom/SignMilestone`。

### 8.4 成就与称号

`/成就` 查看全部成就；`/成就 佩戴 <成就名>` 佩戴已解锁称号；`/成就 取消` 取消。
成就记录在 `user_achievement` 表，解锁奖励流水类型为 `ACHIEVEMENT`。

### 8.5 发言排行

每条群消息在内存累加，每 60 秒批量写入 `message_stat` 表（日粒度），查询时自动合并未落库数据。

```
/发言排行            本群今日
/发言排行 周 5       本群本周前 5
/发言排行 月 全局    全部群本月
```

### 8.6 成语接龙

```
/成语接龙        开始（60 秒无人接自动结束）
/成语接龙 结束   立即结算
```

直接发送成语即可接龙；同一人不能连续接两次，每次 +20 円，结算时接得最多者额外 +100 円。
词库位于 `EssentialBot/src/main/resources/idioms.txt`。

### 8.7 东方角色抽卡

```
/东方抽卡        单抽 100 円，优先消耗抽卡券
/东方抽卡 十连   900 円，至少保底一个 R
/东方图鉴        查看收集进度
```

概率：N 50%、R 35%、SR 12%、SSR 3%；重复角色每个返还 20 円。

---

## 九、Markdown 渲染

`/生成markdown`、帮助图、命令树、排行榜等共用 `MarkdownImageFactory`，支持以下渲染能力：

| 能力 | 用法 |
|---|---|
| GFM 表格 / 任务列表 / 删除线 / 自动链接 | 标准 Markdown 语法 |
| 代码高亮 | 围栏代码块标注语言，如 ` ```java ` |
| 提示卡 | `> [!NOTE]`、`> [!TIP]`、`> [!WARNING]`、`> [!CAUTION]`、`> [!IMPORTANT]` |
| 数学公式 | 行内 `$E=mc^2$`，独立 `$$ ... $$` |
| 流程图 | ` ```mermaid ` 代码块 |
| 进度条 | ` ```progress ` 代码块，首行写「75 可选标签」 |
| 序号徽章 | 表格第一列为 1..N 连续数字时自动渲染成圆形徽章，前三名金银铜 |
| 主题与页眉页脚 | 文件开头 front matter |

front matter 示例：

```markdown
---
theme: dark
skin: sakura
title: 本周群战报
footer: 2026-11-14 自动生成
---
```

`theme` 支持 `light` / `dark` / `paper`（也可写中文「暗色」「纸质」）。

`skin` 控制视觉皮肤，目前支持：

| 皮肤 | 关键字 | 风格 |
|---|---|---|
| 樱花 | `sakura` / 樱花 | 浅粉渐变、网点、花瓣、可爱标题字体 |
| 赛博 | `cyber` / 赛博 | 深色霓虹、网格、切角卡片、等宽标题 |
| 和风 | `touhou` / 和风 | 和纸底色、朱红点缀、内框、印章 |

不写 `skin` 时保持原有文档风格。带皮肤的图片使用 JPEG 输出以控制体积。

固定页面由 `MarkdownScene` 统一套用预设，各命令不再自己拼 front matter：

| 场景 | 使用页面 | 主题 / 皮肤 |
|---|---|---|
| `HELP` | `/help 图片`、`/tree` | 默认 |
| `RANK` | `/排行榜` 图片版、`/发言排行` | 赛博 |
| `SIGN` | `/签到月历` 图片版 | 樱花 |
| `GALLERY` | `/老婆图鉴`、`/东方图鉴`、`/神签收藏`、`/查询信仰` | 和风 |
| `STATUS` | `/os`、`/我的流水`、`/群功能` | 纸质 |
| `TASK` | `/每日任务` | 樱花 |
| `ACHIEVEMENT` | `/成就` | 和风 |
| `SHOP` | `/商店` | 樱花 |

所有前端资源（highlight.js、MathJax、Mermaid）都随 jar 打包在 classpath 中，
不依赖外部 CDN；Mermaid 与 MathJax 只在内容真正用到时才注入，普通文档不会增加体积。
