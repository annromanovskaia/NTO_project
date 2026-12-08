package ru.nto.guestmanagement.mobile.ui.form

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.CreateRequestBody
import ru.nto.guestmanagement.mobile.data.toApi

enum class FormField(val apiKey: String?) {
    FULL_NAME("fullName"),
    PHONE("phone"),
    ORGANIZATION("organization"),
    PURPOSE("purpose"),
    DATE(null),
    VALID_FROM("validFrom"),
    VALID_TO("validTo"),
    ;

    companion object {
        fun byApiKey(key: String): FormField? = entries.firstOrNull { it.apiKey == key }
    }
}

data class FormInput(
    val fullName: String = "",
    val phone: String = "",
    val organization: String = "",
    val purpose: String = "",
    val date: String = "",
    val timeFrom: String = "",
    val timeTo: String = "",
) {
    operator fun get(field: FormField): String = when (field) {
        FormField.FULL_NAME -> fullName
        FormField.PHONE -> phone
        FormField.ORGANIZATION -> organization
        FormField.PURPOSE -> purpose
        FormField.DATE -> date
        FormField.VALID_FROM -> timeFrom
        FormField.VALID_TO -> timeTo
    }

    fun with(field: FormField, value: String): FormInput = when (field) {
        FormField.FULL_NAME -> copy(fullName = value)
        FormField.PHONE -> copy(phone = value)
        FormField.ORGANIZATION -> copy(organization = value)
        FormField.PURPOSE -> copy(purpose = value)
        FormField.DATE -> copy(date = value)
        FormField.VALID_FROM -> copy(timeFrom = value)
        FormField.VALID_TO -> copy(timeTo = value)
    }
}

data class ValidationResult(
    val errors: Map<FormField, Int>,
    val body: CreateRequestBody?,
)

private val PHONE_FORMAT = Regex("^\\+7[0-9]{10}$")
private val DATE_FORMAT = Regex("^[0-9]{2}\\.[0-9]{2}\\.[0-9]{4}$")
private val TIME_FORMAT = Regex("^[0-9]{2}:[0-9]{2}$")

private val dateParser: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

fun parseFormDate(text: String): LocalDate? {
    val value = text.trim()
    if (!DATE_FORMAT.matches(value)) return null
    return try {
        LocalDate.parse(value, dateParser)
    } catch (e: DateTimeParseException) {
        null
    }
}

fun parseFormTime(text: String): LocalTime? {
    val value = text.trim()
    if (!TIME_FORMAT.matches(value)) return null
    val hour = value.substring(0, 2).toInt()
    val minute = value.substring(3, 5).toInt()
    if (hour > 23 || minute > 59) return null
    return LocalTime.of(hour, minute)
}

fun validateForm(input: FormInput, now: LocalDateTime): ValidationResult {
    val errors = LinkedHashMap<FormField, Int>()

    val fullName = input.fullName.trim()
    if (fullName.length !in 5..150) errors[FormField.FULL_NAME] = R.string.form_error_full_name

    val phone = input.phone.trim()
    if (!PHONE_FORMAT.matches(phone)) errors[FormField.PHONE] = R.string.form_error_phone

    val organization = input.organization.trim()
    if (organization.length > 150) errors[FormField.ORGANIZATION] = R.string.form_error_organization

    val purpose = input.purpose.trim()
    if (purpose.length !in 5..200) errors[FormField.PURPOSE] = R.string.form_error_purpose

    val date = parseFormDate(input.date)
    if (date == null) errors[FormField.DATE] = R.string.form_error_date

    val from = parseFormTime(input.timeFrom)
    val to = parseFormTime(input.timeTo)

    when {
        from == null -> errors[FormField.VALID_FROM] = R.string.form_error_time_from_format
        date != null && LocalDateTime.of(date, from).isBefore(now) ->
            errors[FormField.VALID_FROM] = R.string.form_error_time_from_past
    }
    when {
        to == null -> errors[FormField.VALID_TO] = R.string.form_error_time_to_format
        from != null && !to.isAfter(from) -> errors[FormField.VALID_TO] = R.string.form_error_time_to_order
    }

    val body = if (errors.isEmpty() && date != null && from != null && to != null) {
        CreateRequestBody(
            fullName = fullName,
            phone = phone,
            organization = organization.ifEmpty { null },
            purpose = purpose,
            validFrom = LocalDateTime.of(date, from).toApi(),
            validTo = LocalDateTime.of(date, to).toApi(),
        )
    } else {
        null
    }
    return ValidationResult(errors, body)
}
