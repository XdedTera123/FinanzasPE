package pe.finanzaspe.app.presentation.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class AppNavigationConfigTest {
    @Test
    fun quickAddOffersExpenseAndIncomeRegistration() {
        assertEquals(listOf("Registrar gasto", "Registrar ingreso"), QuickAddActions.map { it.first })
        assertEquals(listOf("movement_form?type=EXPENSE", "movement_form?type=INCOME"), QuickAddActions.map { it.second })
    }

    @Test
    fun bottomNavigationHasThreeScreens() {
        assertEquals(listOf("Resumen", "Movimientos", "Por revisar"), MainBottomDestinations.map { it.label })
    }
}
