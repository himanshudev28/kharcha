package com.kharcha.app

import android.app.Application
import android.content.Context
import com.kharcha.app.capture.Notifier
import com.kharcha.app.data.AppDatabase
import com.kharcha.app.data.Prefs
import com.kharcha.app.data.TxnRepository
import com.kharcha.app.util.Months
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.YearMonth

/** Manual, lazy dependency container: nothing is built until first used, keeping cold start fast. */
class AppContainer(private val context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db: AppDatabase by lazy { AppDatabase.build(context) }
    val prefs: Prefs by lazy { Prefs(context) }
    val notifier: Notifier by lazy { Notifier(context, prefs) }
    /** ~300 KB offline classifier; read from assets the first time a merchant needs it (never on the main thread). */
    private val merchantModel = lazy {
        runCatching { context.assets.open("merchant_model.bin").use { com.kharcha.app.parse.MerchantModel.load(it) } }.getOrNull()
    }
    val repository: TxnRepository by lazy { TxnRepository(db, prefs, notifier, merchantModel) }

    /** Month shown on Home and Activity. Shared so both screens stay in step. */
    val selectedMonth = MutableStateFlow(YearMonth.now(Months.zone))

    /** The real current month. Refreshed each time the app is opened, since it can stay in memory for days. */
    val currentMonth = MutableStateFlow(selectedMonth.value)

    fun refreshMonth(now: YearMonth = YearMonth.now(Months.zone)) {
        val before = currentMonth.value
        if (now == before) return
        currentMonth.value = now
        selectedMonth.compareAndSet(before, now) // was on "this month": stay on it. An older month they picked stays put.
    }
}

class KharchaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
