# M2 — бриф domain-слоя (задачи T1–T2 плана 2026-12-06-M2.md)

Всё — чистый Kotlin в `app/src/main/java/ru/atlas404/androidblock/domain/` (пакет `ru.atlas404.androidblock.domain`), **без импорта android.\***, `java.time` можно. Тесты — `app/src/test/java/ru/atlas404/androidblock/domain/`, JUnit 4 (`org.junit.Test`, `org.junit.Assert.*` — только assertEquals/True/False/Null/NotNull/NotEquals, fail; без Rule, Parameterized, Assume). Локальный прогон: `/home/claude/tools/rdomain.sh [ИмяКлассаТеста]` (~15 с). Уже есть `Now(wallMs, elapsedMs)` (в PinLockout.kt), `DayKey`, `ParentMode` — не ломать.

Ожидания в тестах — независимые литералы из docs/GOLDEN_M2.md (минуты/секунды числами), не вычисленные тестируемым кодом. Время в тестах задавать через `LocalDateTime` в зоне `ZoneId.of("Europe/Moscow")` (хелпер в тестах), день недели G-сценариев: «среда» = 2026-12-09, «понедельник» = 2026-12-07, «вторник» = 2026-12-08, «пятница» = 2026-12-11, «суббота» = 2026-12-12, «воскресенье» = 2026-12-13.

## 1. Модель (Model.kt)
```kotlin
enum class GroupKind { GAMES, SOCIAL, STUDY, CUSTOM }   // STUDY — «Учёба»: не закрывается ночью и перерывом, не в копилку
data class GroupDef(val id: Long, val name: String, val kind: GroupKind) { val restricted get() = kind != GroupKind.STUDY }
data class Interval(val pkg: String, val startMs: Long, val endMs: Long) { val ms get() = endMs - startMs }
```

## 2. TrustedClock (R5, R6)
```kotlin
data class ClockAnchor(val wallMs: Long, val elapsedMs: Long, val trustedMs: Long)
data class ClockStep(val trustedMs: Long, val anchor: ClockAnchor, val changed: Boolean)
object TrustedClock { const val JUMP_MS = 120_000L; fun advance(prev: ClockAnchor?, now: Now): ClockStep }
```
- prev == null → trusted = wall, changed = false.
- Та же загрузка (now.elapsed ≥ prev.elapsed): trusted = prev.trusted + (elapsed − prev.elapsed). changed = |(wall − trusted) − (prev.wall − prev.trusted)| ≥ JUMP_MS.
- Перезагрузка (elapsed < prev.elapsed): trusted = max(wall, prev.trusted); changed = wall < prev.trusted − JUMP_MS.
- Новый anchor = (wall, elapsed, trusted).
Тесты: G5 (среда 15:00, часы назад на 14:00 → trusted всё ещё 15:00+, changed; дата вперёд на четверг → trusted среда, changed), обычный ход без перевода (changed=false, дрейф 30 с — false), перезагрузка с часами назад — trusted не уходит назад.

## 3. DayCalendar
```kotlin
object DayCalendar {
  fun dayKey(trustedMs: Long, zone: ZoneId): String               // = DayKey.of
  fun weekday(trustedMs: Long, zone: ZoneId): Int                 // ISO 1..7
  fun dayStartMs(trustedMs: Long, zone: ZoneId): Long             // 00:00 этого дня (trusted)
  fun nextDayStartMs(trustedMs: Long, zone: ZoneId): Long
  /** «Пол» окна UsageStats в настенных часах: начало дня по trusted + сдвиг настенных часов на этот момент. */
  fun floorWallMs(dayStartTrustedMs: Long, wallMinusTrustedMs: Long): Long = dayStartTrustedMs + wallMinusTrustedMs
}
```

## 4. UsageFold (R1) — инкрементная свёртка
```kotlin
data class RawEvent(val ts: Long, val type: Int, val pkg: String?)
object UsageEventType { const val RESUMED = 1; const val PAUSED = 2; const val STOPPED = 23; const val SCREEN_ON = 15; const val SCREEN_OFF = 16; const val KEYGUARD_SHOWN = 17; const val KEYGUARD_HIDDEN = 18; const val SHUTDOWN = 26; const val STARTUP = 27 }
data class FoldState(val fromMs: Long, val currentPkg: String? = null, val currentStart: Long = 0, val closed: List<Interval> = emptyList(),
                     val cursorTs: Long = Long.MIN_VALUE, val cursorKeys: Set<String> = emptySet())
object UsageFold {
  fun start(fromMs: Long): FoldState
  /** Новые события в порядке системы; события с ts < cursorTs и уже виденные на ts == cursorTs (ключ "ts|type|pkg") пропускаются. */
  fun feed(s: FoldState, events: List<RawEvent>, ignore: Set<String>): FoldState
  /** Интервалы на момент nowMs: закрытые + открытый (до nowMs, если screenOnNow), обрезка по [fromMs, nowMs], минус exclude (свои окна поверх). */
  fun intervals(s: FoldState, nowMs: Long, screenOnNow: Boolean, exclude: List<LongRange> = emptyList()): List<Interval>
  fun secondsByPackage(intervals: List<Interval>): Map<String, Long>
}
```
Автомат (одно текущее приложение — разделённый экран: считается последнее вышедшее вперёд): RESUMED p (p ∉ ignore) — закрыть текущее на ts, открыть p; RESUMED p ∈ ignore (своя программа, лаунчеры) — закрыть текущее, не открывать; PAUSED/STOPPED p == текущего — закрыть; SCREEN_OFF, KEYGUARD_SHOWN, SHUTDOWN, STARTUP — закрыть; SCREEN_ON/KEYGUARD_HIDDEN — ничего. Интервал длиной ≤ 0 отбросить (часы). Повтор события (тот же ключ) не удваивает. Вычитание exclude режет интервалы на части.
Тесты: G7 (экран погас на 20 мин — не считается; рабочий стол — время не идёт; Калькулятор 30 мин — только в нём; Учи.ру 40), сеанс через полночь обрезается окном (G4: 23:50–00:20 → в новом дне 20 мин), открытый интервал при screenOnNow=false не считается, отрицательный отброшен, повтор события (подача той же пачки дважды — итог тот же), вычитание своего окна (игра RESUMED 10 мин, из них 2 мин окно поверх → 8 мин), разделённый экран (A RESUMED, B RESUMED без PAUSED A → A до момента B). Свойство (200 случайных последовательностей, java.util.Random(42)): сумма secondsByPackage = сумма длин; интервалы не пересекаются; подача событий одной пачкой и по частям даёт одно и то же.

## 5. TimeLedger — накопитель «использовано» (R6: назад не обнуляет)
```kotlin
data class Ledger(val lastFoldSec: Map<String, Long> = emptyMap(), val usedSec: Map<String, Long> = emptyMap())
object TimeLedger { fun apply(prev: Ledger, foldSec: Map<String, Long>): Ledger }   // used += max(0, fold − lastFold) по каждому пакету; lastFold = fold
```
Тест: свёртка уменьшилась (часы назад) — used не уменьшился; потом снова растёт — прибавляется приращение.

## 6. Budget (R2, R3, R9, R16-взять)
```kotlin
data class GroupToday(val group: GroupDef, val limitMin: Int, val parentBonusMin: Int, val piggyMin: Int, val usedSec: Long) {
  val givenMin get() = limitMin + parentBonusMin + piggyMin
  val remainingSec get() = maxOf(0L, givenMin * 60L - usedSec)
  val closedToday get() = givenMin == 0            // «сегодня нельзя» (R3), бонус открывает (G3)
  val timeUp get() = givenMin > 0 && usedSec >= givenMin * 60L
}
object Budget { fun usedByGroup(usedSecByPkg: Map<String, Long>, pkgToGroup: Map<String, Long>): Map<Long, Long> }
```
Тесты: G1 (лимит 60, 40+20 → timeUp; +15 → given 75, remaining 15 мин; 75 использовано → timeUp), G2 (Minecraft 30 + Roblox 25 = 55 → remaining 5 мин; YouTube не трогается), G3 (пятница: Соцсети лимит 0 → closedToday; +30 → не closed, remaining 30 мин), G6 (бонус среды не переносится: четверг given 60 — бонусы берутся только за свой день; тест на фильтрацию бонусов по dayKey в `Budget.bonusFor(day, groupId, bonuses)` — `data class BonusEntry(val day: String, val groupId: Long, val minutes: Int, val fromPiggy: Boolean)`).

## 7. NightHours (R17)
```kotlin
data class NightInterval(val weekday: Int, val startMin: Int, val endMin: Int)   // endMin ≤ startMin — через полночь; 0..1440
object NightHours {
  /** Конец действующего запрета (с учётом стыкующихся интервалов) или null. waived — даты, на которые родитель снял запрет (R-6: снятие на календарную дату). */
  fun activeUntil(list: List<NightInterval>, now: LocalDateTime, waived: Set<LocalDate>): LocalDateTime?
  /** Ближайшее начало запрета после now (для предупреждений), не дальше 24 ч, с учётом waived. */
  fun nextStart(list: List<NightInterval>, now: LocalDateTime, waived: Set<LocalDate>): LocalDateTime?
  /** Текст «Нельзя с 21:00 до 07:00» для дня — интервалы, начинающиеся в этот день недели. */
  fun todayIntervals(list: List<NightInterval>, weekday: Int): List<NightInterval>
}
```
Тесты G9 (будни 21:00–07:00: среда 20:55 → не активно, nextStart 21:00; 21:00 → activeUntil четверг 07:00; пятница 23:00 → активно до сб 07:00; суббота 23:00 → нет (интервалов на сб нет), но суббота 03:00 → активно (интервал пятницы) до 07:00; снятие на среду: среда 22:00 → нет, четверг 01:00 → да до 07:00), стык двух интервалов (Пн 21:00–24:00 и Вт 00:00–07:00 → activeUntil вт 07:00).

## 8. BreakPlan (R18)
```kotlin
data class BreakConfig(val enabled: Boolean = true, val playMin: Int = 45, val restMin: Int = 15, val resetGapMin: Int = 5)
data class BreakState(val playedSec: Long, val activeUntilMs: Long?, val lastBreakEndMs: Long?)
object BreakPlan {
  /** intervals — интервалы приложений ограничиваемых групп (restricted) за день, любые пакеты; dayStartMs — начало окна. endedEarly — моменты досрочного окончания перерыва родителем. */
  fun compute(intervals: List<Interval>, dayStartMs: Long, nowMs: Long, cfg: BreakConfig, endedEarly: List<Long>): BreakState
  fun secondsToBreak(state: BreakState, cfg: BreakConfig): Long = cfg.playMin * 60L - state.playedSec
}
```
Алгоритм: интервалы отсортировать и слить (перекрытия и стыки). Идти по времени: счёт `run`; если промежуток между концом прошлого и началом следующего ≥ resetGap → run = 0. Внутри интервала: если run + длина ≥ play → перерыв начинается в t = start + (play − run), кончается в t + rest (или раньше — первый endedEarly внутри [t, t+rest)); run = 0; остаток интервала после конца перерыва учитывается заново (время внутри перерыва не считается). В конце: если nowMs − конец последнего интервала ≥ resetGap (и сейчас не играет) → playedSec = 0. cfg.enabled == false → BreakState(0, null, null).
Тесты G10: Minecraft 16:00–16:40 + Roblox 16:40–16:45 → перерыв 16:45–17:00 (activeUntil 17:00 при now 16:50; при now 17:01 — нет и playedSec 0); при now 16:40 secondsToBreak = 300 (предупреждение за 5 мин); экран погас 16:30–16:36 → перерыва в 16:45 нет, следующий — в 17:21; досрочное окончание в 16:50 → в 16:51 нет перерыва; выключено → нет.

## 9. Verdicts (несколько причин сразу — R-5 плана)
```kotlin
enum class Reason { FORBIDDEN, CLOSED_TODAY, TIME_UP, NIGHT, BREAK }
data class Verdict(val reasons: Set<Reason>, val groupId: Long?, val nightUntilMs: Long?, val breakUntilMs: Long?) {
  val allowed get() = reasons.isEmpty()
  /** Заголовок окна: FORBIDDEN > TIME_UP/CLOSED_TODAY > NIGHT > BREAK. */
  val main: Reason?
  /** Копилка не поможет: есть NIGHT или BREAK или FORBIDDEN. «+N» не поможет: NIGHT, BREAK, FORBIDDEN. */
  val piggyHelps: Boolean; val bonusHelps: Boolean
}
data class VerdictInput(val pkg: String, val protected: Set<String>, val blocked: Set<String>, val pkgToGroup: Map<String, Long>,
  val groups: Map<Long, GroupToday>, val nightUntilMs: Long?, val breakUntilMs: Long?, val parentMode: Boolean)
object Verdicts { fun of(i: VerdictInput): Verdict }
```
Защищённый (i.protected или ProtectedApps.ALWAYS) или parentMode → пустой набор. blocked → {FORBIDDEN}. Не в группе → пусто. Иначе: closedToday → CLOSED_TODAY; timeUp → TIME_UP; restricted и nightUntil → NIGHT; restricted и breakUntil → BREAK.
Тесты: «Учёба» ночью и в перерыв — пусто, но по своему лимиту — TIME_UP; защищённый в группе — пусто; время вышло + ночь 08:30–13:30 → main TIME_UP, оба в наборе, piggyHelps=false; время вышло + перерыв → piggyHelps=false; только TIME_UP → piggyHelps и bonusHelps; parentMode — пусто.

## 10. Warnings (R4, FR-14, R-4)
```kotlin
enum class WarnKind { LIMIT, NIGHT, BREAK }
data class Warning(val kind: WarnKind, val groupId: Long?, val thresholdMin: Int, val secondsLeft: Long, val key: String)
object Warnings {
  /** fgGroup — группа приложения на экране (null — не из группы/защищено). firstMin — настройка «первое предупреждение» (по умолчанию 5), второе всегда 1. fired — уже показанные ключи. */
  fun due(fgGroup: GroupToday?, secondsToNight: Long?, secondsToBreak: Long?, firstMin: Int, fired: Set<String>, day: String): List<Warning>
}
```
- LIMIT: только если fgGroup != null и не closedToday; left = remainingSec; ключ `"$day:L:${groupId}:${givenMin}:$thr"`. Если 0 < left ≤ 60 → порог 1 (и ключ порога firstMin считается показанным — вернуть оба ключа? нет: вернуть одно предупреждение порога 1; вызывающий добавит в fired оба ключа — дать в Warning поле `alsoMark: List<String>`). Если 60 < left ≤ firstMin·60 → порог firstMin.
- (R-5) Вердикт ниже несёт все причины; здесь не влияет.
- NIGHT: только если fgGroup restricted; left = secondsToNight; ключ `"$day:N:${nightStartEpochMin}:$thr"` — передавать в функцию вместо secondsToNight пару (startMs, left)? Упростить: ключ `"$day:N:$thr"` + время начала в минутах суток. Решай сам, лишь бы ночь после снятия на дату не предупреждала и не повторялась в тот же вечер.
- BREAK: только если fgGroup restricted; left = secondsToBreak; ключ `"$day:B:${номер перерыва дня}:$thr"` (передать номер — число завершённых перерывов дня).
Тесты: G1 (55 мин использовано, на экране Roblox → порог 5; повторный вызов с fired — пусто; 59 мин → порог 1; после +15 (given 75) при 70 использованных → снова порог 5 — новый ключ), G2 (сразу 55 → 5), перескок с 6 мин сразу на 30 с → только порог 1, не на экране группы → пусто, G9 (20:55 в Roblox → NIGHT 5; 20:59 → NIGHT 1; в Учи.ру → пусто), G10 (16:40 → BREAK 5).

## 11. Piggy (R16)
```kotlin
data class PiggyDay(val group: GroupDef, val limitMin: Int, val parentBonusMin: Int, val usedSec: Long)   // бонусы родителя за день (без взятого из копилки)
object Piggy {
  /** Начисление за прошедший день: N × (Σ по restricted-группам с limit > 0 max(0, limit·60 + parentBonus·60 − usedSec) div 600). Взятое из копилки не считается. 0, если таких групп нет или accountingOk=false. */
  fun accrual(days: List<PiggyDay>, perTen: Int, accountingOk: Boolean = true): Int
  sealed interface Take { data object Ok : Take; data class NotEnough(val balance: Int) : Take; data class Night(val untilMs: Long) : Take; data object Break : Take; data object WrongGroup : Take }
  fun canTake(amount: Int, balance: Int, group: GroupDef, nightUntilMs: Long?, breakUntilMs: Long?): Take
  /** Варианты 15/30/60 и «Всё» — доступность по балансу. */
  fun options(balance: Int): List<Pair<Int, Boolean>>   // (минуты, доступно); «Всё» = balance, если balance > 0
}
```
Использованное в минутах — `usedSec / 60` с округлением вниз? Нет: неистраченное = given·60 − used (сек) → div 600 (целые десятки минут). Тесты G8: Игры 60/35, Соцсети 45/45 → 10; взял 30 из копилки и не потратил — к начислению не прибавляется; accountingOk=false → 0; Учёба не считается; все лимиты 0 → 0; perTen 5; canTake: 30 при 45 → Ok; 60 при 45 → NotEnough(45); ночью → Night; в «Учёбу» → WrongGroup; в перерыв → Break.

## 12. Categorize (R12)
```kotlin
object Categorize {
  /** category — ApplicationInfo.category (GAME=0, AUDIO=1, VIDEO=2, IMAGE=3, SOCIAL=4, NEWS=5, MAPS=6, PRODUCTIVITY=7, UNDEFINED=-1); isGame — устаревший флаг FLAG_IS_GAME. null — оставить «Свободно». */
  fun suggest(pkg: String, category: Int, isGame: Boolean): GroupKind?
  val MESSENGERS: Set<String>   // org.telegram.messenger, org.thunderdog.challegram, com.whatsapp, com.viber.voip, ru.oneme.app, com.vk.im, com.discord, com.skype.raider, com.google.android.apps.messaging, ru.sotaconnect? (VPN не трогаем — категория не та)
  val KNOWN_SOCIAL: Set<String> // com.google.android.youtube, video.like, com.zhiliaoapp.musically, com.ss.android.ugc.trill, com.vkontakte.android, ru.rutube.app, tv.twitch.android.app, com.instagram.android, com.pinterest, com.snapchat.android, ru.vk.store? (нет — магазин), com.google.android.apps.youtube.kids
}
```
Порядок: MESSENGERS → null; KNOWN_SOCIAL → SOCIAL; category GAME или isGame → GAMES; SOCIAL или VIDEO → SOCIAL; иначе null.

## 13. TimeText (формат, ТЗ 8.0)
```kotlin
object TimeText {
  fun minutes(m: Int): String          // 0 → "0 мин", 45 → "45 мин", 60 → "1 ч", 85 → "1 ч 25 мин", 120 → "2 ч"
  fun seconds(s: Long): String          // по минутам с округлением вверх для остатка: 1195 с → "20 мин", 30 с → "1 мин" (используется для «осталось»)
  fun countdown(s: Long): String        // 59 → "0:59", 899 → "14:59", 3600 → "60:00"
  fun minuteWord(n: Int): String        // 1 минута, 2 минуты, 5 минут, 11 минут, 21 минута, 22 минуты
  fun hhmm(t: LocalTime): String        // "07:00"
}
```

## 14. Mascot
```kotlin
object Mascot { fun of(groups: List<GroupToday>, nightActive: Boolean): String }   // коды стикеров
```
nightActive → "104". Среди групп с givenMin > 0: если у всех remaining 0 (или групп нет) → "048"; иначе минимальный remaining > 0: > 60 мин → "033", > 15 мин → "093", иначе "031". Только restricted-группы? — все группы с given > 0, кроме «Учёбы», если есть хоть одна другая (талисман про игры).

## 15. Golden-тесты одним файлом GoldenM2Test.kt
Сценарии G1–G10 через сборку: события → UsageFold → TimeLedger → Budget/Verdicts/Warnings/Night/Break/Piggy. Названия тестов `g1_…`. Пакеты: Minecraft "com.mojang.minecraftpe", Roblox "com.roblox.client", YouTube "com.google.android.youtube", Likee "video.like", Учи.ру "ru.uchi.app", Калькулятор "com.android.calculator2". Группы: 1 Игры GAMES, 2 Соцсети SOCIAL, 3 Учёба STUDY; лимиты из таблицы GOLDEN_M2.md.
