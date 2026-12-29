package com.headsup.assistant

/** Names of banks and wallets, mostly in Thailand, and words that nearly always mean money. */
private val BANK_NAMES = Regex(
    "bank|wallet|\\bk ?plus\\b|\\bmake by kbank\\b|scb|krungthai|krungsri|\\bkma\\b|\\bttb\\b|\\bmymo\\b|bualuang|paotang|cimb|\\buob\\b|" +
        "\\bkkp\\b|\\bdime\\b|truemoney|promptpay|paypal|^wise$|revolut|\\bpayoneer\\b|binance|bitkub|ธนาคาร|เป๋าตัง|กรุงไทย|กรุงศรี|กสิกร|ออมสิน",
)

/** The user's own choice wins. Otherwise the name decides. */
fun isBank(app: AppEntry, choices: Map<String, Boolean>): Boolean =
    choices[app.packageName] ?: (BANK_NAMES.containsMatchIn(app.label.lowercase()) || "bank" in app.packageName.lowercase())

/** Which app is open after Android reports a new window. Keyboards and system windows appear on top, so they change nothing. */
fun openAppAfter(current: String?, event: String, realApps: Set<String>): String? = if (event in realApps) event else current
