package com.nizamkhadijah.laundrymanagement.domain.partner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 28, 30, 33, 36])
class PartnerProgramRuleConfigValidatorTest {

    @Test
    fun `rejects empty, whitespace, malformed, trailing comma, single-quoted, trailing-garbage, root-array, and root-scalar inputs`() {
        val invalidInputs = listOf(
            "empty" to "",
            "spaces" to "   ",
            "tabs_newlines" to "\t\n\r ",
            "unquoted_key_and_value" to "{bad:json}",
            "not_json_braces" to "{not_json}",
            "trailing_comma_object" to """{"a":1,}""",
            "trailing_comma_nested_object" to """{"a":{"b":2,}}""",
            "trailing_comma_nested_array" to """{"a":[1,2,]}""",
            "single_quoted_key_and_value" to "{'a':1}",
            "single_quoted_value" to """{"a":'x'}""",
            "trailing_garbage" to """{"a":1} trailing""",
            "trailing_second_object" to """{"a":1} {"b":2}""",
            "trailing_comma_after_root" to """{"a":1},""",
            "comment_in_json" to """{"a":1 /* comment */}""",
            "leading_zero_number" to """{"a":01}""",
            "nan_number" to """{"a":NaN}""",
            "duplicate_keys_top_level" to """{"a":1,"a":2}""",
            "duplicate_keys_nested" to """{"outer":{"k":"x","k":"y"}}""",
            "utf8_bom_prefix" to "\uFEFF{\"a\":1}",
            "root_array_empty" to "[]",
            "root_array_values" to "[1,2]",
            "root_scalar_string" to "\"hello\"",
            "root_scalar_number" to "123",
            "root_scalar_true" to "true",
            "root_scalar_false" to "false",
            "root_scalar_null" to "null"
        )

        invalidInputs.forEach { (label, raw) ->
            val result = PartnerProgramRuleConfigValidator.validate(raw)
            assertTrue(
                "Expected Invalid for [$label]: $raw",
                result is PartnerProgramRuleConfigValidator.ValidationResult.Invalid
            )
            assertFalse(
                "Expected isValidRuleConfigObject == false for [$label]",
                PartnerProgramRuleConfigValidator.isValidRuleConfigObject(raw)
            )
            var threw = false
            try {
                PartnerProgramRuleConfigValidator.requireValidRuleConfigObject(raw)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected IllegalArgumentException for [$label]", threw)
        }
    }

    @Test
    fun `accepts valid JSON objects with nested objects, arrays, unicode, numbers, booleans, and null`() {
        val validInputs = listOf(
            "empty_object" to "{}",
            "schema_version" to """{"schema_version":1}""",
            "whitespace_wrapped" to " \n\t { \"schema_version\" : 1 } \r\n ",
            "nested_object" to """{"credit":{"tier":{"max_orders":5,"label":"gold"}}}""",
            "array_inside_object" to """{"tiers":[1,2,{"code":"VIP","active":true}]}""",
            "unicode_strings" to """{"title":"Parfum Melati ☕","escaped":"\u00e9\u2603"}""",
            "integer_and_decimal" to """{"int_pos":42,"int_neg":-7,"zero":0,"decimal":0.125,"sci":1.5e-2}""",
            "boolean_and_null" to """{"enabled":true,"archived":false,"note":null}"""
        )

        validInputs.forEach { (label, raw) ->
            val result = PartnerProgramRuleConfigValidator.validate(raw)
            assertTrue(
                "Expected Valid for [$label]: $raw -> $result",
                result is PartnerProgramRuleConfigValidator.ValidationResult.Valid
            )
            assertTrue(
                "Expected isValidRuleConfigObject == true for [$label]",
                PartnerProgramRuleConfigValidator.isValidRuleConfigObject(raw)
            )
            PartnerProgramRuleConfigValidator.requireValidRuleConfigObject(raw)
        }
    }
}
