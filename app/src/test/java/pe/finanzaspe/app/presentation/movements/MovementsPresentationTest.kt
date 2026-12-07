package pe.finanzaspe.app.presentation.movements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementsPresentationTest {
    @Test
    fun movementAmountStaysInSingleLine() {
        assertEquals(1, movementAmountMaxLines())
        assertFalse(movementAmountSoftWrap())
    }

    @Test
    fun advancedFiltersUseBottomSheet() {
        assertTrue(movementAdvancedFiltersUseBottomSheet())
    }

    @Test
    fun emailSubjectBecomesShortTitle() {
        org.junit.Assert.assertEquals(
            "Consumo con tarjeta",
            movementFriendlyDescription("CARD_PURCHASE - Realizaste un consumo con tu Tarjeta de Débito BCP - Servicio")
        )
        org.junit.Assert.assertEquals("OKT*TIENDA", movementFriendlyDescription("OKT*TIENDA"))
    }
}
