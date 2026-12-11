"""Конвертер маршрутов Natro Macro (GPL-3) в формат маршрутов BEE NEXUS.

Камера в BEE NEXUS не вращается: повороты камеры Natro (по 45°) переводятся в поворот направлений джойстика.
Выход: Kotlin-объект BuiltInPaths со строками маршрутов.
"""
import re, sys, os

NATRO = sys.argv[1]
OUT = sys.argv[2]

FIELDS = {  # natro name -> BEE NEXUS field id
    "bamboo": "bamboo", "blueflower": "blue_flower", "cactus": "cactus", "clover": "clover",
    "coconut": "coconut", "dandelion": "dandelion", "mountaintop": "mountain_top", "mushroom": "mushroom",
    "pepper": "pepper", "pineapple": "pineapple", "pinetree": "pine_tree", "pumpkin": "pumpkin",
    "rose": "rose", "spider": "spider", "strawberry": "strawberry", "stump": "stump", "sunflower": "sunflower",
}
KEYMAP = {"fwdkey": "F", "backkey": "B", "leftkey": "L", "rightkey": "R"}
VEC = {"F": (0, -1), "B": (0, 1), "L": (-1, 0), "R": (1, 0)}
# по часовой стрелке, шаг 45°
ORDER = ["U", "UR", "R", "DR", "D", "DL", "L", "UL"]
ANG = {(0, -1): 0, (1, -1): 1, (1, 0): 2, (1, 1): 3, (0, 1): 4, (-1, 1): 5, (-1, 0): 6, (-1, -1): 7}


def direction(keys, rot):
    x = sum(VEC[k][0] for k in keys); y = sum(VEC[k][1] for k in keys)
    if x == 0 and y == 0:
        return None
    idx = ANG[(max(-1, min(1, x)), max(-1, min(1, y)))]
    return ORDER[(idx + rot) % 8]


def clean(text):
    text = text.replace("﻿", "").replace("\r", "")
    out = []
    for line in text.split("\n"):
        s = line.strip()
        if not s or s.startswith(";"):
            continue
        s = re.sub(r"\s;.*$", "", s).strip()
        # «} else {» -> отдельные строки
        s = s.replace("} else {", "}\nelse {")
        for part in s.split("\n"):
            part = part.strip()
            if part.endswith("{") and part != "{" and not part.lower().startswith(("if", "else", "switch", "loop")):
                pass
            out.append(part)
    # выделяем «{» в конце управляющих строк
    res = []
    for s in out:
        m = re.match(r"^(.*\S)\s*\{$", s)
        if m and re.match(r"^(if|else|switch|loop)\b", m.group(1), re.I):
            res += [m.group(1), "{"]
        else:
            res.append(s)
    return res


class Interp:
    def __init__(self, env):
        self.env = env
        self.held = set()
        self.ev = []

    def cond(self, c):
        c = c.strip()
        c = re.sub(r"^\((.*)\)$", r"\1", c)
        c = c.replace("||", " or ").replace("&&", " and ")
        c = re.sub(r"(?<![<>=!])=(?!=)", "==", c)
        for k, v in self.env.items():
            c = re.sub(r"\b%s\b" % k, repr(v), c)
        return bool(eval(c))

    def block(self, lines, i):
        """Читает блок с позиции i (строка «{» или одиночная команда). Возвращает (список строк, следующий индекс)."""
        if lines[i] == "{":
            depth, j = 1, i + 1
            body = []
            while depth:
                if lines[j] == "{": depth += 1
                elif lines[j] == "}":
                    depth -= 1
                    if depth == 0: break
                body.append(lines[j]); j += 1
            return body, j + 1
        return [lines[i]], i + 1

    def run(self, lines):
        i = 0
        while i < len(lines):
            s = lines[i]; low = s.lower()
            if low.startswith("if"):
                cond = s[2:].strip()
                body, i = self.block(lines, i + 1)
                else_body = None
                if i < len(lines) and lines[i].lower().startswith("else"):
                    else_body, i = self.block(lines, i + 1)
                if self.cond(cond): self.run(body)
                elif else_body: self.run(else_body)
                continue
            if low.startswith("switch"):
                body, i = self.block(lines, i + 1)
                # берём ветку default
                take, cur = [], None
                for b in body:
                    if re.match(r"^case\b", b, re.I): cur = "case"; continue
                    if re.match(r"^default\s*:", b, re.I): cur = "default"; continue
                    if cur == "default": take.append(b)
                self.run(take)
                continue
            m = re.match(r"^loop\s+(\d+)$", s, re.I)
            if m:
                body, i = self.block(lines, i + 1)
                for _ in range(int(m.group(1))): self.run(body)
                continue
            self.stmt(s)
            i += 1

    def stmt(self, s):
        parts = re.split(r",\s*(?=(?:send|sleep|hypersleep)\b)", s, flags=re.I)
        if len(parts) > 1:
            for p in parts: self.stmt(p.strip())
            return
        low = s.lower()
        if low.startswith("setkeydelay") or low.startswith("keywait"):
            return
        if low.startswith("nm_gotoramp"):
            self.ev.append(("ramp",)); return
        if low.startswith("nm_gotocannon"):
            self.ev.append(("cannon",)); return
        m = re.match(r"^nm_walk\(\s*([\d.]+)\s*,\s*(\w+)\s*(?:,\s*(\w+))?\s*\)", s, re.I)
        if m:
            keys = {KEYMAP[m.group(2).lower()]} | ({KEYMAP[m.group(3).lower()]} if m.group(3) else set())
            self.ev.append(("walk", float(m.group(1)), frozenset(self.held | keys))); return
        m = re.match(r"^walk\(\s*([\d.]+)\s*\)", s, re.I)
        if m:
            self.ev.append(("walk", float(m.group(1)), frozenset(self.held))); return
        m = re.match(r"^(?:hyper)?sleep\s*\(?\s*([\d.]+)\s*\)?", s, re.I)
        if m:
            self.ev.append(("time", float(m.group(1)), frozenset(self.held))); return
        m = re.match(r"^(send|sendinput)\b\s*\(?(.*?)\)?$", s, re.I)
        if m:
            raw = m.group(2).replace('"', " ").replace("'", " ")
            for name, arg in re.findall(r"\{\s*(\w+)\s*(\w*)\s*\}", raw):
                n, a = name.lower(), arg.lower()
                if n in KEYMAP:
                    k = KEYMAP[n]
                    if a == "down": self.held.add(k)
                    elif a == "up": self.held.discard(k)
                elif n in ("space", "sc_space"):
                    if a == "up": continue
                    self.ev.append(("jump", int(a) if a.isdigit() else 1))
                elif n in ("e", "sc_e"):
                    if a == "up": continue
                    self.ev.append(("press",))
                elif n in ("rotleft", "rotright"):
                    cnt = int(a) if a.isdigit() else 1
                    self.ev.append(("rot", cnt if n == "rotright" else -cnt))
                elif n in ("rotup", "rotdown", "zoomout", "zoomin", "sc_lshift"):
                    pass
                else:
                    raise ValueError("unknown key %s in %s" % (name, s))
            return
        raise ValueError("unknown stmt: " + s)


def render(events, rot):
    toks = []
    prefix = []
    for e in events:
        kind = e[0]
        if kind == "rot":
            rot = (rot + e[1]) % 8; continue
        if kind == "jump":
            prefix.append("J%d" % e[1] if e[1] > 1 else "J"); continue
        if kind == "press":
            prefix.append("E"); continue
        if kind in ("ramp", "cannon"):
            toks.append(("+".join(prefix + [kind.upper()]), None, None, None)); prefix = []; continue
        d = direction(e[2], rot)
        unit = "@" if kind == "walk" else ":"
        val = e[1] if kind == "walk" else e[1] / 1000.0
        code = d or "W"
        if code == "W" and unit == "@":
            raise ValueError("walk without keys")
        if not prefix and toks and toks[-1][1] == code and toks[-1][2] == unit and toks[-1][0] == "":
            toks[-1] = ("", code, unit, toks[-1][3] + val)
        else:
            toks.append(("+".join(prefix), code, unit, val)); prefix = []
    if prefix:
        toks.append(("+".join(prefix), "W", ":", 0.3))
    out = []
    for pre, code, unit, val in toks:
        if code is None:
            out.append(pre); continue
        v = ("%.3f" % val).rstrip("0").rstrip(".")
        out.append((pre + "+" if pre else "") + code + unit + v)
    return ", ".join(out), rot


def convert(name, env):
    path = os.path.join(NATRO, "paths", name + ".ahk")
    it = Interp(env)
    it.run(clean(open(path, encoding="utf-8").read()))
    return it.ev


result = {}
for natro, fid in FIELDS.items():
    entry = {}
    for method in ("Cannon", "Walk"):
        ev = convert("gtf-" + natro, {"MoveMethod": method, "HiveBees": 35, "HiveSlot": 1})
        s, rot = render(ev, 0)
        entry["go_" + method.lower()] = (s, rot)
    rot_end = entry["go_walk"][1]
    assert entry["go_cannon"][1] == rot_end, (natro, entry["go_cannon"][1], rot_end)
    for label, bees, method in (("back_big", 35, "Cannon"), ("back_mid", 20, "Cannon"), ("back_small", 10, "Cannon"), ("back_walk", 35, "Walk")):
        ev = convert("wf-" + natro, {"MoveMethod": method, "HiveBees": bees, "HiveSlot": 1})
        s, rot = render(ev, rot_end)
        entry[label] = (s + ", HIVE", rot)
        if rot != 0:
            print("WARN rotation after return", natro, label, rot, file=sys.stderr)
    if fid == "pine_tree":
        # Вариант Natro с синей пушкой и Shift Lock слишком зависит от поворота персонажа — идём пешком.
        entry["back_big"] = entry["back_walk"]
    result[fid] = entry

def kstr(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'

with open(OUT, "w", encoding="utf-8") as f:
    f.write("""package com.beenexus.features.macro.domain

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
""")
    for fid, e in result.items():
        f.write("        %s to FieldPaths(\n" % kstr(fid))
        f.write(",\n".join("            %s" % kstr(e[k][0]) for k in ("go_cannon", "go_walk", "back_big", "back_mid", "back_small", "back_walk")))
        f.write("\n        ),\n")
    f.write("""    )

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
""")
for fid, e in result.items():
    print(fid, "|", e["go_cannon"][0][:110])
