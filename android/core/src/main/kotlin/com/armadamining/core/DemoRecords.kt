package com.armadamining.core

// The sample records Demo Mode starts with, dated relative to today. Same as in src/App.jsx.

internal fun demoRecords(table: String): List<Row> = when (table) {
    "users" -> listOf(rowOf("id" to DEMO_USER_ID, "name" to "Demo Mode", "email" to DEMO_EMAIL, "role" to "site_manager"))
    "sites" -> listOf(
        rowOf("id" to DEMO_SITE_ID, "name" to "ARMADA Main (Demo)", "location" to "Oromia Region"),
        rowOf("id" to DEMO_PRIMARY_SITE_ID, "name" to "Primary Demo", "location" to "Benishangul-Gumuz Region", "site_type" to "primary"),
    )
    "shafts" -> demoShafts()
    "sack_counts" -> demoSackCounts()
    "shaft_samples" -> listOf(
        primary("id" to "demo-sample-1", "shaft_id" to "demo-pit-1", "date" to daysAgo(4), "depth_m" to 10.4, "sample_type" to "quartz", "visible_gold" to true, "photo_paths" to emptyList<String>(),
            "description" to "Milky white quartz, 20 cm wide, dipping east. Brown iron staining on fractures, some pyrite cubes. Two specks of visible gold."),
        primary("id" to "demo-sample-2", "shaft_id" to "demo-pit-2", "date" to daysAgo(1), "depth_m" to 4.5, "sample_type" to "stone", "visible_gold" to false, "photo_paths" to emptyList<String>(),
            "description" to "Grey schist, no quartz. Vein pinched out at about 4 m. Soft, weathered."),
    )
    "milling_results" -> demoResults()
    "excavator_logs" -> listOf(
        listOf(6, 3, 7, 1), listOf(5, 2, 8, 0), listOf(4, 4, 6, 1), listOf(3, 2, 8, 1), listOf(2, 3, 7, 0), listOf(1, 1, 9, 1), listOf(0, 2, 6, 1),
    ).map { (n, exploration, production, idle) ->
        primary("id" to "demo-excavator-$n", "date" to daysAgo(n), "exploration_hrs" to exploration, "production_hrs" to production, "idle_hrs" to idle,
            "excavator_fuel_barrels" to 2, "mill_fuel_barrels" to 1, "notes" to null)
    }
    "inputs" -> demoInputs()
    "daily_logs" -> demoDailyLogs()
    "transactions" -> demoTransactions()
    else -> emptyList()
}

/** id first, then the site and who logged it, then the rest: the field order the website stores. */
private fun primary(id: Pair<String, Any?>, vararg fields: Pair<String, Any?>): Row =
    rowOf(id, "site_id" to DEMO_PRIMARY_SITE_ID, "logged_by" to DEMO_USER_ID, *fields)

private fun demoShafts() = listOf(
    primary("id" to "demo-pit-1", "name" to "Pit 1", "kind" to "pit", "opened_on" to daysAgo(20), "production_from" to daysAgo(10), "closed_on" to null, "notes" to "Main quartz vein, opened by excavator."),
    primary("id" to "demo-pit-2", "name" to "Pit 2", "kind" to "pit", "opened_on" to daysAgo(8), "production_from" to null, "closed_on" to null, "notes" to "Trench across the eastern vein."),
    primary("id" to "demo-shaft-1", "name" to "Shaft 1", "kind" to "shaft", "opened_on" to daysAgo(25), "production_from" to daysAgo(3),
        "phase_history" to listOf(rowOf("phase" to "production", "from" to daysAgo(3))), "closed_on" to null, "notes" to null, "latitude" to 10.0712, "longitude" to 34.5423),
    primary("id" to "demo-shaft-2", "name" to "Shaft 2", "kind" to "shaft", "opened_on" to daysAgo(12), "production_from" to null, "closed_on" to null, "notes" to "Low grade so far."),
)

private class DemoDepth(val start: Double, val perDay: Double, val vein: String)

private fun demoSackCounts(): List<Row> {
    val counts = listOf(
        "demo-pit-1" to listOf(6 to 30, 5 to 28, 4 to 32, 3 to 30, 2 to 26, 1 to 30, 0 to 24),
        "demo-pit-2" to listOf(5 to 10, 3 to 12, 1 to 8),
        "demo-shaft-1" to listOf(6 to 12, 5 to 10, 4 to 14, 3 to 12, 2 to 10, 1 to 12, 0 to 10),
        "demo-shaft-2" to listOf(6 to 6, 4 to 5, 2 to 4),
    )
    // Depth grows a little each day; the vein is found, lost or not reached yet.
    val depth = mapOf(
        "demo-pit-1" to DemoDepth(8.0, 0.6, "found"), "demo-pit-2" to DemoDepth(3.0, 0.5, "lost"),
        "demo-shaft-1" to DemoDepth(12.0, 1.2, "found"), "demo-shaft-2" to DemoDepth(6.0, 0.8, "not_reached"),
    )
    return counts.flatMap { (shaft, days) ->
        val d = depth.getValue(shaft)
        days.mapIndexed { i, (n, sacks) ->
            primary("id" to "demo-sacks-$shaft-$n", "shaft_id" to shaft, "date" to daysAgo(n), "sacks" to sacks,
                "depth_m" to Js.round((d.start + (i + 1) * d.perDay) * 10) / 10,
                "vein" to if (shaft == "demo-pit-2" && i == 0) "found" else d.vein, "notes" to null)
        }
    }
}

private fun demoResults(): List<Row> = listOf(
    "demo-pit-1" to listOf(Triple(5, 60, 27.0), Triple(3, 58, 27.8), Triple(1, 56, 25.2)),
    "demo-pit-2" to listOf(Triple(4, 10, 4.3), Triple(2, 8, 3.5), Triple(0, 8, 3.6)),
    "demo-shaft-1" to listOf(Triple(5, 20, 7.0), Triple(2, 24, 9.6), Triple(0, 22, 8.8)),
    "demo-shaft-2" to listOf(Triple(4, 6, 0.9), Triple(1, 5, 0.7)),
).flatMap { (shaft, days) ->
    days.map { (n, sacks, gold) ->
        primary("id" to "demo-result-$shaft-$n", "shaft_id" to shaft, "date" to daysAgo(n), "sacks_milled" to sacks, "gold_g" to gold, "notes" to null)
    }
}

private fun demoInputs() = listOf(
    rowOf(
        "id" to "demo-inputs-id", "site_id" to DEMO_SITE_ID, "gold_price" to 8200, "fuel_price" to 130, "rental_rate" to 15000,
        "royalty_rate" to 0.07, "landowner_share" to 0.30, "target_cash_reserve" to 500000, "efficiency_threshold" to 2,
        "opening_cash" to 1200000, "machine_hrs_opening" to 450, "fuel_barrels_opening" to 60, "fuel_per_barrel" to 200,
        "cleaning_fuel_rate" to 25, "prep_fuel_rate" to 20,
    ),
    rowOf(
        "id" to "demo-primary-inputs-id", "site_id" to DEMO_PRIMARY_SITE_ID, "gold_price" to 8200, "fuel_price" to 0, "rental_rate" to 0,
        "royalty_rate" to 0.07, "landowner_share" to 0.30, "target_cash_reserve" to 200000, "efficiency_threshold" to 0,
        "opening_cash" to 600000, "machine_hrs_opening" to 40, "fuel_barrels_opening" to 12, "fuel_per_barrel" to 200,
        "cleaning_fuel_rate" to 0, "prep_fuel_rate" to 0, "sack_kg" to 25, "cutoff_g_per_sack" to 0.4, "excavator_on" to true,
    ),
)

private fun demoDailyLogs(): List<Row> {
    fun log(n: Int, cleaning: Int, prep: Int, idle: Int, gold: Double, fuel: Int, notes: String) = rowOf(
        "id" to "log-${n + 1}", "site_id" to DEMO_SITE_ID, "logged_by" to DEMO_USER_ID, "date" to daysAgo(n),
        "cleaning_hrs" to cleaning, "prep_hrs" to prep, "idle_hrs" to idle, "gold_g" to gold, "fuel_received_barrels" to fuel, "notes" to notes,
    )
    return listOf(
        log(0, 6, 3, 1, 38.5, 2, "Normal shift. Good gold concentration in the north wash plant."),
        log(1, 7, 2, 0, 42.1, 2, "Excavator routine service done."),
        log(2, 5, 4, 2, 29.8, 1, "Minor clay blockage in screen box. Idle time due to belt adjustment."),
        log(3, 8, 1, 0, 45.0, 2, "Excellent recovery day. Crew working very efficiently."),
        log(4, 6, 2, 1, 34.2, 2, "Rain in the evening but did not affect cleaning."),
    )
}

private fun demoTransactions(): List<Row> {
    fun tx(id: String, site: String, n: Int, amount: Int, type: String, category: String, paidBy: String, notes: String, vararg extra: Pair<String, Any?>) = rowOf(
        "id" to id, "site_id" to site, "entered_by" to DEMO_USER_ID, "date" to daysAgo(n), "week_start" to weekStart(daysAgo(n)),
        "amount" to amount, "type" to type, "category" to category, "paid_by" to paidBy, "notes" to notes, *extra,
    )
    fun primaryTx(n: Int, amount: Int, type: String, category: String, notes: String, vararg extra: Pair<String, Any?>) =
        tx("demo-primary-tx-$n-$category", DEMO_PRIMARY_SITE_ID, n, amount, type, category, "Armada", notes, *extra)
    return listOf(
        tx("tx-1", DEMO_SITE_ID, 0, 85000, "expense", "Crew Salaries", "Armada", "Weekly crew wages for Site A team."),
        tx("tx-2", DEMO_SITE_ID, 1, 130000, "expense", "Fuel", "Armada", "Fuel delivery payment (5 barrels received).", "fuel_barrels_topped_up" to 5),
        tx("tx-3", DEMO_SITE_ID, 2, 482000, "credit", "Gold Sale", "Partner B", "Sold 60 grams of gold.", "gold_grams_sold" to 60),
        tx("tx-4", DEMO_SITE_ID, 3, 45000, "expense", "Maintenance", "Armada", "Excavator hydraulic hose replacement and oil top-up."),
        tx("tx-5", DEMO_SITE_ID, 4, 300000, "expense", "Machine Rental", "Armada", "Topped up 20 hours of contracted machine time.", "machine_hrs_topped_up" to 20),
        primaryTx(6, 93000, "expense", "Fuel", "Fuel delivery (15 barrels) for the excavator and the mill.", "fuel_barrels_topped_up" to 15),
        primaryTx(6, 150000, "expense", "Machine Rental", "Excavator: 100 hours.", "machine_hrs_topped_up" to 100),
        primaryTx(3, 18500, "expense", "Mill Parts & Maintenance", "Hammer mill screen and bearings."),
        primaryTx(2, 24000, "expense", "Accommodation & Food", "Crew food for the week."),
        primaryTx(1, 492000, "credit", "Gold Sale", "Sold 60 grams of gold.", "gold_grams_sold" to 60),
        primaryTx(0, 72000, "expense", "Labour (Diggers & Haulers)", "Weekly wages, diggers and haulers."),
    )
}
