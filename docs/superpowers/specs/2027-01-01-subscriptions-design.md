# Subscriptions: what renews, what it costs, what to cancel

Date: 2027-01-01 · Status: approved by the owner the same day (last section), being built piece by piece ·
Canvas: https://claude.ai/artifact/A9RShk3NejwPFfCKFLSbkx (direction **C**, with its detail boards; A and B are kept for comparison)

## Why

The owner pays for about ten services in two currencies and wants to know before each one renews, what they all cost, and which one to
stop. The twelve points are in `docs/backlog.md` (2027-01-01) and are all in. Subscriptions becomes the fourth main page; Rewards moves to
the tools.

## Goals

1. No renewal, end of a trial or expired card comes as a surprise: a notification before it on every device, each with its own switch, and
   none that is out of date: what was paid, moved or cancelled on one device goes away on the others at their next sync.
2. One honest number per month and per year, in VND, whatever the currency and the period.
3. Every payment is on record without typing anything for the ones that pay themselves, and can be put right when it went otherwise.
4. Adding one takes one line of text.

## Not goals

- Reading bank accounts, mail or receipts. ZenTask never asks for a card number and refuses to keep one.
- Cancelling for the owner: it opens the service's own page.
- Budgets, categories, charts over years. Windows, Linux and the watch (they keep the records, they don't show them).

## Screen rules

From `.claude/rules/design.md` and the habits overhaul: icon + title, a second line for data only, one (i) at most, no emoji, drawn icons.
A service shows one of ZenTask's drawn icons or its first letter on a toned tile, never its logo. The details panel stays in every view.

## Data

Money is a whole number of the currency's smallest unit (`Long`) plus the ISO code: 260,000 ₫ = `260000 VND`, 20 USD = `2000 USD`. The
number of decimals comes from a small table (VND, JPY, KRW 0; most 2; KWD 3). One amount is at most 9,999,999,999 units, so an amount times
a rate fits in a `Long` (tested at the limit). Days are `yyyyMMdd` integers without a zone, times are epoch milliseconds, as everywhere.
The home currency is VND, a constant.

Names below are file and wire format: add, never rename. Deleting is the `deleted` field, as for every entity.

| Entity | Id | Fields | Written by |
|---|---|---|---|
| `subscription` | random | `name`, `iconId`, `tone`, `note`, `cancelUrl`, `cardId`, `trialEnds`, `trialRemind`, `cancelledOn`, `usableUntil`, `askEvery`, `keptOn`, `sortOrder` | apps, MCP |
| `subTerm` | `term_<subId>_<from>` or `term_<subId>_p<due>` | `subId`, `from`, `amount`, `currency`, `every`, `unit` (`day`, `week`, `month`, `year`, `none` = a pause), `day` (1 to 31), `pays` (`auto`, `hand`), `counts` (`due`, `paid`) | apps, MCP |
| `subPayment` | `pay_<subId>_<due>` | `subId`, `due`, `state` (0 none, 1 paid, 2 failed, 3 skipped), `paidOn`, `amount`, `currency`, `cardId` | apps, MCP |
| `subPerson` | random | `subId`, `name`, `part` (null = equal), `paidUntil` | apps, MCP |
| `payCard` | random | `name`, `tone`, `expires` (`yyyyMM`, null for a wallet or a bank), `archived` | apps, MCP |
| `exchangeRate` | `rate_<CUR>_<yyyyMM>` | `currency`, `rate` (₫ for one unit, decimal text), `day`, `source` | **server only** |
| Preference `subscriptions` | | every setting below | apps |

- **A term** is "this price, every so often, from this day until the next term starts". A new price, plan or date is a new term, so the
  price history is the list of terms whose amount or currency changed. Nothing is overwritten.
- **A payment that made itself is not stored.** It follows from the terms, like coins follow from check-ins. Only what a person did is a
  record: Paid, another amount, failed, skipped. So no device has to "write today's payments", two devices can't write them twice, and a
  device that was off for a month changes nothing when it comes back.
- **Cards by name only.** A name with four or more digits in a row (spaces, dots and dashes don't count) is refused in the editor, in the
  one-line entry and by the MCP tools: "Use a name, not a number".
- **Settings are one new Preference**, not new fields in `notifications` or `calendar.view`: an older app saves those whole and would drop
  fields it doesn't know.

### When it renews

The n-th date is always counted from the term's first day, never from the date before, so it can't drift. "Today" is the device's zone
(MCP: Asia/Ho_Chi_Minh); the dates themselves have none, so travelling moves nothing.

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
| Paid | Can be pressed early: recorded, next date stands | Records day (today, can be changed) and amount; the next date moves on |
| Another amount | Payment with that amount, also in another currency (what the bank really took in ₫) | the same |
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
- **Cancel pages:** a table in the app for well-known services (name → drawn icon or letter, tone, usual currency, cancel page), each link
  opened by hand once before a release. The editor can hold another link. Only `https` links are opened.
- **Delete** says what goes: payments, prices, the people on it.

### Money

- Per year = amount × dates in a year: 12/N months, 1/N years, 1461/(28N) for weeks, 1461/(4N) for days, as exact fractions, rounded once
  at the end. Per month = per year ÷ 12, so a yearly plan is spread over its months.
- "Still to pay this month" is separate: real dates and real amounts, nothing spread.
- Trials count 0 until they end, cancelled ones 0.
- **Shared:** the totals count the owner's part. The charge itself shows whole ("260,000 ₫ · my part 65,000 ₫").
- **Converted** amounts, and totals with one in them, show "≈" and are rounded to 1,000 ₫; the sums underneath are kept in whole đồng. A past
  payment uses its own month's rate, the future the newest one.

### Sharing

`part` null = equal share of what the fixed parts leave; the owner gets the rest of the division, so parts always add up to the price.
`paidUntil` is the last date a person has paid for; they owe one part for each date after it up to today. "Paid" on a person sets it to the
newest date, "3 months ahead" works the same way. Pressing twice changes nothing. Names only, no contact data.

### Still using it?

**Every 3 months**, adjustable: monthly asking becomes noise, half a year lets six payments go by. Choices: Off, 1, 2, 3, 6, 12 months;
one subscription can differ (`askEvery`). The question comes 3 days before the next renewal once the time is up, so "no" still saves that
payment; for a yearly plan once, 30 days before. At most one a day. **Keep** sets `keptOn`, **Cancel…** opens the two steps.

## Exchange rate

**What it is for:** one total in VND when something is paid in another currency. Nothing else. So with everything in VND no request is made,
and no rate, no "≈" and no exchange rate setting shows anywhere.

Checked 2027-01-01 with real requests.

| | Typed by hand | **Server, once a day: Frankfurter (picked)** | Server: open.er-api.com |
|---|---|---|---|
| Requests | 0 | 365 a year, however many devices | 365 a year |
| VND | as typed | yes: 26,001 ₫ for 1 USD | yes: 26,007 |
| Key, limit | — | no key, no limit stated; MIT, can be hosted on vps1 | no key, one a day is fine |
| Terms | — | rates from central banks, "as is" | a link on every page that shows a rate; no passing on, which our sync and MCP would do |
| Goes wrong when | forgotten | the service stops: the last rate stays | the same |

USD moved between 25,763 and 26,238 ₫ over 2026 (monthly averages), about 9,500 ₫ on a 20 USD plan: a rate that is a day old, or a month
old, changes nothing that matters. What matters is that nobody has to remember it.

- The server asks `GET https://api.frankfurter.dev/v2/rates?base=USD`, all currencies, so the request says nothing about what is owned.
  ₫ for one unit of X = (₫ per USD) ÷ (X per USD).
- Once a day at most, only when a live subscription is not in VND; after a failure again in 6 hours. A rate that is 0, missing or more than
  20 % away from the last one is not stored, only logged.
- `exchangeRate` gets one record per used currency and month, updated while the month runs. `day` is the server's own day (the source
  dates a rate ahead). The whole answer stays in `meta`, so a newly used currency gets its rate without a new request.
- Offline, the apps use the last rate they have. **A typed rate (setting, per currency) always wins.** With no rate at all, the amount
  shows in its own currency and the total says "+ 20 USD".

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

- **The month summary says what went up:** last month's total and the one before, then each price that rose ("Netflix 220,000 → 260,000 ₫"),
  then what comes this month. A rise is a new term with a higher amount in the same currency; an exchange rate never counts as one.
- **Renewals of one day are one notification** ("3 renew tomorrow · 479,000 ₫").
- **Every device rings by default** (owner). Each device plans for itself, as for tasks and habits. Each has its own switch, "Notify on this
  device", on everywhere at first, kept on that device and never synced: off on the tablet leaves the phone and the Mac as they are.
- **No stale ones.** Just before it shows one, a device syncs (5 s at most) and looks again: paid, cancelled or moved meanwhile = nothing
  shows. Offline it shows what it knows. Paid, moved or cancelled on one device takes the notification away on the others, shown or still
  planned, at their next sync. One id per thing and date makes that possible: every device knows which one to take away.
- On the lock screen amounts follow the system's "hide sensitive content".

### Settings → Subscriptions (both apps)

Notify on this device (on, per device) · Renewals (off, on the day, 1, 2, 3, 7 days before; yearly apart) and time · Daily until paid · Trials · Still using
it? · Cards · Month summary (off, day, time) · Show on Today · Show in Calendar · Exchange rate (automatic, or typed per currency; only
while something is paid in another currency).

## Where it shows

### The page

Direction C of the canvas: **Needs you** (late, failed, trial ending, still using it?, card expiring), **Next 7 days**, **Later**,
**Cancelled** (folded: usable until, then ended, each with Renew), with the month, the year and what is left this month in one line above (the
phone leaves the year out). The groups are one function in the shared core, `SubBoard`, so Mac and Android can't differ: a trial needs you from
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

All-day entries (`kind = "subscription"`) on every coming date in view, in one fixed colour; a filter next to Habits and Countdowns. A press
opens the details; Paid is in its menu. Read-only: dragging would change a price plan by accident. The CalSlide feed stays as it is.

### Widgets

Mac `zentask.subs` S (the next one) and M (next three and the month's total); Android `SubscriptionsWidget` from 2 × 2, resizable. By-hand
ones have a ring: the press goes through `widget-inbox/` (new kind `subscription`, the state wanted plus the due day) on the Mac and
`TodayWidget.answer` on Android. New optional fields in `widget.json`, no new `version`.

### Search, Pulse

Search finds subscriptions by name. New ids in both apps: `subscriptions` (area), `subscription_detail`, `subscription_editor`,
`subscription_add` (one line), `subscription_cancel`. No names, no amounts.

## One line of text

`SubscriptionParser` in shared, with the date words of `QuickAddParser`. Recognised words are washed and land in the tiles below the
field, as on the new-task card; the tiles win when changed by hand.

| Typed | Becomes |
|---|---|
| `Netflix 260k ngày 14 hằng tháng` | Netflix · 260,000 ₫ · monthly · next 14 Jan |
| `Claude $20 monthly on the 3rd` | Claude · 20 USD · monthly · next 3 Jan |
| `Adobe 1tr2 mỗi năm 20/3` | Adobe · 1,200,000 ₫ · yearly · next 20 Mar |
| `Office 365 1.499.000đ hằng năm` | Office 365 · 1,499,000 ₫: the last number with a unit is the price |
| `Gym 450k every 4 weeks by hand` | by hand, every 4 weeks |
| `Spotify free until 20/1 then 59k` | trial until 20 Jan, then 59,000 ₫ monthly |

Amounts: `k`, `nghìn`, `tr`, `triệu`, `đ`, `₫`, `vnd`, `$`, `usd`, `€`; `1.499.000` and `1,499,000`. Missing: monthly, from today. No
price = the price tile asks, nothing is saved with 0 by guess.

## MCP

`list_subscriptions`, `create_subscription` (one line or fields), `update_subscription`, `mark_subscription_paid` (`due`, `paid_on`, `amount`,
`failed`), `cancel_subscription`, `delete_subscription`, `summarize_subscriptions` (month, year, what went up, who owes). The same shared
actions as the apps, audited, Asia/Ho_Chi_Minh. A card number in any text field is refused. Deleting follows the existing rule: only when the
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
  `state` + `amount` + `currency` + `paidOn`; `cancelledOn` + `usableUntil`; a term's whole content.
- Phone and Mac both press Paid = one record. Paid here and failed there = the later press wins, both stay correctable. A price changed on
  both on the same day = one term, the later one wins; on different days = two terms, both true.
- **Older apps** keep records they don't know (`ZenStoreTest.unknownEntityAndUndecodableRecordAreKept`), show nothing, lose nothing. After
  the update the data is already in their own database.
- **A newer app on an older server** is the trap: the server refuses unknown entities, the app parks the change and doesn't send it again
  until it is edited. So the server goes first, and the apps send parked `bad_request` changes once more at each start (also covers going
  back to the old server). New, with its own test.
- Watch and Windows/Linux keep the records without showing them.

## Server deploy, on live data

No table changes: `records` holds any entity. New: the entities in `EntityTypes`, `exchangeRate` with `clientWritable = false`, the rate job,
the MCP tools. Before `scripts/deploy.sh`:

1. `:shared:allTests :server:test` green; the server of today started on a **copy** of made-up data, then the new one on the same copy: same number
   of records, same highest version.
2. Backup on vps1 (`docs/setup-guide.md` §2.4): `zentask.db` and `mcp.db` with SQLite's `.backup`, each must print `ok`; the compose file;
   `docker tag zentask-api:latest zentask-api:previous`.
3. Deploy, then: `/health` shows the new version, an existing device syncs, the record count is not lower, the log has one line for the rate.
4. Back out: the compose file and the `previous` image. Records written meanwhile stay in the database and are served again after the next
   deploy; don't restore the database unless it is damaged, or changes made since are lost.

vps1 must reach `api.frankfurter.dev` (not checked from there yet; do it in step 3, a failure only means no rate).

## Build order

Each piece is tested alone, and can go out alone. One release after the last, as for every app with several jobs.

| | Piece | Done when |
|---|---|---|
| 1 | **Shared core**: models, `SubSchedule`, `Money`, `SubTotals`, `SubscriptionActions`, `SubscriptionParser` | tests below, no screen |
| 2 | **Server**: entities, rate job, MCP tools, parked changes sent again. Deploy | deploy checks above |
| 3 | **Mac**: Rewards moves, the page, details, one-line entry, Paid and correct | snapshots against the canvas, light and dark |
| 4 | **Android**: the same on phone and tablet | emulators at 360 dp, 412 dp, 1280 dp, font 1.3 |
| 5 | **Today, Calendar, notifications, month summary, Settings** on both | two devices: both ring, Paid on one takes the other's away at its next sync, the switch silences only its own device |
| 6 | **Trials, cancel and its pages, sharing, cards, still using it?** on both | each has its notification |
| 7 | **Widgets, Search, docs, README, portfolio text**, then the release | design-check, preview on the Mac |

1 and 2 come first in this order; 3 and 4 can run side by side; 5 and 6 need both.

## Tests

- **Schedule:** 31st over a year and a leap year, 29 Feb, every 2 weeks and 3 months over New Year, a term that ends on a due date, `counts` =
  `paid` twice in a row, 200 years don't loop.
- **Money:** limits × rate don't overflow, one rounding, parts add up, no rate, a typed rate, another currency for one payment.
- **Two devices** (in `sync/`): Paid on both, Paid against failed, two prices on one day, undo against Paid, offline for three months.
- **Older app:** the new entities survive its save, its settings save, `markAllPending` and the update. Parked changes go out once the server
  knows them, once.
- **Rate job** (fake HTTP): one request a day with many currencies, failure, 20 % jump, new currency without a request, never without need.
- **Parser:** the table above and its English and Vietnamese variants, names with numbers, card numbers refused.
- **Planner:** ids stable over replans, one per day for several, nothing for cancelled, the 60 limit with habits and tasks, daily until paid
  stops, the month summary lists a rise and not a rate.
- **Rewards:** every old `main.area`, `zen.view.area`, `tabs.hidden` and `openArea` value lands on a page that exists.

## Decided here, not asked

Auto payments are not stored. Totals spread yearly plans; "still to pay" doesn't. Late by hand keeps its dates. No categories and no budget.
No home currency setting. Renewals are not tasks. The calendar doesn't let them be dragged. Cards have names and a month.

## Decided by the owner, 2027-01-01

1. Direction **C**, by what needs doing now.
2. Name on the tab: **Subs**. "Subscriptions" stays the page's title.
3. **Every device notifies by default**, each with its own switch ("tất cả device (default), có thể setting"). Only the phone was the
   recommendation.
4. Exchange rate: **the server asks, once a day**, and only where it is needed: with everything in VND there is no request and no rate to see.
5. "Still using it?" **every 3 months**, adjustable.
