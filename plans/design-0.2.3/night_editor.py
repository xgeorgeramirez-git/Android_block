# Макет 0.2.3 (FB4): редактор запретных часов у родителя. Запуск: python3 night_editor.py <out.html>
import os, sys
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', 'design-0.2.0'))
from kit2 import INK, MUTED, LINE, GROUND, BLUE, BLUE_BG, ic

FONT_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..', 'app', 'src', 'main', 'res', 'font'))
VIOLET = '#5B4BD6'
FAM = "font-family: Inter, sans-serif"
ROOT = f'width: 390px; height: 844px; box-sizing: border-box; background: {GROUND}; {FAM}; color: {INK}; display: flex; flex-direction: column; overflow: hidden; border: 2px solid #C9D2E3; border-radius: 28px; position: relative'
CARD = f'background: #FFFFFF; border: 1px solid {LINE}; border-radius: 16px; padding: 14px'


def title(t):
    return f'<div style="display: flex; align-items: center; gap: 10px; padding: 18px 16px 8px"><span style="font-size: 26px; color: {BLUE}">‹</span><span style="font-weight: 800; font-size: 21px">{t}</span></div>'


def switch(on=True):
    return (f'<div style="width: 46px; height: 28px; border-radius: 14px; background: {BLUE if on else "#C9D2E3"}; position: relative; flex-shrink: 0">'
            f'<div style="position: absolute; top: 3px; {"right" if on else "left"}: 3px; width: 22px; height: 22px; border-radius: 50%; background: #FFF"></div></div>')


def tbox(t, active=False):
    bd = f'2px solid {BLUE}' if active else f'1px solid {LINE}'
    return f'<div style="flex: 1; height: 56px; border-radius: 12px; border: {bd}; background: {BLUE_BG if active else "#F8FAFD"}; display: flex; align-items: center; justify-content: center; font-weight: 800; font-size: 26px; font-variant-numeric: tabular-nums">{t}</div>'


def period(name, days, a, b, on=True, note='', active=None):
    times = (f'''<div style="display: flex; align-items: center; gap: 10px">
        <div style="display: flex; flex-direction: column; gap: 4px; flex: 1"><span style="font-size: 12px; color: {MUTED}; font-weight: 600">с</span>{tbox(a, active == 'a')}</div>
        <div style="display: flex; flex-direction: column; gap: 4px; flex: 1"><span style="font-size: 12px; color: {MUTED}; font-weight: 600">до</span>{tbox(b, active == 'b')}</div>
      </div><div style="font-size: 12px; color: {MUTED}">{note}</div>''' if on else f'<div style="font-size: 14px; color: {MUTED}">Запрета нет — телефоном можно пользоваться весь день</div>')
    return f'''<div style="{CARD}; display: flex; flex-direction: column; gap: 10px">
      <div style="display: flex; align-items: center; gap: 10px"><div style="flex: 1"><div style="font-weight: 800; font-size: 17px">{name}</div><div style="font-size: 13px; color: {MUTED}">{days}</div></div>{switch(on)}</div>
      {times}
    </div>'''


def save():
    return f'<div style="margin-top: auto; padding: 12px 16px 18px; background: #FFFFFF; border-top: 1px solid {LINE}"><div style="height: 52px; border-radius: 14px; background: {BLUE}; color: #FFF; display: flex; align-items: center; justify-content: center; font-weight: 700; font-size: 17px">Сохранить</div></div>'


def screen_main():
    return f'''<div style="{ROOT}">{title('Запретные часы')}
  <div style="padding: 0 16px; display: flex; flex-direction: column; gap: 12px">
    <div style="font-size: 14px; color: {MUTED}; line-height: 1.4">В эти часы закрыто всё, кроме звонков, сообщений, будильника и этой программы. Нажмите на время, чтобы изменить.</div>
    {period('Будни', 'понедельник – пятница', '21:00', '07:00', note='Ночь через полночь: с вечера до утра следующего дня')}
    {period('Выходные', 'суббота и воскресенье', '22:00', '09:00', note='Ночь через полночь: с вечера до утра следующего дня')}
    <div style="{CARD}; display: flex; align-items: center; gap: 10px"><div style="flex: 1"><div style="font-weight: 700; font-size: 15px">Разное время по дням</div><div style="font-size: 13px; color: {MUTED}">Например, в пятницу — до 23:00</div></div><span style="font-size: 22px; color: {MUTED}">›</span></div>
    <div style="{CARD}; display: flex; flex-direction: column; gap: 8px"><div style="font-weight: 700; font-size: 15px">Только сегодня</div>
      <div style="height: 44px; border-radius: 12px; border: 1px solid {LINE}; display: flex; align-items: center; justify-content: center; font-weight: 600; font-size: 15px; color: {BLUE}">Сегодня запретные часы не действуют</div></div>
  </div>{save()}</div>'''


def screen_picker():
    hours = ''.join(
        f'<div style="height: 42px; border-radius: 10px; display: flex; align-items: center; justify-content: center; font-weight: 700; font-size: 16px; '
        f'{"background: " + BLUE + "; color: #FFF" if h == 21 else "background: #F3F5F9; color: " + INK}">{h:02d}</div>' for h in range(24))
    mins = ''.join(
        f'<div style="flex: 1; height: 42px; border-radius: 10px; display: flex; align-items: center; justify-content: center; font-weight: 700; font-size: 16px; '
        f'{"background: " + BLUE + "; color: #FFF" if m == 30 else "background: #F3F5F9; color: " + INK}">:{m:02d}</div>' for m in (0, 15, 30, 45))
    return f'''<div style="{ROOT}">{title('Запретные часы')}
  <div style="padding: 0 16px; display: flex; flex-direction: column; gap: 12px; opacity: 0.35">
    {period('Будни', 'понедельник – пятница', '21:30', '07:00', active='a')}
  </div>
  <div style="position: absolute; left: 0; right: 0; bottom: 0; background: #FFFFFF; border-radius: 22px 22px 0 0; box-shadow: 0 -6px 24px rgba(26,34,56,0.18); padding: 18px 16px 18px; display: flex; flex-direction: column; gap: 12px">
    <div style="width: 40px; height: 4px; border-radius: 2px; background: {LINE}; align-self: center"></div>
    <div style="display: flex; align-items: baseline; justify-content: space-between"><span style="font-weight: 800; font-size: 18px">Будни: с какого часа</span><span style="font-weight: 800; font-size: 26px; color: {BLUE}; font-variant-numeric: tabular-nums">21:30</span></div>
    <div style="font-size: 13px; color: {MUTED}; font-weight: 600">Час</div>
    <div style="display: grid; grid-template-columns: repeat(6, 1fr); gap: 6px">{hours}</div>
    <div style="font-size: 13px; color: {MUTED}; font-weight: 600">Минуты</div>
    <div style="display: flex; gap: 6px">{mins}</div>
    <div style="height: 52px; border-radius: 14px; background: {BLUE}; color: #FFF; display: flex; align-items: center; justify-content: center; font-weight: 700; font-size: 17px">Готово</div>
  </div></div>'''


def screen_days():
    def row(d, t, edited=False, off=False):
        val = f'<span style="color: {MUTED}">нет запрета</span>' if off else t
        tag = f'<span style="font-size: 12px; color: {VIOLET}; font-weight: 700; margin-left: 6px">изменено</span>' if edited else ''
        return f'''<div style="display: flex; align-items: center; gap: 12px; padding: 12px 0; border-top: 1px solid {LINE}">
          <span style="width: 34px; font-weight: 800; font-size: 16px">{d}</span>
          <span style="flex: 1; font-weight: 700; font-size: 17px; font-variant-numeric: tabular-nums">{val}{tag}</span>
          {switch(not off)}</div>'''
    return f'''<div style="{ROOT}">{title('Разное время по дням')}
  <div style="padding: 0 16px; display: flex; flex-direction: column; gap: 12px">
    <div style="font-size: 14px; color: {MUTED}; line-height: 1.4">У каждого дня одно время. Нажмите на день, чтобы изменить; переключатель — включить или выключить запрет в этот день.</div>
    <div style="{CARD}; padding: 2px 14px">
      {row('Пн', '21:00–07:00')}{row('Вт', '21:00–07:00')}{row('Ср', '21:00–07:00')}{row('Чт', '21:00–07:00')}{row('Пт', '23:00–09:00', edited=True)}{row('Сб', '22:00–09:00')}{row('Вс', '22:00–09:00', off=True)}
    </div>
    <div style="font-size: 13px; color: {MUTED}; line-height: 1.4">Нужен ещё и дневной запрет (например, на время уроков)? Нажмите на день → «Добавить второй интервал».</div>
  </div>{save()}</div>'''


def caption(t, s):
    return (f'<div style="width: 390px; font-family: Inter, sans-serif; color: {INK}; font-weight: 800; font-size: 19px; margin-bottom: 4px">{t}</div>'
            f'<div style="width: 390px; font-family: Inter, sans-serif; color: {MUTED}; font-weight: 500; font-size: 14px; margin-bottom: 12px; line-height: 1.35">{s}</div>')


faces = ''.join(f"@font-face{{font-family: Inter; font-weight: {w}; src: url('file://{FONT_DIR}/inter_{n}.ttf')}}"
                for w, n in [(400, 'regular'), (500, 'medium'), (600, 'semibold'), (700, 'bold'), (800, 'extrabold')])
html = f'''<!doctype html><html lang="ru"><head><meta charset="utf-8"><style>{faces} body{{margin:0; background:#E9EDF5}}</style></head>
<body><div style="display: flex; gap: 28px; padding: 24px">
<div>{caption('1. Запретные часы', 'Будни и выходные — по одному времени. Изменение заменяет старое, двоиться больше не будет.')}{screen_main()}</div>
<div>{caption('2. Нажали на время', 'Выбор в два касания: час и минуты (шаг 15 мин), «Готово».')}{screen_picker()}</div>
<div>{caption('3. Разное время по дням', 'Если нужно, у каждого дня своё время; день можно выключить.')}{screen_days()}</div>
</div></body></html>'''
open(sys.argv[1], 'w', encoding='utf-8').write(html)
