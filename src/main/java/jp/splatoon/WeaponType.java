package jp.splatoon;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Complete Splatoon 3 weapon catalog (all 181 main weapons including Bancala Collection,
 * Hero/Order/Octo replicas, and Grizzco weapons), each mapped 1:1 to its 3D item model.
 */
public enum WeaponType {

    SPLATTERSHOT_JR("splattershot_jr", "わかばシューター", WeaponCategory.SHOOTER, "塗り性能とインクタンク容量に優れた扱いやすいシューター。", 3.2, 16.5, 2.1, 140L, 1.5, 1, 3.8, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.BIG_BUBBLER),
    CUSTOM_SPLATTERSHOT_JR("custom_splattershot_jr", "もみじシューター", WeaponCategory.SHOOTER, "塗り性能とインクタンク容量に優れた扱いやすいシューター。", 3.2, 16.5, 2.1, 140L, 1.5, 1, 3.8, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TORPEDO, SpecialType.WAVE_BREAKER),
    SPLOOSH_O_MATIC("sploosh_o_matic", "ボールドマーカー", WeaponCategory.SHOOTER, "超近距離・超連射の軽量シューター。", 4.2, 11.5, 2.0, 125L, 1.8, 1, 5.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.CURLING_BOMB, SpecialType.ULTRA_STAMP),
    NEO_SPLOOSH_O_MATIC("neo_sploosh_o_matic", "ボールドマーカーネオ", WeaponCategory.SHOOTER, "超近距離・超連射の軽量シューター。", 4.2, 11.5, 2.0, 125L, 1.8, 1, 5.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SQUID_BEAKON, SpecialType.KILLER_WAIL_51),
    SPLASH_O_MATIC("splash_o_matic", "シャープマーカー", WeaponCategory.SHOOTER, "ブレが極めて小さい高精度シューター。", 3.8, 17.5, 1.8, 150L, 2.0, 1, 0.4, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.BURST_BOMB, SpecialType.CRAB_TANK),
    NEO_SPLASH_O_MATIC("neo_splash_o_matic", "シャープマーカーネオ", WeaponCategory.SHOOTER, "ブレが極めて小さい高精度シューター。", 3.8, 17.5, 1.8, 150L, 2.0, 1, 0.4, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.TRIPLE_INKSTRIKE),
    SPLASH_O_MATIC_GECK("splash_o_matic_geck", "シャープマーカーGECK", WeaponCategory.SHOOTER, "ブレが極めて小さい高精度シューター。", 3.8, 17.5, 1.8, 150L, 2.0, 1, 0.4, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TOXIC_MIST, SpecialType.INK_STORM),
    AEROSPRAY_MG("aerospray_mg", "プロモデラーMG", WeaponCategory.SHOOTER, "圧倒的な連射力と塗り性能を誇るシューター。", 2.6, 15.0, 2.1, 100L, 1.4, 1, 4.8, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.FIZZY_BOMB, SpecialType.REEFSLIDER),
    AEROSPRAY_RG("aerospray_rg", "プロモデラーRG", WeaponCategory.SHOOTER, "圧倒的な連射力と塗り性能を誇るシューター。", 2.6, 15.0, 2.1, 100L, 1.4, 1, 4.8, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.BOOYAH_BOMB),
    AEROSPRAY_SAI("aerospray_sai", "プロモデラー彩", WeaponCategory.SHOOTER, "圧倒的な連射力と塗り性能を誇るシューター。", 2.6, 15.0, 2.1, 100L, 1.4, 1, 4.8, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.BURST_BOMB, SpecialType.SPLATTERCOLOR_SCREEN),
    SPLATTERSHOT("splattershot", "スプラシューター", WeaponCategory.SHOOTER, "威力・射程・連射のバランスが取れた標準シューター。", 4.0, 20.5, 1.9, 200L, 2.3, 1, 1.6, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.TRIZOOKA),
    TENTATEK_SPLATTERSHOT("tentatek_splattershot", "スプラシューターコラボ", WeaponCategory.SHOOTER, "威力・射程・連射のバランスが取れた標準シューター。", 4.0, 20.5, 1.9, 200L, 2.3, 1, 1.6, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.TRIPLE_INKSTRIKE),
    SPLATTERSHOT_KOU("splattershot_kou", "スプラシューター煌", WeaponCategory.SHOOTER, "威力・射程・連射のバランスが取れた標準シューター。", 4.0, 20.5, 1.9, 200L, 2.3, 1, 1.6, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.BURST_BOMB, SpecialType.KRAKEN_ROYALE),
    HERO_SHOT_REPLICA("hero_shot_replica", "ヒーローシューター レプリカ", WeaponCategory.SHOOTER, "威力・射程・連射のバランスが取れた標準シューター。", 4.0, 20.5, 1.9, 200L, 2.3, 1, 1.6, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.TRIZOOKA),
    ORDER_SHOT_REPLICA("order_shot_replica", "オーダーシューター レプリカ", WeaponCategory.SHOOTER, "威力・射程・連射のバランスが取れた標準シューター。", 4.0, 20.5, 1.9, 200L, 2.3, 1, 1.6, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.TRIZOOKA),
    OCTO_SHOT_REPLICA("octo_shot_replica", "オクタシューター レプリカ", WeaponCategory.SHOOTER, "威力・射程・連射のバランスが取れた標準シューター。", 4.0, 20.5, 1.9, 200L, 2.3, 1, 1.6, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.TRIPLE_INKSTRIKE),
    W_52_GAL("52_gal", ".52ガロン", WeaponCategory.SHOOTER, "高火力で相手を素早く倒せる中量級シューター。", 6.5, 21.0, 1.9, 280L, 3.0, 1, 2.4, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLASH_WALL, SpecialType.KILLER_WAIL_51),
    W_52_GAL_DECO("52_gal_deco", ".52ガロンデコ", WeaponCategory.SHOOTER, "高火力で相手を素早く倒せる中量級シューター。", 6.5, 21.0, 1.9, 280L, 3.0, 1, 2.4, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.CURLING_BOMB, SpecialType.SPLATTERCOLOR_SCREEN),
    N_ZAP85("n_zap85", "N-ZAP85", WeaponCategory.SHOOTER, "機動力と塗り性能に優れた軽快シューター。", 3.6, 19.5, 1.9, 160L, 2.0, 1, 1.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.TACTICOOLER),
    N_ZAP89("n_zap89", "N-ZAP89", WeaponCategory.SHOOTER, "機動力と塗り性能に優れた軽快シューター。", 3.6, 19.5, 1.9, 160L, 2.0, 1, 1.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.AUTOBOMB, SpecialType.SUPER_CHUMP),
    SPLATTERSHOT_PRO("splattershot_pro", "プライムシューター", WeaponCategory.SHOOTER, "精度と射程に優れた中〜長距離シューター。", 5.6, 26.0, 1.7, 250L, 3.4, 1, 0.8, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.ANGLE_SHOOTER, SpecialType.CRAB_TANK),
    FORGE_SPLATTERSHOT_PRO("forge_splattershot_pro", "プライムシューターコラボ", WeaponCategory.SHOOTER, "精度と射程に優れた中〜長距離シューター。", 5.6, 26.0, 1.7, 250L, 3.4, 1, 0.8, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.BOOYAH_BOMB),
    SPLATTERSHOT_PRO_FRZN("splattershot_pro_frzn", "プライムシューターFRZN", WeaponCategory.SHOOTER, "精度と射程に優れた中〜長距離シューター。", 5.6, 26.0, 1.7, 250L, 3.4, 1, 0.8, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.TENTA_MISSILES),
    W_96_GAL("96_gal", ".96ガロン", WeaponCategory.SHOOTER, "一撃の威力と長い射程を持つ重量級シューター。", 7.2, 27.0, 2.0, 350L, 4.0, 1, 2.2, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.INK_VAC),
    W_96_GAL_DECO("96_gal_deco", ".96ガロンデコ", WeaponCategory.SHOOTER, "一撃の威力と長い射程を持つ重量級シューター。", 7.2, 27.0, 2.0, 350L, 4.0, 1, 2.2, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLASH_WALL, SpecialType.KRAKEN_ROYALE),
    W_96_GAL_SOU("96_gal_sou", ".96ガロン爪", WeaponCategory.SHOOTER, "一撃の威力と長い射程を持つ重量級シューター。", 7.2, 27.0, 2.0, 350L, 4.0, 1, 2.2, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.ANGLE_SHOOTER, SpecialType.TACTICOOLER),
    JET_SQUELCHER("jet_squelcher", "ジェットスイーパー", WeaponCategory.SHOOTER, "シューター最長クラスの射程を持つ遠距離ブキ。", 4.0, 32.0, 1.7, 240L, 2.8, 1, 1.2, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.ANGLE_SHOOTER, SpecialType.INK_VAC),
    CUSTOM_JET_SQUELCHER("custom_jet_squelcher", "ジェットスイーパーカスタム", WeaponCategory.SHOOTER, "シューター最長クラスの射程を持つ遠距離ブキ。", 4.0, 32.0, 1.7, 240L, 2.8, 1, 1.2, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TOXIC_MIST, SpecialType.INK_STORM),
    JET_SQUELCHER_COBR("jet_squelcher_cobr", "ジェットスイーパーCOBR", WeaponCategory.SHOOTER, "シューター最長クラスの射程を持つ遠距離ブキ。", 4.0, 32.0, 1.7, 240L, 2.8, 1, 1.2, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.BURST_BOMB, SpecialType.TRIPLE_SPLASHDOWN),
    SPLATTERSHOT_NOVA("splattershot_nova", "スペースシューター", WeaponCategory.SHOOTER, "広い塗り範囲と長射程を兼ね備えたシューター。", 3.0, 25.0, 2.0, 180L, 2.1, 1, 2.6, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.KILLER_WAIL_51),
    ANNAKI_SPLATTERSHOT_NOVA("annaki_splattershot_nova", "スペースシューターコラボ", WeaponCategory.SHOOTER, "広い塗り範囲と長射程を兼ね備えたシューター。", 3.0, 25.0, 2.0, 180L, 2.1, 1, 2.6, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.INK_MINE, SpecialType.INKJET),
    L3_NOZZLENOSE("l3_nozzlenose", "L3リールガン", WeaponCategory.SHOOTER, "1回の操作で3発連続発射する高効率リールガン。", 3.8, 22.0, 1.8, 360L, 3.2, 1, 0.9, 0L, 3, 65L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.CURLING_BOMB, SpecialType.CRAB_TANK),
    L3_NOZZLENOSE_D("l3_nozzlenose_d", "L3リールガンD", WeaponCategory.SHOOTER, "1回の操作で3発連続発射する高効率リールガン。", 3.8, 22.0, 1.8, 360L, 3.2, 1, 0.9, 0L, 3, 65L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.BURST_BOMB, SpecialType.ULTRA_STAMP),
    L3_NOZZLENOSE_HAKU("l3_nozzlenose_haku", "L3リールガン箔", WeaponCategory.SHOOTER, "1回の操作で3発連続発射する高効率リールガン。", 3.8, 22.0, 1.8, 360L, 3.2, 1, 0.9, 0L, 3, 65L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.INKJET),
    H3_NOZZLENOSE("h3_nozzlenose", "H3リールガン", WeaponCategory.SHOOTER, "高威力の3点バーストで相手を仕留めるリールガン。", 5.4, 25.5, 1.9, 520L, 4.5, 1, 0.7, 0L, 3, 75L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.TACTICOOLER),
    H3_NOZZLENOSE_D("h3_nozzlenose_d", "H3リールガンD", WeaponCategory.SHOOTER, "高威力の3点バーストで相手を仕留めるリールガン。", 5.4, 25.5, 1.9, 520L, 4.5, 1, 0.7, 0L, 3, 75L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLASH_WALL, SpecialType.BIG_BUBBLER),
    H3_NOZZLENOSE_SNAK("h3_nozzlenose_snak", "H3リールガンSNAK", WeaponCategory.SHOOTER, "高威力の3点バーストで相手を仕留めるリールガン。", 5.4, 25.5, 1.9, 520L, 4.5, 1, 0.7, 0L, 3, 75L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.TRIPLE_INKSTRIKE),
    SQUEEZER("squeezer", "ボトルガイザー", WeaponCategory.SHOOTER, "単発の高精度・長射程ショットが持ち味のシューター。", 5.2, 26.5, 1.8, 220L, 3.1, 1, 0.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLASH_WALL, SpecialType.TRIZOOKA),
    FOIL_SQUEEZER("foil_squeezer", "ボトルガイザーフォイル", WeaponCategory.SHOOTER, "単発の高精度・長射程ショットが持ち味のシューター。", 5.2, 26.5, 1.8, 220L, 3.1, 1, 0.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.AUTOBOMB, SpecialType.SPLATTERCOLOR_SCREEN),
    CARBON_ROLLER("carbon_roller", "カーボンローラー", WeaponCategory.ROLLER, "振りが非常に速い軽量ローラー。", 8.5, 0.0, 2.2, 460L, 4.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 6.0, 2.0, SubWeapon.AUTOBOMB, SpecialType.ZIPCASTER),
    CARBON_ROLLER_DECO("carbon_roller_deco", "カーボンローラーデコ", WeaponCategory.ROLLER, "振りが非常に速い軽量ローラー。", 8.5, 0.0, 2.2, 460L, 4.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 6.0, 2.0, SubWeapon.BURST_BOMB, SpecialType.TRIZOOKA),
    CARBON_ROLLER_ANGL("carbon_roller_angl", "カーボンローラーANGL", WeaponCategory.ROLLER, "振りが非常に速い軽量ローラー。", 8.5, 0.0, 2.2, 460L, 4.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 6.0, 2.0, SubWeapon.FIZZY_BOMB, SpecialType.SUPER_CHUMP),
    SPLAT_ROLLER("splat_roller", "スプラローラー", WeaponCategory.ROLLER, "近距離の一撃と広い塗りを両立した標準ローラー。", 11.0, 0.0, 2.6, 760L, 7.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 7.5, 2.5, SubWeapon.CURLING_BOMB, SpecialType.BIG_BUBBLER),
    KRAK_ON_SPLAT_ROLLER("krak_on_splat_roller", "スプラローラーコラボ", WeaponCategory.ROLLER, "近距離の一撃と広い塗りを両立した標準ローラー。", 11.0, 0.0, 2.6, 760L, 7.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 7.5, 2.5, SubWeapon.SQUID_BEAKON, SpecialType.KRAKEN_ROYALE),
    ORDER_ROLLER_REPLICA("order_roller_replica", "オーダーローラー レプリカ", WeaponCategory.ROLLER, "近距離の一撃と広い塗りを両立した標準ローラー。", 11.0, 0.0, 2.6, 760L, 7.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 7.5, 2.5, SubWeapon.CURLING_BOMB, SpecialType.BIG_BUBBLER),
    DYNAMO_ROLLER("dynamo_roller", "ダイナモローラー", WeaponCategory.ROLLER, "圧倒的な塗り範囲と飛距離を誇る重量級ローラー。", 14.5, 0.0, 3.3, 1250L, 13.0, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 11.5, 3.4, SubWeapon.SPRINKLER, SpecialType.TACTICOOLER),
    GOLD_DYNAMO_ROLLER("gold_dynamo_roller", "ダイナモローラーテスラ", WeaponCategory.ROLLER, "圧倒的な塗り範囲と飛距離を誇る重量級ローラー。", 14.5, 0.0, 3.3, 1250L, 13.0, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 11.5, 3.4, SubWeapon.SPLAT_BOMB, SpecialType.SUPER_CHUMP),
    DYNAMO_ROLLER_MEI("dynamo_roller_mei", "ダイナモローラー冥", WeaponCategory.ROLLER, "圧倒的な塗り範囲と飛距離を誇る重量級ローラー。", 14.5, 0.0, 3.3, 1250L, 13.0, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 11.5, 3.4, SubWeapon.POINT_SENSOR, SpecialType.KILLER_WAIL_51),
    FLINGZA_ROLLER("flingza_roller", "ヴァリアブルローラー", WeaponCategory.ROLLER, "遠近両用の可変振りが特徴の万能ローラー。", 10.5, 0.0, 2.8, 820L, 8.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 9.5, 2.6, SubWeapon.INK_MINE, SpecialType.TENTA_MISSILES),
    FOIL_FLINGZA_ROLLER("foil_flingza_roller", "ヴァリアブルローラーフォイル", WeaponCategory.ROLLER, "遠近両用の可変振りが特徴の万能ローラー。", 10.5, 0.0, 2.8, 820L, 8.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 9.5, 2.6, SubWeapon.SUCTION_BOMB, SpecialType.SPLATTERCOLOR_SCREEN),
    BIG_SWIG_ROLLER("big_swig_roller", "ワイドローラー", WeaponCategory.ROLLER, "横幅が極めて広く一気に床を塗れるローラー。", 7.5, 0.0, 3.2, 680L, 6.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 7.5, 3.8, SubWeapon.SPLASH_WALL, SpecialType.INK_VAC),
    BIG_SWIG_ROLLER_EXPRESS("big_swig_roller_express", "ワイドローラーコラボ", WeaponCategory.ROLLER, "横幅が極めて広く一気に床を塗れるローラー。", 7.5, 0.0, 3.2, 680L, 6.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 7.5, 3.8, SubWeapon.ANGLE_SHOOTER, SpecialType.INK_STORM),
    BIG_SWIG_ROLLER_WAKU("big_swig_roller_waku", "ワイドローラー惑", WeaponCategory.ROLLER, "横幅が極めて広く一気に床を塗れるローラー。", 7.5, 0.0, 3.2, 680L, 6.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 7.5, 3.8, SubWeapon.TORPEDO, SpecialType.TRIPLE_SPLASHDOWN),
    CLASSIC_SQUIFFER("classic_squiffer", "スクイックリンα", WeaponCategory.CHARGER, "チャージが非常に速く前線で戦える短射程チャージャー。", 17.5, 28.0, 1.3, 300L, 6.5, 1, 0.0, 650L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.BIG_BUBBLER),
    NEW_SQUIFFER("new_squiffer", "スクイックリンβ", WeaponCategory.CHARGER, "チャージが非常に速く前線で戦える短射程チャージャー。", 17.5, 28.0, 1.3, 300L, 6.5, 1, 0.0, 650L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.AUTOBOMB, SpecialType.ZIPCASTER),
    SPLAT_CHARGER("splat_charger", "スプラチャージャー", WeaponCategory.CHARGER, "長射程と一撃必殺の威力を備えた標準チャージャー。", 20.0, 38.0, 1.3, 380L, 9.0, 1, 0.0, 1000L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.INK_VAC),
    Z_F_SPLAT_CHARGER("z_f_splat_charger", "スプラチャージャーコラボ", WeaponCategory.CHARGER, "長射程と一撃必殺の威力を備えた標準チャージャー。", 20.0, 38.0, 1.3, 380L, 9.0, 1, 0.0, 1000L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLASH_WALL, SpecialType.TRIPLE_INKSTRIKE),
    SPLAT_CHARGER_FRST("splat_charger_frst", "スプラチャージャーFRST", WeaponCategory.CHARGER, "長射程と一撃必殺の威力を備えた標準チャージャー。", 20.0, 38.0, 1.3, 380L, 9.0, 1, 0.0, 1000L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.CRAB_TANK),
    ORDER_CHARGER_REPLICA("order_charger_replica", "オーダーチャージャー レプリカ", WeaponCategory.CHARGER, "長射程と一撃必殺の威力を備えた標準チャージャー。", 20.0, 38.0, 1.3, 380L, 9.0, 1, 0.0, 1000L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.INK_VAC),
    SPLATTERSCOPE("splatterscope", "スプラスコープ", WeaponCategory.CHARGER, "スコープ搭載で射程をさらに伸ばしたチャージャー。", 20.0, 41.0, 1.3, 380L, 9.0, 1, 0.0, 1000L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.INK_VAC),
    Z_F_SPLATTERSCOPE("z_f_splatterscope", "スプラスコープコラボ", WeaponCategory.CHARGER, "スコープ搭載で射程をさらに伸ばしたチャージャー。", 20.0, 41.0, 1.3, 380L, 9.0, 1, 0.0, 1000L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLASH_WALL, SpecialType.TRIPLE_INKSTRIKE),
    SPLATTERSCOPE_FRST("splatterscope_frst", "スプラスコープFRST", WeaponCategory.CHARGER, "スコープ搭載で射程をさらに伸ばしたチャージャー。", 20.0, 41.0, 1.3, 380L, 9.0, 1, 0.0, 1000L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.CRAB_TANK),
    E_LITER_4K("e_liter_4k", "リッター4K", WeaponCategory.CHARGER, "全ブキ最長クラスの超遠距離狙撃チャージャー。", 22.0, 46.0, 1.4, 460L, 12.0, 1, 0.0, 1400L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.INK_MINE, SpecialType.WAVE_BREAKER),
    CUSTOM_E_LITER_4K("custom_e_liter_4k", "リッター4Kカスタム", WeaponCategory.CHARGER, "全ブキ最長クラスの超遠距離狙撃チャージャー。", 22.0, 46.0, 1.4, 460L, 12.0, 1, 0.0, 1400L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SQUID_BEAKON, SpecialType.KRAKEN_ROYALE),
    E_LITER_4K_SCOPE("e_liter_4k_scope", "4Kスコープ", WeaponCategory.CHARGER, "最大射程を誇るスコープ付きリッター4K。", 22.0, 49.0, 1.4, 460L, 12.0, 1, 0.0, 1400L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.INK_MINE, SpecialType.WAVE_BREAKER),
    CUSTOM_E_LITER_4K_SCOPE("custom_e_liter_4k_scope", "4Kスコープカスタム", WeaponCategory.CHARGER, "最大射程を誇るスコープ付きリッター4K。", 22.0, 49.0, 1.4, 460L, 12.0, 1, 0.0, 1400L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SQUID_BEAKON, SpecialType.KRAKEN_ROYALE),
    BAMBOOZLER_14_MK1("bamboozler_14_mk1", "14式竹筒銃・甲", WeaponCategory.CHARGER, "超高速チャージで連続狙撃できる軽量チャージャー。", 11.5, 30.0, 1.2, 220L, 4.5, 1, 0.0, 350L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.AUTOBOMB, SpecialType.KILLER_WAIL_51),
    BAMBOOZLER_14_MK2("bamboozler_14_mk2", "14式竹筒銃・乙", WeaponCategory.CHARGER, "超高速チャージで連続狙撃できる軽量チャージャー。", 11.5, 30.0, 1.2, 220L, 4.5, 1, 0.0, 350L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.FIZZY_BOMB, SpecialType.SUPER_CHUMP),
    GOO_TUBER("goo_tuber", "ソイチューバー", WeaponCategory.CHARGER, "半チャージ火力と機動力に優れたチャージャー。", 18.5, 32.0, 1.4, 340L, 8.0, 1, 0.0, 950L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TORPEDO, SpecialType.TENTA_MISSILES),
    CUSTOM_GOO_TUBER("custom_goo_tuber", "ソイチューバーカスタム", WeaponCategory.CHARGER, "半チャージ火力と機動力に優れたチャージャー。", 18.5, 32.0, 1.4, 340L, 8.0, 1, 0.0, 950L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.FIZZY_BOMB, SpecialType.ULTRA_STAMP),
    SNIPEWRITER_5H("snipewriter_5h", "R-PEN/5H", WeaponCategory.CHARGER, "1回のチャージで5発連続狙撃できるチャージャー。", 8.5, 40.0, 1.3, 950L, 11.0, 1, 0.4, 0L, 5, 115L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.TACTICOOLER),
    SNIPEWRITER_5B("snipewriter_5b", "R-PEN/5B", WeaponCategory.CHARGER, "1回のチャージで5発連続狙撃できるチャージャー。", 8.5, 40.0, 1.3, 950L, 11.0, 1, 0.4, 0L, 5, 115L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLASH_WALL, SpecialType.INK_STORM),
    SLOSHER("slosher", "バケットスロッシャー", WeaponCategory.SLOSHER, "山なりにインクを投げ障害物越しにも届く標準スロッシャー。", 8.2, 0.0, 3.1, 650L, 6.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.TRIPLE_INKSTRIKE),
    SLOSHER_DECO("slosher_deco", "バケットスロッシャーデコ", WeaponCategory.SLOSHER, "山なりにインクを投げ障害物越しにも届く標準スロッシャー。", 8.2, 0.0, 3.1, 650L, 6.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.ANGLE_SHOOTER, SpecialType.ZIPCASTER),
    ORDER_SLOSHER_REPLICA("order_slosher_replica", "オーダースロッシャー レプリカ", WeaponCategory.SLOSHER, "山なりにインクを投げ障害物越しにも届く標準スロッシャー。", 8.2, 0.0, 3.1, 650L, 6.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.TRIPLE_INKSTRIKE),
    TRI_SLOSHER("tri_slosher", "ヒッセン", WeaponCategory.SLOSHER, "素早く広範囲に3方向へインクを浴びせるスロッシャー。", 7.0, 0.0, 3.4, 500L, 5.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.TOXIC_MIST, SpecialType.INKJET),
    TRI_SLOSHER_NOUVEAU("tri_slosher_nouveau", "ヒッセン・ヒュー", WeaponCategory.SLOSHER, "素早く広範囲に3方向へインクを浴びせるスロッシャー。", 7.0, 0.0, 3.4, 500L, 5.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.FIZZY_BOMB, SpecialType.TACTICOOLER),
    TRI_SLOSHER_ASH("tri_slosher_ash", "ヒッセンASH", WeaponCategory.SLOSHER, "素早く広範囲に3方向へインクを浴びせるスロッシャー。", 7.0, 0.0, 3.4, 500L, 5.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.SPLATTERCOLOR_SCREEN),
    SLOSHING_MACHINE("sloshing_machine", "スクリュースロッシャー", WeaponCategory.SLOSHER, "渦巻き状の弾で高い直撃・曲射性能を持つスロッシャー。", 9.0, 0.0, 2.7, 680L, 7.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.FIZZY_BOMB, SpecialType.BOOYAH_BOMB),
    SLOSHING_MACHINE_NEO("sloshing_machine_neo", "スクリュースロッシャーネオ", WeaponCategory.SLOSHER, "渦巻き状の弾で高い直撃・曲射性能を持つスロッシャー。", 9.0, 0.0, 2.7, 680L, 7.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.TRIZOOKA),
    BLOBLOBBER("bloblobber", "オーバーフロッシャー", WeaponCategory.SLOSHER, "4発のバブル弾を連続で放ち広範囲を塗るスロッシャー。", 4.5, 25.0, 1.9, 680L, 7.0, 1, 1.6, 0L, 4, 80L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.INK_STORM),
    BLOBLOBBER_DECO("bloblobber_deco", "オーバーフロッシャーデコ", WeaponCategory.SLOSHER, "4発のバブル弾を連続で放ち広範囲を塗るスロッシャー。", 4.5, 25.0, 1.9, 680L, 7.0, 1, 1.6, 0L, 4, 80L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.ANGLE_SHOOTER, SpecialType.KRAKEN_ROYALE),
    EXPLOSHER("explosher", "エクスプロッシャー", WeaponCategory.SLOSHER, "着弾地点で爆発し広範囲を塗る遠距離スロッシャー。", 8.0, 0.0, 3.7, 980L, 10.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.INK_STORM),
    CUSTOM_EXPLOSHER("custom_explosher", "エクスプロッシャーカスタム", WeaponCategory.SLOSHER, "着弾地点で爆発し広範囲を塗る遠距離スロッシャー。", 8.0, 0.0, 3.7, 980L, 10.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.SPLASH_WALL, SpecialType.TRIPLE_SPLASHDOWN),
    DREAD_WRINGER("dread_wringer", "モップリン", WeaponCategory.SLOSHER, "2つのインク塊を同時に投げ広範囲を塗るスロッシャー。", 7.5, 0.0, 3.5, 720L, 7.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.REEFSLIDER),
    DREAD_WRINGER_D("dread_wringer_d", "モップリンD", WeaponCategory.SLOSHER, "2つのインク塊を同時に投げ広範囲を塗るスロッシャー。", 7.5, 0.0, 3.5, 720L, 7.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.SQUID_BEAKON, SpecialType.WAVE_BREAKER),
    DREAD_WRINGER_KAKU("dread_wringer_kaku", "モップリン角", WeaponCategory.SLOSHER, "2つのインク塊を同時に投げ広範囲を塗るスロッシャー。", 7.5, 0.0, 3.5, 720L, 7.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.CURLING_BOMB, SpecialType.CRAB_TANK),
    MINI_SPLATLING("mini_splatling", "スプラスピナー", WeaponCategory.SPLATLING, "素早く撃ち出せる高機動の軽量スピナー。", 3.0, 22.0, 1.5, 750L, 7.0, 1, 1.5, 0L, 5, 70L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.BURST_BOMB, SpecialType.ULTRA_STAMP),
    ZINK_MINI_SPLATLING("zink_mini_splatling", "スプラスピナーコラボ", WeaponCategory.SPLATLING, "素早く撃ち出せる高機動の軽量スピナー。", 3.0, 22.0, 1.5, 750L, 7.0, 1, 1.5, 0L, 5, 70L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TOXIC_MIST, SpecialType.BIG_BUBBLER),
    MINI_SPLATLING_PYTN("mini_splatling_pytn", "スプラスピナーPYTN", WeaponCategory.SPLATLING, "素早く撃ち出せる高機動の軽量スピナー。", 3.0, 22.0, 1.5, 750L, 7.0, 1, 1.5, 0L, 5, 70L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SQUID_BEAKON, SpecialType.TRIZOOKA),
    HEAVY_SPLATLING("heavy_splatling", "バレルスピナー", WeaponCategory.SPLATLING, "安定した長射程と連射力を持つ標準スピナー。", 3.2, 28.0, 1.5, 1250L, 11.0, 1, 1.3, 0L, 8, 80L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.WAVE_BREAKER),
    HEAVY_SPLATLING_DECO("heavy_splatling_deco", "バレルスピナーデコ", WeaponCategory.SPLATLING, "安定した長射程と連射力を持つ標準スピナー。", 3.2, 28.0, 1.5, 1250L, 11.0, 1, 1.3, 0L, 8, 80L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.KRAKEN_ROYALE),
    ORDER_SPLATLING_REPLICA("order_splatling_replica", "オーダースピナー レプリカ", WeaponCategory.SPLATLING, "安定した長射程と連射力を持つ標準スピナー。", 3.2, 28.0, 1.5, 1250L, 11.0, 1, 1.3, 0L, 8, 80L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.WAVE_BREAKER),
    HYDRA_SPLATLING("hydra_splatling", "ハイドラント", WeaponCategory.SPLATLING, "圧倒的な弾幕と超射程で制圧する最重量級スピナー。", 4.2, 34.0, 1.6, 1750L, 15.0, 1, 1.1, 0L, 11, 75L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.AUTOBOMB, SpecialType.BOOYAH_BOMB),
    CUSTOM_HYDRA_SPLATLING("custom_hydra_splatling", "ハイドラントカスタム", WeaponCategory.SPLATLING, "圧倒的な弾幕と超射程で制圧する最重量級スピナー。", 4.2, 34.0, 1.6, 1750L, 15.0, 1, 1.1, 0L, 11, 75L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.INK_MINE, SpecialType.SPLATTERCOLOR_SCREEN),
    HYDRA_SPLATLING_ATSU("hydra_splatling_atsu", "ハイドラント圧", WeaponCategory.SPLATLING, "圧倒的な弾幕と超射程で制圧する最重量級スピナー。", 4.2, 34.0, 1.6, 1750L, 15.0, 1, 1.1, 0L, 11, 75L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.BIG_BUBBLER),
    BALLPOINT_SPLATLING("ballpoint_splatling", "クーゲルシュライバー", WeaponCategory.SPLATLING, "短距離高速連射と長距離高精度を切り替えるスピナー。", 3.4, 30.0, 1.5, 1100L, 10.5, 1, 0.9, 0L, 8, 70L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.FIZZY_BOMB, SpecialType.INKJET),
    BALLPOINT_SPLATLING_NOUVEAU("ballpoint_splatling_nouveau", "クーゲルシュライバー・ヒュー", WeaponCategory.SPLATLING, "短距離高速連射と長距離高精度を切り替えるスピナー。", 3.4, 30.0, 1.5, 1100L, 10.5, 1, 0.9, 0L, 8, 70L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.INK_MINE, SpecialType.INK_VAC),
    NAUTILUS_47("nautilus_47", "ノーチラス47", WeaponCategory.SPLATLING, "チャージキープ可能な高弾速スピナー。", 3.5, 26.5, 1.4, 1050L, 9.5, 1, 1.0, 0L, 7, 75L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.INK_STORM),
    NAUTILUS_79("nautilus_79", "ノーチラス79", WeaponCategory.SPLATLING, "チャージキープ可能な高弾速スピナー。", 3.5, 26.5, 1.4, 1050L, 9.5, 1, 1.0, 0L, 7, 75L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.TRIPLE_SPLASHDOWN),
    HEAVY_EDIT_SPLATLING("heavy_edit_splatling", "イグザミナー", WeaponCategory.SPLATLING, "凄まじい連射速度で相手を圧倒するスピナー。", 3.6, 24.5, 1.6, 1050L, 10.0, 1, 1.4, 0L, 9, 60L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.CURLING_BOMB, SpecialType.TACTICOOLER),
    HEAVY_EDIT_SPLATLING_NOUVEAU("heavy_edit_splatling_nouveau", "イグザミナー・ヒュー", WeaponCategory.SPLATLING, "凄まじい連射速度で相手を圧倒するスピナー。", 3.6, 24.5, 1.6, 1050L, 10.0, 1, 1.4, 0L, 9, 60L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.CRAB_TANK),
    DAPPLE_DUALIES("dapple_dualies", "スパッタリー", WeaponCategory.DUALIES, "超高速の近距離連射と軽快な動きが武器のマニューバー。", 3.6, 14.5, 1.6, 170L, 2.2, 2, 4.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SQUID_BEAKON, SpecialType.TACTICOOLER),
    DAPPLE_DUALIES_NOUVEAU("dapple_dualies_nouveau", "スパッタリー・ヒュー", WeaponCategory.DUALIES, "超高速の近距離連射と軽快な動きが武器のマニューバー。", 3.6, 14.5, 1.6, 170L, 2.2, 2, 4.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TORPEDO, SpecialType.REEFSLIDER),
    DAPPLE_DUALIES_OWL("dapple_dualies_owl", "スパッタリーOWL", WeaponCategory.DUALIES, "超高速の近距離連射と軽快な動きが武器のマニューバー。", 3.6, 14.5, 1.6, 170L, 2.2, 2, 4.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.KILLER_WAIL_51),
    SPLAT_DUALIES("splat_dualies", "スプラマニューバー", WeaponCategory.DUALIES, "扱いやすくバランスの良い2丁拳銃マニューバー。", 3.4, 18.5, 1.6, 210L, 2.8, 2, 3.2, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.CRAB_TANK),
    ENPERRY_SPLAT_DUALIES("enperry_splat_dualies", "スプラマニューバーコラボ", WeaponCategory.DUALIES, "扱いやすくバランスの良い2丁拳銃マニューバー。", 3.4, 18.5, 1.6, 210L, 2.8, 2, 3.2, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.CURLING_BOMB, SpecialType.TRIPLE_SPLASHDOWN),
    SPLAT_DUALIES_YOU("splat_dualies_you", "スプラマニューバー耀", WeaponCategory.DUALIES, "扱いやすくバランスの良い2丁拳銃マニューバー。", 3.4, 18.5, 1.6, 210L, 2.8, 2, 3.2, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.FIZZY_BOMB, SpecialType.BIG_BUBBLER),
    ORDER_DUALIE_REPLICAS("order_dualie_replicas", "オーダーマニューバー レプリカ", WeaponCategory.DUALIES, "扱いやすくバランスの良い2丁拳銃マニューバー。", 3.4, 18.5, 1.6, 210L, 2.8, 2, 3.2, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.CRAB_TANK),
    GLOOGA_DUALIES("glooga_dualies", "ケルビン525", WeaponCategory.DUALIES, "一撃の威力が高い重量級マニューバー。", 5.2, 21.5, 1.6, 310L, 3.8, 2, 2.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLASH_WALL, SpecialType.BOOYAH_BOMB),
    GLOOGA_DUALIES_DECO("glooga_dualies_deco", "ケルビン525デコ", WeaponCategory.DUALIES, "一撃の威力が高い重量級マニューバー。", 5.2, 21.5, 1.6, 310L, 3.8, 2, 2.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.TRIZOOKA),
    DUALIE_SQUELCHERS("dualie_squelchers", "デュアルスイーパー", WeaponCategory.DUALIES, "長い射程と高い塗り性能を併せ持つマニューバー。", 3.2, 24.0, 1.7, 230L, 3.0, 2, 2.4, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.WAVE_BREAKER),
    CUSTOM_DUALIE_SQUELCHERS("custom_dualie_squelchers", "デュアルスイーパーカスタム", WeaponCategory.DUALIES, "長い射程と高い塗り性能を併せ持つマニューバー。", 3.2, 24.0, 1.7, 230L, 3.0, 2, 2.4, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SQUID_BEAKON, SpecialType.SUPER_CHUMP),
    DUALIE_SQUELCHERS_TEI("dualie_squelchers_tei", "デュアルスイーパー蹄", WeaponCategory.DUALIES, "長い射程と高い塗り性能を併せ持つマニューバー。", 3.2, 24.0, 1.7, 230L, 3.0, 2, 2.4, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.SPLATTERCOLOR_SCREEN),
    DARK_TETRA_DUALIES("dark_tetra_dualies", "クアッドホッパーブラック", WeaponCategory.DUALIES, "連続スライドで敵を翻弄する機動力特化マニューバー。", 3.0, 20.0, 1.5, 200L, 2.6, 2, 3.4, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.AUTOBOMB, SpecialType.REEFSLIDER),
    LIGHT_TETRA_DUALIES("light_tetra_dualies", "クアッドホッパーホワイト", WeaponCategory.DUALIES, "連続スライドで敵を翻弄する機動力特化マニューバー。", 3.0, 20.0, 1.5, 200L, 2.6, 2, 3.4, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.ZIPCASTER),
    DOUSER_DUALIES_FF("douser_dualies_ff", "ガエンFF", WeaponCategory.DUALIES, "長射程と瞬間火力を併せ持つ大型マニューバー。", 4.0, 26.5, 1.6, 260L, 3.5, 2, 2.0, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.INK_MINE, SpecialType.KILLER_WAIL_51),
    CUSTOM_DOUSER_DUALIES_FF("custom_douser_dualies_ff", "ガエンFFカスタム", WeaponCategory.DUALIES, "長射程と瞬間火力を併せ持つ大型マニューバー。", 4.0, 26.5, 1.6, 260L, 3.5, 2, 2.0, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.BURST_BOMB, SpecialType.TRIPLE_INKSTRIKE),
    SPLAT_BRELLA("splat_brella", "パラシェルター", WeaponCategory.BRELLA, "拡散射撃の後にシールドを展開できる標準シェルター。", 2.5, 14.0, 1.7, 600L, 5.2, 4, 8.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.TRIPLE_INKSTRIKE),
    SORELLA_BRELLA("sorella_brella", "パラシェルターソレーラ", WeaponCategory.BRELLA, "拡散射撃の後にシールドを展開できる標準シェルター。", 2.5, 14.0, 1.7, 600L, 5.2, 4, 8.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.AUTOBOMB, SpecialType.INKJET),
    ORDER_BRELLA_REPLICA("order_brella_replica", "オーダーシェルター レプリカ", WeaponCategory.BRELLA, "拡散射撃の後にシールドを展開できる標準シェルター。", 2.5, 14.0, 1.7, 600L, 5.2, 4, 8.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.TRIPLE_INKSTRIKE),
    TENTA_BRELLA("tenta_brella", "キャンピングシェルター", WeaponCategory.BRELLA, "巨大なパージ傘と高火力の散弾を持つ大型シェルター。", 3.4, 17.0, 2.1, 950L, 8.5, 5, 9.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SQUID_BEAKON, SpecialType.INK_VAC),
    TENTA_SORELLA_BRELLA("tenta_sorella_brella", "キャンピングシェルターソレーラ", WeaponCategory.BRELLA, "巨大なパージ傘と高火力の散弾を持つ大型シェルター。", 3.4, 17.0, 2.1, 950L, 8.5, 5, 9.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.INK_MINE, SpecialType.TRIZOOKA),
    TENTA_BRELLA_CREM("tenta_brella_crem", "キャンピングシェルターCREM", WeaponCategory.BRELLA, "巨大なパージ傘と高火力の散弾を持つ大型シェルター。", 3.4, 17.0, 2.1, 950L, 8.5, 5, 9.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TOXIC_MIST, SpecialType.SUPER_CHUMP),
    UNDERCOVER_BRELLA("undercover_brella", "スパイガジェット", WeaponCategory.BRELLA, "傘を開きながら連射し続けられる軽量シェルター。", 2.2, 14.5, 1.6, 420L, 3.8, 3, 7.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.INK_MINE, SpecialType.REEFSLIDER),
    UNDERCOVER_SORELLA_BRELLA("undercover_sorella_brella", "スパイガジェットソレーラ", WeaponCategory.BRELLA, "傘を開きながら連射し続けられる軽量シェルター。", 2.2, 14.5, 1.6, 420L, 3.8, 3, 7.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TORPEDO, SpecialType.SPLATTERCOLOR_SCREEN),
    UNDERCOVER_BRELLA_RYOU("undercover_brella_ryou", "スパイガジェット繚", WeaponCategory.BRELLA, "傘を開きながら連射し続けられる軽量シェルター。", 2.2, 14.5, 1.6, 420L, 3.8, 3, 7.5, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.CURLING_BOMB, SpecialType.KILLER_WAIL_51),
    RECYCLED_BRELLA_24_MK1("recycled_brella_24_mk1", "24式張替傘・甲", WeaponCategory.BRELLA, "高火力ショットと素早い傘復活が持ち味のシェルター。", 3.0, 16.5, 1.7, 560L, 5.0, 4, 7.0, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.ANGLE_SHOOTER, SpecialType.BIG_BUBBLER),
    RECYCLED_BRELLA_24_MK2("recycled_brella_24_mk2", "24式張替傘・乙", WeaponCategory.BRELLA, "高火力ショットと素早い傘復活が持ち味のシェルター。", 3.0, 16.5, 1.7, 560L, 5.0, 4, 7.0, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TOXIC_MIST, SpecialType.TRIPLE_SPLASHDOWN),
    LUNA_BLASTER("luna_blaster", "ノヴァブラスター", WeaponCategory.BLASTER, "近距離の広い爆風で一気に制圧するブラスター。", 11.0, 14.0, 2.9, 780L, 8.0, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.ZIPCASTER),
    LUNA_BLASTER_NEO("luna_blaster_neo", "ノヴァブラスターネオ", WeaponCategory.BLASTER, "近距離の広い爆風で一気に制圧するブラスター。", 11.0, 14.0, 2.9, 780L, 8.0, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.FIZZY_BOMB, SpecialType.ULTRA_STAMP),
    ORDER_BLASTER_REPLICA("order_blaster_replica", "オーダーブラスター レプリカ", WeaponCategory.BLASTER, "近距離の広い爆風で一気に制圧するブラスター。", 11.0, 14.0, 2.9, 780L, 8.0, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.ZIPCASTER),
    BLASTER("blaster", "ホットブラスター", WeaponCategory.BLASTER, "威力と爆風のバランスが良い標準ブラスター。", 10.5, 18.0, 2.8, 860L, 8.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.AUTOBOMB, SpecialType.BIG_BUBBLER),
    CUSTOM_BLASTER("custom_blaster", "ホットブラスターカスタム", WeaponCategory.BLASTER, "威力と爆風のバランスが良い標準ブラスター。", 10.5, 18.0, 2.8, 860L, 8.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.TRIPLE_SPLASHDOWN),
    BLASTER_EN("blaster_en", "ホットブラスター艶", WeaponCategory.BLASTER, "威力と爆風のバランスが良い標準ブラスター。", 10.5, 18.0, 2.8, 860L, 8.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.SQUID_BEAKON, SpecialType.CRAB_TANK),
    RANGE_BLASTER("range_blaster", "ロングブラスター", WeaponCategory.BLASTER, "長い射程と強烈な爆風を持つ中〜遠距離ブラスター。", 11.5, 23.0, 2.9, 1020L, 10.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.WAVE_BREAKER),
    CUSTOM_RANGE_BLASTER("custom_range_blaster", "ロングブラスターカスタム", WeaponCategory.BLASTER, "長い射程と強烈な爆風を持つ中〜遠距離ブラスター。", 11.5, 23.0, 2.9, 1020L, 10.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.KRAKEN_ROYALE),
    CLASH_BLASTER("clash_blaster", "クラッシュブラスター", WeaponCategory.BLASTER, "連射が速く爆風で押し切れる軽量ブラスター。", 6.8, 16.0, 2.4, 480L, 5.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.TRIZOOKA),
    CLASH_BLASTER_NEO("clash_blaster_neo", "クラッシュブラスターネオ", WeaponCategory.BLASTER, "連射が速く爆風で押し切れる軽量ブラスター。", 6.8, 16.0, 2.4, 480L, 5.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.CURLING_BOMB, SpecialType.SUPER_CHUMP),
    RAPID_BLASTER("rapid_blaster", "ラピッドブラスター", WeaponCategory.BLASTER, "長い射程からテンポ良く爆風を届けるブラスター。", 7.8, 22.5, 2.4, 620L, 6.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.INK_MINE, SpecialType.TRIPLE_INKSTRIKE),
    RAPID_BLASTER_DECO("rapid_blaster_deco", "ラピッドブラスターデコ", WeaponCategory.BLASTER, "長い射程からテンポ良く爆風を届けるブラスター。", 7.8, 22.5, 2.4, 620L, 6.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.TORPEDO, SpecialType.INKJET),
    RAPID_BLASTER_PRO("rapid_blaster_pro", "Rブラスターエリート", WeaponCategory.BLASTER, "ブラスター最長クラスの射程で狙い撃つエリート機。", 8.4, 27.5, 2.5, 760L, 8.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.TOXIC_MIST, SpecialType.INK_VAC),
    RAPID_BLASTER_PRO_DECO("rapid_blaster_pro_deco", "Rブラスターエリートデコ", WeaponCategory.BLASTER, "ブラスター最長クラスの射程で狙い撃つエリート機。", 8.4, 27.5, 2.5, 760L, 8.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.ANGLE_SHOOTER, SpecialType.KILLER_WAIL_51),
    RAPID_BLASTER_PRO_WNTR("rapid_blaster_pro_wntr", "RブラスターエリートWNTR", WeaponCategory.BLASTER, "ブラスター最長クラスの射程で狙い撃つエリート機。", 8.4, 27.5, 2.5, 760L, 8.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.SUCTION_BOMB, SpecialType.TACTICOOLER),
    S_BLAST92("s_blast92", "S-BLAST92", WeaponCategory.BLASTER, "長射程モードと近距離広爆風を使い分けるブラスター。", 11.0, 21.5, 2.8, 880L, 9.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.REEFSLIDER),
    S_BLAST91("s_blast91", "S-BLAST91", WeaponCategory.BLASTER, "長射程モードと近距離広爆風を使い分けるブラスター。", 11.0, 21.5, 2.8, 880L, 9.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.BURST_BOMB, SpecialType.BOOYAH_BOMB),
    INKBRUSH("inkbrush", "パブロ", WeaponCategory.BRUSH, "超高速の連打と機動力で塗り荒らす軽量フデ。", 3.0, 0.0, 1.9, 170L, 1.6, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 4.5, 1.7, SubWeapon.SPLAT_BOMB, SpecialType.KILLER_WAIL_51),
    INKBRUSH_NOUVEAU("inkbrush_nouveau", "パブロ・ヒュー", WeaponCategory.BRUSH, "超高速の連打と機動力で塗り荒らす軽量フデ。", 3.0, 0.0, 1.9, 170L, 1.6, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 4.5, 1.7, SubWeapon.INK_MINE, SpecialType.ULTRA_STAMP),
    OCTOBRUSH("octobrush", "ホクサイ", WeaponCategory.BRUSH, "攻撃範囲と火力のバランスが良い標準フデ。", 5.2, 0.0, 2.3, 290L, 2.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 6.2, 2.2, SubWeapon.SUCTION_BOMB, SpecialType.ZIPCASTER),
    OCTOBRUSH_NOUVEAU("octobrush_nouveau", "ホクサイ・ヒュー", WeaponCategory.BRUSH, "攻撃範囲と火力のバランスが良い標準フデ。", 5.2, 0.0, 2.3, 290L, 2.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 6.2, 2.2, SubWeapon.SQUID_BEAKON, SpecialType.INK_STORM),
    OCTOBRUSH_SUI("octobrush_sui", "ホクサイ彗", WeaponCategory.BRUSH, "攻撃範囲と火力のバランスが良い標準フデ。", 5.2, 0.0, 2.3, 290L, 2.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 6.2, 2.2, SubWeapon.AUTOBOMB, SpecialType.KRAKEN_ROYALE),
    ORDERBRUSH_REPLICA("orderbrush_replica", "オーダーブラシ レプリカ", WeaponCategory.BRUSH, "攻撃範囲と火力のバランスが良い標準フデ。", 5.2, 0.0, 2.3, 290L, 2.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 6.2, 2.2, SubWeapon.SUCTION_BOMB, SpecialType.ZIPCASTER),
    PAINBRUSH("painbrush", "フィンセント", WeaponCategory.BRUSH, "広範囲に大量のインクを撒き散らす大型フデ。", 7.6, 0.0, 2.8, 460L, 4.6, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 8.0, 2.8, SubWeapon.CURLING_BOMB, SpecialType.WAVE_BREAKER),
    PAINBRUSH_NOUVEAU("painbrush_nouveau", "フィンセント・ヒュー", WeaponCategory.BRUSH, "広範囲に大量のインクを撒き散らす大型フデ。", 7.6, 0.0, 2.8, 460L, 4.6, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 8.0, 2.8, SubWeapon.POINT_SENSOR, SpecialType.TENTA_MISSILES),
    PAINBRUSH_BRNZ("painbrush_brnz", "フィンセントBRNZ", WeaponCategory.BRUSH, "広範囲に大量のインクを撒き散らす大型フデ。", 7.6, 0.0, 2.8, 460L, 4.6, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 8.0, 2.8, SubWeapon.SPLASH_WALL, SpecialType.TRIZOOKA),
    TRI_STRINGER("tri_stringer", "トライストリンガー", WeaponCategory.STRINGER, "チャージして3本のインク矢を放つ標準ストリンガー。", 7.5, 34.0, 1.3, 460L, 7.5, 3, 2.4, 850L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TOXIC_MIST, SpecialType.KILLER_WAIL_51),
    INKLINE_TRI_STRINGER("inkline_tri_stringer", "トライストリンガーコラボ", WeaponCategory.STRINGER, "チャージして3本のインク矢を放つ標準ストリンガー。", 7.5, 34.0, 1.3, 460L, 7.5, 3, 2.4, 850L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPRINKLER, SpecialType.SUPER_CHUMP),
    TRI_STRINGER_TOU("tri_stringer_tou", "トライストリンガー燈", WeaponCategory.STRINGER, "チャージして3本のインク矢を放つ標準ストリンガー。", 7.5, 34.0, 1.3, 460L, 7.5, 3, 2.4, 850L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.ANGLE_SHOOTER, SpecialType.INKJET),
    ORDER_STRINGER_REPLICA("order_stringer_replica", "オーダーストリンガー レプリカ", WeaponCategory.STRINGER, "チャージして3本のインク矢を放つ標準ストリンガー。", 7.5, 34.0, 1.3, 460L, 7.5, 3, 2.4, 850L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TOXIC_MIST, SpecialType.KILLER_WAIL_51),
    REEF_LUX_450("reef_lux_450", "LACT-450", WeaponCategory.STRINGER, "高い塗り性能と素早いチャージを持つ軽量ストリンガー。", 5.2, 23.0, 1.7, 320L, 4.8, 3, 4.2, 420L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.CURLING_BOMB, SpecialType.TENTA_MISSILES),
    REEF_LUX_450_DECO("reef_lux_450_deco", "LACT-450デコ", WeaponCategory.STRINGER, "高い塗り性能と素早いチャージを持つ軽量ストリンガー。", 5.2, 23.0, 1.7, 320L, 4.8, 3, 4.2, 420L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLASH_WALL, SpecialType.REEFSLIDER),
    REEF_LUX_450_MILK("reef_lux_450_milk", "LACT-450MILK", WeaponCategory.STRINGER, "高い塗り性能と素早いチャージを持つ軽量ストリンガー。", 5.2, 23.0, 1.7, 320L, 4.8, 3, 4.2, 420L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.TORPEDO, SpecialType.BOOYAH_BOMB),
    WELLSTRING_V("wellstring_v", "フルイドV", WeaponCategory.STRINGER, "5本の矢を一斉に放ち広範囲を制圧するストリンガー。", 5.6, 29.0, 1.5, 540L, 8.8, 5, 5.0, 950L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.AUTOBOMB, SpecialType.ULTRA_STAMP),
    CUSTOM_WELLSTRING_V("custom_wellstring_v", "フルイドVカスタム", WeaponCategory.STRINGER, "5本の矢を一斉に放ち広範囲を制圧するストリンガー。", 5.6, 29.0, 1.5, 540L, 8.8, 5, 5.0, 950L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.POINT_SENSOR, SpecialType.WAVE_BREAKER),
    SPLATANA_WIPER("splatana_wiper", "ドライブワイパー", WeaponCategory.SPLATANA, "素早い斬撃波で軽快に塗り進む軽量ワイパー。", 5.6, 0.0, 1.9, 320L, 3.0, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 7.8, 1.9, SubWeapon.TORPEDO, SpecialType.ULTRA_STAMP),
    SPLATANA_WIPER_DECO("splatana_wiper_deco", "ドライブワイパーデコ", WeaponCategory.SPLATANA, "素早い斬撃波で軽快に塗り進む軽量ワイパー。", 5.6, 0.0, 1.9, 320L, 3.0, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 7.8, 1.9, SubWeapon.SQUID_BEAKON, SpecialType.TENTA_MISSILES),
    SPLATANA_WIPER_RUST("splatana_wiper_rust", "ドライブワイパーRUST", WeaponCategory.SPLATANA, "素早い斬撃波で軽快に塗り進む軽量ワイパー。", 5.6, 0.0, 1.9, 320L, 3.0, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 7.8, 1.9, SubWeapon.CURLING_BOMB, SpecialType.TRIZOOKA),
    SPLATANA_STAMPER("splatana_stamper", "ジムワイパー", WeaponCategory.SPLATANA, "長いリーチと高火力の斬撃を放つ標準ワイパー。", 8.2, 0.0, 2.2, 480L, 4.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 10.2, 2.3, SubWeapon.BURST_BOMB, SpecialType.ZIPCASTER),
    SPLATANA_STAMPER_NOUVEAU("splatana_stamper_nouveau", "ジムワイパー・ヒュー", WeaponCategory.SPLATANA, "長いリーチと高火力の斬撃を放つ標準ワイパー。", 8.2, 0.0, 2.2, 480L, 4.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 10.2, 2.3, SubWeapon.TOXIC_MIST, SpecialType.CRAB_TANK),
    SPLATANA_STAMPER_FUU("splatana_stamper_fuu", "ジムワイパー封", WeaponCategory.SPLATANA, "長いリーチと高火力の斬撃を放つ標準ワイパー。", 8.2, 0.0, 2.2, 480L, 4.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 10.2, 2.3, SubWeapon.AUTOBOMB, SpecialType.BOOYAH_BOMB),
    ORDER_SPLATANA_REPLICA("order_splatana_replica", "オーダーワイパー レプリカ", WeaponCategory.SPLATANA, "長いリーチと高火力の斬撃を放つ標準ワイパー。", 8.2, 0.0, 2.2, 480L, 4.8, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 10.2, 2.3, SubWeapon.BURST_BOMB, SpecialType.ZIPCASTER),
    MINT_DECAVITATOR("mint_decavitator", "デンタルワイパーミント", WeaponCategory.SPLATANA, "圧倒的な幅広斬撃で敵も床も一掃する大型ワイパー。", 9.8, 0.0, 2.6, 620L, 6.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 9.5, 3.1, SubWeapon.SUCTION_BOMB, SpecialType.BIG_BUBBLER),
    CHARCOAL_DECAVITATOR("charcoal_decavitator", "デンタルワイパースミ", WeaponCategory.SPLATANA, "圧倒的な幅広斬撃で敵も床も一掃する大型ワイパー。", 9.8, 0.0, 2.6, 620L, 6.2, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 9.5, 3.1, SubWeapon.SPLASH_WALL, SpecialType.INKJET),
    GRIZZCO_BLASTER("grizzco_blaster", "クマサン印のブラスター", WeaponCategory.GRIZZCO, "超高速連射が可能なクマサン商会特製の改造ブラスター。", 10.0, 19.0, 3.0, 380L, 5.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.BLASTER, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.TRIZOOKA),
    GRIZZCO_BRELLA("grizzco_brella", "クマサン印のシェルター", WeaponCategory.GRIZZCO, "傘を廃し連射と塗り性能を極限まで高めた改造シェルター。", 3.6, 17.5, 2.2, 260L, 3.2, 4, 7.0, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.BIG_BUBBLER),
    GRIZZCO_CHARGER("grizzco_charger", "クマサン印のチャージャー", WeaponCategory.GRIZZCO, "瞬時にフルチャージできるクマサン印の超速チャージャー。", 18.0, 44.0, 1.6, 280L, 8.5, 1, 0.0, 180L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.KILLER_WAIL_51),
    GRIZZCO_DUALIES("grizzco_dualies", "クマサン印のマニューバー", WeaponCategory.GRIZZCO, "圧倒的な火力と塗りを持つクマサン印の改造マニューバー。", 4.6, 20.0, 2.0, 160L, 2.8, 2, 3.0, 0L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.TRIPLE_SPLASHDOWN),
    GRIZZCO_ROLLER("grizzco_roller", "クマサン印のローラー", WeaponCategory.GRIZZCO, "高速かつ超広範囲を塗りつぶすクマサン印の改造ローラー。", 14.0, 0.0, 3.5, 620L, 7.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 11.0, 3.6, SubWeapon.SPLAT_BOMB, SpecialType.KRAKEN_ROYALE),
    GRIZZCO_SLOSHER("grizzco_slosher", "クマサン印のスロッシャー", WeaponCategory.GRIZZCO, "貫通する重厚なインク弾を放つクマサン印のスロッシャー。", 12.0, 0.0, 3.6, 780L, 9.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.SLOSHER, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.BOOYAH_BOMB),
    GRIZZCO_SPLATANA("grizzco_splatana", "クマサン印のワイパー", WeaponCategory.GRIZZCO, "凄まじい破壊力の斬撃を放つクマサン印の改造ワイパー。", 13.0, 0.0, 2.8, 520L, 6.5, 1, 0.0, 0L, 0, 0L, WeaponProjectile.NONE, 11.5, 3.2, SubWeapon.SPLAT_BOMB, SpecialType.ULTRA_STAMP),
    GRIZZCO_STRINGER("grizzco_stringer", "クマサン印のストリンガー", WeaponCategory.GRIZZCO, "多連装の爆発矢を放つクマサン印の改造ストリンガー。", 6.8, 36.0, 1.8, 540L, 9.0, 5, 4.5, 700L, 0, 0L, WeaponProjectile.NONE, 0.0, 0.0, SubWeapon.SPLAT_BOMB, SpecialType.TRIPLE_INKSTRIKE);

    public enum WeaponProjectile {
        NONE, BLASTER, SLOSHER
    }

    public static final WeaponType DEFAULT = SPLATTERSHOT;

    private static final Map<String, WeaponType> BY_ID = new HashMap<>();
    private static final Map<WeaponCategory, List<WeaponType>> BY_CATEGORY = new EnumMap<>(WeaponCategory.class);
    private static final EnumMap<WeaponType, Integer> REQUIRED_RANK = new EnumMap<>(WeaponType.class);

    static {
        initRequiredRanks();
        for (WeaponCategory cat : WeaponCategory.values()) {
            BY_CATEGORY.put(cat, new ArrayList<>());
        }
        for (WeaponType w : values()) {
            BY_ID.put(w.id.toLowerCase(Locale.ROOT), w);
            BY_ID.put(w.name().toLowerCase(Locale.ROOT), w);
            BY_CATEGORY.get(w.weaponCategory).add(w);
        }
        for (WeaponCategory cat : WeaponCategory.values()) {
            List<WeaponType> sorted = BY_CATEGORY.get(cat);
            sorted.sort(java.util.Comparator.comparingInt(WeaponType::requiredRank));
            BY_CATEGORY.put(cat, Collections.unmodifiableList(sorted));
        }
        // Legacy 12-weapon ID aliases for seamless loadouts.yml migration.
        BY_ID.put("ink_shooter", SPLATTERSHOT);
        BY_ID.put("speed_shooter", AEROSPRAY_MG);
        BY_ID.put("blast_buster", BLASTER);
        BY_ID.put("paint_roller", SPLAT_ROLLER);
        BY_ID.put("long_charger", SPLAT_CHARGER);
        BY_ID.put("ink_bucket", SLOSHER);
        BY_ID.put("gatling_spinner", HEAVY_SPLATLING);
        BY_ID.put("twin_maneuver", SPLAT_DUALIES);
        BY_ID.put("guard_shelter", SPLAT_BRELLA);
        BY_ID.put("quick_brush", INKBRUSH);
        BY_ID.put("long_stringer", TRI_STRINGER);
        BY_ID.put("blade_wiper", SPLATANA_WIPER);
    }

    private static void rank(int lv, WeaponType... weapons) {
        for (WeaponType w : weapons) {
            REQUIRED_RANK.put(w, lv);
        }
    }

    private static void initRequiredRanks() {
        // --- SHOOTER (39) ---
        rank(1, SPLATTERSHOT_JR, SPLATTERSHOT);
        rank(2, SPLOOSH_O_MATIC, AEROSPRAY_MG);
        rank(4, N_ZAP85, CUSTOM_SPLATTERSHOT_JR);
        rank(6, TENTATEK_SPLATTERSHOT, SPLATTERSHOT_NOVA);
        rank(8, W_52_GAL, SPLASH_O_MATIC, N_ZAP89);
        rank(10, SPLATTERSHOT_PRO, AEROSPRAY_RG, NEO_SPLOOSH_O_MATIC);
        rank(12, L3_NOZZLENOSE, ANNAKI_SPLATTERSHOT_NOVA, W_52_GAL_DECO);
        rank(14, NEO_SPLASH_O_MATIC, FORGE_SPLATTERSHOT_PRO);
        rank(16, JET_SQUELCHER, L3_NOZZLENOSE_D);
        rank(18, W_96_GAL, CUSTOM_JET_SQUELCHER);
        rank(20, H3_NOZZLENOSE, W_96_GAL_DECO, SPLATTERSHOT_KOU, AEROSPRAY_SAI);
        rank(22, SQUEEZER, H3_NOZZLENOSE_D, SPLASH_O_MATIC_GECK);
        rank(25, FOIL_SQUEEZER, SPLATTERSHOT_PRO_FRZN, L3_NOZZLENOSE_HAKU);
        rank(28, W_96_GAL_SOU, JET_SQUELCHER_COBR, H3_NOZZLENOSE_SNAK);
        rank(30, HERO_SHOT_REPLICA, ORDER_SHOT_REPLICA, OCTO_SHOT_REPLICA);

        // --- ROLLER (14) ---
        rank(1, SPLAT_ROLLER);
        rank(3, CARBON_ROLLER);
        rank(6, BIG_SWIG_ROLLER, KRAK_ON_SPLAT_ROLLER);
        rank(10, CARBON_ROLLER_DECO, BIG_SWIG_ROLLER_EXPRESS);
        rank(14, FLINGZA_ROLLER);
        rank(18, FOIL_FLINGZA_ROLLER, DYNAMO_ROLLER);
        rank(22, GOLD_DYNAMO_ROLLER, CARBON_ROLLER_ANGL, BIG_SWIG_ROLLER_WAKU);
        rank(26, DYNAMO_ROLLER_MEI);
        rank(30, ORDER_ROLLER_REPLICA);

        // --- CHARGER (19) ---
        rank(1, SPLAT_CHARGER);
        rank(4, CLASSIC_SQUIFFER, SPLATTERSCOPE);
        rank(8, Z_F_SPLAT_CHARGER, NEW_SQUIFFER);
        rank(12, Z_F_SPLATTERSCOPE, GOO_TUBER);
        rank(16, BAMBOOZLER_14_MK1, CUSTOM_GOO_TUBER);
        rank(20, E_LITER_4K, BAMBOOZLER_14_MK2, SNIPEWRITER_5H);
        rank(24, E_LITER_4K_SCOPE, CUSTOM_E_LITER_4K, SNIPEWRITER_5B, SPLAT_CHARGER_FRST);
        rank(28, CUSTOM_E_LITER_4K_SCOPE, SPLATTERSCOPE_FRST);
        rank(30, ORDER_CHARGER_REPLICA);

        // --- SLOSHER (15) ---
        rank(1, SLOSHER);
        rank(3, TRI_SLOSHER);
        rank(7, SLOSHER_DECO, TRI_SLOSHER_NOUVEAU);
        rank(11, BLOBLOBBER, SLOSHING_MACHINE);
        rank(15, DREAD_WRINGER, BLOBLOBBER_DECO);
        rank(19, SLOSHING_MACHINE_NEO, DREAD_WRINGER_D);
        rank(22, EXPLOSHER, TRI_SLOSHER_ASH);
        rank(26, CUSTOM_EXPLOSHER, DREAD_WRINGER_KAKU);
        rank(30, ORDER_SLOSHER_REPLICA);

        // --- SPLATLING (15) ---
        rank(1, MINI_SPLATLING);
        rank(5, HEAVY_SPLATLING, ZINK_MINI_SPLATLING);
        rank(10, HEAVY_SPLATLING_DECO, HEAVY_EDIT_SPLATLING);
        rank(15, NAUTILUS_47, HEAVY_EDIT_SPLATLING_NOUVEAU);
        rank(20, BALLPOINT_SPLATLING, NAUTILUS_79, MINI_SPLATLING_PYTN);
        rank(24, HYDRA_SPLATLING, BALLPOINT_SPLATLING_NOUVEAU);
        rank(28, CUSTOM_HYDRA_SPLATLING, HYDRA_SPLATLING_ATSU);
        rank(30, ORDER_SPLATLING_REPLICA);

        // --- DUALIES (16) ---
        rank(1, SPLAT_DUALIES);
        rank(4, DAPPLE_DUALIES, ENPERRY_SPLAT_DUALIES);
        rank(8, DUALIE_SQUELCHERS, DAPPLE_DUALIES_NOUVEAU);
        rank(13, GLOOGA_DUALIES, CUSTOM_DUALIE_SQUELCHERS);
        rank(17, DARK_TETRA_DUALIES, GLOOGA_DUALIES_DECO);
        rank(21, LIGHT_TETRA_DUALIES, DOUSER_DUALIES_FF, SPLAT_DUALIES_YOU);
        rank(25, CUSTOM_DOUSER_DUALIES_FF, DAPPLE_DUALIES_OWL);
        rank(28, DUALIE_SQUELCHERS_TEI);
        rank(30, ORDER_DUALIE_REPLICAS);

        // --- BRELLA (11) ---
        rank(1, SPLAT_BRELLA);
        rank(5, UNDERCOVER_BRELLA, SORELLA_BRELLA);
        rank(11, RECYCLED_BRELLA_24_MK1, UNDERCOVER_SORELLA_BRELLA);
        rank(16, TENTA_BRELLA, RECYCLED_BRELLA_24_MK2);
        rank(22, TENTA_SORELLA_BRELLA, UNDERCOVER_BRELLA_RYOU);
        rank(27, TENTA_BRELLA_CREM);
        rank(30, ORDER_BRELLA_REPLICA);

        // --- BLASTER (17) ---
        rank(1, BLASTER);
        rank(4, LUNA_BLASTER, CLASH_BLASTER);
        rank(8, CUSTOM_BLASTER, RAPID_BLASTER);
        rank(12, LUNA_BLASTER_NEO, CLASH_BLASTER_NEO);
        rank(16, RANGE_BLASTER, RAPID_BLASTER_DECO);
        rank(20, S_BLAST92, CUSTOM_RANGE_BLASTER);
        rank(24, RAPID_BLASTER_PRO, S_BLAST91, BLASTER_EN);
        rank(28, RAPID_BLASTER_PRO_DECO, RAPID_BLASTER_PRO_WNTR);
        rank(30, ORDER_BLASTER_REPLICA);

        // --- BRUSH (9) ---
        rank(1, INKBRUSH);
        rank(4, OCTOBRUSH, INKBRUSH_NOUVEAU);
        rank(10, OCTOBRUSH_NOUVEAU, PAINBRUSH);
        rank(18, PAINBRUSH_NOUVEAU);
        rank(25, OCTOBRUSH_SUI, PAINBRUSH_BRNZ);
        rank(30, ORDERBRUSH_REPLICA);

        // --- STRINGER (9) ---
        rank(1, TRI_STRINGER);
        rank(6, REEF_LUX_450, INKLINE_TRI_STRINGER);
        rank(12, REEF_LUX_450_DECO);
        rank(18, WELLSTRING_V);
        rank(24, CUSTOM_WELLSTRING_V, TRI_STRINGER_TOU, REEF_LUX_450_MILK);
        rank(30, ORDER_STRINGER_REPLICA);

        // --- SPLATANA (9) ---
        rank(1, SPLATANA_WIPER);
        rank(5, SPLATANA_WIPER_DECO);
        rank(10, SPLATANA_STAMPER);
        rank(16, SPLATANA_STAMPER_NOUVEAU, MINT_DECAVITATOR);
        rank(22, CHARCOAL_DECAVITATOR, SPLATANA_WIPER_RUST);
        rank(27, SPLATANA_STAMPER_FUU);
        rank(30, ORDER_SPLATANA_REPLICA);

        // --- GRIZZCO (8, high-rank endgame weapons) ---
        rank(35, GRIZZCO_BRELLA, GRIZZCO_DUALIES);
        rank(40, GRIZZCO_BLASTER, GRIZZCO_SLOSHER);
        rank(45, GRIZZCO_ROLLER, GRIZZCO_SPLATANA);
        rank(50, GRIZZCO_CHARGER, GRIZZCO_STRINGER);
    }

    private final String id;
    private final String displayName;
    private final WeaponCategory weaponCategory;
    private final String description;
    private final double damage;
    private final double range;
    private final double paintRadius;
    private final long cooldownMs;
    private final double inkCost;
    private final int pellets;
    private final double spread;
    private final long chargeMs;
    private final int burstShots;
    private final long burstIntervalMs;
    private final WeaponProjectile projectile;
    private final double lineLength;
    private final double lineWidth;
    private final SubWeapon subWeapon;
    private final SpecialType specialWeapon;

    WeaponType(String id, String displayName, WeaponCategory weaponCategory, String description,
               double damage, double range, double paintRadius, long cooldownMs, double inkCost,
               int pellets, double spread, long chargeMs, int burstShots, long burstIntervalMs,
               WeaponProjectile projectile, double lineLength, double lineWidth,
               SubWeapon subWeapon, SpecialType specialWeapon) {
        this.id = id;
        this.displayName = displayName;
        this.weaponCategory = weaponCategory;
        this.description = description;
        this.damage = damage;
        this.range = range;
        this.paintRadius = paintRadius;
        this.cooldownMs = cooldownMs;
        this.inkCost = inkCost;
        this.pellets = pellets;
        this.spread = spread;
        this.chargeMs = chargeMs;
        this.burstShots = burstShots;
        this.burstIntervalMs = burstIntervalMs;
        this.projectile = projectile;
        this.lineLength = lineLength;
        this.lineWidth = lineWidth;
        this.subWeapon = subWeapon;
        this.specialWeapon = specialWeapon;
    }

    public String id() { return id; }
    public String modelId() { return id; }
    public String displayName() { return displayName; }
    public WeaponCategory weaponCategory() { return weaponCategory; }
    public String category() { return weaponCategory.displayName(); }
    public Material material() { return Material.BRUSH; }
    public String description() { return description; }
    public double damage() { return damage; }
    public double range() { return range; }
    public double paintRadius() { return paintRadius; }
    public long cooldownMs() { return cooldownMs; }
    public double inkCost() { return inkCost; }
    public int pellets() { return Math.max(1, pellets); }
    public double spread() { return spread; }
    public long chargeMs() { return chargeMs; }
    public int burstShots() { return burstShots; }
    public long burstIntervalMs() { return burstIntervalMs; }
    public WeaponProjectile projectile() { return projectile; }
    public double lineLength() { return lineLength; }
    public double lineWidth() { return lineWidth; }
    public SubWeapon subWeapon() { return subWeapon; }
    public SpecialType specialWeapon() { return specialWeapon; }
    /** Minimum player rank (Lv.1..50) required to equip this weapon. */
    public int requiredRank() { return REQUIRED_RANK.getOrDefault(this, 1); }

    /**
     * Grizzco (クマサン印) weapons and Hero Shooter Replica (ヒーローシューター レプリカ)
     * cannot be purchased at the Weapon Shop (ブキ屋).
     */
    public boolean isShopPurchasable() {
        return weaponCategory != WeaponCategory.GRIZZCO && this != HERO_SHOT_REPLICA;
    }

    public static int shopPurchasableCount() {
        int count = 0;
        for (WeaponType w : values()) {
            if (w.isShopPurchasable()) count++;
        }
        return count;
    }

    /** Returns only Weapon-Shop purchasable weapons in {@code category} (excludes Grizzco & Hero Shooter). */
    public static List<WeaponType> shopInCategory(WeaponCategory category) {
        List<WeaponType> raw = inCategory(category);
        List<WeaponType> out = new ArrayList<>(raw.size());
        for (WeaponType w : raw) {
            if (w.isShopPurchasable()) {
                out.add(w);
            }
        }
        return Collections.unmodifiableList(out);
    }

    /** Returns every weapon explicitly assigned in REQUIRED_RANK (for verification). */
    public static boolean hasExplicitRequiredRank(WeaponType weapon) {
        return REQUIRED_RANK.containsKey(weapon);
    }

    /** Returns all weapons unlocked when advancing from {@code oldRank} to {@code newRank}. */
    public static List<WeaponType> newlyUnlocked(int oldRank, int newRank) {
        if (newRank <= oldRank) {
            return List.of();
        }
        List<WeaponType> unlocked = new ArrayList<>();
        for (WeaponType w : values()) {
            int req = w.requiredRank();
            if (req > oldRank && req <= newRank) {
                unlocked.add(w);
            }
        }
        unlocked.sort(java.util.Comparator.comparingInt(WeaponType::requiredRank));
        return unlocked;
    }

    public static List<WeaponType> inCategory(WeaponCategory category) {
        if (category == null) {
            List<WeaponType> all = new ArrayList<>(List.of(values()));
            all.sort(java.util.Comparator.comparingInt(WeaponType::requiredRank));
            return Collections.unmodifiableList(all);
        }
        return BY_CATEGORY.getOrDefault(category, List.of());
    }

    public String kitSummary() {
        return "サブ: " + subWeapon.displayName() + " / スペシャル: " + specialWeapon.displayName();
    }

    public boolean isCharged() { return chargeMs > 0; }
    public boolean isBurst() { return burstShots > 0; }
    public boolean isProjectile() { return projectile != WeaponProjectile.NONE; }
    public boolean isLine() { return lineLength > 0; }
    public boolean isBrella() { return weaponCategory == WeaponCategory.BRELLA; }

    public String specialHint() {
        if (isCharged()) return "クリックでチャージ開始 → 完了後に自動発射";
        if (isBurst()) return "クリックで " + burstShots + " 連射";
        if (projectile == WeaponProjectile.BLASTER) return "着弾地点で爆発";
        if (projectile == WeaponProjectile.SLOSHER) return "山なりに投げて広範囲を塗る";
        if (lineLength > 0) return "前方 " + Math.round(lineLength) + " ブロックを塗る";
        if (isBrella()) return pellets + " 発散弾 + 短時間シールド展開";
        if (pellets > 1) return pellets + " 発同時射撃";
        return "インクを発射";
    }

    public NamedTextColor color() {
        return weaponCategory.color();
    }

    public static WeaponType byId(String id) {
        if (id == null) return null;
        return BY_ID.get(id.toLowerCase(Locale.ROOT));
    }
}
