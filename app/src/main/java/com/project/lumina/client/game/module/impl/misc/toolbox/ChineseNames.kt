/*
 * PatchworkToolbox — Chinese display names (added on top of Lumina
 * Client, GPL-3.0-or-later; UNTESTED on device).
 *
 * Enchantments: full Chinese name as the primary label, English id as
 * the subtitle; search matches Chinese, English and common aliases.
 * Items: built-in Chinese mapping for common blocks/items plus
 * pattern rules (16 dye colors, wood types, spawn eggs, slab/stairs
 * suffixes...) so most registry entries get a Chinese name even
 * though the server only sends English identifiers. Unknown items
 * fall back to the raw identifier. Original code/data.
 */
package com.project.lumina.client.game.module.impl.misc.toolbox

object ChineseNames {

    data class EnchantInfo(
        val id: Short,
        val english: String,
        val chinese: String,
        val aliases: String = ""
    ) {
        fun matches(query: String): Boolean {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return true
            return chinese.contains(q) || english.contains(q) ||
                aliases.lowercase().contains(q) || id.toString() == q
        }
    }

    /** All Bedrock enchantment ids 0..40 with Chinese names. */
    val ENCHANTS: List<EnchantInfo> = listOf(
        EnchantInfo(0, "protection", "保护"),
        EnchantInfo(1, "fire_protection", "火焰保护", "火保"),
        EnchantInfo(2, "feather_falling", "摔落缓冲", "摔落保护 羽落"),
        EnchantInfo(3, "blast_protection", "爆炸保护", "爆保"),
        EnchantInfo(4, "projectile_protection", "弹射物保护", "弹保"),
        EnchantInfo(5, "thorns", "荆棘", "反伤"),
        EnchantInfo(6, "respiration", "水下呼吸", "呼吸"),
        EnchantInfo(7, "depth_strider", "深海探索者", "深海"),
        EnchantInfo(8, "aqua_affinity", "水下速掘", "水下挖掘"),
        EnchantInfo(9, "sharpness", "锋利"),
        EnchantInfo(10, "smite", "亡灵杀手"),
        EnchantInfo(11, "bane_of_arthropods", "节肢杀手"),
        EnchantInfo(12, "knockback", "击退"),
        EnchantInfo(13, "fire_aspect", "火焰附加", "火附"),
        EnchantInfo(14, "looting", "抢夺"),
        EnchantInfo(15, "efficiency", "效率"),
        EnchantInfo(16, "silk_touch", "精准采集", "精采"),
        EnchantInfo(17, "unbreaking", "耐久"),
        EnchantInfo(18, "fortune", "时运"),
        EnchantInfo(19, "power", "力量", "弓力量"),
        EnchantInfo(20, "punch", "冲击", "弓击退"),
        EnchantInfo(21, "flame", "火矢", "火焰箭"),
        EnchantInfo(22, "infinity", "无限", "无限箭"),
        EnchantInfo(23, "luck_of_the_sea", "海之眷顾", "钓鱼幸运"),
        EnchantInfo(24, "lure", "饵钓", "钓鱼速度"),
        EnchantInfo(25, "frost_walker", "冰霜行者", "冰上行走"),
        EnchantInfo(26, "mending", "经验修补", "修补"),
        EnchantInfo(27, "binding", "绑定诅咒", "绑定"),
        EnchantInfo(28, "vanishing", "消失诅咒", "消失"),
        EnchantInfo(29, "impaling", "穿刺", "三叉戟穿刺"),
        EnchantInfo(30, "riptide", "激流", "三叉戟激流"),
        EnchantInfo(31, "loyalty", "忠诚", "三叉戟忠诚"),
        EnchantInfo(32, "channeling", "引雷", "三叉戟引雷"),
        EnchantInfo(33, "multishot", "多重射击", "弩多重"),
        EnchantInfo(34, "piercing", "穿透", "弩穿透"),
        EnchantInfo(35, "quick_charge", "快速装填", "弩快速"),
        EnchantInfo(36, "soul_speed", "灵魂疾行", "灵魂速度"),
        EnchantInfo(37, "swift_sneak", "迅捷潜行", "潜行加速"),
        EnchantInfo(38, "density", "致密", "密度 重锤"),
        EnchantInfo(39, "breach", "破甲", "重锤破甲"),
        EnchantInfo(40, "wind_burst", "风爆", "重锤风爆")
    )

    fun enchantById(id: Short): EnchantInfo? = ENCHANTS.firstOrNull { it.id == id }

    /** "锋利 sharpness" style label; unknown ids stay readable. */
    fun enchantLabel(id: Short): String =
        enchantById(id)?.let { "${it.chinese} ${it.english}" } ?: "未知附魔 id$id"

    fun enchantChinese(id: Short): String = enchantById(id)?.chinese ?: "未知附魔$id"

    // ---- Items ----

    private val COLORS = mapOf(
        "white" to "白色", "orange" to "橙色", "magenta" to "品红色",
        "light_blue" to "淡蓝色", "yellow" to "黄色", "lime" to "黄绿色",
        "pink" to "粉红色", "gray" to "灰色", "light_gray" to "淡灰色",
        "cyan" to "青色", "purple" to "紫色", "blue" to "蓝色",
        "brown" to "棕色", "green" to "绿色", "red" to "红色", "black" to "黑色"
    )

    private val WOODS = mapOf(
        "oak" to "橡木", "spruce" to "云杉木", "birch" to "白桦木",
        "jungle" to "丛林木", "acacia" to "金合欢木", "dark_oak" to "深色橡木",
        "mangrove" to "红树木", "cherry" to "樱花木", "bamboo" to "竹",
        "crimson" to "绯红木", "warped" to "诡异木", "pale_oak" to "苍白橡木"
    )

    /** Base names combined with a color/wood prefix, e.g. red_wool. */
    private val COMBINABLE = mapOf(
        "wool" to "羊毛", "carpet" to "地毯", "concrete" to "混凝土",
        "concrete_powder" to "混凝土粉末", "terracotta" to "陶瓦",
        "glazed_terracotta" to "带釉陶瓦", "stained_glass" to "染色玻璃",
        "stained_glass_pane" to "染色玻璃板", "bed" to "床",
        "banner" to "旗帜", "shulker_box" to "潜影盒", "candle" to "蜡烛",
        "dye" to "染料", "tulip" to "郁金香",
        "planks" to "木板", "log" to "原木", "wood" to "木头",
        "stripped_log" to "去皮原木", "stripped_wood" to "去皮木头",
        "stairs" to "楼梯", "slab" to "台阶", "fence" to "栅栏",
        "fence_gate" to "栅栏门", "door" to "门", "trapdoor" to "活板门",
        "button" to "按钮", "pressure_plate" to "压力板", "sign" to "告示牌",
        "hanging_sign" to "悬挂式告示牌", "sapling" to "树苗",
        "leaves" to "树叶", "boat" to "船", "chest_boat" to "运输船",
        "stem" to "菌柄", "hyphae" to "菌核",
        "stripped_stem" to "去皮菌柄", "stripped_hyphae" to "去皮菌核"
    )

    private val SUFFIXES = listOf(
        "_stairs" to "楼梯", "_slab" to "台阶", "_wall" to "墙",
        "_fence_gate" to "栅栏门", "_fence" to "栅栏", "_door" to "门",
        "_trapdoor" to "活板门", "_button" to "按钮",
        "_pressure_plate" to "压力板", "_block" to "块"
    )

    /** Direct identifier (without namespace) -> Chinese name. */
    private val ITEMS: Map<String, String> = mapOf(
        // 常用置顶 / 神装
        "diamond_sword" to "钻石剑", "netherite_sword" to "下界合金剑",
        "diamond_pickaxe" to "钻石镐", "netherite_pickaxe" to "下界合金镐",
        "elytra" to "鞘翅", "totem_of_undying" to "不死图腾",
        "enchanted_golden_apple" to "附魔金苹果", "golden_apple" to "金苹果",
        "ender_pearl" to "末影珍珠", "shulker_box" to "潜影盒",
        "bedrock" to "基岩", "command_block" to "命令方块",
        "barrier" to "屏障", "tnt" to "TNT", "obsidian" to "黑曜石",
        "diamond_block" to "钻石块", "netherite_ingot" to "下界合金锭",
        // 工具武器盔甲
        "wooden_sword" to "木剑", "stone_sword" to "石剑",
        "iron_sword" to "铁剑", "golden_sword" to "金剑",
        "wooden_pickaxe" to "木镐", "stone_pickaxe" to "石镐",
        "iron_pickaxe" to "铁镐", "golden_pickaxe" to "金镐",
        "wooden_axe" to "木斧", "stone_axe" to "石斧", "iron_axe" to "铁斧",
        "golden_axe" to "金斧", "diamond_axe" to "钻石斧",
        "netherite_axe" to "下界合金斧",
        "wooden_shovel" to "木锹", "stone_shovel" to "石锹",
        "iron_shovel" to "铁锹", "golden_shovel" to "金锹",
        "diamond_shovel" to "钻石锹", "netherite_shovel" to "下界合金锹",
        "wooden_hoe" to "木锄", "stone_hoe" to "石锄", "iron_hoe" to "铁锄",
        "golden_hoe" to "金锄", "diamond_hoe" to "钻石锄",
        "netherite_hoe" to "下界合金锄",
        "leather_helmet" to "皮革帽子", "leather_chestplate" to "皮革外套",
        "leather_leggings" to "皮革裤子", "leather_boots" to "皮革靴子",
        "chainmail_helmet" to "锁链头盔", "chainmail_chestplate" to "锁链胸甲",
        "chainmail_leggings" to "锁链护腿", "chainmail_boots" to "锁链靴子",
        "iron_helmet" to "铁头盔", "iron_chestplate" to "铁胸甲",
        "iron_leggings" to "铁护腿", "iron_boots" to "铁靴子",
        "golden_helmet" to "金头盔", "golden_chestplate" to "金胸甲",
        "golden_leggings" to "金护腿", "golden_boots" to "金靴子",
        "diamond_helmet" to "钻石头盔", "diamond_chestplate" to "钻石胸甲",
        "diamond_leggings" to "钻石护腿", "diamond_boots" to "钻石靴子",
        "netherite_helmet" to "下界合金头盔",
        "netherite_chestplate" to "下界合金胸甲",
        "netherite_leggings" to "下界合金护腿",
        "netherite_boots" to "下界合金靴子",
        "turtle_helmet" to "海龟壳", "bow" to "弓", "arrow" to "箭",
        "spectral_arrow" to "光灵箭", "tipped_arrow" to "药箭",
        "crossbow" to "弩", "trident" to "三叉戟", "shield" to "盾牌",
        "mace" to "重锤", "fishing_rod" to "钓鱼竿", "shears" to "剪刀",
        "flint_and_steel" to "打火石", "brush" to "刷子",
        "carrot_on_a_stick" to "胡萝卜钓竿",
        "warped_fungus_on_a_stick" to "诡异菌钓竿",
        // 矿物材料
        "diamond" to "钻石", "emerald" to "绿宝石", "gold_ingot" to "金锭",
        "iron_ingot" to "铁锭", "copper_ingot" to "铜锭",
        "netherite_scrap" to "下界合金碎片", "ancient_debris" to "远古残骸",
        "coal" to "煤炭", "charcoal" to "木炭", "flint" to "燧石",
        "redstone" to "红石粉", "lapis_lazuli" to "青金石",
        "quartz" to "下界石英", "amethyst_shard" to "紫水晶碎片",
        "gold_nugget" to "金粒", "iron_nugget" to "铁粒",
        "raw_iron" to "粗铁", "raw_gold" to "粗金", "raw_copper" to "粗铜",
        "stick" to "木棍", "string" to "线", "feather" to "羽毛",
        "leather" to "皮革", "rabbit_hide" to "兔子皮", "bone" to "骨头",
        "bone_meal" to "骨粉", "gunpowder" to "火药", "slime_ball" to "黏液球",
        "magma_cream" to "岩浆膏", "blaze_rod" to "烈焰棒",
        "blaze_powder" to "烈焰粉", "ghast_tear" to "恶魂之泪",
        "ender_eye" to "末影之眼", "nether_star" to "下界之星",
        "dragon_breath" to "龙息", "shulker_shell" to "潜影壳",
        "phantom_membrane" to "幻翼膜", "heart_of_the_sea" to "海洋之心",
        "nautilus_shell" to "鹦鹉螺壳", "prismarine_shard" to "海晶碎片",
        "prismarine_crystals" to "海晶砂粒", "echo_shard" to "回响碎片",
        "disc_fragment_5" to "唱片残片", "netherite_upgrade_smithing_template" to "下界合金升级锻造模板",
        "paper" to "纸", "book" to "书", "writable_book" to "书与笔",
        "written_book" to "成书", "enchanted_book" to "附魔书",
        "knowledge_book" to "知识之书", "map" to "地图",
        "filled_map" to "地图", "compass" to "指南针",
        "recovery_compass" to "追溯指针", "clock" to "时钟",
        "spyglass" to "望远镜", "name_tag" to "命名牌", "lead" to "拴绳",
        "saddle" to "鞍", "horse_armor_iron" to "铁马铠",
        "iron_horse_armor" to "铁马铠", "golden_horse_armor" to "金马铠",
        "diamond_horse_armor" to "钻石马铠",
        "leather_horse_armor" to "皮革马铠", "wolf_armor" to "狼铠",
        "experience_bottle" to "附魔之瓶", "glass_bottle" to "玻璃瓶",
        "potion" to "药水", "splash_potion" to "喷溅药水",
        "lingering_potion" to "滞留药水", "firework_rocket" to "烟花火箭",
        "fireworks_rocket" to "烟花火箭", "firework_star" to "烟火之星",
        "ender_chest" to "末影箱", "chest" to "箱子",
        "trapped_chest" to "陷阱箱", "barrel" to "木桶",
        "crafting_table" to "工作台", "furnace" to "熔炉",
        "blast_furnace" to "高炉", "smoker" to "烟熏炉",
        "anvil" to "铁砧", "chipped_anvil" to "开裂的铁砧",
        "damaged_anvil" to "损坏的铁砧", "enchanting_table" to "附魔台",
        "brewing_stand" to "酿造台", "cauldron" to "炼药锅",
        "beacon" to "信标", "conduit" to "潮涌核心",
        "respawn_anchor" to "重生锚", "lodestone" to "磁石",
        "grindstone" to "砂轮", "stonecutter" to "切石机",
        "smithing_table" to "锻造台", "cartography_table" to "制图台",
        "fletching_table" to "制箭台", "loom" to "织布机",
        "composter" to "堆肥桶", "lectern" to "讲台",
        "jukebox" to "唱片机", "note_block" to "音符盒",
        "bell" to "钟", "lantern" to "灯笼", "soul_lantern" to "灵魂灯笼",
        "torch" to "火把", "soul_torch" to "灵魂火把",
        "redstone_torch" to "红石火把", "glowstone" to "荧石",
        "sea_lantern" to "海晶灯", "shroomlight" to "菌光体",
        "froglight_pearlescent" to "珠光蛙明灯",
        "pearlescent_froglight" to "珠光蛙明灯",
        "verdant_froglight" to "青翠蛙明灯", "ochre_froglight" to "赭黄蛙明灯",
        "end_rod" to "末地烛", "candle" to "蜡烛", "campfire" to "营火",
        "soul_campfire" to "灵魂营火", "item_frame" to "物品展示框",
        "glow_item_frame" to "荧光物品展示框", "painting" to "画",
        "armor_stand" to "盔甲架", "flower_pot" to "花盆",
        "bed" to "床", "white_bed" to "白色床",
        // 食物
        "apple" to "苹果", "bread" to "面包", "cooked_beef" to "牛排",
        "beef" to "生牛肉", "cooked_porkchop" to "熟猪排",
        "porkchop" to "生猪排", "cooked_chicken" to "熟鸡肉",
        "chicken" to "生鸡肉", "cooked_mutton" to "熟羊肉",
        "mutton" to "生羊肉", "cooked_rabbit" to "熟兔肉",
        "rabbit" to "生兔肉", "cooked_cod" to "熟鳕鱼", "cod" to "生鳕鱼",
        "cooked_salmon" to "熟鲑鱼", "salmon" to "生鲑鱼",
        "tropical_fish" to "热带鱼", "pufferfish" to "河豚",
        "carrot" to "胡萝卜", "golden_carrot" to "金胡萝卜",
        "potato" to "马铃薯", "baked_potato" to "烤马铃薯",
        "poisonous_potato" to "毒马铃薯", "beetroot" to "甜菜根",
        "beetroot_soup" to "甜菜汤", "mushroom_stew" to "蘑菇煲",
        "rabbit_stew" to "兔肉煲", "suspicious_stew" to "迷之炖菜",
        "melon_slice" to "西瓜片", "sweet_berries" to "甜浆果",
        "glow_berries" to "发光浆果", "chorus_fruit" to "紫颂果",
        "cookie" to "曲奇", "cake" to "蛋糕", "pumpkin_pie" to "南瓜派",
        "honey_bottle" to "蜂蜜瓶", "milk_bucket" to "奶桶",
        "dried_kelp" to "干海带", "rotten_flesh" to "腐肉",
        "spider_eye" to "蜘蛛眼", "fermented_spider_eye" to "发酵蛛眼",
        // 桶与载具
        "bucket" to "铁桶", "water_bucket" to "水桶", "lava_bucket" to "熔岩桶",
        "powder_snow_bucket" to "细雪桶", "axolotl_bucket" to "美西螈桶",
        "cod_bucket" to "鳕鱼桶", "salmon_bucket" to "鲑鱼桶",
        "tropical_fish_bucket" to "热带鱼桶",
        "pufferfish_bucket" to "河豚桶", "tadpole_bucket" to "蝌蚪桶",
        "minecart" to "矿车", "chest_minecart" to "运输矿车",
        "furnace_minecart" to "动力矿车", "tnt_minecart" to "TNT矿车",
        "hopper_minecart" to "漏斗矿车", "command_block_minecart" to "命令方块矿车",
        "rail" to "铁轨", "powered_rail" to "充能铁轨",
        "detector_rail" to "探测铁轨", "activator_rail" to "激活铁轨",
        // 红石
        "redstone_block" to "红石块", "redstone_lamp" to "红石灯",
        "piston" to "活塞", "sticky_piston" to "黏性活塞",
        "observer" to "侦测器", "dispenser" to "发射器",
        "dropper" to "投掷器", "hopper" to "漏斗", "repeater" to "红石中继器",
        "comparator" to "红石比较器", "lever" to "拉杆",
        "tripwire_hook" to "绊线钩", "target" to "标靶",
        "daylight_detector" to "阳光探测器", "sculk_sensor" to "幽匿感测体",
        "calibrated_sculk_sensor" to "校频幽匿感测体",
        "slime" to "黏液块", "honey_block" to "蜂蜜块",
        // 基础方块
        "stone" to "石头", "cobblestone" to "圆石", "dirt" to "泥土",
        "grass_block" to "草方块", "sand" to "沙子", "red_sand" to "红沙",
        "gravel" to "沙砾", "clay" to "黏土", "glass" to "玻璃",
        "glass_pane" to "玻璃板", "tinted_glass" to "遮光玻璃",
        "snow" to "雪", "snow_layer" to "雪片", "ice" to "冰",
        "packed_ice" to "浮冰", "blue_ice" to "蓝冰",
        "netherrack" to "下界岩", "soul_sand" to "灵魂沙",
        "soul_soil" to "灵魂土", "basalt" to "玄武岩",
        "smooth_basalt" to "平滑玄武岩", "polished_basalt" to "磨制玄武岩",
        "blackstone" to "黑石", "polished_blackstone" to "磨制黑石",
        "end_stone" to "末地石", "end_stone_bricks" to "末地石砖",
        "purpur_block" to "紫珀块", "prismarine" to "海晶石",
        "prismarine_bricks" to "海晶石砖", "dark_prismarine" to "暗海晶石",
        "granite" to "花岗岩", "diorite" to "闪长岩", "andesite" to "安山岩",
        "polished_granite" to "磨制花岗岩", "polished_diorite" to "磨制闪长岩",
        "polished_andesite" to "磨制安山岩", "deepslate" to "深板岩",
        "cobbled_deepslate" to "深板岩圆石", "tuff" to "凝灰岩",
        "calcite" to "方解石", "dripstone_block" to "滴水石块",
        "pointed_dripstone" to "滴水石锥", "amethyst_block" to "紫水晶块",
        "budding_amethyst" to "紫水晶母岩", "moss_block" to "苔藓块",
        "moss_carpet" to "苔藓地毯", "sculk" to "幽匿块",
        "sculk_catalyst" to "幽匿催发体", "sculk_shrieker" to "幽匿尖啸体",
        "sculk_vein" to "幽匿脉络", "reinforced_deepslate" to "强化深板岩",
        "mud" to "泥巴", "packed_mud" to "泥坯", "mud_bricks" to "泥砖",
        "mangrove_roots" to "红树根", "muddy_mangrove_roots" to "沾泥的红树根",
        "bricks" to "砖块", "brick_block" to "砖块",
        "stone_bricks" to "石砖", "mossy_stone_bricks" to "苔石砖",
        "cracked_stone_bricks" to "裂纹石砖",
        "chiseled_stone_bricks" to "雕纹石砖",
        "nether_bricks" to "下界砖块", "red_nether_bricks" to "红色下界砖块",
        "quartz_block" to "石英块", "smooth_quartz" to "平滑石英块",
        "chiseled_quartz_block" to "雕纹石英块",
        "quartz_pillar" to "石英柱", "sandstone" to "砂岩",
        "red_sandstone" to "红砂岩", "smooth_sandstone" to "平滑砂岩",
        "cut_sandstone" to "切制砂岩", "chiseled_sandstone" to "雕纹砂岩",
        "terracotta" to "陶瓦", "iron_block" to "铁块",
        "gold_block" to "金块", "emerald_block" to "绿宝石块",
        "lapis_block" to "青金石块", "coal_block" to "煤炭块",
        "copper_block" to "铜块", "netherite_block" to "下界合金块",
        "raw_iron_block" to "粗铁块", "raw_gold_block" to "粗金块",
        "raw_copper_block" to "粗铜块", "bone_block" to "骨块",
        "hay_block" to "干草捆", "dried_kelp_block" to "干海带块",
        "melon_block" to "西瓜", "pumpkin" to "南瓜",
        "carved_pumpkin" to "雕刻南瓜", "jack_o_lantern" to "南瓜灯",
        "sponge" to "海绵", "wet_sponge" to "湿海绵",
        "bookshelf" to "书架", "chiseled_bookshelf" to "雕纹书架",
        "cobweb" to "蜘蛛网", "ladder" to "梯子", "scaffolding" to "脚手架",
        "chain" to "锁链", "iron_bars" to "铁栏杆",
        "lightning_rod" to "避雷针", "crying_obsidian" to "哭泣的黑曜石",
        "dragon_egg" to "龙蛋",
        "structure_block" to "结构方块", "structure_void" to "结构空位",
        "jigsaw" to "拼图方块", "allow" to "允许方块", "deny" to "拒绝方块",
        "border_block" to "边界方块", "light_block" to "光源方块",
        "invisible_bedrock" to "隐形基岩",
        // 矿石
        "coal_ore" to "煤矿石", "iron_ore" to "铁矿石",
        "gold_ore" to "金矿石", "diamond_ore" to "钻石矿石",
        "emerald_ore" to "绿宝石矿石", "lapis_ore" to "青金石矿石",
        "redstone_ore" to "红石矿石", "copper_ore" to "铜矿石",
        "nether_gold_ore" to "下界金矿石", "quartz_ore" to "下界石英矿石",
        "nether_quartz_ore" to "下界石英矿石",
        "deepslate_coal_ore" to "深层煤矿石",
        "deepslate_iron_ore" to "深层铁矿石",
        "deepslate_gold_ore" to "深层金矿石",
        "deepslate_diamond_ore" to "深层钻石矿石",
        "deepslate_emerald_ore" to "深层绿宝石矿石",
        "deepslate_lapis_ore" to "深层青金石矿石",
        "deepslate_redstone_ore" to "深层红石矿石",
        "deepslate_copper_ore" to "深层铜矿石",
        // 植物
        "wheat" to "小麦", "wheat_seeds" to "小麦种子",
        "beetroot_seeds" to "甜菜种子", "melon_seeds" to "西瓜种子",
        "pumpkin_seeds" to "南瓜种子", "torchflower_seeds" to "火把花种子",
        "pitcher_pod" to "瓶子草荚果", "sugar_cane" to "甘蔗",
        "bamboo" to "竹子", "cactus" to "仙人掌", "kelp" to "海带",
        "seagrass" to "海草", "lily_pad" to "睡莲", "vine" to "藤蔓",
        "glow_lichen" to "发光地衣", "hanging_roots" to "垂根",
        "big_dripleaf" to "大型垂滴叶", "small_dripleaf" to "小型垂滴叶",
        "spore_blossom" to "孢子花", "azalea" to "杜鹃花丛",
        "flowering_azalea" to "盛开的杜鹃花丛", "dandelion" to "蒲公英",
        "poppy" to "罂粟", "blue_orchid" to "兰花", "allium" to "绒球葱",
        "azure_bluet" to "茜草花", "sunflower" to "向日葵",
        "lilac" to "丁香", "rose_bush" to "玫瑰丛", "peony" to "牡丹",
        "cornflower" to "矢车菊", "lily_of_the_valley" to "铃兰",
        "wither_rose" to "凋灵玫瑰", "torchflower" to "火把花",
        "pitcher_plant" to "瓶子草", "pink_petals" to "粉红色花簇",
        "cherry_leaves" to "樱花树叶", "nether_wart" to "下界疣",
        "warped_fungus" to "诡异菌", "crimson_fungus" to "绯红菌",
        "brown_mushroom" to "棕色蘑菇", "red_mushroom" to "红色蘑菇",
        "mushroom_stem" to "蘑菇柄", "twisting_vines" to "缠怨藤",
        "weeping_vines" to "垂泪藤", "chorus_plant" to "紫颂植株",
        "chorus_flower" to "紫颂花", "dead_bush" to "枯死的灌木",
        "fern" to "蕨", "large_fern" to "大型蕨", "grass" to "草",
        "short_grass" to "矮草丛", "tall_grass" to "高草丛",
        "sea_pickle" to "海泡菜", "turtle_egg" to "海龟蛋",
        "sniffer_egg" to "嗅探兽蛋", "frogspawn" to "青蛙卵",
        "bee_nest" to "蜂巢", "beehive" to "蜂箱", "honeycomb" to "蜜脾",
        "honeycomb_block" to "蜜脾块", "egg" to "鸡蛋",
        "snowball" to "雪球", "clay_ball" to "黏土球", "brick" to "红砖", "netherbrick" to "下界砖",
        "nether_brick" to "下界砖", "sugar" to "糖", "glowstone_dust" to "荧石粉",
        "ink_sac" to "墨囊", "glow_ink_sac" to "荧光墨囊",
        "cocoa_beans" to "可可豆", "scute" to "鳞甲",
        "turtle_scute" to "海龟鳞甲", "armadillo_scute" to "犰狳鳞甲",
        "trial_key" to "试炼钥匙", "ominous_trial_key" to "不祥试炼钥匙",
        "wind_charge" to "风弹", "breeze_rod" to "旋风棒",
        "heavy_core" to "沉重核心", "ominous_bottle" to "不祥之瓶",
        "music_disc_13" to "音乐唱片13", "music_disc_cat" to "音乐唱片Cat",
        "music_disc_pigstep" to "音乐唱片Pigstep",
        "music_disc_otherside" to "音乐唱片Otherside",
        "music_disc_5" to "音乐唱片5", "music_disc_relic" to "音乐唱片Relic",
        "music_disc_creator" to "音乐唱片Creator",
        "music_disc_precipice" to "音乐唱片Precipice",
        "goat_horn" to "山羊角", "bundle" to "收纳袋",
        "decorated_pot" to "饰纹陶罐", "pottery_sherd" to "陶片",
        "snort_pottery_sherd" to "猪纹陶片",
        "air" to "空气", "water" to "水", "lava" to "熔岩",
        "fire" to "火", "soul_fire" to "灵魂火"
    )

    private val ENTITIES = mapOf(
        "zombie" to "僵尸", "skeleton" to "骷髅", "creeper" to "苦力怕",
        "spider" to "蜘蛛", "enderman" to "末影人", "blaze" to "烈焰人",
        "ghast" to "恶魂", "slime" to "史莱姆", "witch" to "女巫",
        "villager" to "村民", "pig" to "猪", "cow" to "牛", "sheep" to "羊",
        "chicken" to "鸡", "horse" to "马", "wolf" to "狼", "cat" to "猫",
        "ocelot" to "豹猫", "bat" to "蝙蝠", "squid" to "鱿鱼",
        "glow_squid" to "发光鱿鱼", "bee" to "蜜蜂", "axolotl" to "美西螈",
        "warden" to "监守者", "allay" to "悦灵", "frog" to "青蛙",
        "tadpole" to "蝌蚪", "camel" to "骆驼", "sniffer" to "嗅探兽",
        "armadillo" to "犰狳", "breeze" to "旋风人", "bogged" to "沼骸",
        "witherskeleton" to "凋灵骷髅", "wither_skeleton" to "凋灵骷髅",
        "zombie_villager" to "僵尸村民", "drowned" to "溺尸",
        "husk" to "尸壳", "stray" to "流浪者", "pillager" to "掠夺者",
        "vindicator" to "卫道士", "evoker" to "唤魔者", "ravager" to "劫掠兽",
        "phantom" to "幻翼", "shulker" to "潜影贝", "endermite" to "末影螨",
        "silverfish" to "蠹虫", "magma_cube" to "岩浆怪",
        "piglin" to "猪灵", "piglin_brute" to "猪灵蛮兵",
        "zombified_piglin" to "僵尸猪灵", "hoglin" to "疣猪兽",
        "zoglin" to "僵尸疣猪兽", "strider" to "炽足兽",
        "guardian" to "守卫者", "elder_guardian" to "远古守卫者",
        "dolphin" to "海豚", "turtle" to "海龟", "fox" to "狐狸",
        "panda" to "熊猫", "polar_bear" to "北极熊", "llama" to "羊驼",
        "trader_llama" to "行商羊驼", "wandering_trader" to "流浪商人",
        "iron_golem" to "铁傀儡", "snow_golem" to "雪傀儡",
        "ender_dragon" to "末影龙", "wither" to "凋灵",
        "mooshroom" to "哞菇", "rabbit" to "兔子", "donkey" to "驴",
        "mule" to "骡", "skeleton_horse" to "骷髅马",
        "zombie_horse" to "僵尸马", "parrot" to "鹦鹉", "cod" to "鳕鱼",
        "salmon" to "鲑鱼", "tropical_fish" to "热带鱼",
        "pufferfish" to "河豚", "goat" to "山羊", "glow_squid" to "发光鱿鱼",
        "cave_spider" to "洞穴蜘蛛", "vex" to "恼鬼", "illusioner" to "幻术师",
        "agent" to "智能体", "npc" to "NPC", "armor_stand" to "盔甲架"
    )

    /** Chinese name for an identifier like "minecraft:diamond_sword", or null. */
    fun itemChinese(identifier: String): String? {
        val name = identifier.substringAfter(':').lowercase()
        ITEMS[name]?.let { return it }
        // 刷怪蛋: zombie_spawn_egg / spawn_egg 旧式
        if (name.endsWith("_spawn_egg")) {
            val entity = name.removeSuffix("_spawn_egg")
            ENTITIES[entity]?.let { return it + "刷怪蛋" }
            return "刷怪蛋"
        }
        if (name == "spawn_egg") return "刷怪蛋"
        // 颜色/木种前缀组合: red_wool, oak_planks, light_blue_concrete...
        for ((prefix, zh) in COLORS + WOODS) {
            if (name.startsWith(prefix + "_")) {
                val rest = name.removePrefix(prefix + "_")
                COMBINABLE[rest]?.let { return zh + it }
                ITEMS[rest]?.let { return zh + it }
            }
        }
        // 后缀组合: stone_brick_stairs, cobblestone_wall...
        for ((suffix, zh) in SUFFIXES) {
            if (name.endsWith(suffix) && name.length > suffix.length) {
                val base = name.removeSuffix(suffix)
                itemChinese(base)?.let { return it + zh }
            }
        }
        // 去皮/磨制/苔/裂纹等前缀
        val prefixes = listOf(
            "stripped_" to "去皮", "polished_" to "磨制", "smooth_" to "平滑",
            "chiseled_" to "雕纹", "cracked_" to "裂纹", "mossy_" to "苔",
            "cut_" to "切制", "waxed_" to "涂蜡", "infested_" to "被虫蚀的",
            "deepslate_" to "深层", "nether_" to "下界", "end_" to "末地"
        )
        for ((prefix, zh) in prefixes) {
            if (name.startsWith(prefix)) {
                itemChinese(name.removePrefix(prefix))?.let { return zh + it }
            }
        }
        return null
    }

    /** Primary label: Chinese when known, otherwise the bare identifier. */
    fun itemLabel(identifier: String): String =
        itemChinese(identifier) ?: identifier.substringAfter(':')

    fun itemMatches(identifier: String, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        if (identifier.lowercase().contains(q)) return true
        val zh = itemChinese(identifier) ?: return false
        return zh.contains(q)
    }
}
