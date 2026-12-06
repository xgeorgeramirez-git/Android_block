# Экраны родителя (по PIN) — взрослый спокойный вид (ТЗ 8.0), телефон 390 wide.
import sys
from kit2 import *
from common import page, ST

COL = {'Игры': '#FF6A4A', 'Соцсети': '#3D86FF', 'Учёба': '#22B573'}
CARD = f'background: #FFFFFF; border: 1px solid {LINE}; border-radius: 16px'
BTN = f'border-radius: 12px; font-family: Inter, sans-serif; font-weight: 700; font-size: 16px'


def root(h, inner, tab=None):
    tabs = ''
    if tab is not None:
        items = [('grid', 'Приложения'), ('list', 'Группы'), ('shield', 'Правила'), ('gear', 'Настройки')]
        t = ''.join(f'<a href="#" style="min-width: 72px; display: flex; flex-direction: column; align-items: center; gap: 3px; color: {BLUE if i == tab else MUTED}; text-decoration: none; font-weight: {600 if i == tab else 500}; font-size: 12px">{ic(n, 24, BLUE if i == tab else MUTED)}{l}</a>' for i, (n, l) in enumerate(items))
        tabs = f'<nav style="margin-top: auto; height: 70px; flex-shrink: 0; background: #FFFFFF; border-top: 1px solid {LINE}; display: flex; align-items: center; justify-content: space-around">{t}</nav>'
    return f'''<div style="width: 390px; height: {h}px; box-sizing: border-box; background: {GROUND}; font-family: 'Inter', system-ui, sans-serif; color: {INK}; display: flex; flex-direction: column; overflow: hidden">
  <div style="padding: 16px 16px 12px; display: flex; flex-direction: column; gap: 12px">{inner}</div>
  {tabs}
</div>'''


def title(t, back=None, right=''):
    b = f'<a href="{back}" aria-label="Назад" style="width: 44px; height: 44px; display: flex; align-items: center; justify-content: center; border-radius: 12px; background: #FFFFFF; border: 1px solid {LINE}; text-decoration: none"><svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="{INK}" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M15 6l-6 6 6 6"></path></svg></a>' if back else ''
    return f'<div style="display: flex; align-items: center; gap: 10px; min-height: 44px">{b}<h1 style="margin: 0; flex-grow: 1; font-weight: 700; font-size: 24px">{t}</h1>{right}</div>'


def dot(c, s=10):
    return f'<span style="display: inline-block; width: {s}px; height: {s}px; border-radius: 50%; background: {c}; flex-shrink: 0"></span>'


def toast(t):
    return f'<div style="align-self: center; background: {INK}; color: #FFFFFF; border-radius: 12px; padding: 12px 16px; font-weight: 600; font-size: 14px">{t}</div>'


def primary(t, href='#'):
    return f'<a href="{href}" style="height: 54px; display: flex; align-items: center; justify-content: center; background: {BLUE}; color: #FFFFFF; text-decoration: none; {BTN}">{t}</a>'


def secondary(t, href='#'):
    return f'<a href="{href}" style="min-height: 50px; display: flex; align-items: center; justify-content: center; text-align: center; padding: 0 12px; background: #FFFFFF; color: {INK}; border: 1px solid {LINE}; text-decoration: none; {BTN}; font-weight: 600; font-size: 15px">{t}</a>'


def stepper(v, label=None):
    btn = lambda s, a: f'<button aria-label="{a}" style="width: 44px; height: 44px; border-radius: 10px; border: 1px solid {LINE}; background: #FFFFFF; color: {INK}; font-size: 22px; font-weight: 500; font-family: Inter, sans-serif">{s}</button>'
    return f'<div style="display: flex; align-items: center; gap: 8px">{btn("−","Меньше")}<span style="min-width: 92px; text-align: center; font-weight: 600; font-size: 16px; {NUM}">{v}</span>{btn("+","Больше")}</div>'


def apps():
    def row(letter, bg, name, status, col, new=False, prot=False):
        badge = f'<span style="font-weight: 600; font-size: 12px; color: #8A5A00; background: #FFE7AD; border-radius: 6px; padding: 2px 6px">новое</span>' if new else ''
        right = f'<span style="font-weight: 500; font-size: 13px; color: {MUTED}">Нельзя запретить</span>' if prot else f'<button style="height: 40px; padding: 0 10px; border-radius: 10px; border: 1px solid {LINE}; background: #FFFFFF; color: {INK}; font-family: Inter, sans-serif; font-weight: 600; font-size: 14px; display: flex; align-items: center; gap: 6px">{dot(col)}{status}<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="{MUTED}" stroke-width="2" aria-hidden="true"><path d="M6 9l6 6 6-6"></path></svg></button>'
        return f'<div style="min-height: 56px; display: flex; align-items: center; gap: 12px; border-top: 1px solid {LINE}"><div style="width: 36px; height: 36px; border-radius: 9px; background: {bg}; color: #FFFFFF; font-weight: 700; display: flex; align-items: center; justify-content: center">{letter}</div><div style="flex-grow: 1; display: flex; align-items: center; gap: 8px; font-weight: 600; font-size: 15px">{name}{badge}</div>{right}</div>'
    opts = ''.join(f'<div style="min-height: 44px; display: flex; align-items: center; gap: 10px; padding: 0 12px; border-radius: 8px; {"background: #E6EDFF; font-weight: 700;" if o == "Игры" else "font-weight: 500;"} font-size: 15px">{dot(c)}{o}</div>' for o, c in [('Свободно', '#B7C0D3'), ('Игры', COL['Игры']), ('Соцсети', COL['Соцсети']), ('Учёба', COL['Учёба']), ('Запрещено', '#C81E1E')])
    menu = f'<div style="margin: -4px 0 6px 48px; {CARD}; box-shadow: 0 8px 20px rgba(26,34,56,0.14); padding: 6px; display: flex; flex-direction: column">{opts}<div style="min-height: 44px; display: flex; align-items: center; padding: 0 12px; color: {BLUE}; font-weight: 600; font-size: 15px; border-top: 1px solid {LINE}">+ Новая группа…</div></div>'
    chips = ''.join(f'<button style="height: 36px; padding: 0 12px; border-radius: 18px; border: 1px solid {LINE if i else BLUE}; background: {BLUE_BG if i == 0 else "#FFFFFF"}; color: {BLUE if i == 0 else INK}; font-family: Inter, sans-serif; font-weight: 600; font-size: 13px; flex-shrink: 0">{c}</button>' for i, c in enumerate(['Все', 'Игры', 'Соцсети', 'Учёба', 'Свободно', 'Запрещено']))
    inner = f'''{title('Приложения')}
  <label style="height: 46px; display: flex; align-items: center; gap: 8px; padding: 0 12px; background: #FFFFFF; border: 1px solid {LINE}; border-radius: 12px; color: {MUTED}; font-size: 15px"><svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="{MUTED}" stroke-width="2" aria-hidden="true"><circle cx="11" cy="11" r="7"></circle><path d="M20 20l-4-4"></path></svg><input placeholder="Поиск" aria-label="Поиск" style="border: none; outline: none; font-size: 15px; font-family: Inter, sans-serif; flex-grow: 1; background: transparent"></label>
  <div style="display: flex; gap: 8px; overflow: hidden">{chips}</div>
  <div style="{CARD}; padding: 0 12px; display: flex; flex-direction: column">
    {row('B', '#E0662E', 'Brawl Stars', 'Игры', COL['Игры'], new=True)}
    {row('M', '#5B8A2E', 'Minecraft', 'Игры', COL['Игры'])}
    {row('R', '#C81E1E', 'Roblox', 'Игры', COL['Игры'])}
    {menu}
    {row('Y', '#E5484D', 'YouTube', 'Соцсети', COL['Соцсети'])}
    {row('У', '#2552D9', 'Учи.ру', 'Учёба', COL['Учёба'])}
    {row('К', '#5B6680', 'Калькулятор', 'Свободно', '#B7C0D3')}
  </div>'''
    return page('PApps.dc.html', 'Родитель: приложения', root(920, inner, 0), link=BLUE, hover='#163A9E', h=920)


def gcard(name, used, given, col_used, pct, days, apps_, bonus=''):
    plus = ''.join(chip(t, 'plus', 40) for t in ['+15', '+30', '+60'])
    return f'''<div style="{CARD}; padding: 14px; display: flex; flex-direction: column; gap: 10px">
    <div style="display: flex; align-items: center; gap: 8px">{dot(COL[name], 12)}<a href="PGroup.dc.html" style="flex-grow: 1; font-weight: 700; font-size: 18px; color: {INK}; text-decoration: none">{name}</a><span style="font-weight: 700; font-size: 15px; color: {col_used}; {NUM}">{used}</span><span style="font-weight: 500; font-size: 13px; color: {MUTED}">из {given}</span></div>
    {bar(pct, 10, col_used, 4)}
    <div style="font-weight: 500; font-size: 13px; color: {MUTED}">{days}<br>{apps_}{bonus}</div>
    <div style="display: flex; align-items: center; gap: 8px"><span style="flex-grow: 1; font-weight: 600; font-size: 13px; color: {MUTED}">Добавить сегодня</span>{plus}</div>
  </div>'''


def groups():
    inner = f'''{title('Группы')}
  {gcard('Игры', 'осталось 20 мин', '1 ч', T_BLUE[0], 33, 'Пн–Пт 1 ч · Сб–Вс 2 ч', 'Minecraft, Roblox, Brawl Stars')}
  {gcard('Соцсети', 'осталось 25 мин', '45 мин', T_BLUE[0], 56, 'Пн–Чт 45 мин · Пт нельзя · Сб–Вс 1 ч 30 мин', 'YouTube, Likee')}
  {gcard('Учёба', 'осталось 1 ч 20 мин', '2 ч', T_GREEN[0], 67, 'Каждый день 2 ч', 'Учи.ру')}
  {secondary('+ Новая группа')}'''
    return page('PGroups.dc.html', 'Родитель: группы', root(844, inner, 1), link=BLUE, hover='#163A9E')


def group():
    days = [('Пн', '1 ч 00 мин'), ('Вт', '1 ч 00 мин'), ('Ср', '1 ч 00 мин'), ('Чт', '1 ч 00 мин'), ('Пт', '1 ч 00 мин'), ('Сб', '2 ч 00 мин'), ('Вс', '2 ч 00 мин')]
    rows = ''.join(f'<div style="min-height: 56px; display: flex; align-items: center; gap: 10px; {"border-top: 1px solid " + LINE if i else ""}"><span style="width: 36px; font-weight: 700; font-size: 15px">{d}</span><span style="flex-grow: 1"></span>{stepper(v)}</div>' for i, (d, v) in enumerate(days))
    appchips = ''.join(f'<span style="height: 34px; display: inline-flex; align-items: center; padding: 0 12px; border-radius: 17px; background: #FFFFFF; border: 1px solid {LINE}; font-weight: 600; font-size: 14px">{a}</span>' for a in ['Minecraft', 'Roblox', 'Brawl Stars'])
    inner = f'''{title('Игры', 'PGroups.dc.html')}
  <label style="display: flex; flex-direction: column; gap: 6px; font-weight: 600; font-size: 14px; color: {MUTED}">Название<input value="Игры" style="height: 48px; border-radius: 10px; border: 1px solid {LINE}; padding: 0 12px; font-size: 16px; font-family: Inter, sans-serif; color: {INK}"></label>
  <div style="font-weight: 700; font-size: 16px; padding-top: 4px">Время на день</div>
  <div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px">{secondary('Одинаково на все дни')}{secondary('Будни / выходные')}</div>
  <div style="{CARD}; padding: 0 12px">{rows}</div>
  <div style="font-weight: 500; font-size: 13px; color: {MUTED}">Шаг — 15 минут. 0 — в этот день группа закрыта.</div>
  <div style="font-weight: 700; font-size: 16px; padding-top: 4px">Приложения в группе</div>
  <div style="display: flex; flex-wrap: wrap; gap: 8px">{appchips}<span style="height: 34px; display: inline-flex; align-items: center; padding: 0 12px; color: {BLUE}; font-weight: 600; font-size: 14px">+ Добавить</span></div>
  {primary('Сохранить')}
  {toast('Изменения действуют сразу')}
  <a href="#" style="align-self: center; color: #C81E1E; font-weight: 600; font-size: 15px; text-decoration: none; padding: 8px">Удалить группу</a>'''
    return page('PGroup.dc.html', 'Родитель: группа «Игры» — лимиты по дням', root(980, inner), link=BLUE, hover='#163A9E', h=980)


def rules():
    def card(icon, t, sub, href, extra='', col=INK):
        return f'<div style="{CARD}; padding: 4px 14px; display: flex; flex-direction: column"><a href="{href}" style="min-height: 64px; display: flex; align-items: center; gap: 12px; color: {col}; text-decoration: none">{icon}<span style="flex-grow: 1; display: flex; flex-direction: column; gap: 2px"><span style="font-weight: 700; font-size: 16px">{t}</span><span style="font-weight: 500; font-size: 13px; color: {MUTED}">{sub}</span></span>{ic("chev", 18, MUTED)}</a>{extra}</div>'
    night_extra = f'<div style="padding: 0 0 12px">{secondary("Сегодня запретные часы не действуют")}</div>'
    sw = f'<span aria-label="Включено" style="width: 46px; height: 28px; border-radius: 14px; background: {BLUE}; position: relative; flex-shrink: 0"><span style="position: absolute; right: 3px; top: 3px; width: 22px; height: 22px; border-radius: 50%; background: #FFFFFF"></span></span>'
    inner = f'''{title('Правила')}
  {card(coin(26), 'Копилка: 45 мин', '5 мин за каждые 10 неистраченных', 'PPiggy.dc.html')}
  {card(ic('moon', 24, '#7B6CFF'), 'Запретные часы', 'Пн–Пт с 21:00 до 07:00 · Сб–Вс нет', 'PNight.dc.html', night_extra)}
  {card(ic('pause', 24, '#E88A00'), 'Перерыв на отдых', 'После 45 мин — отдых 15 мин', 'PBreak.dc.html').replace(ic("chev", 18, MUTED), sw + ic("chev", 18, MUTED))}
  {card(ic('msg', 24, BLUE), 'Сообщение ребёнку', 'Последнее прочитано вчера в 18:05', 'PMessage.dc.html')}
  <div style="font-weight: 500; font-size: 13px; color: {MUTED}; padding: 0 4px">Правила действуют на «Игры» и «Соцсети». «Учёба» не закрывается запретными часами и перерывом и не идёт в копилку.</div>'''
    return page('PRules.dc.html', 'Родитель: правила', root(844, inner, 2), link=BLUE, hover='#163A9E')


def night():
    def ch(t):
        return f'<span style="height: 36px; display: inline-flex; align-items: center; gap: 6px; padding: 0 6px 0 12px; border-radius: 18px; background: #EEEBFF; color: #3D2FB0; font-weight: 600; font-size: 14px; {NUM}">{t}<button aria-label="Убрать" style="width: 28px; height: 28px; border: none; background: transparent; color: #3D2FB0; font-size: 16px">×</button></span>'
    add = f'<button style="height: 36px; padding: 0 12px; border-radius: 18px; border: 1px dashed {LINE}; background: #FFFFFF; color: {BLUE}; font-family: Inter, sans-serif; font-weight: 600; font-size: 14px">+ Время</button>'
    days = [('Пн', ['21:00–07:00']), ('Вт', ['21:00–07:00']), ('Ср', ['21:00–07:00']), ('Чт', ['21:00–07:00']), ('Пт', ['21:00–07:00']), ('Сб', []), ('Вс', [])]
    rows = ''.join(f'<div style="min-height: 56px; display: flex; align-items: center; gap: 10px; {"border-top: 1px solid " + LINE if i else ""}"><span style="width: 36px; font-weight: 700; font-size: 15px">{d}</span><div style="flex-grow: 1; display: flex; flex-wrap: wrap; gap: 6px; align-items: center">{"".join(ch(x) for x in v) or f"<span style=\"font-size: 14px; color: {MUTED}\">нет</span>"}</div>{add}</div>' for i, (d, v) in enumerate(days))
    inner = f'''{title('Запретные часы', 'PRules.dc.html')}
  <div style="font-weight: 500; font-size: 14px; color: {MUTED}">В эти часы закрыты «Игры» и «Соцсети». Учёба, звонки, SMS и свободные приложения работают. Интервал может идти через полночь.</div>
  <div style="{CARD}; padding: 0 12px">{rows}</div>
  {secondary('Как в понедельник — на все будни')}
  <div style="{CARD}; padding: 14px; display: flex; flex-direction: column; gap: 8px"><span style="font-weight: 700; font-size: 16px">Только сегодня</span><span style="font-weight: 500; font-size: 13px; color: {MUTED}">Копилка и «+15» запретные часы не снимают — только эта кнопка. Запишется в журнал.</span>{secondary('Сегодня запретные часы не действуют')}</div>
  {primary('Сохранить')}'''
    return page('PNight.dc.html', 'Родитель: запретные часы', root(1000, inner), link=BLUE, hover='#163A9E', h=1000)


def brk():
    sw = f'<span aria-label="Включено" style="width: 52px; height: 32px; border-radius: 16px; background: {BLUE}; position: relative; flex-shrink: 0"><span style="position: absolute; right: 3px; top: 3px; width: 26px; height: 26px; border-radius: 50%; background: #FFFFFF"></span></span>'
    def row(t, sub, v, first=False):
        return f'<div style="min-height: 64px; display: flex; align-items: center; gap: 10px; {"" if first else "border-top: 1px solid " + LINE}"><span style="flex-grow: 1; display: flex; flex-direction: column; gap: 2px"><span style="font-weight: 600; font-size: 15px">{t}</span><span style="font-weight: 500; font-size: 12px; color: {MUTED}">{sub}</span></span>{stepper(v)}</div>'
    inner = f'''{title('Перерыв на отдых', 'PRules.dc.html')}
  <div style="{CARD}; padding: 14px; display: flex; align-items: center; gap: 12px"><span style="flex-grow: 1; font-weight: 700; font-size: 16px">Перерыв включён</span>{sw}</div>
  <div style="{CARD}; padding: 0 12px">{row('Через сколько игры', 'подряд в «Играх» и «Соцсетях»', '45 мин', True)}{row('Отдых', 'приложения групп закрыты', '15 мин')}</div>
  <label style="display: flex; flex-direction: column; gap: 6px; font-weight: 600; font-size: 14px; color: {MUTED}">Сообщение на экране перерыва<textarea rows="2" style="border-radius: 10px; border: 1px solid {LINE}; padding: 10px 12px; font-size: 15px; font-family: Inter, sans-serif; color: {INK}; resize: none">Разомнись, попей воды, посмотри в окно</textarea></label>
  <div style="background: {BLUE_BG}; border-radius: 14px; padding: 14px; font-weight: 500; font-size: 14px; line-height: 1.45; color: #1C3A8F">После 45 мин в играх и соцсетях подряд ребёнок увидит «Через 5 минут перерыв на 15 минут», затем они закроются на 15 мин. Если 5 мин и больше не играл (экран погашен, другие приложения) — счёт начинается заново. Учёба не считается, перерыв не тратит лимит.</div>
  {primary('Сохранить')}'''
    return page('PBreak.dc.html', 'Родитель: перерыв на отдых', root(844, inner), link=BLUE, hover='#163A9E')


def piggy():
    hist = [('ср, 9 дек', '−30 мин', 'взял в «Игры»', RED), ('вт, 8 дек', '+10 мин', 'не потратил 25 мин', GREEN), ('пн, 7 дек', '+15 мин', 'не потратил 30 мин', GREEN), ('вс, 6 дек', '+20 мин', 'не потратил 45 мин', GREEN)]
    rows = ''.join(f'<div style="min-height: 56px; display: flex; align-items: center; gap: 10px; {"border-top: 1px solid " + LINE if i else ""}"><span style="flex-grow: 1; display: flex; flex-direction: column; gap: 2px"><span style="font-weight: 600; font-size: 15px">{d}</span><span style="font-weight: 500; font-size: 13px; color: {MUTED}">{s}</span></span><span style="font-weight: 700; font-size: 15px; color: {c}; {NUM}">{v}</span></div>' for i, (d, v, s, c) in enumerate(hist))
    inner = f'''{title('Копилка', 'PRules.dc.html')}
  <div style="{CARD}; padding: 18px; display: flex; align-items: center; gap: 14px">{coin(48)}<span style="display: flex; flex-direction: column"><span style="font-weight: 800; font-size: 32px; {NUM}">45 мин</span><span style="font-weight: 500; font-size: 14px; color: {MUTED}">в копилке у Миши</span></span></div>
  <div style="{CARD}; padding: 14px; display: flex; flex-direction: column; gap: 10px"><span style="font-weight: 700; font-size: 16px">Бонус за неистраченное время</span><div style="display: flex; align-items: center; gap: 10px"><span style="flex-grow: 1; font-weight: 500; font-size: 14px; color: {MUTED}">за каждые 10 мин</span>{stepper('5 мин')}</div><span style="font-weight: 500; font-size: 13px; color: {MUTED}">В полночь: не потратил 25 мин из «Игр» и «Соцсетей» → +10 мин. Неполные 10 мин и «Учёба» не считаются.</span></div>
  <div style="font-weight: 700; font-size: 16px; padding-top: 2px">История</div>
  <div style="{CARD}; padding: 0 12px">{rows}</div>'''
    return page('PPiggy.dc.html', 'Родитель: копилка', root(844, inner), link=BLUE, hover='#163A9E')


def message():
    st = [('Без стикера', None), ('017', '017'), ('033', '033'), ('093', '093'), ('031', '031'), ('048', '048')]
    cells = ''.join(f'<button aria-label="{"Без стикера" if not c else "Стикер " + c}" style="height: 74px; border-radius: 12px; border: {"2px solid " + BLUE if c == "017" else "1px solid " + LINE}; background: {BLUE_BG if c == "017" else "#FFFFFF"}; display: flex; align-items: center; justify-content: center; font-family: Inter, sans-serif; font-size: 12px; font-weight: 600; color: {MUTED}">{f"<img src=\"{ST[c]}\" alt=\"\" style=\"width: 58px; height: 58px; object-fit: contain\">" if c else "Без стикера"}</button>' for t, c in st)
    inner = f'''{title('Сообщение ребёнку', 'PRules.dc.html')}
  <label style="display: flex; flex-direction: column; gap: 6px; font-weight: 600; font-size: 14px; color: {MUTED}">Текст<textarea rows="3" style="border-radius: 10px; border: 1px solid {LINE}; padding: 10px 12px; font-size: 16px; font-family: Inter, sans-serif; color: {INK}; resize: none">Миша, в 19:00 ужинаем. Доиграй и приходи на кухню!</textarea><span style="align-self: flex-end; font-weight: 500; font-size: 12px; color: {MUTED}">51 / 300</span></label>
  <div style="font-weight: 700; font-size: 16px">Стикер</div>
  <div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px">{cells}</div>
  {primary('Показать ребёнку')}
  <div style="font-weight: 500; font-size: 13px; color: {MUTED}">Появится поверх экрана сразу или когда ребёнок включит экран.</div>
  <div style="font-weight: 700; font-size: 16px; padding-top: 4px">Прошлые</div>
  <div style="{CARD}; padding: 12px 14px; display: flex; flex-direction: column; gap: 4px"><span style="font-weight: 600; font-size: 15px">«Не забудь сделать уроки»</span><span style="font-weight: 500; font-size: 13px; color: {GREEN}">Вчера 18:02 · прочитано в 18:05</span></div>'''
    return page('PMessage.dc.html', 'Родитель: сообщение ребёнку', root(844, inner), link=BLUE, hover='#163A9E')


def settings():
    def row(t, col=INK, sub=None):
        s = f'<span style="font-weight: 500; font-size: 13px; color: {MUTED}">{sub}</span>' if sub else ''
        return f'<a href="#" style="min-height: 52px; display: flex; align-items: center; gap: 10px; border-top: 1px solid {LINE}; color: {col}; text-decoration: none"><span style="flex-grow: 1; display: flex; flex-direction: column; gap: 2px"><span style="font-weight: 600; font-size: 15px">{t}</span>{s}</span>{ic("chev", 18, MUTED)}</a>'
    inner = f'''{title('Настройки')}
  <div style="background: #E7F5EC; border-radius: 12px; padding: 12px 14px; font-weight: 600; font-size: 14px; color: #0F7A45">✓ Контроль работает</div>
  <div style="{CARD}; padding: 14px; display: flex; flex-direction: column; gap: 12px">
    <label style="display: flex; flex-direction: column; gap: 6px; font-weight: 600; font-size: 14px; color: {MUTED}">Имя ребёнка — для «Привет, …!»<input value="Миша" style="height: 48px; border-radius: 10px; border: 1px solid {LINE}; padding: 0 12px; font-size: 16px; font-family: Inter, sans-serif; color: {INK}"></label>
    <div style="display: flex; align-items: center; gap: 10px"><span style="flex-grow: 1; display: flex; flex-direction: column; gap: 2px"><span style="font-weight: 600; font-size: 15px">Первое предупреждение</span><span style="font-weight: 500; font-size: 12px; color: {MUTED}">второе — всегда за 1 мин</span></span>{stepper('за 5 мин')}</div>
  </div>
  {secondary('Снять все ограничения на 30 минут')}
  <div style="{CARD}; padding: 0 14px; display: flex; flex-direction: column">{row('Сменить PIN').replace('border-top: 1px solid ' + LINE + ';', '', 1)}{row('Проверить разрешения')}{row('Журнал (для проверки)')}{row('Выйти')}</div>
  <div style="font-weight: 500; font-size: 13px; color: {MUTED}; padding: 0 4px">Версия 0.2.0</div>'''
    return page('PSettings.dc.html', 'Родитель: настройки', root(844, inner, 3), link=BLUE, hover='#163A9E')



def approve():
    def item(n, t, s):
        return f'<div style="display: flex; gap: 12px; padding: 12px 0; border-top: 1px solid {LINE}"><span style="width: 28px; height: 28px; flex-shrink: 0; border-radius: 50%; background: {BLUE_BG}; color: {BLUE}; font-weight: 700; font-size: 14px; display: flex; align-items: center; justify-content: center">{n}</span><span style="display: flex; flex-direction: column; gap: 3px"><span style="font-weight: 700; font-size: 16px">{t}</span><span style="font-weight: 500; font-size: 14px; color: {MUTED}; line-height: 1.4">{s}</span></span></div>'
    body = f'''<div style="width: 640px; height: 1040px; box-sizing: border-box; background: {GROUND}; font-family: 'Inter', system-ui, sans-serif; color: {INK}; padding: 28px; display: flex; flex-direction: column; gap: 16px">
  <h1 style="margin: 0; font-weight: 800; font-size: 28px">На согласование</h1>
  <div style="font-weight: 500; font-size: 15px; color: {MUTED}">Цифры из эталонов (предложения 4–6) — подтвердите ещё раз вместе с макетом.</div>
  <div style="{CARD}; padding: 4px 18px">
    {item(4, 'Копилка: 5 мин за каждые 10 неистраченных', 'Считается в полночь по «Играм» и «Соцсетям»; «Учёба» не считается; неполные 10 мин не считаются. Брать — 15 / 30 / 60 мин или всё.')}
    {item(5, 'Запретные часы закрывают группы, кроме «Учёбы»', 'Весь телефон не блокируется: звонки, SMS, учёба и свободные приложения работают. Снять — только родитель: «Сегодня запретные часы не действуют» или «Снять все ограничения».')}
    {item(6, 'Перерыв: 45 мин игры → 15 мин отдыха', 'Пауза 5 мин и больше (экран погашен, другие приложения) — счёт заново. «Учёба» не считается, перерыв не тратит лимит.')}
  </div>
  <div style="font-weight: 700; font-size: 18px; padding-top: 4px">Что я додумала — да или нет</div>
  <div style="{CARD}; padding: 4px 18px">
    {item('А', 'Стикер в сообщении выбирает родитель', 'Или «Без стикера». Стикеры — ваши, из программы для компьютера.')}
    {item('Б', 'Копилку берут только в «Игры» и «Соцсети»', '«Учёбе» копилка не нужна.')}
    {item('В', 'В группах у родителя — «Добавить сегодня +15 / +30 / +60»', 'Чтобы дать время, не дожидаясь окна блокировки.')}
    {item('Г', 'Имя ребёнка — в «Настройках»', 'Для «Привет, Миша!». У каждого телефона своё.')}
    {item('Д', 'Вкладка «Отчёт» появится в версии 0.3', 'В 0.2.0 у родителя четыре вкладки: Приложения, Группы, Правила, Настройки.')}
  </div>
</div>'''
    return page('Approve.dc.html', 'На согласование', body, w=640, h=1040, link=BLUE, hover='#163A9E')


if __name__ == '__main__':
    for fn in sys.argv[1:]:
        print(globals()[fn]())
