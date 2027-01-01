package com.note.journal.nativeapp

object NativeSubscriberCsv {
    fun create(records: List<SubscriberEntity>): String {
        val headers = listOf(
            "الاسم الكامل", "العنوان", "رقم الجوال", "المبلغ",
            "المتراكم", "الحالة", "المطلوب", "ملاحظات"
        )
        val rows = records.map { item ->
            listOf(
                item.fullName,
                item.address,
                item.phone,
                item.amount.toString(),
                item.accumulated.toString(),
                if (item.status == "active") "فعال" else "مفصول",
                item.required,
                item.notes
            )
        }
        return "\uFEFF" + (listOf(headers) + rows).joinToString("\r\n") { row ->
            row.joinToString(",") { csvCell(it) }
        }
    }

    private fun csvCell(value: String): String {
        val trimmed = value.trimStart()
        val safe = if (trimmed.startsWith("=") || trimmed.startsWith("+") ||
            trimmed.startsWith("-") || trimmed.startsWith("@")
        ) "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
}
