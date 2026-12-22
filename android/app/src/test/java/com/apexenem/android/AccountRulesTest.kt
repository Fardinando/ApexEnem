package com.apexenem.android

import com.apexenem.android.data.ageFromIso
import com.apexenem.android.data.birthError
import com.apexenem.android.data.birthToIso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class AccountRulesTest {
    private fun day(y: Int, m: Int, d: Int) = Calendar.getInstance().apply { clear(); set(y, m - 1, d) }
    private fun bornYearsAgo(years: Int) = "0101${Calendar.getInstance().get(Calendar.YEAR) - years}"

    @Test fun birthDate() {
        assertEquals("2008-12-31", birthToIso("31122008"))
        assertEquals("2008-12-31", birthToIso("31/12/2008"))
        assertNull(birthToIso("31022008"))
        assertNull(birthToIso("3112"))
    }

    @Test fun ageTurnsOnTheBirthday() {
        assertEquals(17, ageFromIso("2008-12-22", day(2026, 12, 21)))
        assertEquals(18, ageFromIso("2008-12-21", day(2026, 12, 21)))
    }

    @Test fun minorNeedsAnotherAdultsEmailAndConsent() {
        val teen = bornYearsAgo(15)
        assertNull(birthError(bornYearsAgo(30), "a@x.com", "", false))
        assertNotNull(birthError(bornYearsAgo(10), "a@x.com", "mae@x.com", true))
        assertNotNull(birthError(teen, "a@x.com", "", true))
        assertNotNull(birthError(teen, "a@x.com", "A@x.com", true))
        assertNotNull(birthError(teen, "a@x.com", "mae@x.com", false))
        assertNull(birthError(teen, "a@x.com", "mae@x.com", true))
        assertNotNull(birthError("", "a@x.com", "", false))
    }
}
