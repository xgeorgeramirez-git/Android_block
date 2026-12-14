# Макет правок 0.2.3 (FB4): «Моё время» ночью и днём. Запуск: python3 mock.py <out.html>; картинка — render.py.
# Токены стиля — plans/design-0.2.0/kit.py (без изменений).
import os, sys
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', 'design-0.2.0'))
from kit import INK, BG, outl, panel, btn, bar, badge, coin

FONT_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..', 'app', 'src', 'main', 'res', 'font'))
SUB = '#C7D4FF'
FAM = 'font-family: Rubik, sans-serif'
ROOT = f'width: 390px; height: 844px; box-sizing: border-box; {BG}; {FAM}; color: #FFFFFF; display: flex; flex-direction: column; overflow: hidden; border: 3px solid {INK}; border-radius: 28px'
MASCOT = sys.argv[2] if len(sys.argv) > 2 else '/tmp/m104.png'


def header():
    return f'''<div style="display: flex; align-items: center; justify-content: space-between; gap: 8px">
    <div style="display: flex; align-items: center; gap: 10px">
      <div style="width: 46px; height: 46px; border-radius: 50%; background: linear-gradient(180deg,#FFE066,#FFB800); border: 3px solid {INK}; display: flex; align-items: center; justify-content: center; {outl(22)}">П</div>
      <div style="display: flex; flex-direction: column; gap: 2px"><div style="{outl(23)}">Привет, Полина!</div>
        <div style="font-weight: 700; font-size: 13px; color: {SUB}; line-height: 1.2">Понедельник<br>14 декабря</div></div>
    </div>
    <div style="height: 46px; display: flex; align-items: center; gap: 8px; padding: 0 14px 0 6px; border-radius: 23px; background: #0E1F66; border: 3px solid {INK}">
      {coin(32)}<div style="display: flex; flex-direction: column; line-height: 1.1"><span style="font-weight: 700; font-size: 11px; color: {SUB}">В копилке</span><span style="{outl(17,'#FFD54A',3)}">0&nbsp;мин</span></div>
    </div></div>'''


def gcard(icon, bg, name, given, spent, left, col, pct, a, b):
    return f'''<div style="{panel(r=18)}; padding: 10px 12px 12px; display: flex; flex-direction: column; gap: 8px">
      <div style="display: flex; align-items: center; gap: 10px">
        {badge(icon, bg, 38, 22)}
        <div style="flex-grow: 1; display: flex; flex-direction: column; gap: 1px"><span style="font-weight: 800; font-size: 17px">{name}</span>
          <span style="font-weight: 600; font-size: 12px; color: {SUB}">дано {given}</span>
          <span style="font-weight: 600; font-size: 12px; color: {SUB}">потратил {spent}</span></div>
        <div style="display: flex; flex-direction: column; align-items: flex-end; gap: 1px"><span style="font-weight: 700; font-size: 11px; color: {SUB}">осталось</span><span style="{outl(22,col,3)}">{left}</span></div>
      </div>
      {bar(pct, 18, a, b)}
    </div>'''


def tile(icon, bg, label, value, night=False):
    p = panel('#2E2A8F', '#4A44C2', 18) if night else panel(r=18)
    return f'''<div style="flex: 1 1 0; min-width: 0; {p}; height: 64px; box-sizing: border-box; padding: 0 10px; display: flex; align-items: center; gap: 8px">
      {badge(icon, bg, 32, 18)}
      <div style="display: flex; flex-direction: column; gap: 3px"><span style="font-weight: 700; font-size: 12px; white-space: nowrap; color: {'#D9D3FF' if night else SUB}">{label}</span><span style="{outl(15,'#FFFFFF',3)}; white-space: nowrap">{value}</span></div>
    </div>'''


def actions():
    return f'''<div style="margin-top: auto; padding: 12px 16px 18px; background: rgba(11,29,92,0.45); border-top: 3px solid {INK}; display: flex; flex-direction: column; gap: 12px">
    <div style="display: flex; gap: 10px">
      <div style="flex: 1; {btn('green',58,18,15,'padding: 0; display: flex; align-items: center; justify-content: center; gap: 6px')}">{coin(26)}Взять из копилки</div>
      <div style="flex: 1; {btn('gold',58,18,17,'padding: 0; display: flex; align-items: center; justify-content: center')}">Попросить ещё</div>
    </div>
    <div style="display: flex; justify-content: space-between; padding: 0 4px"><span style="font-weight: 800; font-size: 14px; color: #FFE066">Мои правила</span><span style="font-weight: 600; font-size: 14px; color: {SUB}">Настройки (родитель)</span></div>
  </div>'''


def phone_night(open_line):
    return f'''<div style="{ROOT}"><div style="padding: 16px; display: flex; flex-direction: column; gap: 12px">
  {header()}
  <div style="position: relative; {panel('#2E2A8F','#4A44C2',24)}; padding: 16px 14px; display: flex; flex-direction: column; gap: 10px; min-height: 230px">
    <img src="file://{MASCOT}" style="position: absolute; right: 6px; top: 44px; width: 118px">
    <div style="display: flex; align-items: center; gap: 8px">{badge('moon','#7B6CFF',30,18)}<span style="font-weight: 800; font-size: 18px">Запретные часы</span></div>
    <div style="{outl(36)}; width: 210px">Сейчас нельзя</div>
    <div style="font-weight: 700; font-size: 16px; color: #D9D3FF">Можно снова в&nbsp;13:00</div>
    <div style="font-weight: 600; font-size: 14px; color: #D9D3FF; line-height: 1.35">{open_line}</div>
  </div>
  </div>{actions()}</div>'''


def phone_day():
    return f'''<div style="{ROOT}"><div style="padding: 16px; display: flex; flex-direction: column; gap: 12px">
  {header()}
  <div style="position: relative; {panel('#132C8A','#3A5DD6',24)}; padding: 12px 14px 14px; display: flex; flex-direction: column; gap: 6px">
    <div style="display: flex; align-items: center; gap: 8px">{badge('game','#FF6A4A',28,16)}<span style="font-weight: 800; font-size: 18px">Игры</span></div>
    <div style="font-weight: 800; font-size: 15px; color: {SUB}">осталось</div>
    <div style="{outl(44)}">1&nbsp;ч&nbsp;30&nbsp;мин</div>
    <div style="font-weight: 700; font-size: 15px; color: {SUB}">потратил 0&nbsp;мин из 1&nbsp;ч&nbsp;30&nbsp;мин</div>
    {bar(100,30,'#FFC2A8','#FF6A4A',6)}
  </div>
  {gcard('msg','#3D86FF','Соцсети','2&nbsp;ч&nbsp;20&nbsp;мин','2&nbsp;ч&nbsp;6&nbsp;мин','14&nbsp;мин','#A9CCFF',10,'#B8D6FF','#3D86FF')}
  {gcard('book','#22B573','Учёба','2&nbsp;ч','0&nbsp;мин','2&nbsp;ч','#9FF0C4',100,'#8DFFC4','#22C47E')}
  <div style="display: flex; gap: 10px">{tile('moon','#7B6CFF','Нельзя','21:00–13:00', night=True)}{tile('pause','#FF9F1A','Перерыв через','45&nbsp;мин')}</div>
  </div>{actions()}</div>'''


def caption(t, s):
    return f'<div style="width: 390px; font-family: Rubik, sans-serif; color: {INK}; font-weight: 800; font-size: 20px; margin-bottom: 4px">{t}</div><div style="width: 390px; font-family: Rubik, sans-serif; color: #3A4A80; font-weight: 600; font-size: 14px; margin-bottom: 12px; line-height: 1.35">{s}</div>'


faces = ''.join(
    f"@font-face{{font-family: Rubik; font-weight: {w}; src: url('file://{FONT_DIR}/rubik_{n}.ttf')}}"
    for w, n in [(500, 'medium'), (600, 'semibold'), (700, 'bold'), (800, 'extrabold'), (900, 'black')])
html = f'''<!doctype html><html lang="ru"><head><meta charset="utf-8"><style>{faces} body{{margin:0; background:#EEF2FB}}</style></head>
<body><div style="display: flex; gap: 28px; padding: 24px">
<div>{caption('А. Ночью — вариант «всё, кроме учёбы»', 'Карточек с «осталось» нет. Закрыты все группы, кроме «Учёбы».')}{phone_night('Работают: звонки, сообщения, учёба и свободные приложения')}</div>
<div>{caption('Б. Ночью — вариант «всё»', 'Карточек с «осталось» нет. Закрыто всё, кроме звонков, сообщений и этой программы.')}{phone_night('Работают только звонки и сообщения')}</div>
<div>{caption('Днём', '«дано» и «потратил» — каждое своей строкой. Плитки одной высоты, «Нельзя 21:00–13:00» — одной строкой, без повтора.')}{phone_day()}</div>
</div></body></html>'''
open(sys.argv[1], 'w', encoding='utf-8').write(html)
