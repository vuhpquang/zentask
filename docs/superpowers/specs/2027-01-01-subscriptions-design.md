# Subscriptions: what renews, what it costs, what to cancel

Date: 2027-01-01 · Status: approved by the owner the same day (last section), being built piece by piece ·
Canvas: https://claude.ai/artifact/A9RShk3NejwPFfCKFLSbkx (direction **C**, round 2, approved by the owner; the older pages are kept for comparison).
Where this text and the canvas differ the canvas wins; corrected to it on 2027-01-01

## Why

The owner pays for about ten services and wants to know before each one renews, which one to stop, and, second to that, what they cost. The twelve points are in `docs/backlog.md` (2027-01-01) and are all in. Subscriptions becomes the fourth main page; Rewards moves to
the tools.

## Goals

1. No renewal, end of a trial or expired card comes as a surprise: a notification before it on every device, each with its own switch, and
   none that is out of date: what was paid, moved or cancelled on one device goes away on the others at their next sync.
2. Every payment is on record without typing anything for the ones that pay themselves, and can be put right when it went otherwise.
3. Adding one takes one line of text, with or without an amount.
4. Money is the quiet part: an amount is optional everywhere, and what it adds up to in a month and a year is one small line at the foot of the page.

## Not goals

- Reading bank accounts, mail or receipts. ZenTask never asks for a card number and refuses to keep one.
- Cancelling for the owner: it opens the service's own page.
- Exchange rates and conversions: there is one currency, and nothing is asked of anyone for it.
- Budgets, categories, charts over years. Windows, Linux and the watch (they keep the records, they don't show them).

## Screen rules

From `.claude/rules/design.md` and the habits overhaul: icon + title, a second line for data only, one (i) at most, no emoji, drawn icons.
A service shows one of ZenTask's drawn icons or its first letter on a toned tile, never its logo. The details panel stays in every view.

## Data

An amount is a whole number of **thousandths** (`Long`), without a currency: 260,000 ₫ = `260000000`, 9.99 USD = `9990`. Three decimals is the
most any currency has (KWD), so the same number is right for all of them, and picking another currency changes no record (see Currency).
One amount is at most 9,999,999,999, so an amount times the days of four years fits in a `Long` (tested at the limit). No amount is `null`,
never 0. Days are `yyyyMMdd` integers without a zone, times are epoch milliseconds, as everywhere.

Names below are file and wire format: add, never rename. Deleting is the `deleted` field, as for every entity.

| Entity | Id | Fields | Written by |
|---|---|---|---|
| `subscription` | random | `name`, `iconId`, `tone`, `note`, `cancelUrl`, `cardId`, `trialEnds`, `trialRemind`, `cancelledOn`, `usableUntil`, `askEvery`, `keptOn`, `sortOrder` | apps, MCP |
| `subTerm` | `term_<subId>_<from>` or `term_<subId>_p<due>` | `subId`, `from`, `amount` (null = not given), `every`, `unit` (`day`, `week`, `month`, `year`, `none` = a pause), `day` (1 to 31), `pays` (`auto`, `hand`), `counts` (`due`, `paid`) | apps, MCP |
| `subPayment` | `pay_<subId>_<due>` | `subId`, `due`, `state` (0 none, 1 paid, 2 failed, 3 skipped), `paidOn`, `amount` (null = the term's), `cardId` | apps, MCP |
| `subPerson` | random | `subId`, `name`, `part` (null = equal), `paidUntil` | apps, MCP |
| `payCard` | random | `name`, `tone`, `expires` (`yyyyMM`, null for a wallet or a bank), `archived` | apps, MCP |
| Preference `subscriptions.currency` | | the currency's ISO code | apps |
| Preference `subscriptions` | | every other setting below | apps |

- **A term** is "this price, every so often, from this day until the next term starts". A new price, plan or date is a new term, so the
  price history is the list of terms whose amount changed. Nothing is overwritten.
- **An amount is optional.** A subscription without one renews, reminds, is paid, shared and cancelled like the others and is left out of totals. A
  price given later fills the dates that had none (`setPrice`).
- **A payment that made itself is not stored.** It follows from the terms, like coins follow from check-ins. Only what a person did is a
  record: Paid, another amount, failed, skipped. So no device has to "write today's payments", two devices can't write them twice, and a
  device that was off for a month changes nothing when it comes back.
- **Cards by name only.** A name with four or more digits in a row (spaces, dots and dashes don't count) is refused in the editor, in the
  one-line entry and by the MCP tools: "Use a name, not a number".
- **Settings are one new Preference**, not new fields in `notifications` or `calendar.view`: an older app saves those whole and would drop
  fields it doesn't know. The currency has its own, so that saving another setting on a device that hasn't heard of it yet can't take it away.

### Currency

One for all of Subs, a synced setting, picked before anything else.

- **Until it is picked** the page shows nothing but that choice: five of them, the currency of the device's region first, and a search field that finds
  every other one by its name, code or sign ("kr", "won"). Every other way in waits for it: the one-line entry, the widget ("Pick a currency", opens the page), and the MCP tools, which
  answer that it has to be picked in the app first. A device that has just signed in syncs before it asks.
- A single subscription has no currency of its own.
- **Changing it** (Settings) converts nothing: every amount keeps its number, and the question "Change to US dollar?" says so with one of the owner's own amounts:
  "Amounts keep their numbers. 260,000 ₫ becomes $260,000." Nothing is asked while there is no amount. Changing it back gives exactly what was there. 9.99 stays 9.99 even in a
  currency without decimals; only what is typed new has to fit the currency.
- Two devices that pick different ones while apart end up with the one picked last.

### When it renews

| Case | Rule |
|---|---|
| Monthly on the 31st | `day` = 31: 31 Jan, 28 Feb, 31 Mar, 30 Apr |
| Every N months | the same, N months on |
| Yearly on 29 Feb | 28 Feb, and 29 Feb in leap years |
| Every N weeks or days | first day + 7N or N days, n times |
| A new price, plan or date | a new term from that day; the old term's dates stop the day before |
| Next date moved later, renewed after a while | a pause (`unit` = `none`) from the old date until the new term, so the time in between has no dates |
| Added today | the list starts at the next date given. Nothing is invented for the past |

### Paid, late, failed, corrected

| What happens | Pays itself (`auto`) | By hand (`hand`) |
|---|---|---|
| The day comes | Counts as paid that day | Due today; from tomorrow **late**, until Paid |
| Paid | Can be pressed early: recorded, next date stands | Records day (today, can be changed) and the plan's amount, if it has one; never asks for it. The next date moves on |
| Another amount | Afterwards, on the payment: what was really taken | the same |
| It failed | `failed`: shows under "Needs you" until Paid or Skip | — |
| Skip | This date costs nothing | the same |
| Undo | `state` 0 | the same |
| Several dates missed | — | The oldest first, "3 late"; Paid all in the menu |

Paying late by hand doesn't move the schedule (`counts` = `due`). For a service that starts again from the day it is paid (`paid`, a gym),
Paid also writes the term `term_<subId>_p<due>` that starts one period after `paidOn`, or after the due day when it is paid early, so nobody
loses the days they had left. While one is late the next date isn't known and none is shown. Dates therefore always come from terms alone, and two
devices that both press Paid for one date meet in the same two records.

### Trial, cancelled, ended

- **Trial:** `trialEnds` is the day of the first charge; the first term starts there. Until then it costs 0 in the totals and shows "Free
  until". It becomes a normal subscription by itself. `trialRemind` is `"<days>@HH:mm"` (as countdowns have), null = the setting.
- **Cancelled:** two steps, because ZenTask can't do the first: **Open <service>'s page**, then **I cancelled it** (`cancelledOn`, and
  `usableUntil` = the next date, changeable). No dates after that, no cost; it sits under Cancelled as "Usable until", and as "Ended" from that day on.
  Renew takes both away and starts a term.
- **Cancel pages:** a table in the app for well-known services (name → drawn icon or letter, tone, cancel page), each link
  opened by hand once before a release. The editor can hold another link. Only `https` links are opened.
- **Delete** says what goes: payments, prices, the people on it.

### Money

- It comes last: the month and the year are one small line at the foot of the page ("2.6M ₫ a month · 31.4M ₫ a year", nothing about what is left), and
  no line at all while nothing has an amount.
- An amount is written the way its currency is: "260,000 ₫", "$9.99", "129 kr", "1.250 KWD".
- Per year = amount × dates in a year: 12/N months, 1/N years, 1461/(28N) for weeks, 1461/(4N) for days, as exact fractions. Per month = per
  year ÷ 12, so a yearly plan is spread over its months. Rounded once, at the end, to what the currency can show.
- "Left this month" is only in the MCP answer: real dates and real amounts, nothing spread. No screen and no notification says it.
- Trials count 0 until they end, cancelled ones 0, those without an amount are left out.
- **Shared:** the totals count the owner's part. The charge itself shows whole ("260,000 ₫ · my part 65,000 ₫").

### Sharing

`part` null = equal share of what the fixed parts leave, in the currency's smallest unit; the owner gets the rest of the division, so parts always add up
to the price. When another amount was really taken, it is shared the same way: fixed parts stay, the rest is split again.
`paidUntil` is the last date a person has paid for; they owe one part for each date after it up to today ("Owes 130,000 ₫", without an amount "Owes 2
payments"). "Paid" on a person sets it to the newest date, "3 months ahead" works the same way. Pressing twice changes nothing. Names only, no
contact data.

### Still using it?

**Every 3 months**, adjustable: monthly asking becomes noise, half a year lets six payments go by. Choices: Off, 1, 2, 3, 6, 12 months;
one subscription can differ (`askEvery`). The question comes 3 days before the next renewal once the time is up, so "no" still saves that
payment; for a yearly plan once, 30 days before. At most one a day. **Keep** sets `keptOn`, **Cancel…** opens the two steps.

## Notifications

Planned in `NotificationPlanner` with the rest (`PlannedReminder.kind` = `sub`, `subSummary`, `subAsk`), so the limit of 60 and the order
stay shared. Ids come from the thing and its date (`zt.b.<subId>.<due>.<lead>`), so planning again replaces, never adds.

| Notification | Default | Buttons |
|---|---|---|
| Renews soon | 1 day before, 9:00; yearly 7 days before | Paid (by hand), Open |
| By hand: due, late | on the day, then once a day until paid | Paid, Tomorrow |
| Trial ends | 1 day before, 9:00; day and time changeable per trial, the default in Settings | Keep, Cancel… |
| Still using it? | every 3 months (above), 9:00 | Keep, Cancel… |
| Card expires | 30 days before the end of its month, "4 to move" | Open |
| Month summary | on the 1st, 9:00 | Open |

- **The month summary says first what renews this month ("12 renew in February") and what needs an answer**, cards too, then each price that rose last month,
  and ends with the totals of the last two months ("January 2.4M ₫ · December 2.1M ₫"); nothing about what is left to pay. The short form says
  "Netflix went up", the long one (Android, opened) "220,000 → 260,000 ₫". A rise is a new term with a higher amount for the same period. Without
  amounts the money lines are not there. Its words are one function in the shared core, `SubSummary`, for both apps and MCP.
- **Renewals of one day are one notification** ("3 renew tomorrow"); the amount stands behind it, when there is one (the sum only when all of them have one).
  Two that would ask "Still using it?" on one day ask together. By hand, each has its own on the day and after it: it carries the button.
- "Daily until paid" off = only on the day itself. A trial nobody answered is not announced a second time as a renewal; once kept it is one like any other.
- **Every device rings by default** (owner). Each device plans for itself, as for tasks and habits. Each has its own switch, "Notify on this
  device", on everywhere at first, kept on that device and never synced: off on the tablet leaves the phone and the Mac as they are.
- **No stale ones.** Just before it shows one, a device syncs (Android 5 s at most; the Mac, which can't look again when the system shows one, 20 s before) and looks again: paid, cancelled or moved meanwhile = nothing
  shows. Offline it shows what it knows. Paid, moved or cancelled on one device takes the notification away on the others, shown or still
  planned, at their next sync. One id per thing and date makes that possible: every device knows which one to take away.
- On the lock screen amounts follow the system's "hide sensitive content".

### Settings → Subscriptions (both apps)

Notify on this device (on, per device) · Renewals (off, on the day, 1, 2, 3, 7 days before), Yearly renewals, Time, By hand (every day until paid, or only on the
day), Free trials, Still using it?, Cards, Month summary (off, day, time) · Show on Today, Show in Calendar · Currency, the last row.

## Where it shows

### The page

Direction C of the canvas: **Needs you** (late, failed, trial ending, still using it?, card expiring), **Next 7 days**, **Later**,
**Cancelled** (folded: usable until, then ended, each with Renew). The month and the year are one small line at the very foot, not the head of the page. The groups, the words and the amounts are one function in the shared core, `SubBoard`, so Mac and Android can't differ: a trial needs you from
3 days before it ends (or from its own reminder, if that is earlier) until Keep, "Next 7 days" is today and the six after it as in the task
lists, a card shows from 30 days before the end of its month while something running is paid with it. Who owes shows in the details of the one they share. Detail column on the Mac and from 840 dp on tablets, a page
on the phone. Directions A and B change the order, not the data.

**Paid is on every row, at the left**, in the list, on Today and in the details:

| Sign | Means | A press |
|---|---|---|
| Ring | by hand, not paid yet (overdue colour once late) | Paid, with Undo |
| Repeat sign | pays itself on its day | Paid now, Another amount, It failed |
| Check | paid | Not paid, Another amount, Another day, It failed |

Rows under "Needs you" have their answers as buttons instead (Paid, Skip, Keep, Cancel…), so nothing is there twice.

### Today

A card **Renewals** under Schedule, only on days that have one. By hand: an open ring; **ticking it = Paid**, with Undo, the same call as the
button on the page. Pays itself: a check already there on its day; unticking asks what happened (not paid, failed, another amount, another day). Late
ones stay there in the overdue colour. They are not tasks: no count, streak, daily goal or coins, and Overdue → "Move to today" leaves them.

### Calendar

All-day entries (`kind = "subscription"`) on every coming date in view, in one fixed colour, late and failed ones in the overdue colour; a switch next to Habits
and Countdowns, the same as the one in Settings. A press opens a small card: Paid (or Not paid, Skip) and Open. Read-only: dragging would change a price plan by accident. The CalSlide feed stays as it is.

### Widgets

No amounts on any of them. Before a currency is picked they say "Pick a currency" and open the page. Mac `zentask.subs` S (the next one) and M (how many need you,
and the next three, late ones first); Android `SubscriptionsWidget` from 2 × 2, resizable. By-hand
ones have a ring: the press goes through `widget-inbox/` (new kind `subscription`, the state wanted plus the due day) on the Mac and
`TodayWidget.answer` on Android. New optional fields in `widget.json`, no new `version`.

### Search, Pulse

Search finds subscriptions by name (`SubCenter.find`), without accents, running ones first. New ids in both apps: `subscriptions` (area), `subscription_detail`, `subscription_editor`,
`subscription_add` (one line), `subscription_cancel`. No names, no amounts.

## One line of text

`SubscriptionParser` in shared, with the date words of `QuickAddParser`. Recognised words are washed and land in the tiles below the
field, as on the new-task card; the tiles win when changed by hand.

With ₫ picked:

| Typed | Becomes |
|---|---|
| `Netflix 260k ngày 14 hằng tháng` | Netflix · 260,000 ₫ · monthly · next 14 Jan |
| `Netflix ngày 14 hằng tháng` | Netflix · monthly · next 14 Jan: complete without an amount |
| `Claude $20 monthly on the 3rd` | Claude · monthly · next 3 Jan, no amount, and "$20" is reported as not being in ₫ |
| `Adobe 1tr2 mỗi năm 20/3` | Adobe · 1,200,000 ₫ · yearly · next 20 Mar |
| `Office 365 1.499.000đ hằng năm` | Office 365 · 1,499,000 ₫: the last number with a unit is the price |
| `Gym 450k every 4 weeks by hand` | by hand, every 4 weeks |
| `Spotify free until 20/1 then 59k` | trial until 20 Jan, then 59,000 ₫ monthly |

Amounts: `k`, `nghìn`, `tr`, `triệu`, `1.499.000` and `1,499,000`, with or without the picked currency's sign, word or code (`đ`, `vnd`; `$`, `usd`).
Missing: monthly, from today, no amount.

**Another currency's sign** is never taken as a number in silence: the words leave the name, the amount stays empty and the result carries them
(`foreign`), so the app can ask for it ("How much is $20 in ₫?", `foreignQuestion`; leaving it empty adds it without an amount). `$` is the picked one when that is any dollar, `¥` for JPY and CNY; `US$`, `S$`,
`A$` mean what they say. In an amount field such a text is no amount.

## MCP

`list_subscriptions` (or one of them in full), `create_subscription` (one line or fields), `update_subscription` (also keep and renew), `mark_subscription_paid` (`due`,
`paid_on`, `amount`, `failed`, `skip`, `undo`; without `due` the oldest open one, else the next, for one that pays itself the last), `cancel_subscription`, `delete_subscription`, `summarize_subscriptions` (what renews and needs an
answer, then month, year, what went up, who owes). The same shared actions as the apps, audited, Asia/Ho_Chi_Minh. Amounts are in the picked
currency; until it is picked every tool answers that the owner has to do that in the app, and no tool can pick or change it. An amount in
another currency is refused, in a one-line entry left out and said. A card number in any text field is refused. Deleting follows the existing rule: only when the
owner asks for it.

## Rewards becomes a tool

| | Mac | Android |
|---|---|---|
| Main pages | Today, Calendar, Habits, **Subscriptions ⌘9**, Lists | Today, Calendar, Habits, **Subscriptions**, Lists; Ctrl+4 on a tablet |
| Tools | **Rewards ⌘8**, Countdown, Focus, Matrix | the same, as tiles in Lists, icons in the tablet's rail |
| Hidden | `features.rewards`, Settings → Look | `tabs.hidden` keeps the name `Rewards`: a tab that was hidden stays hidden as a tile |
| Kept | `main.area` value `rewards`, Pulse id `rewards`, every stored key | the same; widgets' and links' `Rewards` opens `tool:Rewards` |

Nobody loses the way on the first start:

- An app that was left on Rewards opens on Rewards, in its new place.
- The coin pill on Habits opens it as before. Where Rewards is hidden on Android the pill goes with it, as today.
- Search finds "Rewards". The release's What's New has it in its first line.
- The name under the icon is short: **Subs** on the rail and the phone's tab, "Subscriptions" as the page's title. Measured: "Subscriptions"
  takes 76 dp at 12 sp, a tab on a 360 dp phone is 72 dp, a rail item on the Mac is 60 pt.

## Sync, conflicts, older apps

- Everything merges per field by clock, like the rest. Fields that only make sense together are stamped together (`put(…, force = …)`):
  `state` + `amount` + `paidOn` + `cardId`; `cancelledOn` + `usableUntil`; a term's whole content.
- Phone and Mac both press Paid = one record. Paid here and failed there = the later press wins, both stay correctable. A price changed on
  both on the same day = one term, the later one wins; on different days = two terms, both true.
- **Older apps** keep records they don't know (`ZenStoreTest.unknownEntityAndUndecodableRecordAreKept`), show nothing, lose nothing. After
  the update the data is already in their own database.
- **A newer app on an older server** is the trap: the server refuses unknown entities, the app parks the change and doesn't send it again
  until it is edited. So the server goes first, and the apps send parked `bad_request` changes once more at each start (also covers going
  back to the old server). New, with its own test.
- Watch and Windows/Linux keep the records without showing them.

## Server deploy, on live data

No table changes: `records` holds any entity. New: the entities in `EntityTypes` and the MCP tools. No job, no request to anyone. Before `scripts/deploy.sh`:

1. `:shared:allTests :server:test` green; the server of today started on a **copy** of made-up data, then the new one on the same copy: same number
   of records, same highest version.
2. Backup on vps1 (`docs/setup-guide.md` §2.4): `zentask.db` and `mcp.db` with SQLite's `.backup`, each must print `ok`; the compose file;
   `docker tag zentask-api:latest zentask-api:previous`.
3. Deploy, then: `/health` shows the new version, an existing device syncs, the record count is not lower, the log is clean.
4. Back out: the compose file and the `previous` image. Records written meanwhile stay in the database and are served again after the next
   deploy; don't restore the database unless it is damaged, or changes made since are lost.

## Build order

Each piece is tested alone, and can go out alone. One release after the last, as for every app with several jobs.

| | Piece | Done when |
|---|---|---|
| 1 | **Shared core**: models, currency and amounts, `SubSchedule`, `SubBoard`, `SubTotals`, `SubSummary`, `SubscriptionActions`, `SubscriptionParser` | tests below, no screen. **Done 2027-01-01** |
| 2 | **Server**: entities, MCP tools, parked changes sent again. Deploy | deploy checks above. **Live 2027-01-01** (server 1.0.0) |
| 3 | **Mac**: Rewards moves, the currency choice, the page, details, one-line entry, Paid and correct | snapshots against the canvas, light and dark |
| 4 | **Android**: the same on phone and tablet | emulators at 360 dp, 412 dp, 1280 dp, font 1.3 |
| 5 | **Today, Calendar, notifications, month summary, Settings** on both | two devices: both ring, Paid on one takes the other's away at its next sync, the switch silences only its own device |
| 6 | **Trials, cancel and its pages, sharing, cards, still using it?** on both | each has its notification |
| 7 | **Widgets, Search, docs, README, portfolio text**, then the release | design-check, preview on the Mac |

1 and 2 come first in this order; 3 and 4 can run side by side; 5 and 6 need both.

## Tests

- **Schedule:** 31st over a year and a leap year, 29 Feb, every 2 weeks and 3 months over New Year, a term that ends on a due date, `counts` =
  `paid` twice in a row, 200 years don't loop.
- **Money:** the limit doesn't overflow, one rounding, parts add up, currencies with 0, 2 and 3 decimals, another currency and back changes no number.
- **Without an amount:** every action and every group works, totals leave it out, a price given later fills the dates.
- **No currency yet:** an empty page, no line read, nothing created, every MCP tool says so.
- **Two devices** (in `sync/`): Paid on both, Paid against failed, two prices on one day, undo against Paid, offline for three months, two
  currencies picked while apart.
- **Older app:** the new entities survive its save, its settings save, `markAllPending` and the update. Parked changes go out once the server
  knows them, once.
- **Parser:** the table above and its English and Vietnamese variants, without an amount, other currencies' signs, names with numbers, card numbers refused.
- **Planner:** ids stable over replans, one per day for several, nothing for cancelled, the 60 limit with habits and tasks, daily until paid
  stops, the month summary begins with what renews.
- **Rewards:** every old `main.area`, `zen.view.area`, `tabs.hidden` and `openArea` value lands on a page that exists.

## Decided here, not asked

Auto payments are not stored. Totals spread yearly plans; "still to pay" doesn't. Late by hand keeps its dates. No categories and no budget.
Renewals are not tasks. The calendar doesn't let them be dragged. Cards have names and a month.
Amounts are kept in thousandths without a currency. Of two currencies picked at once the later one wins. "Paid" keeps the plan's amount of that day, so a
price changed later doesn't rewrite it.

## Decided by the owner, 2027-01-01

1. Direction **C**, by what needs doing now.
2. Name on the tab: **Subs**. "Subscriptions" stays the page's title.
3. **Every device notifies by default**, each with its own switch ("tất cả device (default), có thể setting"). Only the phone was the
   recommendation.
4. **No exchange rate at all**, decided the same afternoon and replacing the daily rate agreed before: "Bỏ tỉ giá đi. Cho chọn Currency trước khi sử
   dụng. Vì app này ko tập trung vào tiền. Tiền chỉ là phụ thôi." So: one currency for all of Subs, picked before the first use; an amount is
   optional; money is the quiet part of the page and of the month summary.
5. "Still using it?" **every 3 months**, adjustable.
