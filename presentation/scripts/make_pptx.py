from pathlib import Path

from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import MSO_ANCHOR, PP_ALIGN
from pptx.util import Inches, Pt

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "assets"
OUT = ROOT / "GeoWake_Belov_Sergey.pptx"

# ---- палитра приложения ----
BG = RGBColor(0x0E, 0x10, 0x13)
CARD = RGBColor(0x17, 0x1A, 0x1F)
CARD_HIGH = RGBColor(0x1F, 0x24, 0x2A)
LINE = RGBColor(0x2A, 0x2F, 0x36)
TEXT = RGBColor(0xF2, 0xF4, 0xF3)
BODY = RGBColor(0xDF, 0xE4, 0xE2)
MUTED = RGBColor(0x8A, 0x90, 0x99)
ACCENT = RGBColor(0xB4, 0xF5, 0x31)
BLACK = RGBColor(0x0E, 0x10, 0x13)
RED = RGBColor(0xFF, 0x6B, 0x6B)

FONT = "Segoe UI"
FONT_BOLD = "Segoe UI Semibold"

prs = Presentation()
prs.slide_width = Inches(13.333)
prs.slide_height = Inches(7.5)
BLANK = prs.slide_layouts[6]


def slide():
    s = prs.slides.add_slide(BLANK)
    fill = s.background.fill
    fill.solid()
    fill.fore_color.rgb = BG
    return s


def style_run(run, size, color, bold=False, font=None):
    run.font.name = font or (FONT_BOLD if bold else FONT)
    run.font.size = Pt(size)
    run.font.bold = bold
    run.font.color.rgb = color


def textbox(
    s,
    x,
    y,
    w,
    h,
    text=None,
    size=16,
    color=BODY,
    bold=False,
    align=PP_ALIGN.LEFT,
    anchor=MSO_ANCHOR.TOP,
    line_spacing=1.0,
    margins=(0, 0, 0, 0),
    shrink=False,
):
    box = s.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = box.text_frame
    tf.word_wrap = True
    tf.margin_left = Inches(margins[0])
    tf.margin_right = Inches(margins[1])
    tf.margin_top = Inches(margins[2])
    tf.margin_bottom = Inches(margins[3])
    tf.vertical_anchor = anchor
    if shrink:
        from pptx.enum.text import MSO_AUTO_SIZE

        tf.auto_size = MSO_AUTO_SIZE.TEXT_TO_FIT_SHAPE
    p = tf.paragraphs[0]
    p.alignment = align
    p.line_spacing = line_spacing
    if text is not None:
        r = p.add_run()
        r.text = text
        style_run(r, size, color, bold)
    return box


def card(s, x, y, w, h, fill=CARD, line=LINE, radius=0.07):
    sh = s.shapes.add_shape(
        MSO_SHAPE.ROUNDED_RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(h)
    )
    sh.adjustments[0] = radius
    sh.fill.solid()
    sh.fill.fore_color.rgb = fill
    sh.line.color.rgb = line
    sh.line.width = Pt(0.75)
    sh.shadow.inherit = False
    return sh


def rect(s, x, y, w, h, color):
    sh = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(h))
    sh.fill.solid()
    sh.fill.fore_color.rgb = color
    sh.line.fill.background()
    sh.shadow.inherit = False
    return sh


def outline_circle(s, x, y, d, color, width=0.75):
    sh = s.shapes.add_shape(MSO_SHAPE.OVAL, Inches(x), Inches(y), Inches(d), Inches(d))
    sh.fill.background()
    sh.line.color.rgb = color
    sh.line.width = Pt(width)
    sh.shadow.inherit = False
    return sh


def header(s, kicker, title, number):
    textbox(s, 0.75, 0.38, 9.0, 0.25, kicker.upper(), 10.5, ACCENT, True)
    textbox(s, 0.75, 0.63, 10.8, 0.62, title, 30, TEXT, True)
    rect(s, 0.77, 1.3, 0.58, 0.045, ACCENT)
    footer(s, number)


def footer(s, number):
    rect(s, 0.75, 7.08, 11.83, 0.008, LINE)
    textbox(s, 0.75, 7.14, 5.0, 0.22, "GeoWake · Белов Сергей", 8.5, MUTED)
    textbox(s, 11.6, 7.14, 0.98, 0.22, f"{number:02d}", 8.5, MUTED, align=PP_ALIGN.RIGHT)


def bullets(s, x, y, w, items, size=15.5, gap=0.6, dot_color=ACCENT):
    for i, item in enumerate(items):
        yy = y + i * gap
        dot = s.shapes.add_shape(
            MSO_SHAPE.OVAL, Inches(x), Inches(yy + 0.1), Inches(0.095), Inches(0.095)
        )
        dot.fill.solid()
        dot.fill.fore_color.rgb = dot_color
        dot.line.fill.background()
        dot.shadow.inherit = False

        box = textbox(s, x + 0.3, yy - 0.03, w - 0.3, gap, None, size=size, color=BODY)
        p = box.text_frame.paragraphs[0]
        if isinstance(item, tuple):
            lead, rest = item
            r = p.add_run()
            r.text = lead
            style_run(r, size, TEXT, True)
            r = p.add_run()
            r.text = rest
            style_run(r, size, BODY, False)
        else:
            r = p.add_run()
            r.text = item
            style_run(r, size, BODY, False)


def phone(s, name, x, y, h, label=None):
    if label:
        textbox(s, x, y - 0.28, 2.8, 0.22, label.upper(), 9.5, ACCENT, True)
    s.shapes.add_picture(str(ASSETS / name), Inches(x), Inches(y), height=Inches(h))


def notes(s, text):
    s.notes_slide.notes_text_frame.text = text


# ---------------------------------------------------------------- 1. титул
s = slide()
outline_circle(s, 8.05, 0.55, 5.4, RGBColor(0x1A, 0x1F, 0x24))
outline_circle(s, 8.7, 1.2, 4.1, RGBColor(0x22, 0x28, 0x2E))
outline_circle(s, 9.35, 1.85, 2.8, RGBColor(0x2A, 0x30, 0x36))
s.shapes.add_picture(str(ASSETS / "icon.png"), Inches(8.42), Inches(1.1), width=Inches(4.5))

textbox(s, 0.85, 0.85, 7.2, 0.3, "ANDROID-ПРИЛОЖЕНИЕ · ЗАЩИТА ПРОЕКТА", 11, ACCENT, True)
tb = s.shapes.add_textbox(Inches(0.82), Inches(1.45), Inches(7.5), Inches(1.35))
p = tb.text_frame.paragraphs[0]
r = p.add_run()
r.text = "Geo"
style_run(r, 82, TEXT, True)
r = p.add_run()
r.text = "Wake"
style_run(r, 82, ACCENT, True)

textbox(
    s,
    0.85,
    2.95,
    7.4,
    0.55,
    "Будильник, который знает, где вы",
    25,
    TEXT,
    True,
)
textbox(
    s,
    0.85,
    3.62,
    7.2,
    0.9,
    "Срабатывает по геозоне или точному времени — и предупреждает заранее, пока вы ещё в пути.",
    14.5,
    MUTED,
    line_spacing=1.25,
)

rect(s, 0.87, 5.25, 0.65, 0.04, ACCENT)
textbox(s, 0.85, 5.45, 6.5, 0.4, "Белов Сергей", 20, TEXT, True)
textbox(s, 0.85, 5.92, 6.5, 0.3, "защита проекта · 2026", 12.5, MUTED)
textbox(s, 0.85, 6.55, 7.0, 0.3, "Kotlin · Room · MapKit · Material 3", 11, MUTED)
notes(
    s,
    "Здравствуйте! Меня зовут Сергей Белов. GeoWake — Android-будильник, который срабатывает не только по времени, но и по геозоне: при входе в нужное место или выходе из него.",
)

# ---------------------------------------------------------------- 2. цель
s = slide()
header(s, "Цель и задачи", "Зачем этот проект", 2)

card(s, 0.75, 1.55, 11.83, 1.35, CARD_HIGH)
rect(s, 0.98, 1.75, 0.055, 0.95, ACCENT)
textbox(s, 1.2, 1.68, 3.0, 0.22, "ГЛОБАЛЬНАЯ ЦЕЛЬ", 9.5, ACCENT, True)
textbox(
    s,
    1.2,
    1.95,
    10.9,
    0.85,
    "Сделать будильник, который срабатывает по месту и по времени — и не заставляет пользователя думать о настройках.",
    16.5,
    TEXT,
    True,
    line_spacing=1.12,
)

tasks = [
    ("01", "Изучить", "Геозоны Android, MapKit, фоновые сервисы и ограничения батареи."),
    ("02", "Спроектировать", "Модель будильника, режимы «расстояние/время», сценарии редактора."),
    ("03", "Разработать", "Kotlin, Room, foreground service, уведомления и экран звонка."),
    ("04", "Проверить", "Вход и выход из зоны, ETA, повторные срабатывания, перезагрузку."),
]
for i, (num, title, desc) in enumerate(tasks):
    x = 0.75 + (i % 2) * 6.08
    y = 3.15 + (i // 2) * 1.78
    card(s, x, y, 5.75, 1.55)
    textbox(s, x + 0.22, y + 0.2, 0.62, 0.4, num, 19, ACCENT, True)
    textbox(s, x + 0.82, y + 0.18, 4.6, 0.3, title, 16.5, TEXT, True)
    textbox(s, x + 0.82, y + 0.57, 4.65, 0.82, desc, 12.5, MUTED, line_spacing=1.18, shrink=True)

notes(
    s,
    "Цель — не «ещё один будильник», а сценарий «разбуди меня, когда я буду рядом». Для этого нужно было изучить геозоны и фон, спроектировать модель и режимы, разработать приложение и проверить сценарии на эмуляторе и телефоне.",
)

# ---------------------------------------------------------------- 3. стек
s = slide()
header(s, "Инструменты", "На чём сделано и почему", 3)

tools = [
    ("01 · ЯЗЫК", "Kotlin + Coroutines", "Нативный код и асинхронные геозоны без лишних слоёв."),
    ("02 · СРЕДА", "Android Studio + AGP 9.4", "Сборка, эмулятор, профилировщик и быстрый цикл правок."),
    ("03 · ДАННЫЕ", "Room + Lifecycle", "Локальная база, предсказуемое состояние UI, миграции."),
    ("04 · КАРТА", "MapKit 4.x", "Карта, поиск адресов и наглядная зона на экране."),
    ("05 · ГЕОЛОКАЦИЯ", "FusedLocationProvider", "GPS, Wi-Fi и пассивные точки — точность без лишнего расхода."),
    ("06 · UI", "Material 3", "Тёмная тема, готовые компоненты и единый визуальный язык."),
]
for i, (label, title, desc) in enumerate(tools):
    x = 0.75 + (i % 3) * 3.98
    y = 1.65 + (i // 3) * 2.13
    card(s, x, y, 3.75, 1.95)
    textbox(s, x + 0.22, y + 0.18, 3.3, 0.22, label, 9, ACCENT, True)
    textbox(s, x + 0.22, y + 0.44, 3.3, 0.55, title, 15.5, TEXT, True, line_spacing=1.05)
    textbox(s, x + 0.22, y + 0.97, 3.3, 0.85, desc, 12, MUTED, line_spacing=1.18, shrink=True)

rect(s, 0.77, 6.18, 0.42, 0.035, ACCENT)
textbox(
    s,
    1.3,
    6.08,
    11.3,
    0.35,
    "Принцип: минимум зависимостей · полный контроль над фоном · бережём батарею",
    12.5,
    BODY,
)
notes(
    s,
    "Стек выбирал под задачу: нативный Kotlin, потому что важна фоновая работа и геозоны; Room — чтобы всё хранилось локально; MapKit — потому что нужна карта и поиск адресов; FusedLocation — чтобы не зависеть от одного GPS.",
)

# ---------------------------------------------------------------- 4. создание
s = slide()
header(s, "Путь пользователя · 1", "Создание будильника", 4)
textbox(s, 0.75, 1.55, 8.2, 0.45, "Сначала — где, потом — когда.", 17, TEXT, True)
bullets(
    s,
    0.75,
    2.18,
    8.3,
    [
        ("Название и текст", " — что именно напомнить."),
        ("Адрес или точка на карте", " — поиск и ручной выбор."),
        ("Радиус зоны", " — 100 м / 500 м / 1 км или точная настройка."),
        ("Окно активности", " — например, только с 07:00 до 10:00."),
        ("Карта сразу показывает зону", " — настройка не «вслепую»."),
    ],
    size=15.5,
    gap=0.62,
)
phone(s, "map_picker.png", 9.84, 0.92, 6.05, "Выбор места на карте")
notes(
    s,
    "Пользователь начинает с места: вводит адрес или выбирает точку на карте. Сразу видит круг зоны и может поправить радиус. Дальше задаёт окно активности, чтобы будильник не сработал ночью.",
)

# ---------------------------------------------------------------- 5. срабатывание
s = slide()
header(s, "Путь пользователя · 2", "Умное срабатывание", 5)
textbox(s, 0.75, 1.55, 8.4, 0.45, "Не «когда-нибудь», а «когда я буду рядом».", 16.5, TEXT, True)
bullets(
    s,
    0.75,
    2.18,
    8.4,
    [
        ("Два триггера", " — при входе и при выходе."),
        ("По расстоянию", " — порог до границы зоны, например 250 м."),
        ("По времени", " — ETA по текущей скорости GPS, например за 10 минут."),
        ("Нет скорости", " — средняя городская + резервный радиус."),
        ("Окно активности", " отсекает ложные срабатывания."),
    ],
    size=15.5,
    gap=0.62,
)
phone(s, "editor_uni_top.png", 9.84, 0.92, 6.05, "Настройка срабатывания")
notes(
    s,
    "Самая интересная часть — режим «по времени». Приложение считает ETA по скорости GPS. Если скорости ещё нет, берёт среднюю городскую и оставляет резервный радиус: будильник всё равно сработает при входе в зону.",
)

# ---------------------------------------------------------------- 6. список
s = slide()
header(s, "Путь пользователя · 3", "Список и шаблоны", 6)
bullets(
    s,
    0.75,
    1.75,
    6.0,
    [
        ("Один экран", " — все будильники перед глазами."),
        ("Тумблер", " включает и выключает без входа в редактор."),
        ("Активные", " подсвечены лаймом, выключенные приглушены."),
        ("Шаблоны", " — сохранить настройки и применить в один тап."),
        ("Удаление", " — с подтверждением, без случайных потерь."),
    ],
    size=14.5,
    gap=0.8,
)
phone(s, "list.png", 7.05, 1.3, 5.7, "Список")
phone(s, "templates.png", 9.8, 1.3, 5.7, "Шаблоны")
notes(
    s,
    "Список — это рабочий экран: видно, что включено, когда следующее срабатывание и где находится зона. Шаблоны позволяют не собирать «Дом» или «Университет» заново — сохранил и применил.",
)

# ---------------------------------------------------------------- 7. звонок
s = slide()
header(s, "Путь пользователя · 4", "Срабатывание", 7)
textbox(s, 0.75, 1.55, 8.4, 0.7, "Будильник должен догнать пользователя,\nдаже если телефон в кармане.", 16.5, TEXT, True, line_spacing=1.15)
bullets(
    s,
    0.75,
    2.5,
    8.4,
    [
        ("Полноэкранный звонок", " поверх блокировки."),
        ("Звук и вибрация", " — три профиля: мягкий, стандартный, громкий."),
        ("«Отложить»", " на 5 минут — интервал настраивается."),
        ("Если приложение свёрнуто", " — уведомление с ETA или расстоянием."),
        ("Экран не гаснет", ", пока будильник звонит."),
    ],
    size=15.5,
    gap=0.62,
)
phone(s, "ringing.png", 9.84, 0.92, 6.05, "Экран звонка")
notes(
    s,
    "Когда условие выполнено, открывается полноэкранный звонок поверх блокировки. Есть стоп и snooze. Если приложение в фоне, сначала приходит уведомление с ETA или расстоянием.",
)

# ---------------------------------------------------------------- 8. фон
s = slide()
header(s, "Путь пользователя · 5", "Что работает в фоне", 8)

steps = [
    ("Датчики", "GPS · Wi-Fi · пассивные точки"),
    ("GeofenceService", "foreground location"),
    ("ETA / порог", "обновление 5 с · 10 м"),
    ("AlarmNotifier", "уведомление"),
    ("Звонок", "полный экран"),
]
box_w, box_h, gap = 2.05, 1.05, 0.27
x = 0.85
for i, (title, sub) in enumerate(steps):
    card(s, x, 1.72, box_w, box_h, CARD_HIGH)
    textbox(s, x + 0.1, 1.85, box_w - 0.2, 0.3, title, 12.5, TEXT, True, align=PP_ALIGN.CENTER)
    textbox(s, x + 0.1, 2.2, box_w - 0.2, 0.4, sub, 10, MUTED, align=PP_ALIGN.CENTER, line_spacing=1.05)
    if i < len(steps) - 1:
        arrow = s.shapes.add_shape(
            MSO_SHAPE.RIGHT_ARROW,
            Inches(x + box_w + 0.035),
            Inches(2.14),
            Inches(0.2),
            Inches(0.2),
        )
        arrow.fill.solid()
        arrow.fill.fore_color.rgb = ACCENT
        arrow.line.fill.background()
        arrow.shadow.inherit = False
    x += box_w + gap

card(s, 0.85, 3.15, 5.62, 1.0)
textbox(s, 1.05, 3.26, 5.2, 0.3, "Room", 13, TEXT, True)
textbox(s, 1.05, 3.6, 5.2, 0.35, "будильники · шаблоны · журнал срабатываний", 10.5, MUTED)
card(s, 6.78, 3.15, 5.62, 1.0)
textbox(s, 6.98, 3.26, 5.2, 0.3, "AlarmManager + BootReceiver", 13, TEXT, True)
textbox(s, 6.98, 3.6, 5.2, 0.35, "точные будильники · восстановление после перезагрузки", 10.5, MUTED)

bullets(
    s,
    0.75,
    4.62,
    11.9,
    [
        ("Foreground service", " с типом location — Android не усыпляет процесс."),
        ("Геозоны и точные будильники", " — после перезагрузки всё восстанавливается."),
        ("Разрешения", " запрашиваются по мере необходимости, а не залпом."),
        ("Батарея", ": обновления 5 с / 10 м только для активных будильников."),
    ],
    size=14.5,
    gap=0.56,
)
notes(
    s,
    "Под капотом — foreground service с типом location, геозоны, точные alarm'ы и Room. После перезагрузки будильники восстанавливаются. Обновления редкие — 5 секунд и 10 метров — и только когда есть активные будильники.",
)

# ---------------------------------------------------------------- 9. итоги
s = slide()
header(s, "Итоги", "Что получилось", 9)
bullets(
    s,
    0.75,
    1.8,
    8.0,
    [
        ("Приложение собрано", " и проходит основные сценарии."),
        ("Геозоны, время, ETA, шаблоны, звонок и snooze", " — в одной модели."),
        ("Научился", ": фоновая работа Android, геолокация, UX и схема данных."),
        ("Дальше", ": виджет, избранные места, полировка анимаций."),
    ],
    size=15,
    gap=0.72,
)

s.shapes.add_picture(str(ASSETS / "icon.png"), Inches(9.15), Inches(1.25), width=Inches(3.5))
textbox(s, 9.05, 4.95, 3.7, 0.6, "Спасибо", 36, TEXT, True, align=PP_ALIGN.CENTER)
textbox(s, 8.95, 5.6, 3.9, 0.35, "Белов Сергей · 2026", 12, MUTED, align=PP_ALIGN.CENTER)
rect(s, 10.35, 6.15, 1.25, 0.045, ACCENT)
textbox(
    s,
    8.35,
    6.35,
    5.1,
    0.45,
    "Переходим к демонстрации  →",
    18,
    ACCENT,
    True,
    align=PP_ALIGN.CENTER,
)
notes(
    s,
    "Итог: приложение собрано и работает. Главное, чему научился — фоновая работа Android, геолокация и проектирование UX под реальный сценарий. Дальше — виджет и полировка. Переходим к демонстрации.",
)

prs.save(OUT)
print("saved:", OUT, "slides:", len(prs.slides))
