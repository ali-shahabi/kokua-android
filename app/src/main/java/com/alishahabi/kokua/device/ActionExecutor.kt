package com.alishahabi.kokua.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.alishahabi.kokua.data.ApprovalRequest

/** A resolved, human-readable action plan for an approved request. */
data class ActionPlan(
    /** "url" | "sms" | "email" | "maps" */
    val kind: String,
    val target: String,
    val text: String = "",
    val subject: String = "",
) {
    /** Note stored on the approval record and written to the Activity audit log. */
    fun summary(): String = when (kind) {
        "sms" -> "Opened Messages composer to ${target.ifBlank { "contact" }}"
        "email" -> "Opened email composer to ${target.ifBlank { "contact" }}"
        "maps" -> "Opened Maps for $target"
        else -> "Opened $target in browser"
    }
}

/** Pure approval → action planning; unit-testable without Android framework classes. */
object ActionPlanner {
    fun plan(request: ApprovalRequest): ActionPlan? {
        val action = request.action.trim().lowercase()
        val target = request.target.trim()
        val body = request.body.trim().ifBlank { request.description.trim() }
        return when (action) {
            "sms" -> target.takeIf { it.isNotBlank() }?.let { ActionPlan("sms", sanitizePhone(it), body) }
            "email" -> target.takeIf { it.isNotBlank() }?.let { ActionPlan("email", it, body, subject = request.title.trim()) }
            "maps" -> target.ifBlank { request.merchant }.takeIf { it.isNotBlank() }?.let { ActionPlan("maps", it) }
            // Phone-call/dialer approvals were removed; legacy stored requests must never place a call.
            "dial" -> null
            "open_url", "" -> resolveUrl(request)?.let { ActionPlan("url", it) }
            else -> resolveUrl(request)?.let { ActionPlan("url", it) }
        }
    }

    /** Explicit http(s) URL first; otherwise a domain-like merchant becomes https://merchant. */
    fun resolveUrl(request: ApprovalRequest): String? {
        val explicit = request.url.trim().takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (explicit != null) return explicit
        val merchant = request.merchant.trim().lowercase()
        return if (merchant.contains('.') && !merchant.contains(' ')) "https://$merchant" else null
    }

    fun sanitizePhone(raw: String): String = raw.filter { it.isDigit() || it == '+' }.ifBlank { raw.trim() }
}

/** Runs an approved request through standard Android intents (no extra permissions needed). */
object ActionExecutor {
    fun execute(context: Context, request: ApprovalRequest): String {
        val plan = ActionPlanner.plan(request) ?: return "Approved — no executable action was attached"
        val intent = when (plan.kind) {
            "sms" -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${plan.target}")).apply {
                if (plan.text.isNotBlank()) putExtra("sms_body", plan.text)
            }
            "email" -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(plan.target)}")).apply {
                if (plan.subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, plan.subject)
                if (plan.text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, plan.text)
            }
            "maps" -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(plan.target)}"))
            else -> Intent(Intent.ACTION_VIEW, Uri.parse(plan.target))
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            plan.summary()
        }.getOrElse { e ->
            if (plan.kind == "maps") {
                runCatching {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(plan.target)}"),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    plan.summary()
                }.getOrElse { "Couldn't open Maps (${e.message ?: "no app"})" }
            } else {
                "Couldn't launch action (${e.message ?: "no app"})"
            }
        }
    }
}
