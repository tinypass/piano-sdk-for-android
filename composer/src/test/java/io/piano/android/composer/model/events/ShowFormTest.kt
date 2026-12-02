package io.piano.android.composer.model.events

import com.squareup.moshi.Moshi
import io.piano.android.composer.model.DisplayMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ShowFormTest {
    private val adapter = Moshi.Builder().build().adapter(ShowForm::class.java)

    @Test
    fun parseClassicFormWithoutTemplateFields() {
        val showForm = assertNotNull(adapter.fromJson("{$COMMON_FIELDS}"))
        assertEquals(FORM_NAME, showForm.formName)
        assertEquals(DisplayMode.MODAL, showForm.displayMode)
        assertNull(showForm.engine)
        assertNull(showForm.templateId)
        assertNull(showForm.templateVariantId)
    }

    @Test
    fun parseClassicFormWithNullTemplateFields() {
        val showForm = assertNotNull(
            adapter.fromJson("""{$COMMON_FIELDS,"templateId":null,"templateVariantId":null}"""),
        )
        assertNull(showForm.engine)
        assertNull(showForm.templateId)
        assertNull(showForm.templateVariantId)
    }

    @Test
    fun parseLightweightForm() {
        val showForm = assertNotNull(
            adapter.fromJson(
                """{$COMMON_FIELDS,"engine":"LIGHTWEIGHT","templateId":"$TEMPLATE_ID",""" +
                    """"templateVariantId":"$TEMPLATE_VARIANT_ID"}""",
            ),
        )
        assertEquals("LIGHTWEIGHT", showForm.engine)
        assertEquals(TEMPLATE_ID, showForm.templateId)
        assertEquals(TEMPLATE_VARIANT_ID, showForm.templateVariantId)
    }

    companion object {
        private const val FORM_NAME = "form"
        private const val TEMPLATE_ID = "OTXXXXXXXXXX"
        private const val TEMPLATE_VARIANT_ID = "OTVXXXXXXXXX"
        private const val COMMON_FIELDS = """"formName":"$FORM_NAME","hideCompletedFields":true,""" +
            """"containerSelector":"","displayMode":"modal","showCloseButton":true"""
    }
}
