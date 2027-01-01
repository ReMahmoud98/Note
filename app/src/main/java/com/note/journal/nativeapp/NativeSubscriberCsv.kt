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
            row.mapIndexed { index, value ->
                val financialCell = index == 3 || index == 4
                csvCell(value, preserveNumber = financialCell)
            }.joinToString(",")
        }
    }

    private fun csvCell(value: String, preserveNumber: Boolean): String {
        val trimmed = value.trimStart()
        val numeric = preserveNumber && trimmed.replace(',', '.').toDoubleOrNull() != null
        val safe = if (!numeric && (trimmed.startsWith("=") || trimmed.startsWith("+") ||
            trimmed.startsWith("-") || trimmed.startsWith("@"))
        ) "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
}
