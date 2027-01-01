package com.vuhpquang.zentask.server.mcp

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.server.mcp.McpTools.bool
import com.vuhpquang.zentask.server.mcp.McpTools.enumStr
import com.vuhpquang.zentask.server.mcp.McpTools.int
import com.vuhpquang.zentask.server.mcp.McpTools.json
import com.vuhpquang.zentask.server.mcp.McpTools.nullable
import com.vuhpquang.zentask.server.mcp.McpTools.req
import com.vuhpquang.zentask.server.mcp.McpTools.schema
import com.vuhpquang.zentask.server.mcp.McpTools.str
import com.vuhpquang.zentask.subs.AmountText
import com.vuhpquang.zentask.subs.CardName
import com.vuhpquang.zentask.subs.SubDraft
import com.vuhpquang.zentask.subs.SubNeed
import com.vuhpquang.zentask.subs.SubPlan
import com.vuhpquang.zentask.subs.SubRow
import com.vuhpquang.zentask.subs.SubText
import com.vuhpquang.zentask.subs.SubscriptionParser
import com.vuhpquang.zentask.tasks.QuickAddParser
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Subscriptions for MCP: the same shared actions as the apps, each call all or nothing. Every amount is in the one currency the
 * owner picked in the app; until then every tool only says so, and none can pick or change it.
 */
internal object SubscriptionTools {
    private const val NO_CURRENCY = "No currency has been picked for subscriptions yet. The owner has to do that first, in ZenTask on the Subscriptions page; it can't be done from here."

    private val PRICE = buildJsonObject {
        putJsonArray("type") { listOf("string", "number", "null").forEach { add(JsonPrimitive(it)) } }
        put("description", "Price in the picked currency, e.g. \"260k\", 260000, 9.99. Optional: a subscription is complete without one. Never convert another currency yourself; ask the owner")
    }
    private val UNIT = enumStr("With every: of what (default month)", SubTerm.DAY, SubTerm.WEEK, SubTerm.MONTH, SubTerm.YEAR)
    private val WHICH = str("Subscription name or id")

    val all: List<Tool> = listOf(
        tool(
            "list_subscriptions",
            "What the owner pays for again and again: first what needs an answer (late, a failed charge, a trial about to end, still using it?), then the next 7 days, then later. " +
                "With `subscription`: only that one, with its prices, payments and the people who share it.",
            schema("subscription" to WHICH, "include_cancelled" to bool("Also the cancelled ones")), writes = false,
        ) { a, ctx, currency ->
            a.str("subscription")?.let { return@tool ToolResult(json(full(ctx, sub(ctx, it).id))) }
            val b = ctx.subs.board()
            ToolResult(json(buildJsonObject {
                put("currency", currency)
                putJsonArray("needs_answer") { b.needs.forEach { add(row(ctx, it)) } }
                if (b.cards.isNotEmpty()) putJsonArray("cards_expiring") { b.cards.forEach { addJsonObject { put("name", it.card.name); put("status", it.line); put("subscriptions_to_move", it.toMove.size) } } }
                putJsonArray("next_7_days") { b.soon.forEach { add(row(ctx, it)) } }
                putJsonArray("later") { b.later.forEach { add(row(ctx, it)) } }
                if (a.bool("include_cancelled") == true) putJsonArray("cancelled") { b.cancelled.forEach { add(row(ctx, it)) } }
            }))
        },
        tool(
            "create_subscription",
            "Add a subscription: one `line` like \"Netflix 260k on the 14th every month\" (English or Vietnamese, also \"… free until 20/1 then 59k\", \"… by hand\"), or fields, which win over the line. " +
                "Without a period it is monthly, without a date it starts today, without a price it has none.",
            schema(
                "line" to str("One line of text, read like the app's add field"), "name" to str("Name of the service"), "price" to PRICE,
                "every" to int("Renews every so many units, 1-999 (default 1)"), "unit" to UNIT, "next" to str("ISO date of the next payment, today or later"),
                "by_hand" to bool("The owner pays it by hand, so it stays late until marked paid. Default: it pays itself"),
                "trial_ends" to str("ISO date: free until then, the day of the first charge"), "card" to str("Name of a card, wallet or bank the owner added in the app. Never a number"),
                "note" to str("Note"), "cancel_url" to str("The service's own https page to cancel on"),
            ),
            writes = true,
        ) { a, ctx, currency ->
            val line = a.str("line")?.let { if (it.length > SubscriptionParser.MAX_TEXT) throw ToolError("line is too long") else ctx.subs.read(it, emptySet()) }
            if (line?.cardNumber == true) throw ToolError(CardName.REFUSED)
            val day = a.day("next")
            val trial = a.day("trial_ends") ?: line?.trialEnds.takeIf { day == null }
            val s = ctx.subs.actions.create(
                SubDraft(
                    name = a.str("name") ?: line?.name?.ifEmpty { null } ?: throw ToolError("Missing name"),
                    plan = plan(a, ctx, currency, line?.plan?.let { if (day == null && a.day("trial_ends") == null) it else it.copy(day = 0) } ?: SubPlan()),
                    from = trial ?: day ?: line?.from ?: ctx.subs.today(), trialEnds = trial,
                    cardId = a.str("card")?.let { card(ctx, it) }, note = a.str("note").orEmpty(), cancelUrl = a.str("cancel_url"),
                ),
            )
            // Another currency is never taken as a number in silence.
            val note = line?.foreignText?.takeIf { !a.containsKey("price") }?.let { "$it, so it was saved without a price. Ask the owner what it costs in $currency." }
            ToolResult(json(JsonObject(full(ctx, s.id) + listOfNotNull(note?.let { "attention" to JsonPrimitive(it) }))), changed = records(ctx, s.id))
        },
        tool(
            "update_subscription",
            "Change a subscription. Only what you pass changes. A new price, period or date starts at the next payment, or at `from`; the earlier ones are kept as history.",
            schema(
                "subscription" to WHICH, "name" to str("New name"), "price" to PRICE, "every" to int("Renews every so many units, 1-999"), "unit" to UNIT,
                "by_hand" to bool("Paid by hand (true) or pays itself (false)"), "from" to str("ISO date the new price or period starts"),
                "next" to str("ISO date: move the next payment there, the ones after it count from it"), "trial_ends" to str("ISO date: move the end of a running trial"),
                "card" to nullable("Name of a card, wallet or bank the owner added in the app; null = none. Never a number"), "note" to str("New note"),
                "cancel_url" to nullable("The service's own https page to cancel on; null = none"), "ask_every" to int("Ask \"Still using it?\" every so many months, 0 = never"),
                "keep" to bool("true: the owner still uses it, or keeps it after the trial"), "renew_from" to str("ISO date a cancelled one runs again from, today or later"),
                required = listOf("subscription"),
            ),
            writes = true,
        ) { a, ctx, currency ->
            val s = sub(ctx, a.req("subscription"))
            val actions = ctx.subs.actions
            actions.together {
                a.day("renew_from")?.let { actions.renew(s.id, it, null) }
                val now = ctx.subs.sub(s.id)!!
                val edited = now.copy(
                    name = a.str("name") ?: now.name, note = a.str("note") ?: now.note, askEvery = a.int("ask_every") ?: now.askEvery,
                    cardId = if (a.containsKey("card")) a.str("card")?.let { card(ctx, it) } else now.cardId,
                    cancelUrl = if (a.containsKey("cancel_url")) a.str("cancel_url") else now.cancelUrl,
                )
                if (edited != now) actions.update(now, edited)
                a.day("trial_ends")?.let { actions.moveTrial(s.id, it) }
                val next = a.day("next")
                val from = a.day("from")
                if (now.cancelledOn != null && PLAN.any(a::containsKey)) throw ToolError("It is cancelled. Pass renew_from to start it again")
                if (next != null || PERIOD.any(a::containsKey)) {
                    val schedule = ctx.subs.schedule(s.id)!!
                    val plan = plan(a, ctx, currency, schedule.plan ?: throw ToolError("It has no dates yet"))
                    if (next != null) actions.moveNext(s.id, plan, next)
                    else actions.changePlan(s.id, plan, from ?: schedule.next()?.due ?: ctx.subs.today())
                } else if (a.containsKey("price")) {
                    actions.setPrice(s.id, price(a, ctx, currency), from)
                }
                if (a.bool("keep") == true) actions.keep(s.id)
            }
            ToolResult(json(full(ctx, s.id)), changed = records(ctx, s.id))
        },
        tool(
            "mark_subscription_paid",
            "Record what became of one payment: paid (the default; no amount needed), failed, skipped, or undo to take back what was recorded. One that pays itself counts as paid on its day without this.",
            schema(
                "subscription" to WHICH, "due" to str("ISO date of the payment. Default: the oldest late or failed one; else the next one, or for one that pays itself the last one so far (to skip: the next)"),
                "paid_on" to str("ISO date it was paid, if not today"), "amount" to PRICE, "failed" to bool("The charge didn't go through"),
                "skip" to bool("This one costs nothing"), "undo" to bool("Take back what was recorded for `due`"), required = listOf("subscription"),
            ),
            writes = true,
        ) { a, ctx, currency ->
            val s = sub(ctx, a.req("subscription"))
            val how = listOf("failed", "skip", "undo").filter { a.bool(it) == true }
            if (how.size > 1) throw ToolError("Only one of failed, skip and undo")
            if ("undo" in how && !a.containsKey("due")) throw ToolError("Pass due: which payment to take back")
            val amount = a["amount"]?.let { price(a, ctx, currency, "amount") }
            val schedule = ctx.subs.schedule(s.id)!!
            val due = a.day("due") ?: schedule.open().firstOrNull()?.due
                ?: (if (schedule.plan?.byHand == true || "skip" in how) null else schedule.past().lastOrNull()?.due) ?: schedule.next()?.due ?: throw ToolError("${s.name} has no payment ahead. Pass due")
            when (how.singleOrNull()) {
                "failed" -> ctx.subs.actions.failed(s.id, due)
                "skip" -> ctx.subs.actions.skip(s.id, due)
                "undo" -> ctx.subs.actions.clear(s.id, due)
                else -> ctx.subs.actions.paid(s.id, due, a.day("paid_on"), amount, null)
            }
            val payment = ctx.subs.details(s.id)!!.payments.firstOrNull { it.due == due }
            ToolResult(json(buildJsonObject {
                putJsonObject("payment") {
                    put("due", iso(due)); put("status", payment?.line ?: "not recorded")
                    payment?.amountText?.let { put("amount", it) }
                }
                put("subscription", row(ctx, ctx.subs.details(s.id)!!.row))
            }), changed = records(ctx, s.id))
        },
        tool(
            "cancel_subscription",
            "Note that the owner cancelled a subscription: no more payments, and it stays listed as usable until a date. This does not cancel it at the service; only the owner can do that, on the service's own page.",
            schema("subscription" to WHICH, "usable_until" to str("ISO date it can be used until (default: the next payment's date)"), required = listOf("subscription")), writes = true,
        ) { a, ctx, _ ->
            val s = sub(ctx, a.req("subscription"))
            ctx.subs.actions.cancel(s.id, a.day("usable_until"))
            ToolResult(json(row(ctx, ctx.subs.details(s.id)!!.row)), changed = records(ctx, s.id))
        },
        tool(
            "delete_subscription",
            "Delete a subscription for good on every device, with its prices, payments and the people on it. Only when the owner explicitly asks to delete it; otherwise use cancel_subscription.",
            schema("subscription" to WHICH, required = listOf("subscription")), writes = true,
        ) { a, ctx, _ ->
            val s = sub(ctx, a.req("subscription"))
            val gone = records(ctx, s.id)
            ctx.subs.actions.delete(s.id)
            ToolResult("Deleted ${s.name}", changed = gone)
        },
        tool(
            "summarize_subscriptions",
            "This month: what renews and what needs an answer, then the money (month, year, still to pay, last months, what went up) and who owes a part.",
            schema(), writes = false,
        ) { _, ctx, currency ->
            val board = ctx.subs.board()
            val totals = board.totals!!
            val summary = ctx.subs.summary()
            fun show(amount: Long) = AmountText.show(amount, currency)
            ToolResult(json(buildJsonObject {
                put("summary", (listOf(summary?.title ?: "Nothing renews this month") + summary?.lines.orEmpty()).joinToString("\n"))
                putJsonArray("needs_answer") { board.needs.forEach { add(row(ctx, it)) } }
                putJsonArray("renews") { summary?.renews.orEmpty().forEach { r -> addJsonObject { put("name", r.sub.name); put("date", iso(r.due)); r.amountText?.let { put("price", it) } } } }
                if (totals.line != null) putJsonObject("money") {
                    put("a_month", show(totals.month)); put("a_year", show(totals.year)); put("left_this_month", show(totals.left))
                }
                if (totals.withoutAmount > 0) put("without_price", totals.withoutAmount)
                summary?.rises?.ifEmpty { null }?.let { rises -> putJsonArray("went_up_last_month") { rises.forEach { addJsonObject { put("name", it.sub.name); put("price", it.text) } } } }
                putJsonArray("who_owes") {
                    for (r in board.all) ctx.subs.details(r.sub.id)?.people.orEmpty().filter { it.owes }.forEach { p ->
                        addJsonObject { put("subscription", r.sub.name); put("person", p.person.name); put("status", p.line) }
                    }
                }
            }))
        },
    )

    private val PERIOD = listOf("every", "unit", "by_hand")
    private val PLAN = PERIOD + listOf("price", "next", "from")

    private fun tool(name: String, description: String, schema: JsonObject, writes: Boolean, run: (JsonObject, McpReplica.Context, String) -> ToolResult) =
        Tool(name, description, schema, writes) { a, ctx, _ -> run(a, ctx, ctx.subs.currency() ?: throw ToolError(NO_CURRENCY)) }

    /** The running ones first: a name may come back after it was cancelled. */
    fun find(ctx: McpReplica.Context, raw: String): List<Sub> {
        val key = raw.trim()
        val live = ctx.store.list(EntityTypes.sub).filter { !it.deleted }
        live.firstOrNull { it.id == key }?.let { return listOf(it) }
        fun norm(s: String) = QuickAddParser.fold(s.lowercase())
        val found = live.filter { norm(it.name) == norm(key) }.ifEmpty { live.filter { key.isNotEmpty() && norm(key) in norm(it.name) } }
        return found.filter { it.cancelledOn == null }.ifEmpty { found }
    }

    private fun sub(ctx: McpReplica.Context, raw: String): Sub {
        val found = find(ctx, raw)
        return when (found.size) {
            1 -> found.single()
            0 -> throw ToolError("No subscription named \"$raw\". Call list_subscriptions for the names")
            else -> throw ToolError("\"$raw\" matches several subscriptions: ${found.joinToString { "${it.name} (${it.id})" }}. Pass the id")
        }
    }

    /** Everything that belongs to one, for the audit. */
    fun records(ctx: McpReplica.Context, id: String): List<String> =
        listOf(id) + listOf(EntityTypes.subTerm, EntityTypes.subPayment, EntityTypes.subPerson).flatMap { ctx.store.idsWhere(it, "subId", id) }

    private fun card(ctx: McpReplica.Context, raw: String): String {
        if (CardName.isNumber(raw)) throw ToolError(CardName.REFUSED)
        val cards = ctx.subs.cards()
        return cards.firstOrNull { it.id == raw || it.name.equals(raw.trim(), ignoreCase = true) }?.id
            ?: throw ToolError("No card named \"$raw\". Cards: ${cards.joinToString { it.name }.ifEmpty { "none yet (the owner adds them in the app)" }}")
    }

    /** [base] with the price, period and way of paying that were given. */
    private fun plan(a: JsonObject, ctx: McpReplica.Context, currency: String, base: SubPlan): SubPlan = base.copy(
        amount = if (a.containsKey("price")) price(a, ctx, currency) else base.amount,
        every = a.int("every") ?: if (a.containsKey("unit")) 1 else base.every, unit = a.str("unit") ?: base.unit,
        pays = a.bool("by_hand")?.let { if (it) SubTerm.HAND else SubTerm.AUTO } ?: base.pays,
    )

    /** Null for null. Anything that isn't an amount in the picked currency is refused, another currency's sign above all. */
    private fun price(a: JsonObject, ctx: McpReplica.Context, currency: String, key: String = "price"): Long? {
        val given = a[key] as? JsonPrimitive ?: throw ToolError("$key must be an amount")
        if (given is JsonNull) return null
        // Any scale that could still be an amount; "1e2000000000" written out would be two billion digits.
        val number = given.content.takeIf { !given.isString && it.length <= AmountText.MAX_LENGTH }?.toBigDecimalOrNull()?.takeIf { it.scale() in -15..15 }
        // In a JSON number a dot is always decimal: 1.499 isn't 1,499.
        val text = if (given.isString) given.content else number?.stripTrailingZeros()?.let { if (it.scale() == 3) it.setScale(4) else it }?.toPlainString()
        return text?.let { ctx.subs.amount(it, null) }
            ?: throw ToolError("${given.content.take(AmountText.MAX_LENGTH)} isn't an amount in $currency, the one currency of all subscriptions. Nothing is converted: ask the owner what it is in $currency, or leave $key out")
    }

    private fun JsonObject.day(key: String): Int? = str(key)?.let { s ->
        Stamp.of(runCatching { LocalDate.parse(s.trim()) }.getOrElse { throw ToolError("Can't read the date \"$s\". Use 2027-01-20") })
    }

    private fun iso(stamp: Int): String = Stamp.date(stamp).toString()

    private fun row(ctx: McpReplica.Context, r: SubRow): JsonObject = buildJsonObject {
        put("id", r.sub.id); put("name", r.sub.name); put("status", r.line)
        r.need?.let { put("needs", when (it) { SubNeed.LATE -> "payment"; SubNeed.FAILED -> "payment or skip"; SubNeed.TRIAL, SubNeed.ASK -> "keep or cancel" }) }
        val schedule = ctx.subs.schedule(r.sub.id)
        schedule?.open()?.ifEmpty { null }?.let { open -> putJsonArray("open_payments") { open.forEach { add(JsonPrimitive(iso(it.due))) } } }
        schedule?.next()?.let { put("next", iso(it.due)) }
        r.plan?.let { put("renews", SubText.period(it.every, it.unit)); if (it.byHand) put("by_hand", true) }
        r.amountText?.let { put("price", it) }
        r.partText?.let { put("my_part", it) }
        if (r.trial) r.sub.trialEnds?.let { put("trial_ends", iso(it)) }
        r.sub.cancelledOn?.let { put("cancelled_on", iso(it)) }
        r.sub.usableUntil?.let { put("usable_until", iso(it)) }
        r.sub.cancelUrl?.let { put("cancel_url", it) }
    }

    private fun full(ctx: McpReplica.Context, id: String): JsonObject {
        val d = ctx.subs.details(id) ?: throw ToolError("No subscription with id $id")
        return JsonObject(row(ctx, d.row) + buildJsonObject {
            d.monthText?.let { put("a_month", it) }
            d.card?.let { put("card", it.name) }
            if (d.row.sub.note.isNotEmpty()) put("note", d.row.sub.note)
            list("prices", d.prices) { put("price", it.text); put("since", iso(it.from)) }
            list("payments", d.payments.take(24)) { put("due", iso(it.due)); put("status", it.line); it.amountText?.let { t -> put("amount", t) } }
            list("people", d.people) { put("name", it.person.name); it.partText?.let { t -> put("part", t) }; put("status", it.line) }
        })
    }

    private fun <T> JsonObjectBuilder.list(key: String, items: List<T>, each: JsonObjectBuilder.(T) -> Unit) {
        if (items.isNotEmpty()) putJsonArray(key) { items.forEach { item -> addJsonObject { each(item) } } }
    }
}
