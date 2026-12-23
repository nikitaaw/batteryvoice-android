package com.example.batteryvoice.model

import com.example.batteryvoice.model.BatteryThresholdManager
import com.example.batteryvoice.model.SpeechAction
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class BatteryThresholdManagerTest {

    private lateinit var manager: BatteryThresholdManager

    @Before
    fun setUp() {
        manager = BatteryThresholdManager()
    }

    @Test
    fun `21% to 20% triggers once`() {
        manager.initialize(100, false)
        
        val action1 = manager.updateState(21, false)
        assertEquals(SpeechAction.NONE, action1)
        
        val action2 = manager.updateState(20, false)
        assertEquals(SpeechAction.CHARGE_ME_PLEASE, action2)
        
        val action3 = manager.updateState(19, false)
        assertEquals(SpeechAction.NONE, action3) // Не срабатывает повторно
    }

    @Test
    fun `rise above 20% rearms threshold`() {
        manager.initialize(100, false)
        manager.updateState(20, false) // Сработало
        
        val action = manager.updateState(25, true) // Зарядка и подъем выше 20%
        assertEquals(SpeechAction.NONE, action)
        
        // Теперь при разрядке до 20% должно снова сработать
        val action2 = manager.updateState(20, false)
        assertEquals(SpeechAction.CHARGE_ME_PLEASE, action2)
    }

    @Test
    fun `10% triggers independently`() {
        manager.initialize(100, false)
        manager.updateState(20, false) // Сработало 20%
        
        val action = manager.updateState(10, false)
        assertEquals(SpeechAction.CHARGE_10_PERCENT, action)
    }

    @Test
    fun `charging prevents alerts`() {
        manager.initialize(100, false)
        
        val action = manager.updateState(15, true)
        assertEquals(SpeechAction.NONE, action)
        
        val action2 = manager.updateState(5, true)
        assertEquals(SpeechAction.NONE, action2)
    }

    @Test
    fun `power connected always gives I_AM_CHARGING`() {
        manager.initialize(50, false)
        
        val action = manager.onPowerConnected()
        assertEquals(SpeechAction.I_AM_CHARGING, action)
        
        // Даже если вызвать дважды подряд (имитация событий)
        val action2 = manager.onPowerConnected()
        assertEquals(SpeechAction.I_AM_CHARGING, action2)
    }

    @Test
    fun `initial state below threshold does not trigger immediately`() {
        // Старт при 15% без зарядки
        manager.initialize(15, false)
        
        // Первое обновление (например, пришло событие батареи) не должно вызывать алерт
        val action = manager.updateState(15, false)
        assertEquals(SpeechAction.NONE, action)
        
        // Но падение до 10% должно сработать
        val action2 = manager.updateState(10, false)
        assertEquals(SpeechAction.CHARGE_10_PERCENT, action2)
    }
}
