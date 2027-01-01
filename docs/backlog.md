# Backlog

Work the owner asked for but not yet to be started. Take an item off when it ships.

## Rewards (the Store) becomes a secondary page (asked 2027-01-01)

It sits with the main pages today (`RailTab.main`, Android `Area`). It moves to the tools, like Countdown, Focus and Matrix (Eisenhower): small in the
Mac rail's bottom group, a tile in Lists on Android, and Settings → Look can hide it. ⌘8, the Pulse id `rewards` and the stored keys stay as they
are; what opens it from Habits keeps working. Its place among the main pages goes to Subscriptions, below.

## Subscriptions, a new main page (asked 2027-01-01)

Spec and canvas are ready, waiting for the owner's pick: `docs/superpowers/specs/2027-01-01-subscriptions-design.md`.

One place for everything that is paid again and again. New data, a new screen and notifications: brainstorm and spec first, then the canvas with
three directions (`project-feature`, large).

The name is open: "Subscriptions" is the clearest, but long for a phone's tab; settle it on the canvas.

**Decided by the owner (2027-01-01), all of it is in:**

1. A notification when a renewal comes, and one every month with the summary.
2. **Free trials**: a reminder before the end. Its day and time can be changed for each trial; the default is 9:00 on the day before, and the
   default itself can be changed in Settings.
3. **Totals** per month and per year, yearly plans spread over the months, other currencies shown in VND as well.
4. **Renewals on Today and in the Calendar.**
5. **"Paid" on every subscription**, not only on those paid by hand. Pressing it records the payment (day and amount) and moves the next date on.
   One that pays itself is marked paid on its day and can be corrected (the charge failed, another amount); one paid by hand stays
   overdue until pressed.
6. **Cancelled but still usable** until a date, with the link to the service's own cancel page.
7. **Price history**: a new price keeps the old one, and the monthly notification says what went up.
8. **"Still using it?"** every few months for each one: keep or cancel.
9. **Shared plans**: how many share it, my part, who still has to pay.
10. **Cards**: which card pays, by a name only (never a number), and what has to move before that card expires.
11. **A widget** with the next ones.
12. **Adding fast**: one line of text ("Netflix 260k on the 14th every month"), and with Claude through the MCP server.

Settle in the spec: where the exchange rate comes from (typed by hand, or one request a day; few server calls), and how often "Still using it?" asks.

Out of scope unless asked: reading bank accounts or mail.
