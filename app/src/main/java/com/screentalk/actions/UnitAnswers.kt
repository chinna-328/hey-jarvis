package com.screentalk.actions

import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale

/** Exact unit conversions: length, weight, volume and temperature. */
internal object UnitAnswers {
    private const val NINE = 9.0
    private const val FIVE = 5.0
    private const val FREEZING_F = 32.0
    private const val SIG_FIGS = 6

    private val CONVERT = Regex(
        """^(?:convert\s+)?(-?[\d.,]+)\s*([a-z°]+(?:\s+[a-z]+)?)\s+(?:to|in|into)\s+([a-z°]+(?:\s+[a-z]+)?)$""",
        RegexOption.IGNORE_CASE
    )

    private class Unit(val names: List<String>, val kind: String, val toBase: Double, val label: String)

    private val UNITS = listOf(
        Unit(listOf("km", "kms", "kilometer", "kilometers", "kilometre", "kilometres"), "length", 1000.0, "km"),
        Unit(listOf("m", "meter", "meters", "metre", "metres"), "length", 1.0, "m"),
        Unit(listOf("cm", "centimeter", "centimeters", "centimetre", "centimetres"), "length", 0.01, "cm"),
        Unit(listOf("mm", "millimeter", "millimeters", "millimetre", "millimetres"), "length", 0.001, "mm"),
        Unit(listOf("mi", "mile", "miles"), "length", 1609.344, "miles"),
        Unit(listOf("ft", "foot", "feet"), "length", 0.3048, "feet"),
        Unit(listOf("in", "inch", "inches"), "length", 0.0254, "inches"),
        Unit(listOf("yd", "yard", "yards"), "length", 0.9144, "yards"),
        Unit(listOf("kg", "kgs", "kilo", "kilos", "kilogram", "kilograms"), "mass", 1000.0, "kg"),
        Unit(listOf("g", "gram", "grams", "gm", "gms"), "mass", 1.0, "g"),
        Unit(listOf("lb", "lbs", "pound", "pounds"), "mass", 453.59237, "pounds"),
        Unit(listOf("oz", "ounce", "ounces"), "mass", 28.349523125, "ounces"),
        Unit(listOf("l", "litre", "litres", "liter", "liters"), "volume", 1000.0, "litres"),
        Unit(listOf("ml", "millilitre", "millilitres", "milliliter", "milliliters"), "volume", 1.0, "ml"),
        Unit(listOf("gallon", "gallons", "gal"), "volume", 3785.411784, "US gallons"),
        Unit(listOf("c", "°c", "celsius", "centigrade", "degrees celsius", "degree celsius"), "temp", 1.0, "°C"),
        Unit(listOf("f", "°f", "fahrenheit", "degrees fahrenheit", "degree fahrenheit"), "temp", 1.0, "°F")
    )

    /** Both units, if they measure the same thing and differ. */
    private fun compatible(a: Unit?, b: Unit?): Pair<Unit, Unit>? {
        if (a == null || b == null) return null
        return (a to b).takeIf { a.kind == b.kind && a !== b }
    }

    private fun unit(name: String) = UNITS.firstOrNull { name.trim().lowercase(Locale.ROOT) in it.names }

    /** "convert 5 km to miles", "100 celsius in fahrenheit"; null if the units don't match up. */
    fun convert(t: String): OfflineAnswer? {
        val m = CONVERT.matchEntire(t) ?: return null
        val (amountText, fromText, toText) = m.destructured
        val amount = NumberAnswers.num(amountText)
        val (from, to) = compatible(unit(fromText), unit(toText)) ?: return null
        if (amount == null) return null
        val x = amount.toDouble()
        val result = when {
            from.kind != "temp" -> x * from.toBase / to.toBase
            from.label == "°C" -> x * NINE / FIVE + FREEZING_F
            else -> (x - FREEZING_F) * FIVE / NINE
        }
        return OfflineAnswer.Conversion(
            NumberAnswers.show(amount),
            from.label,
            NumberAnswers.show(BigDecimal(result).round(MathContext(SIG_FIGS))),
            to.label
        )
    }
}
