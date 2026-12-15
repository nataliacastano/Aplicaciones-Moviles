package com.example.gestorempresa.ui.home

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import com.example.gestorempresa.data.local.HomeDatabase
import com.example.gestorempresa.data.local.HomeShift
import com.example.gestorempresa.data.local.HomeWeeklyTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PlanningWorkspaceTest {
    @Test fun roomPlanningReachesWorkspaceAndUpdatesWithoutReopening() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), HomeDatabase::class.java).build()
        val store = ViewModelStore()
        try {
            val dao = db.homeDao()
            val vm = ViewModelProvider(store, object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                    HomeWorkspaceViewModel(dao) as T
            })[HomeWorkspaceViewModel::class.java]
            dao.addShift(HomeShift(workerKind = "EMPLEADO", workerId = 1, projectId = 2,
                startDate = "2026-12-15", endDate = "2026-12-15", startTime = "08:00", endTime = "16:00"))
            dao.addWeeklyTime(HomeWeeklyTime(scheduleKind = "HABITUAL", workerKind = "EMPLEADO",
                workerId = 1, dayOfWeek = 2, startTime = "08:00", endTime = "16:00"))
            val state = withTimeout(15000) { vm.state.first { it.shifts.size == 1 && it.weeklyTimes.size == 1 } }
            assertEquals(2L, state.shifts.single().projectId)
            assertEquals(2, state.weeklyTimes.single().dayOfWeek)
            dao.addWeeklyTime(HomeWeeklyTime(scheduleKind = "APERTURA", dayOfWeek = 3, startTime = "09:00", endTime = "18:00"))
            assertEquals(2, withTimeout(15000) { vm.state.first { it.weeklyTimes.size == 2 } }.weeklyTimes.size)
        } finally {
            store.clear()
            db.close()
            Dispatchers.resetMain()
        }
    }
}
