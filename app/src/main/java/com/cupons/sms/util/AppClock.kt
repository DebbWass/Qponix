package com.cupons.sms.util

import javax.inject.Inject
import javax.inject.Singleton

/** שעון מוזרק — כדי שבדיקות יוכלו לשלוט בזמן (מעברי טאבים לפי תפוגה) */
interface AppClock {
    fun now(): Long
}

@Singleton
class SystemAppClock @Inject constructor() : AppClock {
    override fun now(): Long = System.currentTimeMillis()
}
