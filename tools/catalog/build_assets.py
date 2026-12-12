#!/usr/bin/env python3
"""Builds the bundled catalog and body map assets.

Sources (downloaded at pinned commits into tools/catalog/.cache, not versioned):
- free-exercise-db by yuhonas, Unlicense: exercise names, instructions, primary/secondary muscles.
- MuscleMap by melihcolpan, MIT: SVG paths of the male body, front and back.

Our own layer on top (this file): muscle ids and roles (prime, synergist, stabilizer, stretched),
stretch directions, Russian names, and our own stretching section.

Usage: python3 tools/catalog/build_assets.py   (from the repo root)
"""
import json
import re
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CACHE = Path(__file__).parent / ".cache"
ASSETS = ROOT / "app/src/main/assets"

FEDB_SHA = "1932bd844ae839ec2d9bcdc95be43f49636ee0d4"
MUSCLEMAP_SHA = "d53ddf4d480b65979f1008b203e6b6eda0e67e54"
FEDB_URL = f"https://raw.githubusercontent.com/yuhonas/free-exercise-db/{FEDB_SHA}/dist/exercises.json"
MM_URL = f"https://raw.githubusercontent.com/melihcolpan/MuscleMap/{MUSCLEMAP_SHA}/Sources/MuscleMap/Data/"
CATALOG_VERSION = 1


def fetch(url: str, name: str) -> str:
    CACHE.mkdir(exist_ok=True)
    path = CACHE / name
    if not path.exists():
        with urllib.request.urlopen(url, timeout=120) as r:
            path.write_bytes(r.read())
    return path.read_text(encoding="utf-8")


# ---------------------------------------------------------------- body map

def build_bodymap():
    sizes = {"male_front": (727, 1280), "male_back": (727, 1280)}
    files = {"male_front": "MaleFrontPaths.swift", "male_back": "MaleBackPaths.swift"}
    out_dir = ASSETS / "bodymap"
    out_dir.mkdir(parents=True, exist_ok=True)
    for key, fname in files.items():
        src = fetch(MM_URL + fname, fname)
        parts = []
        for block in re.split(r"BodyPartPathData\(", src)[1:]:
            slug = re.search(r"slug: \.(\w+)", block).group(1)
            entry = {"slug": slug}
            for side in ("common", "left", "right"):
                m = re.search(side + r": \[(.*?)\]", block, re.S)
                entry[side] = re.findall(r'"([^"]+)"', m.group(1)) if m else []
            parts.append(entry)
        w, h = sizes[key]
        data = {"source": "MuscleMap by Melih Colpan, MIT", "width": w, "height": h, "parts": parts}
        (out_dir / f"{key}.json").write_text(json.dumps(data, separators=(",", ":")))
        print(f"bodymap {key}: {len(parts)} parts")


# ---------------------------------------------------------------- muscles

FEDB_MUSCLE = {
    "abdominals": ["abs"], "abductors": ["abductors"], "adductors": ["adductors"], "biceps": ["biceps"],
    "calves": ["calves"], "chest": ["chest"], "forearms": ["forearms"], "glutes": ["glutes"],
    "hamstrings": ["hamstrings"], "lats": ["lats"], "lower back": ["lower_back"],
    "middle back": ["middle_back"], "neck": ["neck"], "quadriceps": ["quads"], "traps": ["traps"],
    "triceps": ["triceps"],
}


def shoulder_ids(name: str):
    n = name.lower()
    if re.search(r"rear|reverse fl|face pull|bent.over.*(raise|fly)", n):
        return ["rear_delts"]
    if re.search(r"lateral|side raise|upright row", n):
        return ["side_delts"]
    return ["front_delts", "side_delts"]


# Stretched under load in strength work: (name regex, [(muscle, weight)]).
STRETCH_UNDER_LOAD = [
    (r"romanian|stiff.leg|good morning", [("hamstrings", 0.8), ("glutes", 0.4)]),
    (r"nordic", [("hamstrings", 0.7)]),
    (r"\bfly|flye|cable crossover", [("chest", 0.7), ("front_delts", 0.3)]),
    (r"\bdips?\b", [("chest", 0.5), ("front_delts", 0.4)]),
    (r"incline.*curl|curl.*incline", [("biceps", 0.6)]),
    (r"overhead.*(triceps|extension)|french press|skull", [("triceps", 0.6)]),
    (r"pullover", [("lats", 0.7), ("chest", 0.4)]),
    (r"calf raise", [("calves", 0.5)]),
    (r"lunge|split squat", [("hip_flexors", 0.6)]),
    (r"sissy", [("quads", 0.6)]),
    (r"(?<!split )squat", [("glutes", 0.4), ("adductors", 0.3)]),
    (r"(?<!romanian )(?<!stiff-legged )deadlift", [("hamstrings", 0.4)]),
    (r"pull.?up|chin.?up|pulldown|\bhang", [("lats", 0.4)]),
]

STABILIZED = {"barbell", "dumbbell", "kettlebells"}
STRENGTH = {"strength", "powerlifting", "olympic weightlifting", "strongman"}


def markup(ex):
    name = ex["name"]
    roles = {}

    def put(m, role, w):
        old = roles.get((m, role))
        roles[(m, role)] = max(w, old or 0)

    def ids(muscle):
        return shoulder_ids(name) if muscle == "shoulders" else FEDB_MUSCLE[muscle]

    stretching = ex["category"] == "stretching"
    for m in ex["primaryMuscles"]:
        for i in ids(m):
            put(i, "stretched" if stretching else "prime", 1.0)
    for m in ex["secondaryMuscles"]:
        for i in ids(m):
            put(i, "stretched" if stretching else "synergist", 0.6 if stretching else 0.5)
    if not stretching:
        working = {m for (m, r) in roles if r in ("prime", "synergist")}
        for rx, items in STRETCH_UNDER_LOAD:
            if re.search(rx, name, re.I):
                for m, w in items:
                    put(m, "stretched", w)
        if (ex["category"] in STRENGTH and ex.get("mechanic") == "compound"
                and ex.get("equipment") in STABILIZED):
            for m in ("abs", "lower_back"):
                if m not in working:
                    put(m, "stabilizer", 0.3)
    return [{"m": m, "role": r, "w": w} for (m, r), w in sorted(roles.items(), key=lambda kv: (-kv[1], kv[0]))]


# ---------------------------------------------------------------- Russian names

RU = {
    "Barbell Squat": "Присед со штангой", "Barbell Full Squat": "Глубокий присед со штангой",
    "Front Barbell Squat": "Фронтальный присед", "Goblet Squat": "Гоблет-присед",
    "Bodyweight Squat": "Присед с весом тела", "Barbell Deadlift": "Становая тяга",
    "Romanian Deadlift": "Румынская тяга", "Stiff-Legged Barbell Deadlift": "Тяга на прямых ногах",
    "Sumo Deadlift": "Становая тяга сумо", "Barbell Bench Press - Medium Grip": "Жим штанги лёжа",
    "Dumbbell Bench Press": "Жим гантелей лёжа", "Incline Dumbbell Press": "Жим гантелей на наклонной",
    "Barbell Incline Bench Press - Medium Grip": "Жим штанги на наклонной",
    "Dumbbell Flyes": "Разводка гантелей лёжа", "Pushups": "Отжимания", "Dips - Chest Version": "Отжимания на брусьях (грудь)",
    "Dips - Triceps Version": "Отжимания на брусьях (трицепс)", "Pullups": "Подтягивания",
    "Chin-Up": "Подтягивания обратным хватом", "Wide-Grip Lat Pulldown": "Тяга верхнего блока широким хватом",
    "Bent Over Barbell Row": "Тяга штанги в наклоне", "One-Arm Dumbbell Row": "Тяга гантели одной рукой",
    "Seated Cable Rows": "Тяга нижнего блока сидя", "Standing Military Press": "Армейский жим стоя",
    "Seated Dumbbell Press": "Жим гантелей сидя", "Side Lateral Raise": "Махи гантелями в стороны",
    "Front Dumbbell Raise": "Подъём гантелей перед собой", "Face Pull": "Тяга к лицу",
    "Reverse Flyes": "Обратная разводка", "Barbell Curl": "Подъём штанги на бицепс",
    "Dumbbell Bicep Curl": "Сгибания с гантелями", "Hammer Curls": "Молотки",
    "Incline Dumbbell Curl": "Сгибания на наклонной скамье", "Preacher Curl": "Сгибания на скамье Скотта",
    "Triceps Pushdown": "Разгибания на блоке", "EZ-Bar Skullcrusher": "Французский жим EZ-штанги",
    "Close-Grip Barbell Bench Press": "Жим узким хватом", "Standing Dumbbell Triceps Extension": "Разгибание гантели из-за головы",
    "Barbell Lunge": "Выпады со штангой", "Dumbbell Lunges": "Выпады с гантелями",
    "Split Squat with Dumbbells": "Сплит-присед с гантелями", "Leg Press": "Жим ногами",
    "Leg Extensions": "Разгибания ног", "Lying Leg Curls": "Сгибания ног лёжа",
    "Seated Leg Curl": "Сгибания ног сидя", "Standing Calf Raises": "Подъёмы на носки стоя",
    "Seated Calf Raise": "Подъёмы на носки сидя", "Barbell Hip Thrust": "Ягодичный мост со штангой",
    "Butt Lift (Bridge)": "Ягодичный мост", "Good Morning": "Гуд-морнинг", "Hyperextensions (Back Extensions)": "Гиперэкстензия",
    "Plank": "Планка", "Crunches": "Скручивания", "Hanging Leg Raise": "Подъём ног в висе",
    "Russian Twist": "Русские скручивания", "Ab Roller": "Ролик для пресса", "Barbell Shrug": "Шраги со штангой",
    "Dumbbell Shrug": "Шраги с гантелями", "Kettlebell One-Legged Deadlift": "Тяга гири на одной ноге",
    "One-Arm Kettlebell Swings": "Махи гирей одной рукой", "Power Clean": "Взятие на грудь",
    "Clean and Jerk": "Толчок", "Snatch": "Рывок", "Box Jump (Multiple Response)": "Прыжки на тумбу",
    "Rope Jumping": "Скакалка", "Jogging, Treadmill": "Бег на дорожке", "Bicycling, Stationary": "Велотренажёр",
    "Rowing, Stationary": "Гребной тренажёр", "Mountain Climbers": "Скалолаз",
    "Superman": "Супермен", "Side Bridge": "Боковая планка", "Dumbbell Step Ups": "Зашагивания с гантелями",
    "Cable Crossover": "Сведение рук в кроссовере", "Straight-Arm Dumbbell Pullover": "Пуловер с гантелью",
    "Upright Barbell Row": "Тяга штанги к подбородку", "Arnold Dumbbell Press": "Жим Арнольда",
    "Barbell Shoulder Press": "Жим штанги сидя", "Dumbbell Shoulder Press": "Жим гантелей сидя",
}


# ---------------------------------------------------------------- own stretching section

OWN = [
    {
        "id": "mf_standing_quad_stretch", "name": {"en": "Standing quad stretch", "ru": "Растяжка квадрицепса стоя"},
        "category": "stretching", "equipment": "body only", "level": "beginner", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Stand tall, hold a wall for balance if needed.", "Bend one knee and hold the ankle behind you.",
                   "Keep knees together and push the hip forward until the front of the thigh stretches.",
                   "Hold 20-40 s, switch legs."],
            "ru": ["Встаньте прямо, при необходимости держитесь за стену.", "Согните колено и возьмитесь за щиколотку сзади.",
                   "Держите колени рядом и подайте таз вперёд до натяжения передней поверхности бедра.",
                   "Удерживайте 20-40 с, смените ногу."]},
        "muscles": [("quads", "stretched", 1.0), ("hip_flexors", "stretched", 0.7)],
    },
    {
        "id": "mf_standing_forward_fold", "name": {"en": "Standing forward fold", "ru": "Наклон вперёд стоя"},
        "category": "stretching", "equipment": "body only", "level": "beginner", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Stand with feet hip-width apart.", "Hinge at the hips with a long back, knees soft.",
                   "Let the torso hang and reach down until the back of the legs stretches.", "Hold 20-40 s, breathe out to go deeper."],
            "ru": ["Встаньте, стопы на ширине таза.", "Наклонитесь от тазобедренных суставов с ровной спиной, колени мягкие.",
                   "Опустите корпус до натяжения задней поверхности ног.", "Удерживайте 20-40 с, на выдохе углубляйтесь."]},
        "muscles": [("hamstrings", "stretched", 1.0), ("calves", "stretched", 0.6), ("lower_back", "stretched", 0.5)],
    },
    {
        "id": "mf_wall_calf_stretch", "name": {"en": "Wall calf stretch", "ru": "Растяжка икр у стены"},
        "category": "stretching", "equipment": "body only", "level": "beginner", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Face a wall, hands on it at shoulder height.", "Step one foot back, heel down, knee straight.",
                   "Lean into the wall until the calf stretches.", "Bend the back knee slightly to reach the soleus. Hold 20-40 s each side."],
            "ru": ["Встаньте лицом к стене, руки на уровне плеч.", "Отставьте одну ногу назад, пятка на полу, колено прямое.",
                   "Подайтесь к стене до натяжения икры.", "Слегка согните заднее колено, чтобы достать камбаловидную. По 20-40 с на сторону."]},
        "muscles": [("calves", "stretched", 1.0)],
    },
    {
        "id": "mf_wall_chest_stretch", "name": {"en": "Wall chest stretch", "ru": "Растяжка груди у стены"},
        "category": "stretching", "equipment": "body only", "level": "beginner", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Stand side-on to a wall, forearm on it, elbow at shoulder height.",
                   "Turn the body away from the wall until the chest and front shoulder stretch.", "Hold 20-40 s each side."],
            "ru": ["Встаньте боком к стене, предплечье на стене, локоть на уровне плеча.",
                   "Разворачивайте корпус от стены до натяжения груди и передней дельты.", "По 20-40 с на сторону."]},
        "muscles": [("chest", "stretched", 1.0), ("front_delts", "stretched", 0.7), ("biceps", "stretched", 0.4)],
    },
    {
        "id": "mf_hip_opener", "name": {"en": "Standing hip opener", "ru": "Раскрытие таза стоя"},
        "category": "stretching", "equipment": "body only", "level": "beginner", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Stand in a wide stance, toes turned out.", "Shift the weight to one side, bending that knee, the other leg straight.",
                   "Keep the chest up until the inner thigh stretches.", "Hold 20-40 s, switch sides."],
            "ru": ["Встаньте в широкую стойку, носки развёрнуты.", "Перенесите вес на одну ногу, сгибая колено, вторая нога прямая.",
                   "Держите грудь поднятой до натяжения внутренней поверхности бедра.", "Удерживайте 20-40 с, смените сторону."]},
        "muscles": [("adductors", "stretched", 1.0), ("glutes", "stretched", 0.5), ("hip_flexors", "stretched", 0.4)],
    },
    {
        "id": "mf_standing_knee_to_chest", "name": {"en": "Standing knee to chest", "ru": "Колено к груди стоя"},
        "category": "stretching", "equipment": "body only", "level": "beginner", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Stand tall on one leg.", "Pull the other knee to the chest with both hands.",
                   "Keep the standing leg straight and the back long.", "Hold 20-40 s, switch legs."],
            "ru": ["Встаньте прямо на одну ногу.", "Подтяните второе колено к груди двумя руками.",
                   "Опорная нога прямая, спина длинная.", "Удерживайте 20-40 с, смените ногу."]},
        "muscles": [("glutes", "stretched", 1.0), ("lower_back", "stretched", 0.5), ("hamstrings", "stretched", 0.3)],
    },
    # ------------------------------------------------ calisthenics holds (M5c)
    {
        "id": "mf_wall_sit", "name": {"en": "Wall sit", "ru": "Стульчик у стены"},
        "category": "strength", "equipment": "body only", "level": "beginner", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Stand with the back against a wall, feet a step forward.", "Slide down until the thighs are parallel to the floor, knees at 90°.",
                   "Keep the back flat on the wall and the knees above the ankles.", "Hold 30-60 s."],
            "ru": ["Встаньте спиной к стене, стопы на шаг вперёд.", "Опуститесь, пока бёдра не станут параллельны полу, колени под 90°.",
                   "Спина прижата к стене, колени над щиколотками.", "Удерживайте 30-60 с."]},
        "muscles": [("quads", "prime", 1.0), ("glutes", "synergist", 0.5), ("calves", "stabilizer", 0.3)],
    },
    {
        "id": "mf_l_sit", "name": {"en": "L-sit", "ru": "Уголок (L-sit)"},
        "category": "strength", "equipment": "body only", "level": "intermediate", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Sit between parallettes or on the floor, hands next to the hips.", "Lock the elbows, push the floor away and lift the hips.",
                   "Raise straight legs to horizontal, toes pointed.", "Hold 5-20 s. Easier: tuck the knees."],
            "ru": ["Сядьте между параллетсами или на пол, ладони у бёдер.", "Выпрямите локти, оттолкните пол и поднимите таз.",
                   "Поднимите прямые ноги до горизонтали, носки натянуты.", "Удерживайте 5-20 с. Проще: колени к груди."]},
        "muscles": [("abs", "prime", 1.0), ("hip_flexors", "prime", 0.8), ("triceps", "synergist", 0.6),
                    ("quads", "stabilizer", 0.4), ("front_delts", "stabilizer", 0.4), ("hamstrings", "stretched", 0.4)],
    },
    {
        "id": "mf_human_flag", "name": {"en": "Human flag", "ru": "Флажок"},
        "category": "strength", "equipment": "other", "level": "expert", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Grip a vertical pole: top hand overhand, bottom hand below at shoulder width or wider.",
                   "Pull with the top arm, push with the bottom arm, lock both elbows.",
                   "Lift the body sideways to horizontal, legs together.", "Hold 3-10 s. Easier: bent legs or straddle."],
            "ru": ["Возьмитесь за вертикальную опору: верхняя рука хватом сверху, нижняя ниже на ширине плеч или шире.",
                   "Верхней рукой тяните, нижней толкайте, локти прямые.",
                   "Поднимите корпус боком до горизонтали, ноги вместе.", "Удерживайте 3-10 с. Проще: согнутые ноги или ноги врозь."]},
        "muscles": [("lats", "prime", 1.0), ("side_delts", "prime", 0.8), ("abs", "synergist", 0.8),
                    ("triceps", "synergist", 0.5), ("forearms", "stabilizer", 0.5), ("glutes", "stabilizer", 0.3)],
    },
    {
        "id": "mf_bridge", "name": {"en": "Bridge (wheel)", "ru": "Мостик"},
        "category": "strength", "equipment": "body only", "level": "intermediate", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Lie on the back, feet flat near the hips, hands by the ears, fingers to the feet.",
                   "Push through hands and feet, lift the hips and the chest.", "Straighten the arms, push the chest towards the wall behind you.",
                   "Hold 10-30 s, come down slowly."],
            "ru": ["Лягте на спину, стопы у таза, ладони у ушей пальцами к стопам.",
                   "Оттолкнитесь руками и ногами, поднимите таз и грудь.", "Выпрямите руки, тянитесь грудью к стене за спиной.",
                   "Удерживайте 10-30 с, опускайтесь медленно."]},
        "muscles": [("lower_back", "prime", 1.0), ("glutes", "synergist", 0.7), ("triceps", "synergist", 0.5),
                    ("abs", "stretched", 0.8), ("hip_flexors", "stretched", 0.8), ("chest", "stretched", 0.6),
                    ("front_delts", "stretched", 0.6)],
    },
    {
        "id": "mf_handstand", "name": {"en": "Handstand", "ru": "Стойка на руках"},
        "category": "strength", "equipment": "body only", "level": "intermediate", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Hands shoulder-width on the floor, kick up to the wall or free balance.",
                   "Lock the elbows, push the floor away, shoulders to the ears.",
                   "Wrists, shoulders, hips and ankles in one line, ribs in, glutes tight.", "Balance with the fingers. Hold 10-60 s."],
            "ru": ["Ладони на ширине плеч, выход махом к стене или в свободный баланс.",
                   "Локти прямые, отталкивайте пол, плечи к ушам.",
                   "Запястья, плечи, таз и щиколотки на одной линии, рёбра внутрь, ягодицы сжаты.", "Балансируйте пальцами. Удерживайте 10-60 с."]},
        "muscles": [("front_delts", "prime", 1.0), ("side_delts", "synergist", 0.6), ("triceps", "synergist", 0.7),
                    ("traps", "synergist", 0.5), ("abs", "stabilizer", 0.5), ("forearms", "stabilizer", 0.5)],
    },
    {
        "id": "mf_front_lever", "name": {"en": "Front lever", "ru": "Передний вис"},
        "category": "strength", "equipment": "other", "level": "expert", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["Hang from a bar, arms straight.", "Pull the bar down with straight arms, lean back and lift the body.",
                   "Body horizontal and straight, face up.", "Hold 3-10 s. Easier: tuck, advanced tuck, straddle."],
            "ru": ["Повисните на перекладине на прямых руках.", "Давите перекладину вниз прямыми руками, отклонитесь назад и поднимите тело.",
                   "Тело горизонтально и прямо, лицом вверх.", "Удерживайте 3-10 с. Проще: группировка, продвинутая группировка, ноги врозь."]},
        "muscles": [("lats", "prime", 1.0), ("abs", "synergist", 0.8), ("middle_back", "synergist", 0.5),
                    ("rear_delts", "synergist", 0.4), ("forearms", "stabilizer", 0.5), ("glutes", "stabilizer", 0.3)],
    },
    {
        "id": "mf_back_lever", "name": {"en": "Back lever", "ru": "Задний вис"},
        "category": "strength", "equipment": "other", "level": "intermediate", "force": "static", "mechanic": None,
        "instructions": {
            "en": ["From a hang, tuck and rotate backwards through the arms (skin the cat).",
                   "Extend the body behind the arms to horizontal, face down.", "Arms straight, body straight, glutes tight.",
                   "Hold 3-10 s. Easier: tuck or straddle. Go slowly: the biceps and shoulders take a big stretch."],
            "ru": ["Из виса сгруппируйтесь и проверните тело назад между руками (выкрут).",
                   "Выпрямите тело за руками до горизонтали, лицом вниз.", "Руки прямые, тело прямое, ягодицы сжаты.",
                   "Удерживайте 3-10 с. Проще: группировка или ноги врозь. Осваивайте медленно: бицепс и плечи сильно растягиваются."]},
        "muscles": [("lats", "prime", 0.8), ("chest", "synergist", 0.6), ("biceps", "synergist", 0.7),
                    ("lower_back", "synergist", 0.6), ("abs", "stabilizer", 0.5), ("front_delts", "stretched", 0.8)],
    },
]


def slug(text: str) -> str:
    return re.sub(r"[^a-z0-9]+", "_", text.lower()).strip("_")


def build_catalog():
    fedb = json.loads(fetch(FEDB_URL, "exercises.json"))
    names = {e["name"] for e in fedb}
    missing = sorted(set(RU) - names)
    if missing:
        raise SystemExit(f"RU names not in free-exercise-db: {missing}")
    out = []
    for e in fedb:
        name = {"en": e["name"]}
        if e["name"] in RU:
            name["ru"] = RU[e["name"]]
        out.append({
            "id": slug(e["id"]), "name": name, "category": e["category"],
            "equipment": e.get("equipment") or "other", "level": e["level"],
            "force": e.get("force"), "mechanic": e.get("mechanic"),
            "hold": e["category"] == "stretching" or e.get("force") == "static",
            "instructions": {"en": e["instructions"]}, "muscles": markup(e), "source": "free-exercise-db",
        })
    for o in OWN:
        out.append({
            "id": o["id"], "name": o["name"], "category": o["category"], "equipment": o["equipment"],
            "level": o["level"], "force": o["force"], "mechanic": o["mechanic"], "hold": True,
            "instructions": o["instructions"],
            "muscles": [{"m": m, "role": r, "w": w} for m, r, w in o["muscles"]], "source": "myoframe",
        })
    ids = [x["id"] for x in out]
    assert len(ids) == len(set(ids)), "duplicate ids"
    data = {"version": CATALOG_VERSION, "exercises": out}
    (ASSETS / "catalog").mkdir(parents=True, exist_ok=True)
    (ASSETS / "catalog/exercises.json").write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")))
    stretched = sum(1 for x in out if any(m["role"] == "stretched" for m in x["muscles"]))
    print(f"catalog: {len(out)} exercises, {stretched} with stretched muscles, {len(RU)} + {len(OWN)} in Russian")


if __name__ == "__main__":
    build_bodymap()
    build_catalog()
