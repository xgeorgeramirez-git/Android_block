# Экраны ребёнка — «Игровое лобби» (ТЗ 8.0), телефон 390×844.
import sys
from kit import *
from common import page, ST

FAM = 'font-family: Rubik, system-ui, sans-serif'
ROOT = f'width: 390px; height: 844px; box-sizing: border-box; {BG}; {FAM}; color: #FFFFFF; display: flex; flex-direction: column; overflow: hidden'
SUB = '#C7D4FF'


def piggy_pill(mins='45 мин'):
    return f'''<div style="height: 46px; display: flex; align-items: center; gap: 8px; padding: 0 14px 0 6px; border-radius: 23px; background: #0E1F66; border: 3px solid {INK}; box-shadow: inset 0 3px 0 #2D4DC0">
      {coin(32)}
      <div style="display: flex; flex-direction: column; line-height: 1.1"><span style="font-weight: 700; font-size: 11px; color: {SUB}">В копилке</span><span style="{outl(17,'#FFD54A',3)}">{mins}</span></div>
    </div>'''


def header(date='Среда, 9 декабря'):
    return f'''<div style="display: flex; align-items: center; justify-content: space-between; gap: 8px">
    <div style="display: flex; align-items: center; gap: 10px; min-width: 0">
      <div style="width: 46px; height: 46px; flex-shrink: 0; border-radius: 50%; background: linear-gradient(180deg,#FFE066,#FFB800); border: 3px solid {INK}; box-shadow: 0 3px 0 {INK}; display: flex; align-items: center; justify-content: center; {outl(22)}">М</div>
      <div style="display: flex; flex-direction: column; gap: 3px; min-width: 0">
        <h1 style="margin: 0; {outl(23)}">Привет, Миша!</h1>
        <div style="font-weight: 700; font-size: 13px; color: {SUB}">{date}</div>
      </div>
    </div>
    {piggy_pill()}
  </div>'''


def gcard(icon, bg, name, sub, big, col, pct, a, b):
    return f'''<div style="{panel(r=18)}; padding: 10px 12px 12px; display: flex; flex-direction: column; gap: 8px">
      <div style="display: flex; align-items: center; gap: 10px">
        {badge(icon, bg, 38, 22)}
        <div style="flex-grow: 1; display: flex; flex-direction: column; gap: 2px; min-width: 0"><span style="font-weight: 800; font-size: 17px">{name}</span><span style="font-weight: 600; font-size: 12px; color: {SUB}">{sub}</span></div>
        <div style="display: flex; flex-direction: column; align-items: flex-end; gap: 1px"><span style="font-weight: 700; font-size: 11px; color: {SUB}">осталось</span><span style="{outl(22,col,3)}">{big}</span></div>
      </div>
      {bar(pct, 18, a, b)}
    </div>'''


GAMES = ('game', '#FF6A4A', '#FFB199', '#FFC2A8', '#FF6A4A')
SOC = ('msg', '#3D86FF', '#A9CCFF', '#B8D6FF', '#3D86FF')
STUDY = ('book', '#22B573', '#9FF0C4', '#8DFFC4', '#22C47E')


def actions(extra_links=True):
    links = f'''<div style="display: flex; justify-content: space-between; align-items: center; padding: 0 4px">
      <a href="MainRules.dc.html" style="font-weight: 800; font-size: 14px">Мои правила</a>
      <a href="#" style="font-weight: 600; font-size: 14px; color: {SUB}">Настройки (родитель)</a>
    </div>''' if extra_links else ''
    return f'''<div style="margin-top: auto; padding: 12px 16px 18px; background: rgba(11,29,92,0.45); border-top: 3px solid {INK}; display: flex; flex-direction: column; gap: 12px">
    <div style="display: flex; gap: 10px">
      <a href="Piggy.dc.html" style="flex: 1; text-decoration: none; {btn('green',58,18,16,'padding: 0; display: flex; align-items: center; justify-content: center; gap: 6px')}">{coin(26)}Взять из копилки</a>
      <a href="AskMore.dc.html" style="flex: 1; text-decoration: none; {btn('gold',58,18,17,'padding: 0; display: flex; align-items: center; justify-content: center')}">Попросить ещё</a>
    </div>
    {links}
  </div>'''


def main():
    body = f'''<div style="{ROOT}">
  <div style="padding: 16px 16px 12px; display: flex; flex-direction: column; gap: 12px">
  {header()}
  <div style="position: relative; {panel('#132C8A','#3A5DD6',24)}; padding: 12px 14px 14px 14px; display: flex; flex-direction: column; gap: 8px">
    <img src="{ST['093']}" alt="Талисман" style="position: absolute; right: 4px; top: -18px; width: 112px; height: 112px; object-fit: contain">
    <div style="display: flex; align-items: center; gap: 8px">{badge('game','#FF6A4A',28,16)}<span style="font-weight: 800; font-size: 18px">Игры</span></div>
    <div style="display: flex; align-items: baseline; gap: 10px"><span style="{outl(44)}">20 мин</span><span style="font-weight: 700; font-size: 14px; color: {SUB}">из 1 ч</span></div>
    {bar(33,30,'#FFC2A8','#FF6A4A',4)}
  </div>
  {gcard(GAMES[0],GAMES[1],'Игры','дано 1 ч · потратил 40 мин','20 мин',GAMES[2],33,GAMES[3],GAMES[4])}
  {gcard(SOC[0],SOC[1],'Соцсети','дано 45 мин · потратил 20 мин','25 мин',SOC[2],56,SOC[3],SOC[4])}
  {gcard(STUDY[0],STUDY[1],'Учёба','дано 2 ч · потратил 40 мин','1 ч 20 мин',STUDY[2],67,STUDY[3],STUDY[4])}
  <div style="display: flex; gap: 10px">
    <div style="flex: 1; {panel('#2E2A8F','#4A44C2',18)}; padding: 10px 12px; display: flex; align-items: center; gap: 10px">
      {badge('moon','#7B6CFF',38,22)}
      <div style="display: flex; flex-direction: column; gap: 2px"><span style="font-weight: 700; font-size: 12px; color: #D9D3FF">Нельзя</span><span style="{outl(16,'#FFFFFF',3)}">21:00–07:00</span></div>
    </div>
    <div style="flex: 1; {panel(r=18)}; padding: 10px 12px; display: flex; align-items: center; gap: 10px">
      {badge('pause','#FF9F1A',38,22)}
      <div style="display: flex; flex-direction: column; gap: 2px"><span style="font-weight: 700; font-size: 12px; color: {SUB}">Перерыв через</span><span style="{outl(16,'#FFFFFF',3)}">20 мин</span></div>
    </div>
  </div>
  </div>
  {actions()}
</div>'''
    return page('Main.dc.html', 'Моё время — экран ребёнка', body)


def tile(n, label):
    return f"""<div style="display: flex; flex-direction: column; align-items: center; gap: 4px"><div style="width: 96px; height: 86px; border-radius: 16px; background: linear-gradient(180deg,#F4F7FF,#D6E1FF); border: 3px solid {INK}; box-shadow: 0 4px 0 {INK}; display: flex; align-items: center; justify-content: center; font-weight: 900; font-size: 56px; color: {INK}; font-variant-numeric: tabular-nums">{n}</div><span style="font-weight: 700; font-size: 12px; color: {SUB}">{label}</span></div>"""


def bigbtn(kind, text, href='#', extra='', fs=18):
    return f'<a href="{href}" style="text-decoration: none; {btn(kind,60,18,fs,"padding: 0; display: flex; align-items: center; justify-content: center; gap: 8px; " + extra)}">{text}</a>'


def note(t):
    return f'<div style="font-weight: 600; font-size: 13px; color: {SUB}; text-align: center">{t}</div>'


def block(fname, title, top, head, info, buttons, footer=''):
    body = f"""<div style="{ROOT}; padding: 28px 18px 22px; gap: 14px">
  <div style="display: flex; flex-direction: column; align-items: center; gap: 10px; padding-top: 8px">
    {top}
    <h1 style="margin: 0; text-align: center; {outl(27)}">{head}</h1>
  </div>
  <div style="{panel(r=20)}; padding: 14px 16px; display: flex; flex-direction: column; gap: 8px; align-items: center; text-align: center">{info}</div>
  <div style="margin-top: auto; display: flex; flex-direction: column; gap: 12px">{buttons}</div>
  {footer}
</div>"""
    return page(fname, title, body)


def sticker(code, s=168):
    return f'<img src="{ST[code]}" alt="" style="width: {s}px; height: {s}px; object-fit: contain">'


def line_big(t, col='#FFFFFF', s=20):
    return f'<div style="{outl(s,col,3)}">{t}</div>'


def line(t, col=None, s=15, w=700):
    return f'<div style="font-weight: {w}; font-size: {s}px; color: {col or SUB}">{t}</div>'


def block_time():
    return block('BlockTime.dc.html', 'Окно блокировки: время вышло', sticker('048'),
        'Игры: время на сегодня закончилось',
        line_big('Можно снова: завтра') + line('Сегодня: 1 ч из 1 ч'),
        bigbtn('gold','Попросить ещё','AskMore.dc.html') + bigbtn('green', coin(26)+'Взять из копилки (45 мин)','Piggy.dc.html',fs=16) + bigbtn('navy','Понятно','BlockClosing.dc.html'),
        note('Звонки, учёба и другие приложения работают'))


def block_zero():
    return block('BlockZero.dc.html', 'Окно блокировки: сегодня нельзя', sticker('048'),
        'Соцсети: сегодня нельзя',
        line_big('Можно снова: завтра в 00:00') + line('По пятницам соцсети закрыты'),
        bigbtn('gold','Попросить ещё','AskMore.dc.html') + bigbtn('green', coin(26)+'Взять из копилки (45 мин)','Piggy.dc.html',fs=16) + bigbtn('navy','Понятно','BlockClosing.dc.html'),
        note('Звонки, учёба и другие приложения работают'))


def block_night():
    dis = f"""<div style="display: flex; flex-direction: column; gap: 6px"><button disabled style="{btn('navy',60,18,16,'width: 100%; padding: 0; display: flex; align-items: center; justify-content: center; gap: 8px; opacity: 0.55; cursor: not-allowed')}">{coin(26)}Взять из копилки</button><div style="font-weight: 700; font-size: 13px; color: #D9D3FF; text-align: center">Из копилки можно взять с 07:00</div></div>"""
    return block('BlockNight.dc.html', 'Окно блокировки: запретные часы', sticker('104'),
        'Сейчас нельзя',
        line_big('Можно снова в 07:00','#D9D3FF') + line('Запретные часы: с 21:00 до 07:00') + line('Игры: потратил 40 мин из 1 ч', s=14, w=600),
        bigbtn('gold','Пароль родителя','AskNight.dc.html') + dis + bigbtn('navy','Понятно','BlockClosing.dc.html'),
        note('Учёба, звонки и свободные приложения работают'))


CAT = """<svg width="150" height="118" viewBox="0 0 150 118" role="img" aria-label="Спящий котик"><ellipse cx="75" cy="100" rx="68" ry="15" fill="#2D4DC0" stroke="#0B1D5C" stroke-width="3"></ellipse><path d="M28 92c0-26 20-42 48-42 26 0 44 14 44 34 0 6-3 10-9 10H36c-5 0-8-1-8-2z" fill="#FFB36B" stroke="#0B1D5C" stroke-width="3"></path><path d="M112 86c14 0 20-8 16-16" fill="none" stroke="#0B1D5C" stroke-width="8" stroke-linecap="round"></path><path d="M112 86c14 0 20-8 16-16" fill="none" stroke="#FFB36B" stroke-width="4" stroke-linecap="round"></path><circle cx="46" cy="74" r="22" fill="#FFB36B" stroke="#0B1D5C" stroke-width="3"></circle><path d="M30 60l-4-16 14 9zM56 54l8-14 2 17z" fill="#FFB36B" stroke="#0B1D5C" stroke-width="3" stroke-linejoin="round"></path><path d="M36 74q4 4 8 0M50 74q4 4 8 0" fill="none" stroke="#0B1D5C" stroke-width="2.5" stroke-linecap="round"></path><path d="M45 82q2 2 4 0" fill="none" stroke="#0B1D5C" stroke-width="2" stroke-linecap="round"></path><text x="80" y="34" font-family="Rubik, sans-serif" font-weight="900" font-size="18" fill="#FFFFFF" stroke="#0B1D5C" stroke-width="3" paint-order="stroke">z</text><text x="96" y="22" font-family="Rubik, sans-serif" font-weight="900" font-size="24" fill="#FFFFFF" stroke="#0B1D5C" stroke-width="3" paint-order="stroke">z</text><text x="116" y="12" font-family="Rubik, sans-serif" font-weight="900" font-size="15" fill="#FFFFFF" stroke="#0B1D5C" stroke-width="3" paint-order="stroke">z</text></svg>"""


def block_break():
    tiles = f'<div style="display: flex; align-items: flex-start; gap: 10px">{tile("14","минуты")}<div style="{outl(44)}; padding-top: 16px">:</div>{tile("59","секунды")}</div>'
    return block('BlockBreak.dc.html', 'Перерыв на отдых', CAT + tiles,
        'Перерыв на отдых',
        line_big('Можно снова в 17:00') + f'<div style="font-weight: 700; font-size: 17px; color: #FFFFFF">Разомнись, попей воды, посмотри в окно</div>',
        bigbtn('gold','Понятно','#') + bigbtn('navy','Пароль родителя','#'),
        note('Перерыв не тратит время на игры'))


def block_closing():
    spin = f'<div style="display: flex; flex-direction: column; align-items: center; gap: 12px; padding: 8px 0 30px"><div style="width: 54px; height: 54px; border-radius: 50%; border: 7px solid rgba(255,255,255,0.25); border-top-color: #FFE066; box-sizing: border-box"></div>{line_big("Закрываю приложение…")}{line("Подожди пару секунд")}</div>'
    return block('BlockClosing.dc.html', 'Окно блокировки после «Понятно»', sticker('048'),
        'Игры: время на сегодня закончилось',
        line_big('Можно снова: завтра') + line('Сегодня: 1 ч из 1 ч'), spin)


def dimmed():
    return f'background: linear-gradient(rgba(6,14,48,0.62), rgba(6,14,48,0.62)), radial-gradient(ellipse 90% 70% at 50% 25%, #4A86FF 0%, #2A5CE0 45%, #15318C 100%)'


def chip(t, on=False, dis=False, kind=None):
    k = kind or ('gold' if on else 'navy')
    op = 'opacity: 0.5; cursor: not-allowed;' if dis else ''
    return f'<button {"disabled " if dis else ""}style="{btn(k,48,14,16,"padding: 0 12px; " + op)}">{t}</button>'


def piggy():
    body = f"""<div style="width: 390px; height: 844px; box-sizing: border-box; {dimmed()}; {FAM}; color: #FFFFFF; display: flex; flex-direction: column; justify-content: flex-end">
  <div style="background: #13287A; border-top: 3px solid {INK}; border-radius: 28px 28px 0 0; box-shadow: inset 0 3px 0 #2D4DC0; padding: 22px 18px 22px; display: flex; flex-direction: column; gap: 16px">
    <div style="display: flex; align-items: center; justify-content: space-between"><h1 style="margin: 0; {outl(25)}">Взять из копилки</h1>{piggy_pill()}</div>
    <div style="display: flex; flex-direction: column; gap: 8px"><span style="font-weight: 800; font-size: 15px; color: {SUB}">Сколько взять</span>
      <div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 8px">{chip('15 мин')}{chip('30 мин',True)}{chip('60 мин',dis=True)}{chip('Всё')}</div>
      <span style="font-weight: 600; font-size: 13px; color: {SUB}">60 мин нельзя: в копилке 45 мин. «Всё» — 45 мин</span></div>
    <div style="display: flex; flex-direction: column; gap: 8px"><span style="font-weight: 800; font-size: 15px; color: {SUB}">Куда</span>
      <div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px">{chip(glyph("game",20)+" Игры",True)}{chip(glyph("msg",20)+" Соцсети")}</div></div>
    <div style="{panel('#0E1F66','#2D4DC0',18)}; padding: 14px; text-align: center; display: flex; flex-direction: column; gap: 4px">
      <div style="{outl(19)}">Взять 30 мин в «Игры»?</div>
      <div style="font-weight: 700; font-size: 14px; color: {SUB}">В копилке останется 15 мин</div></div>
    <div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px">{bigbtn('navy','Отмена','Main.dc.html')}{bigbtn('green','Взять','Main.dc.html')}</div>
  </div>
</div>"""
    return page('Piggy.dc.html', 'Взять из копилки', body)


def game_bg(inner):
    return f"""<div style="width: 390px; height: 844px; box-sizing: border-box; background: linear-gradient(160deg,#1E3A2A 0%,#2F5D3A 45%,#5A8F4E 100%); {FAM}; color: #FFFFFF; display: flex; flex-direction: column; position: relative">
  <div style="position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; font-family: Inter, sans-serif; font-weight: 600; font-size: 15px; color: rgba(255,255,255,0.55)">здесь открыта игра</div>
  {inner}
</div>"""


def warn5():
    n = """<div style="position: relative; margin: 14px 10px 0; background: #FFFFFF; border-radius: 22px; padding: 14px 16px; box-shadow: 0 8px 24px rgba(0,0,0,0.35); font-family: Inter, sans-serif; color: #1A2238; display: flex; flex-direction: column; gap: 4px">
    <div style="display: flex; align-items: center; gap: 8px; font-size: 12px; font-weight: 500; color: #5B6680"><span style="width: 20px; height: 20px; border-radius: 50%; background: #2552D9; display: flex; align-items: center; justify-content: center"><svg width="12" height="12" viewBox="0 0 24 24" fill="#FFFFFF" aria-hidden="true"><path d="M12 2 4 5v6c0 5 3.4 9.4 8 11 4.6-1.6 8-6 8-11V5z"></path></svg></span>Родительский контроль · сейчас</div>
    <div style="font-weight: 700; font-size: 16px">Игры: через 5 минут время закончится</div>
    <div style="font-weight: 500; font-size: 14px; color: #5B6680">Сохрани игру</div>
  </div>"""
    return page('Warn5.dc.html', 'Предупреждение за 5 минут', game_bg(n))


def plaque(inner):
    return f'<div style="position: relative; margin: auto 12px 18px; {panel(r=24)}; padding: 14px; display: flex; flex-direction: column; gap: 12px">{inner}</div>'


def warn1():
    p = plaque(f"""<div style="display: flex; align-items: center; gap: 12px">{sticker('031',86)}
      <div style="display: flex; flex-direction: column; gap: 4px"><span style="{outl(19)}">Игры: осталась 1 минута</span><span style="{outl(40,'#FFD54A')}; font-variant-numeric: tabular-nums">0:59</span></div></div>
      <div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px"><a href="Piggy.dc.html" style="text-decoration: none; {btn('green',52,16,15,'padding: 0; display: flex; align-items: center; justify-content: center; gap: 6px')}">{coin(22)}Из копилки</a><a href="AskMore.dc.html" style="text-decoration: none; {btn('gold',52,16,16,'padding: 0; display: flex; align-items: center; justify-content: center')}">Попросить ещё</a></div>""")
    return page('Warn1.dc.html', 'Плашка за 1 минуту', game_bg(p))


def warn_added():
    p = plaque(f"""<div style="display: flex; align-items: center; gap: 12px">{sticker('017',86)}
      <div style="display: flex; flex-direction: column; gap: 4px"><span style="{outl(24,'#9FF0C4')}">Добавлено 30 минут</span><span style="font-weight: 700; font-size: 15px; color: {SUB}">Игры: осталось 31 мин</span></div></div>""")
    return page('WarnAdded.dc.html', 'Плашка «Добавлено 30 минут»', game_bg(p))


def message():
    body = f"""<div style="width: 390px; height: 844px; box-sizing: border-box; {dimmed()}; {FAM}; color: #FFFFFF; display: flex; flex-direction: column; justify-content: center; padding: 0 18px">
  <div style="position: relative; {panel('#132C8A','#3A5DD6',26)}; padding: 104px 18px 18px; display: flex; flex-direction: column; gap: 14px; text-align: center">
    <img src="{ST['017']}" alt="" style="position: absolute; left: 50%; top: -70px; margin-left: -82px; width: 164px; height: 164px; object-fit: contain">
    <div style="font-weight: 800; font-size: 15px; color: #FFD54A">Сообщение от родителя</div>
    <h1 style="margin: 0; {outl(26)}">Миша, в 19:00 ужинаем. Доиграй и приходи на кухню!</h1>
    {bigbtn('gold','Понял','Main.dc.html')}
  </div>
</div>"""
    return page('Message.dc.html', 'Сообщение от родителя', body)


def ask_night():
    return ask_sheet('AskNight.dc.html', 'Пароль родителя — запретные часы', night=True)


def ask_more():
    return ask_sheet('AskMore.dc.html', 'Попросить ещё — ввод PIN родителя')


def ask_sheet(fname, title, night=False):
    I = '#1A2238'; M = '#5B6680'; L = '#DDE3EE'; B = '#2552D9'
    def c(t, on=False, plus=False):
        if plus:
            st = 'background: #E7F5EC; color: #0F7A45; border: 1px solid #E7F5EC'
        elif on:
            st = f'background: #E6EDFF; color: {B}; border: 2px solid {B}'
        else:
            st = f'background: #FFFFFF; color: {I}; border: 1px solid {L}'
        return f'<button style="height: 48px; border-radius: 10px; {st}; font-weight: 600; font-size: 15px; font-family: Inter, sans-serif">{t}</button>'
    dot = lambda col: f'<span style="display: inline-block; width: 10px; height: 10px; border-radius: 50%; background: {col}; margin-right: 6px"></span>'
    if night:
        mid = f"""<div style="display: flex; flex-direction: column; gap: 10px">
      <button style="min-height: 56px; border-radius: 12px; background: {B}; color: #FFFFFF; border: none; font-weight: 700; font-size: 16px; font-family: Inter, sans-serif">Сегодня запретные часы не действуют</button>
      <button style="min-height: 52px; border-radius: 12px; background: #FFFFFF; color: {I}; border: 1px solid {L}; font-weight: 600; font-size: 15px; font-family: Inter, sans-serif">Снять все ограничения на 30 минут</button>
      <div style="font-size: 13px; color: {M}">Добавить время сейчас нельзя: идут запретные часы. Запись попадёт в журнал.</div></div>"""
        head = 'Пароль родителя'; sub = 'Сейчас запретные часы (до 07:00)'
    else:
        mid = f"""<div style="display: flex; flex-direction: column; gap: 8px"><span style="font-weight: 600; font-size: 14px; color: {M}">Кому добавить время</span>
      <div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px">{c(dot('#FF6A4A')+'Игры',True)}{c(dot('#3D86FF')+'Соцсети')}{c(dot('#22B573')+'Учёба')}</div></div>
    <div style="display: flex; flex-direction: column; gap: 8px"><span style="font-weight: 600; font-size: 14px; color: {M}">Сколько</span>
      <div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px">{c('+15 мин',plus=True)}{c('+30 мин',True)}{c('+60 мин',plus=True)}</div></div>
    <button style="height: 54px; border-radius: 12px; background: {B}; color: #FFFFFF; border: none; font-weight: 700; font-size: 16px; font-family: Inter, sans-serif">Добавить 30 мин в «Игры»</button>"""
        head = 'Позови родителя'; sub = 'Время добавит только родитель'
    body = f"""<div style="width: 390px; height: 844px; box-sizing: border-box; {dimmed()}; font-family: Inter, sans-serif; color: {I}; display: flex; flex-direction: column; justify-content: flex-end">
  <div style="background: #FFFFFF; border-radius: 24px 24px 0 0; padding: 22px 18px 20px; display: flex; flex-direction: column; gap: 16px">
    <div style="display: flex; flex-direction: column; gap: 4px"><h1 style="margin: 0; font-weight: 700; font-size: 22px">{head}</h1><span style="font-size: 14px; color: {M}">{sub}</span></div>
    <label style="display: flex; flex-direction: column; gap: 6px; font-weight: 600; font-size: 14px; color: {M}">PIN родителя
      <input type="password" value="1234" style="height: 52px; border-radius: 10px; border: 1px solid {L}; padding: 0 14px; font-size: 22px; letter-spacing: 6px; font-family: Inter, sans-serif; color: {I}"></label>
    {mid}
    <a href="#" style="align-self: center; font-weight: 600; font-size: 15px; color: {B}; text-decoration: none; padding: 6px 12px">Отмена</a>
  </div>
</div>"""
    return page(fname, title, body, link='#2552D9', hover='#163A9E')


def main_rules():
    def sec(icon, bg, t, rows):
        r = ''.join(f'<div style="font-weight: 600; font-size: 14px; color: #FFFFFF">{x}</div>' for x in rows)
        return f'<div style="{panel(r=18)}; padding: 12px 14px; display: flex; gap: 12px">{badge(icon,bg,38,22)}<div style="display: flex; flex-direction: column; gap: 4px"><span style="font-weight: 800; font-size: 16px; color: {SUB}">{t}</span>{r}</div></div>'
    body = f"""<div style="{ROOT.replace('height: 844px','height: 1000px')}">
  <div style="padding: 16px; display: flex; flex-direction: column; gap: 10px">
  <div style="display: flex; align-items: center; gap: 10px"><a href="Main.dc.html" aria-label="Назад" style="text-decoration: none; {btn('navy',44,14,18,'padding: 0 14px')}">←</a><h1 style="margin: 0; {outl(25)}">Мои правила</h1></div>
  {sec('game','#FF6A4A','Игры',['Пн–Пт: 1 ч','Сб–Вс: 2 ч'])}
  {sec('msg','#3D86FF','Соцсети',['Пн–Чт: 45 мин','Пт: нельзя','Сб–Вс: 1 ч 30 мин'])}
  {sec('book','#22B573','Учёба',['Каждый день: 2 ч'])}
  {sec('moon','#7B6CFF','Запретные часы',['Пн–Пт: с 21:00 до 07:00','Учёба, звонки и свободные приложения работают'])}
  {sec('pause','#FF9F1A','Перерыв на отдых',['После 45 мин игр и соцсетей — отдых 15 мин','Учёба не считается'])}
  {sec('chart','#E8A200','Копилка',['За каждые 10 мин, которые не потратил, — 5 мин в копилку','Считается в полночь, учёба не считается'])}
  <div style="font-weight: 600; font-size: 13px; color: {SUB}; padding: 0 4px">Сегодня родитель добавил: +15 мин к «Играм»</div>
  </div>
  {actions()}
</div>"""
    return page('MainRules.dc.html', 'Мои правила (прокрутка «Моё время»)', body, h=1000)


def moods():
    S = [('033','Времени много','больше 1 часа',80,'#8DFFC4','#22C47E'),('093','Половина','от 15 мин до 1 часа',45,'#8DFFC4','#22C47E'),('031','Осталось мало','15 минут и меньше',12,'#FFE066','#FFB800'),('048','Время вышло','до завтра',0,'#FFC2A8','#FF6A4A'),('104','Запретные часы','сейчас нельзя',0,'#C9C2FF','#7B6CFF')]
    cards = ''.join(f'<div style="flex: 1; {panel("#132C8A","#3A5DD6",22)}; padding: 12px 12px 16px; display: flex; flex-direction: column; align-items: center; gap: 6px"><img src="{ST[c]}" alt="" style="width: 140px; height: 140px; object-fit: contain"><div style="{outl(18)}; text-align: center">{t}</div><div style="font-weight: 700; font-size: 13px; color: {SUB}; text-align: center">{s} · стикер {c}</div><div style="width: 100%">{bar(p,18,a,b)}</div></div>' for c,t,s,p,a,b in S)
    body = f"""<div style="width: 1000px; height: 360px; box-sizing: border-box; padding: 22px 24px; {BG}; {FAM}; color: #FFFFFF; display: flex; flex-direction: column; gap: 14px">
  <h1 style="margin: 0; {outl(22)}">Талисман на «Моё время» — по группе, где осталось меньше всего</h1>
  <div style="display: flex; gap: 12px">{cards}</div>
</div>"""
    return page('Moods.dc.html', 'Талисман по остатку времени', body, w=1000, h=360)


if __name__ == '__main__':
    for fn in sys.argv[1:]:
        print(globals()[fn]())
