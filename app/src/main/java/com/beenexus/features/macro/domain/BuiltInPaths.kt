package com.beenexus.features.macro.domain

/**
 * Встроенные маршруты «улей → поле» и «поле → улей» для всех 17 полей.
 *
 * Сгенерировано скриптом tools/natro2routes.py из путей Natro Macro
 * (https://github.com/NatroTeam/NatroMacro, лицензия GNU GPL v3; авторы путей — zaappiix, noobyguy, dully176 и др.).
 * Повороты камеры Natro переведены в повороты джойстика: камера в игре не вращается,
 * она должна смотреть на улей (как после появления у улья).
 *
 * Формат шага: «R@9.2» — идти вправо 9.2 плитки (время считается по скорости персонажа),
 * «U:0.68» — держать вверх 0.68 с (полёт после пушки — время не зависит от скорости),
 * «J2+» — двойной прыжок (парашют), «E+» — кнопка действия, RAMP — от улья к рампе,
 * CANNON — подойти к красной пушке, HIVE — идти влево вдоль ульев до надписи Make Honey.
 * НЕ РЕДАКТИРОВАТЬ ВРУЧНУЮ.
 */
object BuiltInPaths {
    class FieldPaths(val goCannon: String, val goWalk: String, val backBig: String, val backMid: String, val backSmall: String, val backWalk: String)

    val fields: Map<String, FieldPaths> = mapOf(
        "bamboo" to FieldPaths(
            "RAMP, CANNON, E+W:0.1, L:1.25, J2+L:1, W:1.2, J+W:2",
            "RAMP, DL@67.5, D@23.5, DL@31.5, L@10",
            "D@15, L@25, U@7, R@5, U@15, L@3, U@17, D@8, U@8, L@45, U@10, R@4, D@3, W:0.2, E+W:0.05, W:1.5, R@5, L@2, DL@5, L@22, R@3, D@8, L@10, R@10, U@5, D@4, HIVE",
            "D@15, L@25, U@7, R@5, U@15, L@3, U@17, D@8, U@8, L@45, U@10, R@4, D@3, W:0.2, E+W:0.05, W:1.5, R@5, L@2, DL@5, L@22, R@3, D@8, L@10, R@10, U@5, D@4, HIVE",
            "D@15, L@25, U@7, R@5, U@15, L@3, U@17, D@8, U@8, L@45, U@10, R@4, D@3, W:0.2, E+W:0.05, W:1.5, R@5, L@2, DL@5, L@22, R@3, D@8, L@10, R@10, U@5, D@4, HIVE",
            "D@15, L@25, U@7, R@5, U@15, L@3, U@17, D@8, U@8, L@45, U@10, R@4, D@3, W:0.2, E+W:0.05, W:1.5, R@5, L@2, DL@5, L@22, R@3, D@8, L@10, R@10, U@5, D@4, HIVE"
        ),
        "blue_flower" to FieldPaths(
            "RAMP, CANNON, E+W:0.1, L:0.675, J2+L:2, W:1.25, J+W:1",
            "RAMP, DL@86.875, L@28",
            "U@18, D@8, L@65, U@10, R@4, D@3, W:0.2, E+W:0.05, W:1.5, R@5, L@2, DL@5, L@22, R@3, D@8, L@10, R@10, U@5, D@4, HIVE",
            "U@18, D@8, L@65, U@10, R@4, D@3, W:0.2, E+W:0.05, W:1.5, R@5, L@2, DL@5, L@22, R@3, D@8, L@10, R@10, U@5, D@4, HIVE",
            "U@18, D@8, L@65, U@10, R@4, D@3, W:0.2, E+W:0.05, W:1.5, R@5, L@2, DL@5, L@22, R@3, D@8, L@10, R@10, U@5, D@4, HIVE",
            "U@18, D@8, L@65, U@10, R@4, D@3, W:0.2, E+W:0.05, W:1.5, R@5, L@2, DL@5, L@22, R@3, D@8, L@10, R@10, U@5, D@4, HIVE"
        ),
        "cactus" to FieldPaths(
            "RAMP, CANNON, E+DR:0.1, DR:0.967, J2+W:2.6, J+W:1.5",
            "RAMP, DL@67.5, D@31, R@7.8, U@10, L@5, D@1.5, R@60, D@49.5, L@13.5",
            "D@8, DL@10, D@14.5, L@28, U@36, R@3, U@4, L@4, U@27, UL@2.75, U@90, D@1.5, R@35, D@2.7, HIVE",
            "D@8, DL@10, D@14.5, L@28, U@36, R@3, U@4, L@4, U@27, UL@2.75, U@90, D@1.5, R@35, D@2.7, HIVE",
            "D@8, DL@10, D@14.5, L@28, U@36, R@3, U@4, L@4, U@27, UL@2.75, U@90, D@1.5, R@35, D@2.7, HIVE",
            "D@8, DL@10, D@14.5, L@28, U@36, R@3, U@4, L@4, U@27, UL@2.75, U@90, D@1.5, R@35, D@2.7, HIVE"
        ),
        "clover" to FieldPaths(
            "RAMP, CANNON, E+UL:0.1, UL:1.1, J2+W:3.767, J+W:1.5",
            "RAMP, DL@44.75, L@52.5, DR@2.8, D@7.7, L@20.5, U@5.5",
            "U@18, R@36, D@4.5, R@50.5, U@36, D@1.5, R@35, D@2.7, HIVE",
            "U@18, R@36, D@4.5, R@50.5, U@36, D@1.5, R@35, D@2.7, HIVE",
            "U@18, R@36, D@4.5, R@50.5, U@36, D@1.5, R@35, D@2.7, HIVE",
            "U@18, R@36, D@4.5, R@50.5, U@36, D@1.5, R@35, D@2.7, HIVE"
        ),
        "coconut" to FieldPaths(
            "RAMP, J+R:0.1, R@2, UR@1.8, R@30, J+W:0.3, R@4, U@5, R@3, J+W:0.3, U@6, UL@2, U@8, UR@11, J+U:0.2, U:1.1, J+U:0.2, U@18, L@13.5",
            "RAMP, J+R:0.1, R@2, UR@1.8, R@30, J+W:0.3, R@4, U@5, R@3, J+W:0.3, U@6, UL@2, U@8, UR@11, J+U:0.2, U:1.1, J+U:0.2, U@18, L@13.5",
            "R@20.25, D@22.5, J+D:0.05, D@31.5, L@33.75, U@13.5, D@1.5, R@10, D@2.7, HIVE",
            "R@20.25, D@22.5, J+D:0.05, D@31.5, L@33.75, U@13.5, D@1.5, R@10, D@2.7, HIVE",
            "R@20.25, D@22.5, J+D:0.05, D@31.5, L@33.75, U@13.5, D@1.5, R@10, D@2.7, HIVE",
            "R@20.25, D@22.5, J+D:0.05, D@31.5, L@33.75, U@13.5, D@1.5, R@10, D@2.7, HIVE"
        ),
        "dandelion" to FieldPaths(
            "RAMP, DL@39, L@14",
            "RAMP, DL@39, L@14",
            "U@13.5, R@42, U@28, D@1.5, R@35, D@2.7, HIVE",
            "U@13.5, R@42, U@28, D@1.5, R@35, D@2.7, HIVE",
            "U@13.5, R@42, U@28, D@1.5, R@35, D@2.7, HIVE",
            "U@13.5, R@42, U@28, D@1.5, R@35, D@2.7, HIVE"
        ),
        "mountain_top" to FieldPaths(
            "RAMP, CANNON, E+W:0.1, W:2.8, U@6, R@1",
            "RAMP, DL@67.5, D@31, R@7.8, U@10, L@5, D@1.5, R@60, L@3.75, D@85, L@45, U@50, L@60, DR@15.75, D@13.5",
            "D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, UR@36, U@100, R@32, U@37, D@1.5, R@35, D@2.7, HIVE",
            "D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, UR@36, U@100, R@32, U@37, D@1.5, R@35, D@2.7, HIVE",
            "D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, UR@36, U@100, R@32, U@37, D@1.5, R@35, D@2.7, HIVE",
            "D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, D@3, L@1, UR@36, U@100, R@32, U@37, D@1.5, R@35, D@2.7, HIVE"
        ),
        "mushroom" to FieldPaths(
            "RAMP, DL@36, D@31.5",
            "RAMP, DL@36, D@31.5",
            "D@13.5, R@27, L@11.5, U@72, D@1.5, R@35, D@2.7, HIVE",
            "D@13.5, R@27, L@11.5, U@72, D@1.5, R@35, D@2.7, HIVE",
            "D@13.5, R@27, L@11.5, U@72, D@1.5, R@35, D@2.7, HIVE",
            "D@13.5, R@27, L@11.5, U@72, D@1.5, R@35, D@2.7, HIVE"
        ),
        "pepper" to FieldPaths(
            "RAMP, J+R:0.1, R@2, UR@1.8, R@30, J+W:0.3, R@4, U@5, R@3, J+W:0.3, U@6, UL@2, U@8, UR@11, J+U:0.2, U:1.1, J+U:0.2, U@18, J+U:0.2, U@20, UR@9, J+UR:0.3, UR@1, R@33, J+R:0.3, R@13, D@1.5",
            "RAMP, J+R:0.1, R@2, UR@1.8, R@30, J+W:0.3, R@4, U@5, R@3, J+W:0.3, U@6, UL@2, U@8, UR@11, J+U:0.2, U:1.1, J+U:0.2, U@18, J+U:0.2, U@20, UR@9, J+UR:0.3, UR@1, R@33, J+R:0.3, R@13, D@1.5",
            "D@42, L@45, D@50, L@49, U@13.5, D@1.5, R@10, D@2.7, HIVE",
            "D@42, L@45, D@50, L@49, U@13.5, D@1.5, R@10, D@2.7, HIVE",
            "D@42, L@45, D@50, L@49, U@13.5, D@1.5, R@10, D@2.7, HIVE",
            "D@42, L@45, D@50, L@49, U@13.5, D@1.5, R@10, D@2.7, HIVE"
        ),
        "pineapple" to FieldPaths(
            "RAMP, CANNON, E+W:0.1, L:1.85, J2+L:2.75, D:1.15, J+W:2",
            "RAMP, DL@67.5, D@30, DL@20, L@43.5, U@18, L@6, D@65.5, L@1.5",
            "D@18, L@31.5, R@4, U@10, L@4, U@60, D@5.5, R@10, J+W:0.05, R@4, W:1.1, E+W:0.1, W:3, U@34, D@1.5, R@35, D@2.7, HIVE",
            "D@18, L@31.5, R@4, U@10, L@4, U@60, D@5.5, R@10, J+W:0.05, R@4, W:1.1, E+W:0.1, W:3, U@34, D@1.5, R@35, D@2.7, HIVE",
            "D@18, L@31.5, R@4, U@10, L@4, U@60, D@5.5, R@10, U@12, R@8, J+R:0.2, R@30, L@3, U@30, D@4.5, R@40.5, U@40.5, R@34.5, U@27, D@1.5, R@35, D@2.7, HIVE",
            "D@18, L@31.5, R@4, U@10, L@4, U@60, D@5.5, R@10, J+W:0.05, R@4, W:1.1, E+W:0.1, W:3, U@34, D@1.5, R@35, D@2.7, HIVE"
        ),
        "pine_tree" to FieldPaths(
            "RAMP, CANNON, E+W:0.1, DR:0.925, J2+DR:4.5, R:0.5, J+W:2",
            "RAMP, DL@67.5, D@31, R@7.8, U@10, L@5, D@1.5, R@60, L@3.75, D@38, DR@33",
            "D@31, L@75, W:0.05, U@20, UL@3, U@18, UR@6, R@10, L@2, U@6, J+U:0.2, U@108, D@1.5, R@35, D@2.7, HIVE",
            "D@31, L@75, W:0.05, U@20, UL@3, U@18, UR@6, R@10, L@2, U@6, J+U:0.2, U@108, D@1.5, R@35, D@2.7, HIVE",
            "D@31, L@75, W:0.05, U@20, UL@3, U@18, UR@6, R@10, L@2, U@6, J+U:0.2, U@108, D@1.5, R@35, D@2.7, HIVE",
            "D@31, L@75, W:0.05, U@20, UL@3, U@18, UR@6, R@10, L@2, U@6, J+U:0.2, U@108, D@1.5, R@35, D@2.7, HIVE"
        ),
        "pumpkin" to FieldPaths(
            "RAMP, CANNON, E+W:0.1, DR:0.95, J2+DR:2.7, D:0.5, W:0.6, J+W:1.5",
            "RAMP, DL@67.5, D@31, R@7.8, U@10, L@5, D@1.5, R@60, L@3.75, D@38, DL@18, D@10",
            "L@9, D@9, DL:2, J+DL:0.2, DL:2, U@36, UR@4.5, UL@4.5, U@27, UL@3, U@85.5, D@1.5, R@35, D@2.7, HIVE",
            "L@9, D@9, DL:2, J+DL:0.2, DL:2, U@36, UR@4.5, UL@4.5, U@27, UL@3, U@85.5, D@1.5, R@35, D@2.7, HIVE",
            "L@9, D@9, DL:2, J+DL:0.2, DL:2, U@36, UR@4.5, UL@4.5, U@27, UL@3, U@85.5, D@1.5, R@35, D@2.7, HIVE",
            "L@9, D@9, DL:2, J+DL:0.2, DL:2, U@36, UR@4.5, UL@4.5, U@27, UL@3, U@85.5, D@1.5, R@35, D@2.7, HIVE"
        ),
        "rose" to FieldPaths(
            "RAMP, CANNON, E+R:0.1, R:0.58, J2+W:3.05, J+W:2",
            "RAMP, DL@67.5, D@31, R@7.8, U@10, L@5, D@1.5, R@60, L@3.75, D@38, R@14, UL@15, D@1, W:0.2, R@16, U@49",
            "R@12, U@20, D@8, L@35, U@41, L@9, U@28, L@8, UL@6, U@6, D@1.5, R@35, D@2.7, HIVE",
            "R@12, U@20, D@8, L@35, U@41, L@9, U@28, L@8, UL@6, U@6, D@1.5, R@35, D@2.7, HIVE",
            "R@12, U@20, D@8, L@35, U@41, L@9, U@28, L@8, UL@6, U@6, D@1.5, R@35, D@2.7, HIVE",
            "R@12, U@20, D@8, L@35, U@41, L@9, U@28, L@8, UL@6, U@6, D@1.5, R@35, D@2.7, HIVE"
        ),
        "spider" to FieldPaths(
            "RAMP, CANNON, E+D:0.1, D:1.075, J2+W:0.3, J+W:2",
            "RAMP, DL@67.5, D@31.5, DR@13",
            "D@22.5, R@27, U@64, UR@5.5, U@36, D@1.5, R@35, D@2.7, HIVE",
            "D@22.5, R@27, U@64, UR@5.5, U@36, D@1.5, R@35, D@2.7, HIVE",
            "D@22.5, R@27, U@64, UR@5.5, U@36, D@1.5, R@35, D@2.7, HIVE",
            "D@22.5, R@27, U@64, UR@5.5, U@36, D@1.5, R@35, D@2.7, HIVE"
        ),
        "strawberry" to FieldPaths(
            "RAMP, CANNON, E+W:0.1, DR:0.7, J2+DR:1.7, J+W:2",
            "RAMP, DL@67.5, D@31, DR@7, R@33.25, DR@6.75",
            "D@12, DL@15, L@18, U@15, L@6, U@95, D@1.5, R@35, D@2.7, HIVE",
            "D@12, DL@15, L@18, U@15, L@6, U@95, D@1.5, R@35, D@2.7, HIVE",
            "D@12, DL@15, L@18, U@15, L@6, U@95, D@1.5, R@35, D@2.7, HIVE",
            "D@12, DL@15, L@18, U@15, L@6, U@95, D@1.5, R@35, D@2.7, HIVE"
        ),
        "stump" to FieldPaths(
            "RAMP, CANNON, E+W:0.1, L:1.85, J2+L:2.75, DL:0.9, L:1.65, J+W:1",
            "RAMP, DL@67.5, D@30, DL@20, L@43.5, U@18, L@6, D@43, DL@30, L@24, U@10",
            "U@40.5, R@22.5, D@22.5, R@13, U@40.5, D@5.5, R@10, J+W:0.05, R@4, W:1.1, E+W:0.1, W:3, U@34, D@1.5, R@35, D@2.7, HIVE",
            "U@40.5, R@22.5, D@22.5, R@13, U@40.5, D@5.5, R@10, J+W:0.05, R@4, W:1.1, E+W:0.1, W:3, U@34, D@1.5, R@35, D@2.7, HIVE",
            "U@40.5, R@22.5, D@22.5, R@13, U@40.5, D@5.5, R@10, U@12, R@8, J+R:0.2, R@30, L@3, U@30, D@4.5, R@40.5, U@40.5, R@34.5, U@27, D@1.5, R@35, D@2.7, HIVE",
            "U@40.5, R@22.5, D@22.5, R@13, U@40.5, D@5.5, R@10, J+W:0.05, R@4, W:1.1, E+W:0.1, W:3, U@34, D@1.5, R@35, D@2.7, HIVE"
        ),
        "sunflower" to FieldPaths(
            "RAMP, D@9, DR@6.75, D@29",
            "RAMP, D@9, DR@6.75, D@29",
            "R@13.5, U@45, D@2.25, UL@25, U@13.5, D@1.5, R@10, D@2.7, HIVE",
            "R@13.5, U@45, D@2.25, UL@25, U@13.5, D@1.5, R@10, D@2.7, HIVE",
            "R@13.5, U@45, D@2.25, UL@25, U@13.5, D@1.5, R@10, D@2.7, HIVE",
            "R@13.5, U@45, D@2.25, UL@25, U@13.5, D@1.5, R@10, D@2.7, HIVE"
        ),
    )

    /** Путь на поле: с пушкой (быстрее) или пешком. */
    fun go(fieldId: String, cannon: Boolean): String? = fields[fieldId]?.let { if (cannon) it.goCannon else it.goWalk }

    /** Путь к улью; варианты Natro зависят от числа пчёл (с 12/25 пчёл открываются пушки по дороге). */
    fun back(fieldId: String, cannon: Boolean, bees: Int): String? = fields[fieldId]?.let {
        when {
            !cannon -> it.backWalk
            bees >= 25 -> it.backBig
            bees >= 12 -> it.backMid
            else -> it.backSmall
        }
    }
}
