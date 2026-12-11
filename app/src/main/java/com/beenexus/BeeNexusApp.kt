package com.beenexus

import android.app.Application
import android.content.Context
import com.beenexus.core.common.ReminderScheduler
import com.beenexus.core.database.BeeNexusDatabase
import com.beenexus.core.preferences.SettingsRepository
import com.beenexus.data.NexusStateRepository
import com.beenexus.data.repository.CooldownRepository
import com.beenexus.data.repository.GoalRepository
import com.beenexus.data.repository.ItemRepository
import com.beenexus.data.repository.MobRepository
import com.beenexus.data.repository.PresetRepository
import com.beenexus.data.repository.ProfileRepository
import com.beenexus.data.repository.QuestRepository
import com.beenexus.data.repository.RouteRepository
import com.beenexus.data.repository.SessionRepository
import com.beenexus.data.repository.StickerRepository
import com.beenexus.data.repository.ToolRepository
import com.beenexus.features.autoimport.ScreenshotAutoImporter
import com.beenexus.features.autoitems.domain.BoostPlanner
import com.beenexus.features.besthive.domain.BestHiveEngine
import com.beenexus.features.bosshunter.domain.MobTimerEngine
import com.beenexus.features.smartfarm.domain.AdaptiveFarmEngine
import com.beenexus.features.smartfarm.domain.SmartFarmEngine
import com.beenexus.features.smartfarm.domain.SmartPriorityEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Ручной DI: один контейнер зависимостей на процесс. Хранит только applicationContext. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database = BeeNexusDatabase.build(appContext)
    val settings = SettingsRepository(appContext)
    val reminders = ReminderScheduler(appContext)

    val profiles = ProfileRepository(database)
    val sessions = SessionRepository(database)
    val quests = QuestRepository(database)
    val goals = GoalRepository(database)
    val mobs = MobRepository(database)
    val items = ItemRepository(database)
    val stickers = StickerRepository(database)
    val tools = ToolRepository(database)
    val routes = RouteRepository(database)
    val presets = PresetRepository(database)
    val cooldowns = CooldownRepository(database)

    val bestHive = BestHiveEngine()
    val smartFarm = SmartFarmEngine()
    val priority = SmartPriorityEngine()
    val mobEngine = MobTimerEngine()
    val boostPlanner = BoostPlanner()
    val adaptiveFarm = AdaptiveFarmEngine(smartFarm)

    val screenshots = ScreenshotAutoImporter(appContext, appScope, profiles, database.sampleDao(), settings)

    val state = NexusStateRepository(
        appScope, profiles, settings, quests, items, mobs, stickers, presets, sessions, routes, cooldowns,
        smartFarm, priority, mobEngine, adaptiveFarm
    )
}

class BeeNexusApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReminderScheduler.ensureChannel(this)
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as BeeNexusApp).container
