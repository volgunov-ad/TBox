package vad.dashing.tbox

import android.app.PendingIntent
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dashingineering.jetour.tboxcore.TBoxClient
import dashingineering.jetour.tboxcore.types.TBoxClientCallback
import dashingineering.jetour.tboxcore.types.LogType
import dashingineering.jetour.tboxcore.types.TBoxStatus
import dashingineering.jetour.tboxcore.types.TBoxStatusType
import dashingineering.jetour.tboxcore.util.TBoxReceivedMessage
import vad.dashing.tbox.externalapi.ExternalApiConstants
import vad.dashing.tbox.location.GeoDisplayRepository
import vad.dashing.tbox.location.GeoDisplaySourcePassthrough
import vad.dashing.tbox.location.GeoDisplayState
import vad.dashing.tbox.location.LocationIncomingBitRate
import vad.dashing.tbox.location.LocationMockManager
import vad.dashing.tbox.location.MockCanSpeedMode
import vad.dashing.tbox.location.MockHeadingSource
import vad.dashing.tbox.location.MockLocationJob
import vad.dashing.tbox.location.roadmatch.RoadMatchAnchorRepository
import vad.dashing.tbox.location.roadmatch.RoadMatchAnchorState
import vad.dashing.tbox.location.roadmatch.RoadMatchController
import vad.dashing.tbox.location.roadmatch.RoadMatchDemand
import vad.dashing.tbox.location.roadmatch.RoadMatchOverlayPublisher
import vad.dashing.tbox.location.roadmatch.RoadMatchOverlayRepository
import vad.dashing.tbox.location.roadmatch.RoadMatchWidgetPresence
import vad.dashing.tbox.location.roadmatch.RoadGraphStore
import vad.dashing.tbox.speedcam.SpeedCamLookahead
import vad.dashing.tbox.speedcam.SpeedCamPackManager
import vad.dashing.tbox.speedcam.SpeedCamPackManagerHolder
import vad.dashing.tbox.speedcam.SpeedCamRepository
import vad.dashing.tbox.speedcam.SpeedCamUiState
import vad.dashing.tbox.speedcam.SpeedCamWidgetPresence
import vad.dashing.tbox.esp.BleRelaySendResult
import vad.dashing.tbox.esp.EspCompanionManager
import vad.dashing.tbox.hotspot.HuSoftApRouter
import vad.dashing.tbox.newyear.NewYearGreetingOverlayController
import vad.dashing.tbox.newyear.runNewYearGreeting
import vad.dashing.tbox.obd.Elm327Manager
import vad.dashing.tbox.obd.ObdInterestAggregator
import vad.dashing.tbox.obd.ObdRepository
import vad.dashing.tbox.esp.EspBleRelayChannel
import vad.dashing.tbox.esp.EspBleRelayIds
import vad.dashing.tbox.esp.EspCompanionRepository
import vad.dashing.tbox.esp.PhoneUsbEvent
import vad.dashing.tbox.phoneble.PhoneDirectServer
import vad.dashing.tbox.esp.AndroidLocationSource
import vad.dashing.tbox.esp.LocationSource
import vad.dashing.tbox.wifimodem.MdcModemPath
import vad.dashing.tbox.wifimodem.MdcSilenceClear
import vad.dashing.tbox.wifimodem.ModemConnectionCheck
import vad.dashing.tbox.wifimodem.ModemStatusCodes
import vad.dashing.tbox.wifimodem.ModemSource
import vad.dashing.tbox.wifimodem.WifiModemModel
import vad.dashing.tbox.wifimodem.WifiModemPoller
import vad.dashing.tbox.internet.HuInternetMonitor
import vad.dashing.tbox.internet.HuInternetProbe
import vad.dashing.tbox.usbgnss.GnssModuleCommands
import vad.dashing.tbox.usbgnss.GnssModuleFamily
import vad.dashing.tbox.usbgnss.GnssModuleIdentity
import vad.dashing.tbox.usbgnss.GnssModuleProbe
import vad.dashing.tbox.usbgnss.UsbGnssAutoBaud
import vad.dashing.tbox.usbgnss.UsbGnssDeviceIds
import vad.dashing.tbox.usbgnss.UsbGnssDeviceScanner
import vad.dashing.tbox.usbgnss.UsbGnssRepository
import vad.dashing.tbox.usbgnss.UsbNmeaLocationSource
import vad.dashing.tbox.esp.Um980Commands
import vad.dashing.tbox.esp.Um980ConfigUiStore
import vad.dashing.tbox.esp.EspCompanionProtocol
import vad.dashing.tbox.crt.CrtCommandTrace
import vad.dashing.tbox.crt.parseCrtCommand
import vad.dashing.tbox.uda.CrtVctrlProtocol
import vad.dashing.tbox.uda.UdaDiag
import vad.dashing.tbox.uda.UdaDtcEntry
import vad.dashing.tbox.uda.UdaDtcSession
import vad.dashing.tbox.uda.UdaEcuCatalog
import vad.dashing.tbox.uda.UdaProtocol
import vad.dashing.tbox.uda.UdaUdsProbe
import vad.dashing.tbox.uda.UdaUdsProbeTrace
import vad.dashing.tbox.uda.TrialUdsCatalog
import vad.dashing.tbox.um980fw.EspUm980BinaryTransport
import vad.dashing.tbox.um980fw.Um980FirmwareUpdater
import vad.dashing.tbox.um980fw.Um980FirmwareUiStore
import vad.dashing.tbox.um980fw.UsbUm980BinaryTransport
import android.hardware.usb.UsbManager
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.*
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min
import vad.dashing.tbox.fuellevelcalibration.FuelCalibrationJson
import vad.dashing.tbox.fuellevelcalibration.FuelCalibrationLive
import vad.dashing.tbox.fuellevelcalibration.FuelEntry
import vad.dashing.tbox.fuellevelcalibration.FuelFilter
import vad.dashing.tbox.fuellevelcalibration.FuelLevelMath
import vad.dashing.tbox.fuellevelcalibration.FuelLevelStableApply
import vad.dashing.tbox.fuellevelcalibration.FuelSmartEstimator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import vad.dashing.tbox.automation.AutomationActionResult
import vad.dashing.tbox.automation.AutomationAction
import vad.dashing.tbox.automation.Android10HardKeySource
import vad.dashing.tbox.automation.AutomationEngine
import vad.dashing.tbox.automation.AutomationHardKeyTracking
import vad.dashing.tbox.automation.AutomationFloatingPanelEnabledOp
import vad.dashing.tbox.automation.AutomationFloatingPanelScope
import vad.dashing.tbox.automation.AutomationFloatingPanelVisibilityOp
import vad.dashing.tbox.automation.AutomationRoadMatchTracking
import vad.dashing.tbox.automation.AutomationRuntimeState
import vad.dashing.tbox.automation.AutomationServiceActions
import vad.dashing.tbox.automation.AutomationStore
import vad.dashing.tbox.automation.EspBleRelayTargetMigration
import vad.dashing.tbox.automation.AutomationSystemEventBus
import vad.dashing.tbox.externalapi.ExternalApiController
import vad.dashing.tbox.externalapi.ExternalApiControllerHolder
import vad.dashing.tbox.automation.floatingPanelEnabledResultMessage
import vad.dashing.tbox.automation.floatingPanelEnabledOp
import vad.dashing.tbox.automation.floatingPanelId
import vad.dashing.tbox.automation.floatingPanelScope
import vad.dashing.tbox.automation.floatingPanelVisibilityOp
import vad.dashing.tbox.automation.floatingPanelVisibilityResultMessage
import vad.dashing.tbox.utils.CanFramesProcess
import vad.dashing.tbox.utils.CanFramesProcess.toFloat
import vad.dashing.tbox.utils.CanFramesProcess.toUInt
import vad.dashing.tbox.utils.CsnOperatorResolver
import vad.dashing.tbox.utils.LocPayloadParser
import vad.dashing.tbox.utils.MotorHoursBuffer
import vad.dashing.tbox.utils.ThemeObserver
import vad.dashing.tbox.mbcan.MbCanAvailability
import vad.dashing.tbox.mbcan.MbCanCommand
import vad.dashing.tbox.mbcan.MbCanDiagnostics
import vad.dashing.tbox.mbcan.DeepCanDiagnostics
import vad.dashing.tbox.mbcan.MbCanRepository
import vad.dashing.tbox.mbcan.Android10VhalRepository
import vad.dashing.tbox.mbcan.MbCanEngineFacade
import vad.dashing.tbox.mbcan.TirePressureDomain
import vad.dashing.tbox.mbcan.UniversalCanRepository
import com.mengbo.mbCan.defines.MBAudioProperty
import vad.dashing.tbox.fuel.FuelCoordinates
import vad.dashing.tbox.fuel.FuelCostAccounting
import vad.dashing.tbox.fuel.FuelPriceClient
import vad.dashing.tbox.fuel.FuelPriceResult
import vad.dashing.tbox.fuel.RefuelPriceRefresh
import vad.dashing.tbox.fuel.FuelTypes
import vad.dashing.tbox.fuel.REFUEL_AMBIENT_TEMP_DEFAULT_C
import vad.dashing.tbox.fuel.RefuelRecord
import vad.dashing.tbox.fuel.RefuelRepository
import vad.dashing.tbox.fuel.ambientTempForCalibrationC
import vad.dashing.tbox.fuel.refuelsListFromJson
import vad.dashing.tbox.freeform.FreeformCompanionSession
import vad.dashing.tbox.freeform.FreeformInvisibleAnchorActivity
import vad.dashing.tbox.freeform.FreeformLaunchHelper
import vad.dashing.tbox.trip.TripFuelAccounting
import vad.dashing.tbox.trip.TripRecord
import vad.dashing.tbox.trip.TripRepository
import vad.dashing.tbox.trip.TripRules
import vad.dashing.tbox.trip.favoritesSetFromJson
import vad.dashing.tbox.trip.tripsListFromJson
import java.net.DatagramPacket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Date
import java.util.concurrent.Executors
import java.util.Locale
import kotlin.let

class BackgroundService : Service() {
    private lateinit var settingsManager: SettingsManager
    private lateinit var appDataManager: AppDataManager
    private val locationMockManager by lazy { LocationMockManager(this) }
    private lateinit var scope: CoroutineScope
    private val job = SupervisorJob()
    private lateinit var autoModemRestart: StateFlow<Boolean>
    private lateinit var autoTboxReboot: StateFlow<Boolean>
    private lateinit var autoSuspendTboxApp: StateFlow<Boolean>
    private lateinit var autoStopTboxApp: StateFlow<Boolean>
    private lateinit var autoSuspendTboxMdc: StateFlow<Boolean>
    private lateinit var autoStopTboxMdc: StateFlow<Boolean>
    private lateinit var autoSuspendTboxSwd: StateFlow<Boolean>
    private lateinit var autoSuspendTboxLoc: StateFlow<Boolean>
    private lateinit var autoPreventTboxRestart: StateFlow<Boolean>
    private lateinit var getCanFrame: StateFlow<Boolean>
    private lateinit var noTboxConnect: StateFlow<Boolean>
    private lateinit var getCycleSignal: StateFlow<Boolean>
    private lateinit var getLocData: StateFlow<Boolean>
    private lateinit var locationSource: StateFlow<LocationSource>
    private lateinit var modemSource: StateFlow<ModemSource>
    private lateinit var wifiModemModel: StateFlow<WifiModemModel>
    private lateinit var wifiModemHost: StateFlow<String>
    private lateinit var wifiModemPassword: StateFlow<String>
    private lateinit var wifiModemPollIntervalSec: StateFlow<Int>
    private var wifiModemPoller: WifiModemPoller? = null
    private lateinit var huInternetProbeUrl: StateFlow<String>
    private lateinit var huInternetProbeIntervalSec: StateFlow<Int>
    private lateinit var huInternetProbeEnabled: StateFlow<Boolean>
    private var huInternetMonitor: HuInternetMonitor? = null
    private lateinit var espCompanionEnabled: StateFlow<Boolean>
    private lateinit var elm327Enabled: StateFlow<Boolean>
    private lateinit var elm327DeviceAddress: StateFlow<String>
    private lateinit var elm327PairingPin: StateFlow<String>
    private lateinit var usbGnssDeviceId: StateFlow<String>
    private lateinit var usbGnssBaud: StateFlow<Int>
    private lateinit var usbGnssRequestVtg: StateFlow<Boolean>
    private lateinit var usbGnssRequestZda: StateFlow<Boolean>
    private lateinit var usbGnssRequestGst: StateFlow<Boolean>
    private lateinit var espUm980RequestVtg: StateFlow<Boolean>
    private lateinit var espUm980RequestZda: StateFlow<Boolean>
    private lateinit var espUm980RequestGst: StateFlow<Boolean>
    private var espCompanionManager: EspCompanionManager? = null
    private var phoneSnapGen: Int = 1
    private var espPanelPort = ExternalApiConstants.DEFAULT_PORT
    private var espApSsid = ""
    private var espApPsk = ""
    private val espSoftApRouterGeneration = AtomicInteger(0)
    private val udaDtcReadTicket = AtomicInteger(0)
    private val udaUdsProbeTicket = AtomicInteger(0)
    /** Delays companion USB claim until service startup and HU USB-host settle complete. */
    private var espCompanionStartJob: Job? = null
    private var bleRelayMigrateJob: Job? = null
    private var elm327Manager: Elm327Manager? = null
    private var elm327StartJob: Job? = null
    private var androidLocationSource: AndroidLocationSource? = null
    private var usbNmeaLocationSource: UsbNmeaLocationSource? = null
    /** Polls until selected GNSS is connected — avoids USB Host churn and retries deny/open fail. */
    private var usbGnssPresenceJob: Job? = null
    /** Ignore disconnect→restart briefly after intentional target change (avoids double permission). */
    @Volatile private var suppressUsbGnssRestartUntilElapsedMs: Long = 0L
    private lateinit var widgetShowIndicator: StateFlow<Boolean>
    private lateinit var widgetShowLocIndicator: StateFlow<Boolean>
    private lateinit var mockLocation: StateFlow<Boolean>
    private lateinit var mockPowerState: StateFlow<vad.dashing.tbox.location.MockPowerState>
    private lateinit var mockLocationPeriodMs: StateFlow<Long>
    private lateinit var mockRetentionAccuracyCeilingM: StateFlow<Float>
    private lateinit var mockCanSpeedMode: StateFlow<MockCanSpeedMode>
    private lateinit var mockHeadingSource: StateFlow<MockHeadingSource>
    private lateinit var mockJunkFixFilter: StateFlow<Boolean>
    private lateinit var constantAutoCalibEnabled: StateFlow<Boolean>
    private lateinit var onlineYawCalibEnabled: StateFlow<Boolean>
    private lateinit var idleYawBiasCalibEnabled: StateFlow<Boolean>
    private lateinit var mockConsiderReverse: StateFlow<Boolean>
    private lateinit var mockRoadMatchEnabled: StateFlow<Boolean>
    private lateinit var mockRoadMatchMode: StateFlow<vad.dashing.tbox.location.roadmatch.RoadMatchMode>
    private lateinit var mockRoadMatchTuning:
        StateFlow<vad.dashing.tbox.location.roadmatch.RoadMatchTuning>
    private lateinit var dashboardWidgets: StateFlow<List<FloatingDashboardWidgetConfig>>
    private lateinit var mainScreenDashboards: StateFlow<List<MainScreenPanelConfig>>
    /** Toggle and/or OSM speed-limit widget; pose is nudged only when [RoadMatchDemand.correctPose]. */
    private lateinit var roadMatchDemand: StateFlow<RoadMatchDemand>
    /** One runtime for mock pose correction and the OSM speed-limit widget. */
    private var roadMatchController: RoadMatchController? = null
    private var mockLocationJob: MockLocationJob? = null
    private var constantDrAutoCalibJob: vad.dashing.tbox.location.ConstantDrAutoCalibJob? = null
    private var speedCamTickerJob: Job? = null
    private var androidNavAccessibilityJob: Job? = null
    /** Last live-usable source point for GeoDisplay when mock is off (junk discarded). */
    @Volatile private var lastUsableLocForDisplay: LocValues? = null
    private lateinit var floatingDashboards: StateFlow<List<FloatingDashboardConfig>>
    /** Last signature of fields that affect floating overlay window presence/layout/z-order. */
    private var lastFloatingOverlayLayoutSignature: String? = null
    private lateinit var usageStatsHideFloatingWatchPackages: StateFlow<Set<String>>
    private lateinit var usageStatsHideFloatingPanelIds: StateFlow<Set<String>>
    private lateinit var usageStatsForceShowFloatingWatchPackages: StateFlow<Set<String>>
    private lateinit var usageStatsForceShowFloatingPanelIds: StateFlow<Set<String>>
    private lateinit var canDataSaveCount: StateFlow<Int>
    private lateinit var fuelTankLitersSetting: StateFlow<Int>
    private lateinit var fuelCalibrationJsonSetting: StateFlow<String>
    private lateinit var fuelCalibrationZoneCountSetting: StateFlow<Int>
    private lateinit var fuelCalibrationMaturityThresholdSetting: StateFlow<Int>
    private lateinit var fuelPriceFuelIdSetting: StateFlow<Int>
    private lateinit var splitTripTimeMinutesSetting: StateFlow<Int>
    private lateinit var trackRefuelsSetting: StateFlow<Boolean>
    private lateinit var wheelPressurePersistAcrossStopsSetting: StateFlow<Boolean>
    private val fuelPriceClient by lazy { FuelPriceClient() }
    private val refreshRefuelPricesInFlight = AtomicBoolean(false)

    private val serverPort = 50047
    private var themeObserver: ThemeObserver? = null
    private var tBoxClient: TBoxClient? = null
    @Volatile
    private var lastPacketAtMs: Long = 0
    private val sendRawMessageMutex = Mutex()
    private val tboxClientReconnectMutex = Mutex()
    /** Serializes [onStartCommand] handling so each intent awaits settings snapshot and runs in order. */
    private val commandRouterMutex = Mutex()
    /** Main-thread only: set once the service has entered the foreground state. */
    private var foregroundPromoted = false
    private val packetProcessingDispatcher =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "tbox-packet-processor").apply { isDaemon = true }
        }.asCoroutineDispatcher()

    private var mainJob: Job? = null
    private var periodicJob: Job? = null
    private var apnJob: Job? = null
    private var appCmdJob: Job? = null
    private var crtCmdJob: Job? = null
    private var ssmCmdJob: Job? = null
    private var swdCmdJob: Job? = null
    private var locCmdJob: Job? = null
    private var apnCmdJob: Job? = null
    private var humJob: Job? = null
    private var sendATJob: Job? = null
    private var modemModeJob: Job? = null
    private var checkConnectionJob: Job? = null
    private var tboxClientReconnectJob: Job? = null
    private var versionsJob: Job? = null
    private var generalStateBroadcastJob: Job? = null
    private var settingsListenerJob: Job? = null
    private var dataListenerJob: Job? = null
    private var usageStatsFloatingHideJob: Job? = null
    private var lastUsageStatsOverlayRules: UsageStatsOverlayRulesState? = null
    /** Last non-empty filtered sample; empty UsageStats polls keep this (sticky). */
    private var usageStatsStickyForegroundPackage: String? = null
    /** Last foreground package accepted after [USAGE_STATS_FG_STABLE_POLLS] consecutive matches. */
    private var usageStatsStableForegroundPackage: String? = null
    /** Candidate package awaiting consecutive-poll confirmation before becoming stable. */
    private var usageStatsPendingForegroundPackage: String? = null
    private var usageStatsPendingForegroundStablePolls: Int = 0
    /** Multi-VD sticky hide reason (watched package kept while another app is last-resumed). */
    private var usageStatsStickyHideState: UsageStatsStickyHide.State = UsageStatsStickyHide.State.EMPTY
    /**
     * ElapsedRealtime after which usage-stats force-show may open overlays.
     * Set when [servicePhase] becomes [ServiceLifecyclePhase.Running] (+ settle).
     */
    private var usageStatsForceShowAllowedAfterElapsedMs: Long = Long.MAX_VALUE
    /** Пересчёт литров в баке по калибровке при изменении % или настроек. */
    private var fuelCalibratedLitersJob: Job? = null
    private var getSMSJob: Job? = null
    /** Periodic mbCAN `canGetVehicleParam` / `canGetAudioParam` samples for in-app log (MBCAN_TMP); remove when debugging is done. */
    private var mbCanDebugProbeJob: Job? = null
    /** Serializes delayed / repeated "open MainActivity" commands: each new request replaces the previous. */
    private var openMainActivityJob: Job? = null
    /**
     * Boot-time «open main screen» episode (retries + pending across late BOOT_COMPLETED).
     * Independent of [openMainActivityJob] and of the TBox startup pipeline.
     */
    private var bootOpenMainActivityJob: Job? = null
    private var newYearGreetingJob: Job? = null
    /** Cancels in-flight [ACTION_START] bootstrap if [ACTION_STOP] runs mid-startup. */
    private var serviceStartupJob: Job? = null
    private var serviceStartupGeneration: Long = 0L
    /**
     * [SystemClock.elapsedRealtime] when the current startup job entered
     * [ServiceLifecyclePhase.Starting]; 0 when not in Starting.
     */
    @Volatile
    private var serviceStartingEnteredElapsedMs: Long = 0L
    /** Forces FullPipeline if Starting stays past [BackgroundServiceStartupGate.STUCK_STARTING_TIMEOUT_MS]. */
    private var startingStuckWatchdogJob: Job? = null
    private var infraBootstrapJob: Job? = null
    private var automationEngine: AutomationEngine? = null
    private var widgetButtonBindingCoordinator: WidgetButtonBindingCoordinator? = null
    private var externalApiController: ExternalApiController? = null
    private var phoneDirectServer: PhoneDirectServer? = null
    private var packetSilenceChecks: Int = 0
    private var tboxSwdKeepaliveLastMs: Long = 0L

    /** Completes after settings [StateFlow]s are bound and initial trips are loaded from disk (or failed safely). */
    private val serviceInfraReady = CompletableDeferred<Unit>()

    private data class TimingMark(val label: String, val elapsedMs: Long)

    private val timingMarks = mutableListOf<TimingMark>()

    private fun timingReset() {
        timingMarks.clear()
    }

    private fun timingMark(label: String) {
        timingMarks.add(TimingMark(label, SystemClock.elapsedRealtime()))
    }

    private fun timingLog(tag: String) {
        if (timingMarks.isEmpty()) return
        val sb = StringBuilder()
        var prev = timingMarks[0].elapsedMs
        val base = prev
        for (m in timingMarks) {
            val delta = m.elapsedMs - prev
            val cum = m.elapsedMs - base
            if (sb.isNotEmpty()) sb.append(" | ")
            sb.append(m.label).append(" +").append(delta).append("ms (Σ ").append(cum).append("ms)")
            prev = m.elapsedMs
        }
        TboxRepository.addLog("DEBUG", tag, sb.toString())
        Log.d("TboxTimings", "$tag: $sb")
        timingMarks.clear()
    }

    @Volatile
    var servicePhase: ServiceLifecyclePhase = ServiceLifecyclePhase.Idle
        internal set

    /** True after [reloadTripsFromDataStoreSuspend] has applied disk trips to [vad.dashing.tbox.trip.TripRepository]. */
    private val tripsFromDiskReady = AtomicBoolean(false)

    private var netUpdateTime: Long = 5000
    private var apnUpdateTime: Long = 10000
    private var netUpdateCount: Int = 0
    private var apn1UpdateCount: Int = 0
    private var apn2UpdateCount: Int = 0
    /**
     * Silence-clear of [TboxRepository.netState] is armed only after the first successful
     * MDC net answer in the current updater run. Prevents «Модем → Данные» empty flicker
     * while the first replies are still in flight after Wi‑Fi→TBox (or updater restart).
     */
    private var netSilenceClearArmed: Boolean = false
    private var apn1SilenceClearArmed: Boolean = false
    private var apn2SilenceClearArmed: Boolean = false
    private var apnCheck: Boolean = false
    private var stopTboxAppLastTime = System.currentTimeMillis()
    private var stopTboxMdcLastTime = System.currentTimeMillis()
    private var suspendTboxAppLastTime = System.currentTimeMillis()
    private var suspendTboxMdcLastTime = System.currentTimeMillis()
    private var suspendTboxSwdLastTime = System.currentTimeMillis()
    private var suspendTboxLocLastTime = System.currentTimeMillis()
    private var preventRestartLastTime = System.currentTimeMillis()

    private val broadcastReceiver = TboxBroadcastReceiver()
    private val broadcastSenderLazy = lazy { TboxBroadcastSender(this, scope) }
    val broadcastSender get() = broadcastSenderLazy.value

    private val overlayControllerLazy = lazy {
        FloatingOverlayController(
            service = this,
            settingsManager = settingsManager,
            appDataManager = appDataManager,
            overlayScope = scope,
            onRebootTbox = { crtRebootTbox() },
            onTripFinishAndStart = { scope.launch { finishActiveTripAndStartNew() } }
        )
    }
    private val overlayController get() = overlayControllerLazy.value

    private var motorHoursBuffer = MotorHoursBuffer(0.05f)

    /**
     * In-RAM state for automatic trips: [onTripPeriodicSample] runs on a 1 s tick (RPM snapshot).
     * Split-window length comes from [splitTripTimeMinutesSetting] (same semantics as [vad.dashing.tbox.trip.TripRules]).
     */
    private var tripPrevRpmForStart = 0f
    /** True once we have seen RPM > 0 this service session; blocks spurious "new trip" on first samples. */
    private var tripRpmWasPositiveSinceService = false
    /**
     * After engine-off, the ended trip id if we might merge it back when RPM returns within the split window.
     */
    private var tripPendingSplitTripId: String? = null
    /** Wall clock when RPM last went to zero while a trip was active; used to measure off-engine pause. */
    private var tripRpmZeroAtMs: Long? = null
    private var tripLastSampleElapsedMs: Long = 0L
    private var tripLastOdometer: UInt? = null
    private var tripStartOdometer: UInt? = null
    /** Last fuel % used for step consumption between samples; aligned with [vad.dashing.tbox.trip.TripRecord.fuelBaselinePercent]. */
    private var tripLastFuelPercent: Float? = null
    /** Last fuel level in calibrated standard liters; aligned with [vad.dashing.tbox.trip.TripRecord.fuelBaselineLiters]. */
    private var tripLastFuelLitersCalibrated: Float? = null
    private var tripLastPeriodicPersistAt = SystemClock.elapsedRealtime()
    private var tripLastPersistedSnapshot: TripRecord? = null
    private var tripLastPersistedPersistentSnapshot: TripRecord? = null
    /** First periodic sample after service start or reload: special-case resume vs new trip without double-counting. */
    private var tripFirstSampleAfterSessionStart = true
    private var wheelPulseJob: Job? = null
    private var wheelPulseOdometerJob: Job? = null
    private var lastPersistedWheelPulseCalib: vad.dashing.tbox.vehicle.WheelPulseCalibration? = null
    private var pendingWheelPulseCalib: vad.dashing.tbox.vehicle.WheelPulseCalibration? = null
    private var wheelPulsePersistJob: Job? = null
    private var lastWheelPulsePersistElapsedMs: Long = 0L
    private var isLastSMS: Boolean = false

    companion object {
        private const val APP_CODE = 0x2F.toByte()
        private const val MDC_CODE = 0x25.toByte()
        private const val LOC_CODE = 0x29.toByte()
        private const val CRT_CODE = 0x23.toByte()
        private const val SWD_CODE = 0x2D.toByte()
        private const val NTM_CODE = 0x24.toByte()
        private const val HUM_CODE = 0x30.toByte()
        private const val GATE_CODE = 0x37.toByte()
        private const val UDA_CODE = 0x38.toByte()
        private const val SELF_CODE = 0x50.toByte()
        private const val DEFAULT_TBOX_IP = "192.168.225.1"
        @Volatile
        private var isRunning = false
        const val LOCATION_UPDATE_TIME = BackgroundServiceContract.LOCATION_UPDATE_TIME
        const val NOTIFICATION_ID = BackgroundServiceContract.NOTIFICATION_ID
        const val CHANNEL_ID = BackgroundServiceContract.CHANNEL_ID
        private const val WHEEL_PULSE_CAN_SOURCE_ID = "wheelPulseOdometer"
        /**
         * UDP keep-alive via SWD VERSION. Must stay below [netUpdateTime]×2 silence window
         * so [tboxConnected] does not drop when MDC net/APN polling is off (e.g. Wi‑Fi modem source).
         */
        private const val SWD_VERSION_KEEPALIVE_MS = 5_000L

        const val ACTION_UPDATE_WIDGET = BackgroundServiceContract.ACTION_UPDATE_WIDGET
        const val EXTRA_SIGNAL_LEVEL = BackgroundServiceContract.EXTRA_SIGNAL_LEVEL
        const val EXTRA_TBOX_STATUS = BackgroundServiceContract.EXTRA_TBOX_STATUS
        const val EXTRA_NET_TYPE = BackgroundServiceContract.EXTRA_NET_TYPE
        const val EXTRA_APN_STATUS = BackgroundServiceContract.EXTRA_APN_STATUS
        const val EXTRA_PIN = BackgroundServiceContract.EXTRA_PIN
        const val EXTRA_PUK = BackgroundServiceContract.EXTRA_PUK
        const val EXTRA_THEME = BackgroundServiceContract.EXTRA_THEME
        const val EXTRA_AT_CMD = BackgroundServiceContract.EXTRA_AT_CMD
        const val EXTRA_WIDGET_SHOW_INDICATOR = BackgroundServiceContract.EXTRA_WIDGET_SHOW_INDICATOR
        const val EXTRA_WIDGET_SHOW_LOC_INDICATOR = BackgroundServiceContract.EXTRA_WIDGET_SHOW_LOC_INDICATOR
        const val EXTRA_LOC_SET_POSITION = BackgroundServiceContract.EXTRA_LOC_SET_POSITION
        const val EXTRA_LOC_TRUE_POSITION = BackgroundServiceContract.EXTRA_LOC_TRUE_POSITION
        const val EXTRA_LOC_RETAINING = BackgroundServiceContract.EXTRA_LOC_RETAINING
        const val EXTRA_APP_NAME = BackgroundServiceContract.EXTRA_APP_NAME

        const val ACTION_START = BackgroundServiceContract.ACTION_START
        const val EXTRA_START_FROM_BOOT = BackgroundServiceContract.EXTRA_START_FROM_BOOT
        const val EXTRA_START_SOURCE_ACTION = BackgroundServiceContract.EXTRA_START_SOURCE_ACTION
        const val ACTION_STOP = BackgroundServiceContract.ACTION_STOP
        const val ACTION_RESTART = BackgroundServiceContract.ACTION_RESTART
        const val ACTION_SEND_AT = BackgroundServiceContract.ACTION_SEND_AT
        const val ACTION_MODEM_CHECK = BackgroundServiceContract.ACTION_MODEM_CHECK
        const val ACTION_MODEM_OFF = BackgroundServiceContract.ACTION_MODEM_OFF
        const val ACTION_MODEM_ON = BackgroundServiceContract.ACTION_MODEM_ON
        const val ACTION_MODEM_FLY = BackgroundServiceContract.ACTION_MODEM_FLY
        const val ACTION_WIFI_MODEM_DATA_ON = BackgroundServiceContract.ACTION_WIFI_MODEM_DATA_ON
        const val ACTION_WIFI_MODEM_DATA_OFF = BackgroundServiceContract.ACTION_WIFI_MODEM_DATA_OFF
        const val ACTION_WIFI_MODEM_REBOOT = BackgroundServiceContract.ACTION_WIFI_MODEM_REBOOT
        const val ACTION_TBOX_REBOOT = BackgroundServiceContract.ACTION_TBOX_REBOOT
        const val ACTION_APN1_RESTART = BackgroundServiceContract.ACTION_APN1_RESTART
        const val ACTION_APN1_FLY = BackgroundServiceContract.ACTION_APN1_FLY
        const val ACTION_APN1_RECONNECT = BackgroundServiceContract.ACTION_APN1_RECONNECT
        const val ACTION_APN2_RESTART = BackgroundServiceContract.ACTION_APN2_RESTART
        const val ACTION_APN2_FLY = BackgroundServiceContract.ACTION_APN2_FLY
        const val ACTION_APN2_RECONNECT = BackgroundServiceContract.ACTION_APN2_RECONNECT
        const val ACTION_CLOSE = BackgroundServiceContract.ACTION_CLOSE
        const val ACTION_OPEN = BackgroundServiceContract.ACTION_OPEN
        const val ACTION_PIN = BackgroundServiceContract.ACTION_PIN
        const val ACTION_PUK = BackgroundServiceContract.ACTION_PUK
        const val ACTION_TBOX_APP_SUSPEND = BackgroundServiceContract.ACTION_TBOX_APP_SUSPEND
        const val ACTION_TBOX_APP_RESUME = BackgroundServiceContract.ACTION_TBOX_APP_RESUME
        const val ACTION_TBOX_APP_STOP = BackgroundServiceContract.ACTION_TBOX_APP_STOP
        const val ACTION_GET_INFO = BackgroundServiceContract.ACTION_GET_INFO
        const val ACTION_UDA_READ_DTC = BackgroundServiceContract.ACTION_UDA_READ_DTC
        const val EXTRA_UDA_ECU_ID = BackgroundServiceContract.EXTRA_UDA_ECU_ID
        const val ACTION_UDA_UDS_PROBE = BackgroundServiceContract.ACTION_UDA_UDS_PROBE
        const val EXTRA_UDA_UDS_ID = BackgroundServiceContract.EXTRA_UDA_UDS_ID
        const val ACTION_CRT_VCTRL = BackgroundServiceContract.ACTION_CRT_VCTRL
        const val EXTRA_CRT_VCTRL_HEX = BackgroundServiceContract.EXTRA_CRT_VCTRL_HEX
        const val ACTION_CRT_CMD = BackgroundServiceContract.ACTION_CRT_CMD
        const val EXTRA_CRT_CMD_HEX = BackgroundServiceContract.EXTRA_CRT_CMD_HEX
        const val ACTION_SUSPEND_OVERLAYS = BackgroundServiceContract.ACTION_SUSPEND_OVERLAYS
        const val ACTION_RESUME_OVERLAYS = BackgroundServiceContract.ACTION_RESUME_OVERLAYS
        const val ACTION_READ_ALL_SMS = BackgroundServiceContract.ACTION_READ_ALL_SMS
        const val ACTION_TRIP_FINISH_AND_START = BackgroundServiceContract.ACTION_TRIP_FINISH_AND_START
        const val ACTION_AUTOMATION_RUN_NOW = BackgroundServiceContract.ACTION_AUTOMATION_RUN_NOW
        const val EXTRA_AUTOMATION_ID = BackgroundServiceContract.EXTRA_AUTOMATION_ID
        const val ACTION_RELOAD_TRIPS_FROM_STORE = BackgroundServiceContract.ACTION_RELOAD_TRIPS_FROM_STORE
        const val ACTION_FUEL_CALIBRATION_TRAIN = BackgroundServiceContract.ACTION_FUEL_CALIBRATION_TRAIN
        const val ACTION_REFRESH_REFUEL_PRICES = BackgroundServiceContract.ACTION_REFRESH_REFUEL_PRICES
        const val EXTRA_REFUEL_ID = BackgroundServiceContract.EXTRA_REFUEL_ID
        const val ACTION_OPEN_MAIN_ACTIVITY = BackgroundServiceContract.ACTION_OPEN_MAIN_ACTIVITY
        const val EXTRA_OPEN_MAIN_DELAY_MS = BackgroundServiceContract.EXTRA_OPEN_MAIN_DELAY_MS
        const val ACTION_TOGGLE_HIDE_OTHER_FLOATING_PANELS = BackgroundServiceContract.ACTION_TOGGLE_HIDE_OTHER_FLOATING_PANELS
        const val EXTRA_FLOATING_PANEL_ORIGIN_ID = BackgroundServiceContract.EXTRA_FLOATING_PANEL_ORIGIN_ID
        const val EXTRA_FLOATING_HIDE_EXCLUDE_ORIGIN = BackgroundServiceContract.EXTRA_FLOATING_HIDE_EXCLUDE_ORIGIN
        const val ACTION_TOGGLE_FLOATING_PANELS_ENABLED = BackgroundServiceContract.ACTION_TOGGLE_FLOATING_PANELS_ENABLED
        const val EXTRA_TOGGLE_FLOATING_ENABLED_ALL = BackgroundServiceContract.EXTRA_TOGGLE_FLOATING_ENABLED_ALL
        const val ACTION_MBCAN_COMMAND = BackgroundServiceContract.ACTION_MBCAN_COMMAND
        const val ACTION_SET_MBCAN_DIAGNOSTICS = BackgroundServiceContract.ACTION_SET_MBCAN_DIAGNOSTICS
        const val ACTION_SET_MBCAN_DEEP_DIAGNOSTICS = BackgroundServiceContract.ACTION_SET_MBCAN_DEEP_DIAGNOSTICS
        const val ACTION_ESP_RELAY_SET = BackgroundServiceContract.ACTION_ESP_RELAY_SET
        const val ACTION_ESP_RELAY_TOGGLE = BackgroundServiceContract.ACTION_ESP_RELAY_TOGGLE
        const val ACTION_ESP_RELAY_PULSE = BackgroundServiceContract.ACTION_ESP_RELAY_PULSE
        const val ACTION_ESP_BLE_RELAY_SET = BackgroundServiceContract.ACTION_ESP_BLE_RELAY_SET
        const val ACTION_ESP_BLE_RELAY_TOGGLE = BackgroundServiceContract.ACTION_ESP_BLE_RELAY_TOGGLE
        const val ACTION_ESP_BLE_RELAY_PULSE = BackgroundServiceContract.ACTION_ESP_BLE_RELAY_PULSE
        const val EXTRA_ESP_RELAY_MASK = BackgroundServiceContract.EXTRA_ESP_RELAY_MASK
        const val EXTRA_ESP_RELAY_CHANNEL = BackgroundServiceContract.EXTRA_ESP_RELAY_CHANNEL
        const val EXTRA_ESP_RELAY_DURATION_MS = BackgroundServiceContract.EXTRA_ESP_RELAY_DURATION_MS
        const val EXTRA_ESP_BLE_RELAY_INDEX = BackgroundServiceContract.EXTRA_ESP_BLE_RELAY_INDEX
        const val EXTRA_ESP_BLE_RELAY_ID = BackgroundServiceContract.EXTRA_ESP_BLE_RELAY_ID
        const val EXTRA_ESP_BLE_RELAY_CHANNEL = BackgroundServiceContract.EXTRA_ESP_BLE_RELAY_CHANNEL
        const val ACTION_ESP_UM980_CMD = BackgroundServiceContract.ACTION_ESP_UM980_CMD
        const val EXTRA_ESP_UM980_CMD = BackgroundServiceContract.EXTRA_ESP_UM980_CMD
        const val EXTRA_ESP_UM980_CMDS = BackgroundServiceContract.EXTRA_ESP_UM980_CMDS
        const val EXTRA_ESP_UM980_REFRESH_AFTER = BackgroundServiceContract.EXTRA_ESP_UM980_REFRESH_AFTER
        const val EXTRA_ESP_UM980_ENSURE_SIGNALGROUP = BackgroundServiceContract.EXTRA_ESP_UM980_ENSURE_SIGNALGROUP
        const val ACTION_ESP_UM980_BAUD = BackgroundServiceContract.ACTION_ESP_UM980_BAUD
        const val EXTRA_ESP_UM980_BAUD = BackgroundServiceContract.EXTRA_ESP_UM980_BAUD
        const val ACTION_ESP_MAG_CHIP = BackgroundServiceContract.ACTION_ESP_MAG_CHIP
        const val EXTRA_ESP_MAG_CHIP = BackgroundServiceContract.EXTRA_ESP_MAG_CHIP
        const val ACTION_ESP_SOFTAP_ROUTER = BackgroundServiceContract.ACTION_ESP_SOFTAP_ROUTER
        const val EXTRA_ESP_SOFTAP_ROUTER = BackgroundServiceContract.EXTRA_ESP_SOFTAP_ROUTER
        const val ACTION_ESP_SOFTAP_IDENTITY = BackgroundServiceContract.ACTION_ESP_SOFTAP_IDENTITY
        const val ACTION_ESP_BLE_SET = BackgroundServiceContract.ACTION_ESP_BLE_SET
        const val EXTRA_ESP_BLE_ON = BackgroundServiceContract.EXTRA_ESP_BLE_ON
        const val ACTION_ESP_BLE_LEARN_BEGIN = BackgroundServiceContract.ACTION_ESP_BLE_LEARN_BEGIN
        const val ACTION_ESP_BLE_LEARN_END = BackgroundServiceContract.ACTION_ESP_BLE_LEARN_END
        const val EXTRA_ESP_BLE_LEARN_TIMEOUT_MS = BackgroundServiceContract.EXTRA_ESP_BLE_LEARN_TIMEOUT_MS
        const val EXTRA_ESP_BLE_KEY = BackgroundServiceContract.EXTRA_ESP_BLE_KEY
        const val ACTION_ESP_BLE_KEY_SET = BackgroundServiceContract.ACTION_ESP_BLE_KEY_SET
        const val ACTION_ESP_BLE_FORGET = BackgroundServiceContract.ACTION_ESP_BLE_FORGET
        const val EXTRA_ESP_BLE_MAC = BackgroundServiceContract.EXTRA_ESP_BLE_MAC
        const val EXTRA_ESP_BLE_FORGET_ALL = BackgroundServiceContract.EXTRA_ESP_BLE_FORGET_ALL
        const val ACTION_ESP_PHONE_LEARN_BEGIN = BackgroundServiceContract.ACTION_ESP_PHONE_LEARN_BEGIN
        const val ACTION_ESP_PHONE_LEARN_END = BackgroundServiceContract.ACTION_ESP_PHONE_LEARN_END
        const val ACTION_ESP_PHONE_ALLOW = BackgroundServiceContract.ACTION_ESP_PHONE_ALLOW
        const val ACTION_ESP_PHONE_DENY = BackgroundServiceContract.ACTION_ESP_PHONE_DENY
        const val ACTION_ESP_PHONE_FORGET = BackgroundServiceContract.ACTION_ESP_PHONE_FORGET
        const val EXTRA_ESP_PHONE_ID = BackgroundServiceContract.EXTRA_ESP_PHONE_ID
        const val ACTION_ESP_REBOOT = BackgroundServiceContract.ACTION_ESP_REBOOT
        const val ACTION_ESP_OTA = BackgroundServiceContract.ACTION_ESP_OTA
        const val EXTRA_ESP_OTA_PATH = BackgroundServiceContract.EXTRA_ESP_OTA_PATH
        const val ACTION_UM980_FW = BackgroundServiceContract.ACTION_UM980_FW
        const val EXTRA_UM980_FW_PATH = BackgroundServiceContract.EXTRA_UM980_FW_PATH
        const val EXTRA_UM980_FW_TRANSPORT = BackgroundServiceContract.EXTRA_UM980_FW_TRANSPORT
        const val ACTION_GNSS_MODULE_REBOOT = BackgroundServiceContract.ACTION_GNSS_MODULE_REBOOT
        const val ACTION_SET_SIMULATED_LOCATION_SOURCE_LOSS = BackgroundServiceContract.ACTION_SET_SIMULATED_LOCATION_SOURCE_LOSS
        const val EXTRA_SIMULATED_LOCATION_SOURCE_LOSS_ENABLED = BackgroundServiceContract.EXTRA_SIMULATED_LOCATION_SOURCE_LOSS_ENABLED
        const val ACTION_GEO_DEBUG_LOG_START = BackgroundServiceContract.ACTION_GEO_DEBUG_LOG_START
        const val ACTION_GEO_DEBUG_LOG_STOP = BackgroundServiceContract.ACTION_GEO_DEBUG_LOG_STOP
        const val ACTION_COMPANION_LOG_START = BackgroundServiceContract.ACTION_COMPANION_LOG_START
        const val ACTION_COMPANION_LOG_STOP = BackgroundServiceContract.ACTION_COMPANION_LOG_STOP
        const val ACTION_APP_LOG_START = BackgroundServiceContract.ACTION_APP_LOG_START
        const val ACTION_APP_LOG_STOP = BackgroundServiceContract.ACTION_APP_LOG_STOP
        const val ACTION_ESP_CAN_TX = BackgroundServiceContract.ACTION_ESP_CAN_TX
        const val ACTION_ESP_CAN_BAUD = BackgroundServiceContract.ACTION_ESP_CAN_BAUD
        const val ACTION_ESP_CAN_FILTER = BackgroundServiceContract.ACTION_ESP_CAN_FILTER
        const val ACTION_ESP_CAN_CONSOLE_OPEN = BackgroundServiceContract.ACTION_ESP_CAN_CONSOLE_OPEN
        const val ACTION_ESP_CAN_CONSOLE_CLOSE = BackgroundServiceContract.ACTION_ESP_CAN_CONSOLE_CLOSE
        const val EXTRA_ESP_CAN_TX_ID = BackgroundServiceContract.EXTRA_ESP_CAN_TX_ID
        const val EXTRA_ESP_CAN_TX_EXT = BackgroundServiceContract.EXTRA_ESP_CAN_TX_EXT
        const val EXTRA_ESP_CAN_TX_DATA = BackgroundServiceContract.EXTRA_ESP_CAN_TX_DATA
        const val EXTRA_ESP_CAN_TX_RTR = BackgroundServiceContract.EXTRA_ESP_CAN_TX_RTR
        const val EXTRA_ESP_CAN_BAUD = BackgroundServiceContract.EXTRA_ESP_CAN_BAUD
        const val EXTRA_ESP_CAN_FILTER_ACCEPT_ALL = BackgroundServiceContract.EXTRA_ESP_CAN_FILTER_ACCEPT_ALL
        const val EXTRA_ESP_CAN_FILTER_ID = BackgroundServiceContract.EXTRA_ESP_CAN_FILTER_ID
        const val EXTRA_ESP_CAN_FILTER_MASK = BackgroundServiceContract.EXTRA_ESP_CAN_FILTER_MASK
        const val EXTRA_ESP_CAN_FILTER_EXT = BackgroundServiceContract.EXTRA_ESP_CAN_FILTER_EXT
        const val ACTION_USB_GNSS_UM980_CMD = BackgroundServiceContract.ACTION_USB_GNSS_UM980_CMD
        const val EXTRA_USB_GNSS_UM980_CMD = BackgroundServiceContract.EXTRA_USB_GNSS_UM980_CMD
        const val EXTRA_USB_GNSS_UM980_CMDS = BackgroundServiceContract.EXTRA_USB_GNSS_UM980_CMDS
        const val EXTRA_USB_GNSS_UM980_REFRESH_AFTER = BackgroundServiceContract.EXTRA_USB_GNSS_UM980_REFRESH_AFTER
        const val EXTRA_USB_GNSS_UM980_ENSURE_SIGNALGROUP = BackgroundServiceContract.EXTRA_USB_GNSS_UM980_ENSURE_SIGNALGROUP
        const val EXTRA_MBCAN_COMMAND_TYPE = BackgroundServiceContract.EXTRA_MBCAN_COMMAND_TYPE
        const val EXTRA_MBCAN_PROPERTY_ID = BackgroundServiceContract.EXTRA_MBCAN_PROPERTY_ID
        const val EXTRA_MBCAN_VALUE = BackgroundServiceContract.EXTRA_MBCAN_VALUE
        const val EXTRA_MBCAN_DIAGNOSTICS_ENABLED = BackgroundServiceContract.EXTRA_MBCAN_DIAGNOSTICS_ENABLED
        const val EXTRA_MBCAN_DEEP_DIAGNOSTICS_ENABLED = BackgroundServiceContract.EXTRA_MBCAN_DEEP_DIAGNOSTICS_ENABLED
        const val MBCAN_COMMAND_TOGGLE_PROPERTY = BackgroundServiceContract.MBCAN_COMMAND_TOGGLE_PROPERTY
        const val MBCAN_COMMAND_SET_PROPERTY = BackgroundServiceContract.MBCAN_COMMAND_SET_PROPERTY

        const val ACTION_SHOW_MAIN_SCREEN_WINDOW = BackgroundServiceContract.ACTION_SHOW_MAIN_SCREEN_WINDOW
        const val ACTION_HIDE_MAIN_SCREEN_WINDOW = BackgroundServiceContract.ACTION_HIDE_MAIN_SCREEN_WINDOW
        const val ACTION_EXIT_WINDOW_MODE = BackgroundServiceContract.ACTION_EXIT_WINDOW_MODE
        const val EXTRA_MAIN_SCREEN_WINDOW_IMMEDIATE = BackgroundServiceContract.EXTRA_MAIN_SCREEN_WINDOW_IMMEDIATE
        const val EXTRA_EXIT_WINDOW_MODE_RESTORE_MAIN = BackgroundServiceContract.EXTRA_EXIT_WINDOW_MODE_RESTORE_MAIN

        /** Settle after tearing down freeform overlay/anchor before starting MainActivity. */
        private const val WINDOW_MODE_EXIT_RESTORE_DELAY_MS = 900L

        /** First and subsequent intervals for [mbCanDebugProbeJob] (vehicle + audio param batch log). */
        private const val MBCAN_DEBUG_PROBE_INTERVAL_MS = 15_000L

        /**
         * [com.mengbo.mbCan.defines.MBVehicleProperty] ids — mixed body/HVAC/MFS for log correlation on the HU.
         */
        private val MB_CAN_DEBUG_GET_PROPERTY_IDS: List<Pair<String, Int>> = listOf(
            "DRIVEMODE" to 145,
            "POWERMODE" to 147,
        )

        /**
         * [com.mengbo.mbCan.defines.MBAudioProperty] ids — periodic [MbCanEngineFacade.canGetAudioParam] probe
         * (same interval as [MB_CAN_DEBUG_GET_PROPERTY_IDS]).
         */
        private val MB_CAN_DEBUG_GET_AUDIO_PROPERTY_IDS: List<Pair<String, Int>> = listOf(
            "eAUDIO_PROPERTY_VOLUME_SPEED" to MBAudioProperty.eAUDIO_PROPERTY_VOLUME_SPEED.value,
            "eAUDIO_PROPERTY_VOLUME_KEY" to MBAudioProperty.eAUDIO_PROPERTY_VOLUME_KEY.value,
        )

        private const val MOTOR_HOURS_PERSIST_INTERVAL_MS = 10 * 60 * 1000L
        private const val ACCOUNTING_SAMPLE_INTERVAL_MS = 1_000L
        private const val TRIPS_PERSIST_INTERVAL_MS = 10 * 60 * 1000L
        private const val OPEN_MAIN_ACTIVITY_VERIFY_DELAY_MS = 2000L
        /** No Tbox client reconnect attempts until this long after [serviceStartElapsed] (first init / first reply). */
        private const val TBOX_RECONNECT_WATCHDOG_GRACE_MS = 60_000L
        /** Pauses between client teardown/rebuild while [TboxRepository.tboxConnected] stays false (then last value repeats). */
        private val TBOX_RECONNECT_INTERVALS_MS = longArrayOf(60_000L, 120_000L, 600_000L, 600_000L)
        /** [SharingStarted] for settings collected in [startSettingsListener]; avoids eager DataStore until first subscriber. */
        private val settingsFlowWhileSubscribed = SharingStarted.WhileSubscribed(5_000L)
        private const val REFUEL_PRICE_COORDINATE_WAIT_MS = 5 * 60 * 1000L
        private const val REFUEL_PRICE_COORDINATE_POLL_MS = 5 * 1000L
        /** Shared 1 s UsageStats poll for floating hide/show and foreground-app automations. */
        private const val USAGE_STATS_FLOATING_HIDE_POLL_MS = ForegroundAppMonitor.POLL_MS
        /**
         * Same foreground package must be sampled this many consecutive polls before hide/show rules
         * switch (reduces thrashing from noisy UsageStats on the HU).
         */
        private const val USAGE_STATS_FG_STABLE_POLLS = 2
        /** Extra settle after [ServiceLifecyclePhase.Running] before claiming USB GNSS UART. */
        private const val USB_GNSS_POST_STARTUP_SETTLE_MS = 3_000L
        /** Extra settle after [ServiceLifecyclePhase.Running] before claiming companion USB CDC. */
        private const val USB_COMPANION_POST_STARTUP_SETTLE_MS = 3_000L
        /** Extra settle after [ServiceLifecyclePhase.Running] before ELM327 RFCOMM. */
        private const val ELM327_POST_STARTUP_SETTLE_MS = 3_000L
        /** Max wait for mbCAN/VHAL availability to leave Unknown before ELM327 start. */
        private const val ELM327_CAN_WAIT_MS = 20_000L
        /** Wait for BluetoothAdapter.STATE_ON after enable() during ELM327 start. */
        private const val ELM327_BT_ENABLE_TIMEOUT_MS = 20_000L
        /**
         * Extra settle after [ServiceLifecyclePhase.Running] before usage-stats force-show may
         * mount floating overlays (maps/nav AppWidget panels crash on fragile HU if opened mid-startup).
         */
        private const val USAGE_STATS_FORCE_SHOW_POST_STARTUP_SETTLE_MS = 3_000L
    }

    private fun bindSettingsStateFlows(settingsSnap: BackgroundServiceSettingsSnapshot?) {
        val eager = SharingStarted.Eagerly
        val warmOnCollect = settingsFlowWhileSubscribed
        if (settingsSnap != null) {
            autoModemRestart = settingsManager.autoModemRestartFlow
                .stateIn(scope, eager, settingsSnap.autoModemRestart)
            autoTboxReboot = settingsManager.autoTboxRebootFlow
                .stateIn(scope, eager, settingsSnap.autoTboxReboot)
            autoSuspendTboxApp = settingsManager.autoSuspendTboxAppFlow
                .stateIn(scope, eager, settingsSnap.autoSuspendTboxApp)
            autoStopTboxApp = settingsManager.autoStopTboxAppFlow
                .stateIn(scope, eager, settingsSnap.autoStopTboxApp)
            autoSuspendTboxMdc = settingsManager.autoSuspendTboxMdcFlow
                .stateIn(scope, eager, settingsSnap.autoSuspendTboxMdc)
            autoStopTboxMdc = settingsManager.autoStopTboxMdcFlow
                .stateIn(scope, eager, settingsSnap.autoStopTboxMdc)
            autoSuspendTboxSwd = settingsManager.autoSuspendTboxSwdFlow
                .stateIn(scope, eager, settingsSnap.autoSuspendTboxSwd)
            autoSuspendTboxLoc = settingsManager.autoSuspendTboxLocFlow
                .stateIn(scope, eager, settingsSnap.autoSuspendTboxLoc)
            autoPreventTboxRestart = settingsManager.autoPreventTboxRestartFlow
                .stateIn(scope, eager, settingsSnap.autoPreventTboxRestart)
            getCanFrame = settingsManager.getCanFrameFlow
                .stateIn(scope, eager, settingsSnap.getCanFrame)
            noTboxConnect = settingsManager.noTboxConnectFlow
                .stateIn(scope, eager, settingsSnap.noTboxConnect)
            getCycleSignal = settingsManager.getCycleSignalFlow
                .stateIn(scope, eager, settingsSnap.getCycleSignal)
            locationSource = settingsManager.locationSourceFlow
                .stateIn(scope, warmOnCollect, settingsSnap.locationSource)
            getLocData = settingsManager.getLocDataFlow
                .stateIn(scope, warmOnCollect, settingsSnap.getLocData)
            modemSource = settingsManager.modemSourceFlow
                .stateIn(scope, warmOnCollect, settingsSnap.modemSource)
            wifiModemModel = settingsManager.wifiModemModelFlow
                .stateIn(scope, warmOnCollect, settingsSnap.wifiModemModel)
            wifiModemHost = settingsManager.wifiModemHostFlow
                .stateIn(scope, warmOnCollect, settingsSnap.wifiModemHost)
            wifiModemPassword = settingsManager.wifiModemPasswordFlow
                .stateIn(scope, warmOnCollect, settingsSnap.wifiModemPassword)
            wifiModemPollIntervalSec = settingsManager.wifiModemPollIntervalSecFlow
                .stateIn(scope, warmOnCollect, settingsSnap.wifiModemPollIntervalSec)
            huInternetProbeUrl = settingsManager.huInternetProbeUrlFlow
                .stateIn(scope, warmOnCollect, settingsSnap.huInternetProbeUrl)
            huInternetProbeIntervalSec = settingsManager.huInternetProbeIntervalSecFlow
                .stateIn(scope, warmOnCollect, settingsSnap.huInternetProbeIntervalSec)
            huInternetProbeEnabled = settingsManager.huInternetProbeEnabledFlow
                .stateIn(scope, warmOnCollect, settingsSnap.huInternetProbeEnabled)
            espCompanionEnabled = settingsManager.espCompanionEnabledFlow
                .stateIn(scope, warmOnCollect, settingsSnap.espCompanionEnabled)
            // Eagerly: service starts ELM after Running via .value; WhileSubscribed would
            // leave boot snapshot stale if collectors race with deferred start.
            elm327Enabled = settingsManager.elm327EnabledFlow
                .stateIn(scope, eager, settingsSnap.elm327Enabled)
            elm327DeviceAddress = settingsManager.elm327DeviceAddressFlow
                .stateIn(scope, eager, settingsSnap.elm327DeviceAddress)
            elm327PairingPin = settingsManager.elm327PairingPinFlow
                .stateIn(scope, eager, settingsSnap.elm327PairingPin)
            usbGnssDeviceId = settingsManager.usbGnssDeviceIdFlow
                .stateIn(scope, warmOnCollect, settingsSnap.usbGnssDeviceId)
            usbGnssBaud = settingsManager.usbGnssBaudFlow
                .stateIn(scope, warmOnCollect, settingsSnap.usbGnssBaud)
            usbGnssRequestVtg = settingsManager.usbGnssRequestVtgFlow
                .stateIn(scope, warmOnCollect, settingsSnap.usbGnssRequestVtg)
            usbGnssRequestZda = settingsManager.usbGnssRequestZdaFlow
                .stateIn(scope, warmOnCollect, settingsSnap.usbGnssRequestZda)
            usbGnssRequestGst = settingsManager.usbGnssRequestGstFlow
                .stateIn(scope, warmOnCollect, settingsSnap.usbGnssRequestGst)
            espUm980RequestVtg = settingsManager.espUm980RequestVtgFlow
                .stateIn(scope, warmOnCollect, settingsSnap.espUm980RequestVtg)
            espUm980RequestZda = settingsManager.espUm980RequestZdaFlow
                .stateIn(scope, warmOnCollect, settingsSnap.espUm980RequestZda)
            espUm980RequestGst = settingsManager.espUm980RequestGstFlow
                .stateIn(scope, warmOnCollect, settingsSnap.espUm980RequestGst)
            widgetShowIndicator = settingsManager.widgetShowIndicatorFlow
                .stateIn(scope, eager, settingsSnap.widgetShowIndicator)
            widgetShowLocIndicator = settingsManager.widgetShowLocIndicatorFlow
                .stateIn(scope, eager, settingsSnap.widgetShowLocIndicator)
            mockLocation = settingsManager.mockLocationFlow
                .stateIn(scope, warmOnCollect, settingsSnap.mockLocation)
            mockPowerState = settingsManager.mockPowerStateFlow
                .stateIn(scope, eager, settingsSnap.mockPowerState)
            // Eagerly: MockLocationJob / geo-debug only read .value; WhileSubscribed would
            // never start DataStore and leave mode/period/auto-calib stuck at boot snapshot.
            mockLocationPeriodMs = settingsManager.mockLocationPeriodMsFlow
                .stateIn(scope, eager, settingsSnap.mockLocationPeriodMs)
            mockRetentionAccuracyCeilingM = settingsManager.mockRetentionAccuracyCeilingMFlow
                .stateIn(scope, eager, settingsSnap.mockRetentionAccuracyCeilingM)
            mockCanSpeedMode = settingsManager.mockCanSpeedModeFlow
                .stateIn(scope, eager, settingsSnap.mockCanSpeedMode)
            mockHeadingSource = settingsManager.mockHeadingSourceFlow
                .stateIn(scope, eager, settingsSnap.mockHeadingSource)
            mockJunkFixFilter = settingsManager.mockJunkFixFilterFlow
                .stateIn(scope, warmOnCollect, settingsSnap.mockJunkFixFilter)
            constantAutoCalibEnabled = settingsManager.constantAutoCalibEnabledFlow
                .stateIn(scope, eager, false)
            onlineYawCalibEnabled = settingsManager.onlineYawCalibEnabledFlow
                .stateIn(scope, eager, false)
            idleYawBiasCalibEnabled = settingsManager.idleYawBiasCalibEnabledFlow
                .stateIn(scope, eager, false)
            mockConsiderReverse = settingsManager.mockConsiderReverseFlow
                .stateIn(scope, eager, true)
            mockRoadMatchEnabled = settingsManager.mockRoadMatchEnabledFlow
                .stateIn(scope, eager, false)
            mockRoadMatchMode = settingsManager.mockRoadMatchModeFlow
                .stateIn(scope, eager, vad.dashing.tbox.location.roadmatch.RoadMatchMode.ORDINARY)
            mockRoadMatchTuning = settingsManager.mockRoadMatchTuningFlow
                .stateIn(
                    scope,
                    eager,
                    vad.dashing.tbox.location.roadmatch.RoadMatchTuning.DEFAULT,
                )
            floatingDashboards = settingsManager.floatingDashboardsFlow
                .stateIn(scope, warmOnCollect, settingsSnap.floatingDashboards)
            // Eagerly: nothing in the service collects these flows; only .value is read. With
            // WhileSubscribed the upstream DataStore would never run and rules would stay empty.
            usageStatsHideFloatingWatchPackages = settingsManager.usageStatsHideFloatingWatchPackagesFlow
                .stateIn(scope, eager, settingsSnap.usageStatsHideFloatingWatchPackages)
            usageStatsHideFloatingPanelIds = settingsManager.usageStatsHideFloatingPanelIdsFlow
                .stateIn(scope, eager, settingsSnap.usageStatsHideFloatingPanelIds)
            usageStatsForceShowFloatingWatchPackages = settingsManager.usageStatsForceShowFloatingWatchPackagesFlow
                .stateIn(scope, eager, settingsSnap.usageStatsForceShowFloatingWatchPackages)
            usageStatsForceShowFloatingPanelIds = settingsManager.usageStatsForceShowFloatingPanelIdsFlow
                .stateIn(scope, eager, settingsSnap.usageStatsForceShowFloatingPanelIds)
            canDataSaveCount = settingsManager.canDataSaveCountFlow
                .stateIn(scope, eager, settingsSnap.canDataSaveCount)
            fuelTankLitersSetting = settingsManager.fuelTankLitersFlow
                .stateIn(scope, eager, settingsSnap.fuelTankLiters)
            fuelCalibrationJsonSetting = settingsManager.fuelCalibrationJsonFlow
                .stateIn(scope, eager, settingsSnap.fuelCalibrationJson)
            fuelCalibrationZoneCountSetting = settingsManager.fuelCalibrationZoneCountFlow
                .stateIn(scope, eager, settingsSnap.fuelCalibrationZoneCount)
            fuelCalibrationMaturityThresholdSetting = settingsManager.fuelCalibrationMaturityThresholdFlow
                .stateIn(scope, eager, settingsSnap.fuelCalibrationMaturityThreshold)
            fuelPriceFuelIdSetting = settingsManager.fuelPriceFuelIdFlow
                .stateIn(scope, eager, settingsSnap.fuelPriceFuelId)
            splitTripTimeMinutesSetting = settingsManager.splitTripTimeMinutesFlow
                .stateIn(scope, eager, settingsSnap.splitTripTimeMinutes)
            trackRefuelsSetting = settingsManager.trackRefuelsFlow
                .stateIn(scope, eager, true)
            wheelPressurePersistAcrossStopsSetting = settingsManager.wheelPressurePersistAcrossStopsFlow
                .stateIn(scope, eager, settingsSnap.wheelPressurePersistAcrossStops)
        } else {
            autoModemRestart = settingsManager.autoModemRestartFlow
                .stateIn(scope, eager, false)
            autoTboxReboot = settingsManager.autoTboxRebootFlow
                .stateIn(scope, eager, false)
            autoSuspendTboxApp = settingsManager.autoSuspendTboxAppFlow
                .stateIn(scope, eager, false)
            autoStopTboxApp = settingsManager.autoStopTboxAppFlow
                .stateIn(scope, eager, false)
            autoSuspendTboxMdc = settingsManager.autoSuspendTboxMdcFlow
                .stateIn(scope, eager, false)
            autoStopTboxMdc = settingsManager.autoStopTboxMdcFlow
                .stateIn(scope, eager, false)
            autoSuspendTboxSwd = settingsManager.autoSuspendTboxSwdFlow
                .stateIn(scope, eager, false)
            autoSuspendTboxLoc = settingsManager.autoSuspendTboxLocFlow
                .stateIn(scope, eager, false)
            autoPreventTboxRestart = settingsManager.autoPreventTboxRestartFlow
                .stateIn(scope, eager, false)
            getCanFrame = settingsManager.getCanFrameFlow
                .stateIn(scope, eager, true)
            noTboxConnect = settingsManager.noTboxConnectFlow
                .stateIn(scope, eager, false)
            getCycleSignal = settingsManager.getCycleSignalFlow
                .stateIn(scope, eager, false)
            locationSource = settingsManager.locationSourceFlow
                .stateIn(scope, warmOnCollect, LocationSource.TBOX)
            getLocData = settingsManager.getLocDataFlow
                .stateIn(scope, warmOnCollect, true)
            modemSource = settingsManager.modemSourceFlow
                .stateIn(scope, warmOnCollect, ModemSource.TBOX)
            wifiModemModel = settingsManager.wifiModemModelFlow
                .stateIn(scope, warmOnCollect, WifiModemModel.ZTE_MF79U)
            wifiModemHost = settingsManager.wifiModemHostFlow
                .stateIn(scope, warmOnCollect, WifiModemModel.ZTE_MF79U.defaultHost)
            wifiModemPassword = settingsManager.wifiModemPasswordFlow
                .stateIn(scope, warmOnCollect, "")
            wifiModemPollIntervalSec = settingsManager.wifiModemPollIntervalSecFlow
                .stateIn(scope, warmOnCollect, 5)
            huInternetProbeUrl = settingsManager.huInternetProbeUrlFlow
                .stateIn(scope, warmOnCollect, HuInternetProbe.DEFAULT_URL)
            huInternetProbeIntervalSec = settingsManager.huInternetProbeIntervalSecFlow
                .stateIn(scope, warmOnCollect, HuInternetProbe.DEFAULT_INTERVAL_SEC)
            huInternetProbeEnabled = settingsManager.huInternetProbeEnabledFlow
                .stateIn(scope, warmOnCollect, true)
            espCompanionEnabled = settingsManager.espCompanionEnabledFlow
                .stateIn(scope, warmOnCollect, false)
            elm327Enabled = settingsManager.elm327EnabledFlow
                .stateIn(scope, eager, false)
            elm327DeviceAddress = settingsManager.elm327DeviceAddressFlow
                .stateIn(scope, eager, "")
            elm327PairingPin = settingsManager.elm327PairingPinFlow
                .stateIn(scope, eager, "")
            usbGnssDeviceId = settingsManager.usbGnssDeviceIdFlow
                .stateIn(scope, warmOnCollect, "")
            usbGnssBaud = settingsManager.usbGnssBaudFlow
                .stateIn(scope, warmOnCollect, UsbGnssDeviceIds.DEFAULT_BAUD)
            usbGnssRequestVtg = settingsManager.usbGnssRequestVtgFlow
                .stateIn(scope, warmOnCollect, false)
            usbGnssRequestZda = settingsManager.usbGnssRequestZdaFlow
                .stateIn(scope, warmOnCollect, false)
            usbGnssRequestGst = settingsManager.usbGnssRequestGstFlow
                .stateIn(scope, warmOnCollect, false)
            espUm980RequestVtg = settingsManager.espUm980RequestVtgFlow
                .stateIn(scope, warmOnCollect, false)
            espUm980RequestZda = settingsManager.espUm980RequestZdaFlow
                .stateIn(scope, warmOnCollect, false)
            espUm980RequestGst = settingsManager.espUm980RequestGstFlow
                .stateIn(scope, warmOnCollect, false)
            widgetShowIndicator = settingsManager.widgetShowIndicatorFlow
                .stateIn(scope, eager, false)
            widgetShowLocIndicator = settingsManager.widgetShowLocIndicatorFlow
                .stateIn(scope, eager, false)
            mockLocation = settingsManager.mockLocationFlow
                .stateIn(scope, warmOnCollect, false)
            mockPowerState = settingsManager.mockPowerStateFlow
                .stateIn(scope, eager, vad.dashing.tbox.location.MockPowerState.OFF)
            // Eagerly: see mock settings branch above (jobs/geo-debug read .value only).
            mockLocationPeriodMs = settingsManager.mockLocationPeriodMsFlow
                .stateIn(scope, eager, 1000L)
            mockRetentionAccuracyCeilingM = settingsManager.mockRetentionAccuracyCeilingMFlow
                .stateIn(
                    scope,
                    eager,
                    vad.dashing.tbox.location.MockRetentionAccuracy.DEFAULT_CEILING_M,
                )
            mockCanSpeedMode = settingsManager.mockCanSpeedModeFlow
                .stateIn(scope, eager, MockCanSpeedMode.NONE)
            mockHeadingSource = settingsManager.mockHeadingSourceFlow
                .stateIn(scope, eager, MockHeadingSource.GYRO)
            mockJunkFixFilter = settingsManager.mockJunkFixFilterFlow
                .stateIn(scope, warmOnCollect, false)
            constantAutoCalibEnabled = settingsManager.constantAutoCalibEnabledFlow
                .stateIn(scope, eager, false)
            onlineYawCalibEnabled = settingsManager.onlineYawCalibEnabledFlow
                .stateIn(scope, eager, false)
            idleYawBiasCalibEnabled = settingsManager.idleYawBiasCalibEnabledFlow
                .stateIn(scope, eager, false)
            mockConsiderReverse = settingsManager.mockConsiderReverseFlow
                .stateIn(scope, eager, true)
            mockRoadMatchEnabled = settingsManager.mockRoadMatchEnabledFlow
                .stateIn(scope, eager, false)
            mockRoadMatchMode = settingsManager.mockRoadMatchModeFlow
                .stateIn(scope, eager, vad.dashing.tbox.location.roadmatch.RoadMatchMode.ORDINARY)
            mockRoadMatchTuning = settingsManager.mockRoadMatchTuningFlow
                .stateIn(
                    scope,
                    eager,
                    vad.dashing.tbox.location.roadmatch.RoadMatchTuning.DEFAULT,
                )
            floatingDashboards = settingsManager.floatingDashboardsFlow
                .stateIn(scope, warmOnCollect, emptyList())
            usageStatsHideFloatingWatchPackages = settingsManager.usageStatsHideFloatingWatchPackagesFlow
                .stateIn(scope, eager, emptySet())
            usageStatsHideFloatingPanelIds = settingsManager.usageStatsHideFloatingPanelIdsFlow
                .stateIn(scope, eager, emptySet())
            usageStatsForceShowFloatingWatchPackages = settingsManager.usageStatsForceShowFloatingWatchPackagesFlow
                .stateIn(scope, eager, emptySet())
            usageStatsForceShowFloatingPanelIds = settingsManager.usageStatsForceShowFloatingPanelIdsFlow
                .stateIn(scope, eager, emptySet())
            canDataSaveCount = settingsManager.canDataSaveCountFlow
                .stateIn(scope, eager, 5)
            fuelTankLitersSetting = settingsManager.fuelTankLitersFlow
                .stateIn(scope, eager, 57)
            fuelCalibrationJsonSetting = settingsManager.fuelCalibrationJsonFlow
                .stateIn(scope, eager, "")
            fuelCalibrationZoneCountSetting = settingsManager.fuelCalibrationZoneCountFlow
                .stateIn(scope, eager, 5)
            fuelCalibrationMaturityThresholdSetting = settingsManager.fuelCalibrationMaturityThresholdFlow
                .stateIn(scope, eager, 80)
            fuelPriceFuelIdSetting = settingsManager.fuelPriceFuelIdFlow
                .stateIn(scope, eager, FuelTypes.DEFAULT_FUEL_ID)
            splitTripTimeMinutesSetting = settingsManager.splitTripTimeMinutesFlow
                .stateIn(scope, eager, 5)
            trackRefuelsSetting = settingsManager.trackRefuelsFlow
                .stateIn(scope, eager, true)
            wheelPressurePersistAcrossStopsSetting = settingsManager.wheelPressurePersistAcrossStopsFlow
                .stateIn(scope, eager, false)
        }
        dashboardWidgets = settingsManager.dashboardWidgetsFlow
            .stateIn(scope, eager, emptyList())
        mainScreenDashboards = settingsManager.allScreenPanelsFlow
            .stateIn(scope, eager, emptyList())
        roadMatchDemand = combine(
            combine(mockRoadMatchEnabled, mockRoadMatchMode) { toggleOn, mode ->
                toggleOn to mode
            },
            combine(mockPowerState, mockCanSpeedMode) { power, canMode ->
                power to canMode
            },
            combine(dashboardWidgets, floatingDashboards, mainScreenDashboards) { dash, floating, main ->
                Triple(dash, floating, main)
            },
            AutomationRoadMatchTracking.interestRequired,
        ) { toggleMode, powerCan, widgets, automationRoadInterest ->
            val (toggleOn, mode) = toggleMode
            val (power, canMode) = powerCan
            val (dash, floating, main) = widgets
            RoadMatchDemand.resolve(
                toggleOn = toggleOn,
                power = power,
                canMode = canMode,
                widgetPresent = RoadMatchWidgetPresence.isPresent(dash, floating, main),
                automationRoadInterest = automationRoadInterest,
                mode = mode,
            )
        }.stateIn(scope, eager, RoadMatchDemand.NONE)
    }

    private fun startLogLevelSync() {
        scope.launch {
            try {
                settingsManager.logLevelFlow.collect { savedLevel ->
                    TboxRepository.updateMinLogLevel(savedLevel)
                }
            } catch (e: Exception) {
                Log.e("Background Service", "Log level sync failed", e)
                TboxRepository.updateMinLogLevel(null)
                TboxRepository.addLog("ERROR", "Background Service", "Log level sync: ${e.message}")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        vad.dashing.tbox.adb.AdbShutdownGate.markAppAlive()
        vad.dashing.tbox.location.SimulatedLocationSourceLoss.reset()
        timingReset()
        timingMark("onCreate_start")

        Android10HardKeySource.install(this)
        AutomationHardKeyTracking.ensureStarted()
        settingsManager = SettingsManager(this)
        appDataManager = AppDataManager(this)
        scope = CoroutineScope(Dispatchers.Default + job + exceptionHandler)
        externalApiController = ExternalApiController(
            context = this,
            scope = scope,
            settingsManager = settingsManager,
            appDataManager = appDataManager,
            automationStore = AutomationStore(this),
            serviceActions = automationServiceActions(),
            runAutomationNowCallback = { automationId ->
                val engine = automationEngine
                if (engine == null) {
                    ruEn("Фоновая служба ещё не готова", "Background service is not ready yet")
                } else {
                    engine.requestRunNow(automationId)
                    null
                }
            },
        ).also { controller ->
            controller.start()
            ExternalApiControllerHolder.register(controller)
        }
        startPhoneCompanionBridge()
        startPhoneDirectServer()
        SharedMediaControlService.startActiveSessionMonitor(this)
        DriveModeThemeWatcher(this, settingsManager, scope).start()
        scope.launch {
            ThemeSettingsValidator.validateOnStartup(this@BackgroundService, settingsManager)
        }
        scope.launch {
            settingsManager.headUnitCanModeFlow.collect { mode ->
                UniversalCanRepository.setMode(mode)
                vad.dashing.tbox.drsensor.DrSensorRepository.onHeadUnitModeChanged()
            }
        }
        startLogLevelSync()
        MbCanDiagnostics.setEnabled(false)
        MbCanDiagnostics.setDeepEnabled(false)
        DeepCanDiagnostics.reset()
        scope.launch {
            UniversalCanRepository.bind(scope)
            UniversalCanRepository.autoResolveModeOnStartup(
                settingsManager = settingsManager,
                scope = scope
            )
        }
        /*mbCanDebugProbeJob = scope.launch(exceptionHandler) {
            delay(MBCAN_DEBUG_PROBE_INTERVAL_MS)
            while (isActive) {
                runMbCanDebugParameterProbeRound()
                delay(MBCAN_DEBUG_PROBE_INTERVAL_MS)
            }
        }*/

        infraBootstrapJob = scope.launch {
            try {
                val settingsSnap = try {
                    withContext(Dispatchers.IO) {
                        settingsManager.readBackgroundServiceSettingsSnapshot()
                    }
                } catch (e: Exception) {
                    Log.e("Background Service", "Initial settings snapshot read failed", e)
                    TboxRepository.addLog(
                        "ERROR",
                        "Background Service",
                        "Settings snapshot: ${e.message}"
                    )
                    null
                }
                bindSettingsStateFlows(settingsSnap)
                try {
                    tripsFromDiskReady.set(false)
                    StartupRepositoryLoader.ensureCriticalLoaded(appDataManager)
                    tripsFromDiskReady.set(true)
                } catch (e: Exception) {
                    Log.e("Background Service", "Initial trips load failed", e)
                    TboxRepository.addLog("ERROR", "Background Service", "Initial trips: ${e.message}")
                    tripsFromDiskReady.set(true)
                }
            } finally {
                withContext(NonCancellable) {
                    if (!::autoModemRestart.isInitialized) {
                        try {
                            bindSettingsStateFlows(null)
                        } catch (e: Exception) {
                            Log.e("Background Service", "Emergency settings bind failed", e)
                        }
                    }
                    if (!tripsFromDiskReady.get()) {
                        tripsFromDiskReady.set(true)
                    }
                    if (!serviceInfraReady.isCompleted) {
                        serviceInfraReady.complete(Unit)
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(TboxBroadcastReceiver.MAIN_ACTION)
            addAction(TboxBroadcastReceiver.GET_STATE)
            addAction(TboxBroadcastReceiver.SUBSCRIBE)
            addAction(TboxBroadcastReceiver.UNSUBSCRIBE)
        }

        try {
            ContextCompat.registerReceiver(
                this,
                broadcastReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )

            Log.d("Background Service", "TboxBroadcastReceiver registered")
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "Background Service", "Failed to register TboxBroadcastReceiver")
            Log.e("Background Service", "Failed to register TboxBroadcastReceiver", e)
        }
        timingMark("onCreate_receiver")

        scope.launch {
            try {
                settingsManager.ensureDefaultFloatingDashboards()
            } catch (e: Exception) {
                Log.e("Background Service", "ensureDefaultFloatingDashboards failed", e)
            }
            try {
                setupThemeObserver()
                Log.d("Theme Service", "Service created successfully")
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "Theme Service", "Failed to create service")
                Log.e("Theme Service", "Failed to create service", e)
            }
        }
        createNotificationChannel()
        scope.launch {
            refreshCompanionApIdentity()
        }
        scope.launch {
            settingsManager.externalApiPortFlow.collect { port ->
                val coerced = port.coerceIn(ExternalApiConstants.MIN_PORT, ExternalApiConstants.MAX_PORT)
                val changed = coerced != espPanelPort
                espPanelPort = coerced
                if (!changed) return@collect
                val push = HuSoftApRouter.current() ?: return@collect
                espCompanionManager?.sendApCfg(true, push.ssid, push.password, coerced)
            }
        }
        scope.launch {
            delay(45_000)
            if (settingsManager.espSoftApRouterEnabledFlow.first()) {
                applyEspSoftApRouter(true)
            }
        }
        timingMark("onCreate_done")
        timingLog("Timings.onCreate")
    }

    private suspend fun ensureServiceInfraReady() {
        serviceInfraReady.await()
    }

    private fun setupThemeObserver() {
        try {
            themeObserver = ThemeObserver(this) { themeMode ->
                handleThemeChange(themeMode)
            }
            HeadUnitDayNightRepository.persistFollowSystem = { follow ->
                scope.launch {
                    settingsManager.saveFollowSystemDayNightSetting(follow)
                }
            }
            HeadUnitDayNightRepository.persistAppLocalTheme = { theme ->
                scope.launch {
                    settingsManager.saveAppDayNightThemeSetting(theme)
                }
            }
            HeadUnitDayNightRepository.applyThemeObserverFollowMode = { follow, manualTheme ->
                themeObserver?.applyFollowMode(follow, manualTheme)
            }
            HeadUnitDayNightRepository.applyThemeObserverManualTheme = { theme ->
                themeObserver?.setManualTheme(theme)
            }
            scope.launch {
                combine(
                    settingsManager.followSystemDayNightFlow,
                    settingsManager.appDayNightThemeFlow,
                ) { follow, theme -> follow to theme }
                    .distinctUntilChanged()
                    .collect { (follow, theme) ->
                        HeadUnitDayNightRepository.syncFromPersisted(follow, theme)
                        themeObserver?.applyFollowMode(follow, theme)
                        if (follow) {
                            HeadUnitDayNightRepository.publishSystemModeIfFollowing(this@BackgroundService)
                        }
                    }
            }
            // A10 cold start: ThemeObserver may have delivered A9-key light before mode
            // became Android10Vhal; re-read adayo_skin and bypass lastDeliveredTheme dedup.
            scope.launch {
                var previousMode: HeadUnitCanMode? = null
                UniversalCanRepository.mode.collect { mode ->
                    val prev = previousMode
                    previousMode = mode
                    if (prev != null && prev != mode) {
                        Log.d(
                            "Theme Service",
                            "CAN mode $prev → $mode; resync day/night from head unit",
                        )
                        themeObserver?.resyncFromHeadUnit()
                    }
                }
            }
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "Theme Service", "Failed to setup theme observer")
            Log.e("Theme Service", "Failed to setup theme observer", e)
            // Используем тему по умолчанию
            handleThemeChange(1)
        }
    }

    private fun handleThemeChange(themeMode: Int) {
        try {
            TboxRepository.updateCurrentTheme(themeMode)
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "Theme Service", "Error handling theme change")
            Log.e("Theme Service", "Error handling theme change", e)
        }
    }

    private fun startPhoneCompanionBridge() {
        scope.launch {
            EspCompanionRepository.phoneUsbEvents.collect { event ->
                val controller = externalApiController ?: return@collect
                try {
                    when (event) {
                        PhoneUsbEvent.SnapReq -> {
                            val snap = controller.readPhoneSnapshot()
                            val gen = phoneSnapGen
                            phoneSnapGen = if (phoneSnapGen >= 255) 1 else phoneSnapGen + 1
                            espCompanionManager?.sendPhoneSnap(gen, snap)
                        }
                        is PhoneUsbEvent.Command -> {
                            controller.executePhoneCommand(event.op, event.seat, event.arg)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One failed command must not stop the collector for the rest of the session.
                    TboxRepository.addLog("ERROR", "Phone BLE", "Phone event failed: ${e.message}")
                    Log.e("Phone BLE", "Phone event failed", e)
                }
            }
        }
    }

    /** RFCOMM link for the phone app without the companion; same snapshot and commands. */
    private fun startPhoneDirectServer() {
        scope.launch {
            settingsManager.phoneDirectEnabledFlow.collect { enabled ->
                phoneDirectServer?.stop()
                phoneDirectServer = null
                val controller = externalApiController ?: return@collect
                if (!enabled) return@collect
                phoneDirectServer = PhoneDirectServer(
                    context = this@BackgroundService,
                    scope = scope,
                    readSnapshot = { controller.readPhoneSnapshot() },
                    executeCommand = { op, seat, arg -> controller.executePhoneCommand(op, seat, arg) },
                    telemetryDemandProvider = {
                        val locSrc = if (::locationSource.isInitialized) {
                            locationSource.value
                        } else {
                            vad.dashing.tbox.esp.LocationSource.TBOX
                        }
                        val headSrc = if (::mockHeadingSource.isInitialized) {
                            mockHeadingSource.value
                        } else {
                            vad.dashing.tbox.location.MockHeadingSource.GYRO
                        }
                        val geoRec = vad.dashing.tbox.location.GeoDebugLogRecorder.isRecording()
                        vad.dashing.tbox.location.PhoneTelemetryRepository.computeTelemetryDemandMask(
                            locationSource = locSrc,
                            headingSource = headSrc,
                            geoDebugRecording = geoRec,
                        )
                    },
                    activeLocationSourceProvider = {
                        if (::locationSource.isInitialized) {
                            locationSource.value
                        } else {
                            vad.dashing.tbox.esp.LocationSource.TBOX
                        }
                    },
                ).also { it.start() }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every startForegroundService() must be answered with startForeground() within a few
        // seconds; the router below may wait on commandRouterMutex (restart, trips reload).
        ensureForegroundPromoted()
        scope.launch(Dispatchers.Main.immediate + exceptionHandler) {
            commandRouterMutex.withLock {
                val kickoffStart =
                    (intent == null || intent.action == ACTION_START) && !isRunning
                if (kickoffStart) {
                    isRunning = true
                    val notification = withContext(Dispatchers.Default) {
                        createNotification("Start service")
                    }
                    startForeground(NOTIFICATION_ID, notification)
                    val startSourceAction = intent?.getStringExtra(EXTRA_START_SOURCE_ACTION)
                        ?.takeIf { it.isNotBlank() }
                    if (startSourceAction != null) {
                        TboxRepository.addLog(
                            "INFO",
                            "Service",
                            "Start service (source: $startSourceAction)"
                        )
                    } else {
                        TboxRepository.addLog("INFO", "Service", "Start service")
                    }
                }
                handleStartCommandIntent(intent, flags, startId, kickoffStart)
            }
        }
        return START_STICKY
    }

    private suspend fun handleStartCommandIntent(
        intent: Intent?,
        flags: Int,
        startId: Int,
        kickoffStart: Boolean,
    ) {
        ensureServiceInfraReady()
        when (intent?.action) {
            null -> {
                if (!kickoffStart) {
                    maybeRelaunchStuckStartup(reason = "sticky")
                    return
                }
                TboxRepository.addLog("INFO", "Service", "Sticky service restart")
                ensureBootOpenMainEpisode(forceRestart = false)
                launchServiceStartupPipeline()
            }

            ACTION_START -> {
                val startFromBoot = intent.getBooleanExtra(EXTRA_START_FROM_BOOT, false)
                val bootSource = intent.getStringExtra(EXTRA_START_SOURCE_ACTION)
                    ?.takeIf { it.isNotBlank() }
                if (startFromBoot) {
                    MainScreenBootOpenStore.markPending(this, bootSource)
                    TboxRepository.addLog(
                        "INFO",
                        "Boot UI",
                        "Pending open main screen (source: ${bootSource ?: "?"})",
                    )
                    ensureBootOpenMainEpisode(forceRestart = true)
                } else {
                    // Sticky / late start: resume unfinished boot-open episode if still pending.
                    ensureBootOpenMainEpisode(forceRestart = false)
                }
                if (!kickoffStart) {
                    maybeRelaunchStuckStartup(reason = "start")
                    return
                }
                launchServiceStartupPipeline()
            }
            ACTION_RESTART -> {
                if (isRunning) {
                    performServiceStopIfRunning()
                }
                if (!isRunning) {
                    isRunning = true
                    val notification = withContext(Dispatchers.Default) {
                        createNotification("Restart service")
                    }
                    startForeground(NOTIFICATION_ID, notification)
                    TboxRepository.addLog("INFO", "Service", "Restart service")
                    launchServiceStartupPipeline()
                }
            }
            ACTION_RELOAD_TRIPS_FROM_STORE -> {
                if (isRunning) {
                    TripRepository.setTripsProcessingEnabled(false)
                    try {
                        reloadTripsFromDataStoreSuspend(forceReload = true)
                        if (!isRunning) return
                        val splitWindowMs =
                            splitTripTimeMinutesSetting.value.toLong() * 60_000L
                        resetTripStateForNewServiceSession(splitWindowMs)
                        // Do not call applyTripResumeIfLastTripContinues: imported DataStore snapshot
                        // is authoritative; resume logic could reopen a recently ended trip within split window.
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("Background Service", "Reload trips failed", e)
                        TboxRepository.addLog(
                            "ERROR",
                            "Service",
                            "Reload trips: ${e.message}"
                        )
                    } finally {
                        if (isRunning) {
                            TripRepository.setTripsProcessingEnabled(true)
                        }
                    }
                }
            }
            ACTION_FUEL_CALIBRATION_TRAIN -> {
                val refuelId = intent.getStringExtra(EXTRA_REFUEL_ID)?.trim().orEmpty()
                if (refuelId.isNotEmpty()) {
                    runFuelCalibrationTrain(refuelId)
                } else {
                    TboxRepository.addLog("WARN", "Fuel calibration", ruEn("train: пустой refuel id", "train: empty refuel id"))
                }
            }
            ACTION_REFRESH_REFUEL_PRICES -> {
                val refuelId = intent.getStringExtra(EXTRA_REFUEL_ID)?.trim().orEmpty()
                if (refuelId.isNotEmpty()) {
                    refreshRefuelPrice(refuelId)
                } else {
                    TboxRepository.addLog("WARN", "Fuel price", ruEn("refresh: пустой refuel id", "refresh: empty refuel id"))
                }
            }
            ACTION_STOP -> performServiceStopIfRunning()
            ACTION_SEND_AT -> {
                val atCmd = intent.getStringExtra(EXTRA_AT_CMD) ?: "ATI"
                mdcSendAT((atCmd).toByteArray())
            }
            ACTION_MODEM_CHECK -> modemMode(-1)
            ACTION_MODEM_OFF -> modemMode(0)
            ACTION_MODEM_ON -> modemMode(1)
            ACTION_MODEM_FLY -> modemMode(4)
            ACTION_WIFI_MODEM_DATA_ON -> {
                if (isWifiModemNetSource()) wifiModemPoller?.setMobileDataEnabled(true)
            }
            ACTION_WIFI_MODEM_DATA_OFF -> {
                if (isWifiModemNetSource()) wifiModemPoller?.setMobileDataEnabled(false)
            }
            ACTION_WIFI_MODEM_REBOOT -> {
                if (isWifiModemNetSource()) wifiModemPoller?.rebootModem()
            }
            ACTION_TBOX_REBOOT -> crtRebootTbox()
            ACTION_APN1_RESTART -> mdcSendAPNManage(byteArrayOf(0x00, 0x00, 0x01, 0x00))
            ACTION_APN1_FLY -> mdcSendAPNManage(byteArrayOf(0x00, 0x00, 0x02, 0x00))
            ACTION_APN1_RECONNECT -> mdcSendAPNManage(byteArrayOf(0x00, 0x00, 0x03, 0x00))
            ACTION_APN2_RESTART -> mdcSendAPNManage(byteArrayOf(0x00, 0x01, 0x01, 0x00))
            ACTION_APN2_FLY -> mdcSendAPNManage(byteArrayOf(0x00, 0x01, 0x02, 0x00))
            ACTION_APN2_RECONNECT -> mdcSendAPNManage(byteArrayOf(0x00, 0x01, 0x03, 0x00))
            ACTION_PIN -> {
                val pin = intent.getStringExtra(EXTRA_PIN) ?: ""
                mdcSendAT("AT+CPIN=\"$pin\"".toByteArray())
            }
            ACTION_PUK -> {
                val pin = intent.getStringExtra(EXTRA_PIN) ?: ""
                val puk = intent.getStringExtra(EXTRA_PUK) ?: ""
                mdcSendAT("AT+CPIN=\"$puk\",\"$pin\"".toByteArray())
            }
            ACTION_TBOX_APP_SUSPEND -> {
                val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: ""
                sendControlTboxApplication(appName, "SUSPEND")
            }
            ACTION_TBOX_APP_RESUME -> {
                val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: ""
                sendControlTboxApplication(appName, "RESUME")
            }
            ACTION_TBOX_APP_STOP -> {
                val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: ""
                sendControlTboxApplication(appName, "STOP")
            }
            ACTION_GET_INFO -> getInfo()
            ACTION_UDA_READ_DTC -> {
                val ecuId = intent.getStringExtra(EXTRA_UDA_ECU_ID)?.toIntOrNull()
                if (ecuId != null) udaReadDtc(ecuId)
            }
            ACTION_UDA_UDS_PROBE -> {
                val id = intent.getStringExtra(EXTRA_UDA_UDS_ID).orEmpty()
                val parts = id.split(':')
                if (parts.size == 2) udaUdsProbe(parts[0], parts[1])
            }
            ACTION_CRT_VCTRL -> {
                val hex = intent.getStringExtra(EXTRA_CRT_VCTRL_HEX).orEmpty().trim()
                crtVctrlSend(hex)
            }
            ACTION_CRT_CMD -> {
                val hex = intent.getStringExtra(EXTRA_CRT_CMD_HEX).orEmpty().trim()
                crtRawSend(hex)
            }
            BackgroundServiceContract.ACTION_HIDE_FLOATING_SCREENS -> FloatingScreenController.hideAll()
            ACTION_SUSPEND_OVERLAYS -> overlayController.suspendOverlays()
            ACTION_RESUME_OVERLAYS -> {
                overlayController.resumeOverlays()
                scope.launch {
                    try {
                        overlayController.ensureFloatingDashboards(floatingDashboards.value)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("BackgroundService", "RESUME_OVERLAYS ensure failed", e)
                        TboxRepository.addLog("ERROR", "Floating", "resume ensure: ${e.message}")
                    }
                }
            }
            ACTION_CLOSE -> crtCmd(
                CrtVctrlProtocol.CRT_CMD_VCTRL,
                CrtVctrlProtocol.buildLockClose(),
                "Close",
                "INFO",
            )
            ACTION_OPEN -> crtCmd(
                CrtVctrlProtocol.CRT_CMD_VCTRL,
                CrtVctrlProtocol.buildLockOpen(),
                "Open",
                "INFO",
            )
            ACTION_READ_ALL_SMS -> readAllSMS()
            ACTION_AUTOMATION_RUN_NOW -> {
                val automationId = intent.getStringExtra(EXTRA_AUTOMATION_ID)?.trim().orEmpty()
                if (automationId.isEmpty()) {
                    TboxRepository.addLog("WARN", "Automation", "run now: empty id")
                } else {
                    val engine = automationEngine
                    if (engine == null) {
                        TboxRepository.addLog("WARN", "Automation", "run now: engine not ready")
                        AutomationRuntimeState.markRejected(
                            automationId,
                            ruEn("Фоновая служба ещё не готова", "Background service is not ready yet"),
                            System.currentTimeMillis(),
                        )
                    } else {
                        engine.requestRunNow(automationId)
                    }
                }
            }
            ACTION_TRIP_FINISH_AND_START -> {
                if (isRunning) {
                    scope.launch {
                        finishActiveTripAndStartNew()
                    }
                }
            }
            ACTION_OPEN_MAIN_ACTIVITY -> {
                val delayMs = intent.getLongExtra(EXTRA_OPEN_MAIN_DELAY_MS, 0L).coerceAtLeast(0L)
                scheduleOpenMainActivity(delayMs)
            }
            ACTION_TOGGLE_HIDE_OTHER_FLOATING_PANELS -> {
                val excludeOrigin = intent.getBooleanExtra(EXTRA_FLOATING_HIDE_EXCLUDE_ORIGIN, true)
                val originId = intent.getStringExtra(EXTRA_FLOATING_PANEL_ORIGIN_ID).orEmpty()
                if (!(excludeOrigin && originId.isBlank())) {
                    scope.launch {
                        try {
                            val revealing = overlayController.toggleHideOtherFloatingPanels(
                                originPanelId = originId,
                                currentlyShownIds = TboxRepository.floatingDashboardShownIds.value,
                                excludeOriginPanel = excludeOrigin
                            )
                            // Hide: skip z-order remount so the remaining panel does not flicker.
                            // Show again: restore config order among overlapping mounted panels.
                            overlayController.syncFloatingDashboards(
                                floatingDashboards.value,
                                reorderZOrder = FloatingOverlayVisibility.syncReorderZOrderAfterHideToggle(
                                    revealing,
                                ),
                                closeImmediate = true,
                            )
                            overlayController.ensureFloatingDashboards(floatingDashboards.value)
                            if (revealing) {
                                // ensure may add a late panel after sync; re-apply order once.
                                overlayController.syncFloatingDashboards(
                                    floatingDashboards.value,
                                    reorderZOrder = true,
                                    closeImmediate = true,
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e("BackgroundService", "TOGGLE_HIDE floating failed", e)
                            TboxRepository.addLog("ERROR", "Floating", "toggle hide: ${e.message}")
                        }
                    }
                }
            }
            ACTION_TOGGLE_FLOATING_PANELS_ENABLED -> {
                val toggleAll = intent.getBooleanExtra(EXTRA_TOGGLE_FLOATING_ENABLED_ALL, false)
                val originId = intent.getStringExtra(EXTRA_FLOATING_PANEL_ORIGIN_ID).orEmpty()
                if (toggleAll || originId.isNotBlank()) {
                    scope.launch {
                        try {
                            val updated = withContext(Dispatchers.IO) {
                                val current = settingsManager.floatingDashboardsFlow.first()
                                val toggled = if (toggleAll) {
                                    current.map { it.copy(enabled = !it.enabled) }
                                } else {
                                    current.map { cfg ->
                                        if (cfg.id != originId) cfg.copy(enabled = !cfg.enabled) else cfg
                                    }
                                }
                                settingsManager.saveFloatingDashboards(toggled)
                                toggled
                            }
                            overlayController.clearHiddenFloatingPanelIds()
                            overlayController.syncFloatingDashboards(updated)
                            overlayController.ensureFloatingDashboards(updated)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e("BackgroundService", "TOGGLE_ENABLED floating failed", e)
                            TboxRepository.addLog("ERROR", "Floating", "toggle enabled: ${e.message}")
                        }
                    }
                }
            }
            ACTION_MBCAN_COMMAND -> {
                scope.launch {
                    val commandType = intent.getStringExtra(EXTRA_MBCAN_COMMAND_TYPE).orEmpty()
                    val propertyId = intent.getIntExtra(EXTRA_MBCAN_PROPERTY_ID, Int.MIN_VALUE)
                    val propertyValue = intent.getIntExtra(EXTRA_MBCAN_VALUE, 0)
                    MbCanDiagnostics.log(
                        "DEBUG",
                        "service command type=$commandType propertyId=$propertyId value=$propertyValue"
                    )
                    when (commandType) {
                        MBCAN_COMMAND_TOGGLE_PROPERTY -> {
                            if (propertyId != Int.MIN_VALUE) {
                                val result = UniversalCanRepository.execute(MbCanCommand.ToggleProperty(propertyId))
                                MbCanDiagnostics.log("DEBUG", "toggle result success=${result.success} msg=${result.message}")
                            }
                        }
                        MBCAN_COMMAND_SET_PROPERTY -> {
                            if (propertyId != Int.MIN_VALUE) {
                                val result = UniversalCanRepository.execute(MbCanCommand.SetProperty(propertyId, propertyValue))
                                MbCanDiagnostics.log("DEBUG", "set result success=${result.success} msg=${result.message}")
                            }
                        }
                        else -> MbCanDiagnostics.log("WARN", "unknown command type=$commandType")
                    }
                }
            }
            ACTION_SET_MBCAN_DIAGNOSTICS -> {
                scope.launch {
                    val enabled = intent.getBooleanExtra(EXTRA_MBCAN_DIAGNOSTICS_ENABLED, false)
                    if (!enabled && MbCanDiagnostics.deepEnabled.value) {
                        MbCanDiagnostics.setDeepEnabled(false)
                        when (UniversalCanRepository.mode.value) {
                            HeadUnitCanMode.Android9MbCan -> MbCanRepository.setDeepDiagnostics(false)
                            HeadUnitCanMode.Android10Vhal -> Android10VhalRepository.stopDeepDiagnosticsAsync()
                        }
                        TboxRepository.addFileOnlyLog("INFO", "CANDIAG_TBOX", "rawTboxFrames=off")
                    }
                    MbCanDiagnostics.setEnabled(enabled)
                    MbCanDiagnostics.log("DEBUG", "diagnostics enabled=$enabled")
                }
            }
            ACTION_SET_MBCAN_DEEP_DIAGNOSTICS -> {
                scope.launch {
                    val enabled = intent.getBooleanExtra(EXTRA_MBCAN_DEEP_DIAGNOSTICS_ENABLED, false)
                    if (enabled) MbCanDiagnostics.setEnabled(true)
                    MbCanDiagnostics.setDeepEnabled(enabled)
                    val result = when (UniversalCanRepository.mode.value) {
                        HeadUnitCanMode.Android9MbCan -> MbCanRepository.setDeepDiagnostics(enabled)
                        HeadUnitCanMode.Android10Vhal -> {
                            if (enabled) Android10VhalRepository.startDeepDiagnostics()
                            else {
                                Android10VhalRepository.stopDeepDiagnosticsAsync()
                                "deepDiag vhal stop requested"
                            }
                        }
                    }
                    TboxRepository.addFileOnlyLog(
                        "INFO",
                        "CANDIAG_TBOX",
                        "rawTboxFrames=" + if (enabled) "on" else "off",
                    )
                    DeepCanDiagnostics.report(
                        if (UniversalCanRepository.mode.value == HeadUnitCanMode.Android9MbCan)
                            DeepCanDiagnostics.MBCAN_TAG else DeepCanDiagnostics.VHAL_TAG,
                        "deepDiag enabled=$enabled result=$result"
                    )
                }
            }
            ACTION_SHOW_MAIN_SCREEN_WINDOW -> {
                if (isRunning) {
                    scope.launch {
                        overlayController.showMainScreenWindow()
                    }
                }
            }
            ACTION_HIDE_MAIN_SCREEN_WINDOW -> {
                val immediate = intent.getBooleanExtra(EXTRA_MAIN_SCREEN_WINDOW_IMMEDIATE, false)
                scope.launch {
                    overlayController.hideMainScreenWindow(immediate = immediate)
                }
            }
            ACTION_EXIT_WINDOW_MODE -> {
                // Do not gate on isRunning — overlay may still be up during stop races.
                val restoreMain = intent.getBooleanExtra(EXTRA_EXIT_WINDOW_MODE_RESTORE_MAIN, false)
                scope.launch {
                    exitWindowModeFromService(restoreMainActivity = restoreMain)
                }
            }
            ACTION_ESP_RELAY_SET -> {
                val mask = intent.getIntExtra(EXTRA_ESP_RELAY_MASK, 0)
                espCompanionManager?.setRelayMask(mask)
            }
            ACTION_ESP_RELAY_TOGGLE -> {
                val channel = intent.getIntExtra(EXTRA_ESP_RELAY_CHANNEL, -1)
                if (channel >= 0) {
                    espCompanionManager?.toggleRelay(channel)
                }
            }
            ACTION_ESP_RELAY_PULSE -> {
                val channel = intent.getIntExtra(EXTRA_ESP_RELAY_CHANNEL, -1)
                if (channel >= 0) {
                    val durationMs = intent.getLongExtra(
                        EXTRA_ESP_RELAY_DURATION_MS,
                        EspRelayWidgetMode.BUTTON_PULSE_MS,
                    )
                    espCompanionManager?.pulseRelay(channel, durationMs)
                }
            }
            ACTION_ESP_BLE_RELAY_SET -> {
                val on = intent.getIntExtra(EXTRA_ESP_RELAY_MASK, 0) != 0
                bleRelayCommandTarget(intent)?.let { (id, channel) ->
                    espCompanionManager?.setBleRelayState(id, on, channel)
                }
            }
            ACTION_ESP_BLE_RELAY_TOGGLE -> {
                bleRelayCommandTarget(intent)?.let { (id, channel) ->
                    espCompanionManager?.toggleBleRelay(id, channel)
                }
            }
            ACTION_ESP_BLE_RELAY_PULSE -> {
                val durationMs = intent.getLongExtra(
                    EXTRA_ESP_RELAY_DURATION_MS,
                    EspRelayWidgetMode.BUTTON_PULSE_MS,
                )
                bleRelayCommandTarget(intent)?.let { (id, channel) ->
                    espCompanionManager?.pulseBleRelay(id, durationMs, channel)
                }
            }
            ACTION_ESP_UM980_CMD -> {
                val refreshAfter = intent.getBooleanExtra(EXTRA_ESP_UM980_REFRESH_AFTER, false)
                val ensureSg = intent.getIntExtra(EXTRA_ESP_UM980_ENSURE_SIGNALGROUP, 0)
                val cmds = intent.getStringArrayListExtra(EXTRA_ESP_UM980_CMDS)
                if (!cmds.isNullOrEmpty()) {
                    espCompanionManager?.sendUm980Commands(
                        cmds.map { it.trim() }.filter { it.isNotEmpty() },
                        refreshConfigAfter = refreshAfter,
                        ensureSignalGroup = ensureSg,
                    )
                } else {
                    val cmd = intent.getStringExtra(EXTRA_ESP_UM980_CMD)?.trim().orEmpty()
                    if (cmd.isNotEmpty()) {
                        if (refreshAfter || ensureSg > 0) {
                            espCompanionManager?.sendUm980Commands(
                                listOf(cmd),
                                refreshConfigAfter = refreshAfter,
                                ensureSignalGroup = ensureSg,
                            )
                        } else {
                            espCompanionManager?.sendUm980Cmd(cmd)
                        }
                    }
                }
            }
            ACTION_ESP_UM980_BAUD -> {
                val baud = intent.getIntExtra(EXTRA_ESP_UM980_BAUD, 0)
                if (baud > 0) {
                    espCompanionManager?.setUm980Baud(baud)
                }
            }
            ACTION_ESP_MAG_CHIP -> {
                val chip = intent.getStringExtra(EXTRA_ESP_MAG_CHIP).orEmpty()
                if (chip.isNotBlank()) {
                    espCompanionManager?.setMagChip(chip)
                }
            }
            ACTION_ESP_SOFTAP_ROUTER -> {
                val on = intent.getBooleanExtra(EXTRA_ESP_SOFTAP_ROUTER, false)
                scope.launch { applyEspSoftApRouter(on) }
            }
            ACTION_ESP_SOFTAP_IDENTITY -> {
                scope.launch { pushCompanionApIdentity() }
            }
            ACTION_ESP_BLE_SET -> {
                val on = intent.getBooleanExtra(EXTRA_ESP_BLE_ON, false)
                espCompanionManager?.setBleOn(on)
            }
            ACTION_ESP_BLE_LEARN_BEGIN -> {
                val timeout = intent.getLongExtra(EXTRA_ESP_BLE_LEARN_TIMEOUT_MS, 30_000L)
                val key = EspCompanionProtocol.normalizeBleKey(
                    intent.getStringExtra(EXTRA_ESP_BLE_KEY).orEmpty(),
                )
                if (key != null) {
                    espCompanionManager?.beginBleLearn(timeout.coerceIn(5_000L, 120_000L), key)
                }
            }
            ACTION_ESP_BLE_KEY_SET -> {
                val mac = intent.getStringExtra(EXTRA_ESP_BLE_MAC).orEmpty()
                val key = EspCompanionProtocol.normalizeBleKey(
                    intent.getStringExtra(EXTRA_ESP_BLE_KEY).orEmpty(),
                )
                if (mac.isNotBlank() && key != null) {
                    espCompanionManager?.setBleKey(mac, key)
                }
            }
            ACTION_ESP_BLE_LEARN_END -> {
                espCompanionManager?.endBleLearn()
            }
            ACTION_ESP_BLE_FORGET -> {
                if (intent.getBooleanExtra(EXTRA_ESP_BLE_FORGET_ALL, false)) {
                    espCompanionManager?.forgetAllBleMacs()
                } else {
                    val mac = intent.getStringExtra(EXTRA_ESP_BLE_MAC).orEmpty()
                    if (mac.isNotBlank()) {
                        espCompanionManager?.forgetBleMac(mac)
                    }
                }
            }
            ACTION_ESP_PHONE_LEARN_BEGIN -> {
                espCompanionManager?.beginPhoneLearn(90_000L)
            }
            ACTION_ESP_PHONE_LEARN_END -> {
                espCompanionManager?.endPhoneLearn()
            }
            ACTION_ESP_PHONE_ALLOW -> {
                val id = intent.getStringExtra(EXTRA_ESP_PHONE_ID).orEmpty()
                if (id.isNotBlank()) espCompanionManager?.allowPhone(id)
            }
            ACTION_ESP_PHONE_DENY -> {
                val id = intent.getStringExtra(EXTRA_ESP_PHONE_ID).orEmpty()
                if (id.isNotBlank()) espCompanionManager?.denyPhone(id)
            }
            ACTION_ESP_PHONE_FORGET -> {
                val id = intent.getStringExtra(EXTRA_ESP_PHONE_ID).orEmpty()
                if (id.isNotBlank()) espCompanionManager?.forgetPhone(id)
            }
            ACTION_GNSS_MODULE_REBOOT -> {
                scope.launch { runGnssModuleSoftReboot() }
            }
            ACTION_SET_SIMULATED_LOCATION_SOURCE_LOSS -> {
                val enabled = intent.getBooleanExtra(
                    EXTRA_SIMULATED_LOCATION_SOURCE_LOSS_ENABLED,
                    false,
                )
                vad.dashing.tbox.location.SimulatedLocationSourceLoss.setEnabled(enabled)
                if (enabled) {
                    // Drop the current fix after closing the gate so concurrent source updates
                    // cannot repopulate it until the user releases the switch.
                    TboxRepository.clearActiveLocation()
                    TboxRepository.updateIsLocValuesTrue(false)
                }
                TboxRepository.addLog(
                    "INFO",
                    "Location debug",
                    "simulated source loss enabled=$enabled source=" +
                        if (::locationSource.isInitialized) locationSource.value.name else "UNKNOWN",
                )
            }
            ACTION_GEO_DEBUG_LOG_START -> {
                vad.dashing.tbox.location.GeoDebugLogRecorder.start()
            }
            ACTION_GEO_DEBUG_LOG_STOP -> {
                vad.dashing.tbox.location.GeoDebugLogRecorder.stop(auto = false)
            }
            ACTION_COMPANION_LOG_START -> {
                if (vad.dashing.tbox.esp.CompanionProtocolLogRecorder.start()) {
                    espCompanionManager?.beginCanLight()
                }
            }
            ACTION_COMPANION_LOG_STOP -> {
                if (vad.dashing.tbox.esp.CompanionProtocolLogRecorder.stop(auto = false)) {
                    espCompanionManager?.endCanLight()
                }
            }
            ACTION_APP_LOG_START -> {
                AppLogFileRecorder.start()
            }
            ACTION_APP_LOG_STOP -> {
                AppLogFileRecorder.stop(auto = false)
            }
            ACTION_ESP_CAN_CONSOLE_OPEN -> espCompanionManager?.beginCanLight()
            ACTION_ESP_CAN_CONSOLE_CLOSE -> espCompanionManager?.endCanLight()
            ACTION_ESP_CAN_BAUD -> {
                val baud = intent.getIntExtra(EXTRA_ESP_CAN_BAUD, 0)
                if (baud > 0) {
                    espCompanionManager?.setCanBaud(baud)
                }
            }
            ACTION_ESP_CAN_FILTER -> {
                if (intent.getBooleanExtra(EXTRA_ESP_CAN_FILTER_ACCEPT_ALL, false)) {
                    espCompanionManager?.setCanFilterAcceptAll()
                } else {
                    val id = vad.dashing.tbox.esp.EspCompanionProtocol.parseHexId(
                        intent.getStringExtra(EXTRA_ESP_CAN_FILTER_ID).orEmpty(),
                    )
                    if (id != null) {
                        val mask = vad.dashing.tbox.esp.EspCompanionProtocol.parseHexId(
                            intent.getStringExtra(EXTRA_ESP_CAN_FILTER_MASK).orEmpty(),
                        )
                        val ext = intent.getBooleanExtra(EXTRA_ESP_CAN_FILTER_EXT, false)
                        espCompanionManager?.setCanFilter(id, mask, ext)
                    }
                }
            }
            ACTION_ESP_CAN_TX -> {
                val id = vad.dashing.tbox.esp.EspCompanionProtocol.parseHexId(
                    intent.getStringExtra(EXTRA_ESP_CAN_TX_ID).orEmpty(),
                )
                val data = vad.dashing.tbox.esp.EspCompanionProtocol.parseHexData(
                    intent.getStringExtra(EXTRA_ESP_CAN_TX_DATA).orEmpty(),
                )
                if (id != null && data != null) {
                    espCompanionManager?.sendCanTx(
                        id = id,
                        ext = intent.getBooleanExtra(EXTRA_ESP_CAN_TX_EXT, false),
                        data = data,
                        rtr = intent.getBooleanExtra(EXTRA_ESP_CAN_TX_RTR, false),
                    )
                }
            }
            ACTION_USB_GNSS_UM980_CMD -> {
                val refreshAfter = intent.getBooleanExtra(EXTRA_USB_GNSS_UM980_REFRESH_AFTER, false)
                val ensureSg = intent.getIntExtra(EXTRA_USB_GNSS_UM980_ENSURE_SIGNALGROUP, 0)
                val cmds = intent.getStringArrayListExtra(EXTRA_USB_GNSS_UM980_CMDS)
                val list = if (!cmds.isNullOrEmpty()) {
                    cmds.map { it.trim() }.filter { it.isNotEmpty() }
                } else {
                    val single = intent.getStringExtra(EXTRA_USB_GNSS_UM980_CMD)?.trim().orEmpty()
                    if (single.isNotEmpty()) listOf(single) else emptyList()
                }
                if (list.isNotEmpty()) {
                    scope.launch {
                        runUsbGnssUm980Commands(
                            list,
                            refreshSnapshot = refreshAfter,
                            ensureSignalGroup = ensureSg,
                        )
                    }
                }
            }
            ACTION_ESP_REBOOT -> espCompanionManager?.rebootCompanion()
            ACTION_ESP_OTA -> {
                val path = intent.getStringExtra(EXTRA_ESP_OTA_PATH)?.trim().orEmpty()
                if (path.isNotEmpty()) {
                    val file = java.io.File(path)
                    if (file.isFile) {
                        espCompanionManager?.startFirmwareUpdate(file)
                    } else {
                        EspCompanionRepository.finishOta("bad_file")
                    }
                }
            }
            ACTION_UM980_FW -> {
                val path = intent.getStringExtra(EXTRA_UM980_FW_PATH)?.trim().orEmpty()
                val transport = intent.getStringExtra(EXTRA_UM980_FW_TRANSPORT)?.trim().orEmpty()
                if (path.isNotEmpty()) {
                    scope.launch {
                        runUm980FirmwareUpdate(path, transport)
                    }
                }
            }
        }
    }

    /**
     * Ordered exit: clear session → remove overlay immediately → finish freeform anchor.
     * When [restoreMainActivity] is true, settles then starts [MainActivity] (square / fullscreen button).
     * Must run on the service coroutine (not from overlay click).
     */
    private suspend fun exitWindowModeFromService(restoreMainActivity: Boolean) {
        try {
            val prev = FreeformCompanionSession.state.value
            FreeformCompanionSession.clear()
            invalidateUsageStatsOverlayRulesCache()
            TboxRepository.addLog(
                "DEBUG",
                "WindowMode",
                "exit svc start restoreMain=$restoreMainActivity prevPkg=${prev?.packageName} " +
                    "prevCrop=${prev?.overlayCrop} " +
                    "side=${prev?.side?.storageKey} displayId=${prev?.activityDisplayId}",
            )
            overlayController.hideMainScreenWindow(immediate = true)
            try {
                sendBroadcast(
                    Intent(FreeformInvisibleAnchorActivity.ACTION_FINISH).setPackage(packageName),
                )
            } catch (_: Exception) {
            }
            if (restoreMainActivity) {
                delay(WINDOW_MODE_EXIT_RESTORE_DELAY_MS)
                try {
                    MainActivityIntentHelper.bringToFront(this@BackgroundService)
                    TboxRepository.addLog("DEBUG", "WindowMode", "exit svc MainActivity restored")
                } catch (e: Exception) {
                    TboxRepository.addLog(
                        "DEBUG",
                        "WindowMode",
                        "exit svc MainActivity restore fail err=${e.message}",
                    )
                }
            } else {
                TboxRepository.addLog("DEBUG", "WindowMode", "exit svc done (no MainActivity restore)")
            }
            try {
                applyUsageStatsOverlayRulesIfChanged()
            } catch (e: Exception) {
                Log.e("BackgroundService", "UsageStats reapply after window exit failed", e)
            }
        } finally {
            FreeformLaunchHelper.markExitFinished()
        }
    }
    private suspend fun performServiceStopIfRunning() {
        if (!isRunning) return
        servicePhase = ServiceLifecyclePhase.Stopping
        clearStartingStuckWatchdog()
        usageStatsForceShowAllowedAfterElapsedMs = Long.MAX_VALUE
        TripRepository.setTripsProcessingEnabled(false)
        serviceStartupGeneration += 1L
        serviceStartupJob?.cancelAndJoin()
        serviceStartupJob = null
        tripsFromDiskReady.set(false)
        openMainActivityJob?.cancel()
        openMainActivityJob = null
        bootOpenMainActivityJob?.cancel()
        bootOpenMainActivityJob = null
        newYearGreetingJob?.cancelAndJoin()
        newYearGreetingJob = null
        NewYearGreetingOverlayController.hide("service stopped")
        MainScreenBootOpenStore.clearPending(this)
        isRunning = false
        vad.dashing.tbox.location.SimulatedLocationSourceLoss.reset()
        TboxRepository.addLog("INFO", "Service", "Stop service")
        widgetButtonBindingCoordinator?.stop()
        widgetButtonBindingCoordinator = null
        automationEngine?.stop()
        automationEngine = null
        stopMockLocationJob()
        stopConstantDrAutoCalibJob()
        vad.dashing.tbox.location.GeoDebugLogRecorder.stop(auto = false)
        vad.dashing.tbox.esp.CompanionProtocolLogRecorder.stop(auto = false)
        vad.dashing.tbox.drsensor.DrSensorRepository.stop()
        stopAndroidLocationSource()
        stopUsbNmeaLocationSource()
        stopEspCompanion()
        stopElm327()
        stopNetUpdater()
        stopAPNUpdater()
        stopCheckConnection()
        stopTboxClientReconnectWatchdog()
        stopPeriodicJob()
        stopSettingsListener()
        stopDataListener()
        TripTelemetryRepository.stop()
        stopFuelCalibratedLitersWatcher()
        // Awaited so a following restart cannot reseed trip state while the stop is still finalizing.
        try {
            withContext(Dispatchers.Default) { finalizeTripsOnServiceStop() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Background Service", "finalizeTripsOnServiceStop failed", e)
        }
        stopStateBroadcastListener()
        stopReadAllSMS()
        disconnectTboxClient()
        val notification = withContext(Dispatchers.Default) {
            createNotification("Stop service")
        }
        startForeground(NOTIFICATION_ID, notification)
        overlayController.disarmFirstShowGate()
        overlayController.closeAllOverlays()
        servicePhase = ServiceLifecyclePhase.Idle
    }

    /**
     * Board id plus mask bit. A missing id is not filled from [EXTRA_ESP_BLE_RELAY_INDEX]:
     * that slot moves when a board is forgotten.
     */
    private fun bleRelayCommandTarget(intent: Intent): Pair<String, Int>? {
        val id = EspBleRelayIds.normalize(intent.getStringExtra(EXTRA_ESP_BLE_RELAY_ID))
        if (id.isEmpty()) return null
        val channel = intent.getIntExtra(EXTRA_ESP_BLE_RELAY_CHANNEL, EspBleRelayChannel.DEFAULT)
        if (!EspBleRelayChannel.inRange(channel)) return null
        return id to channel
    }

    private suspend fun runBleRelayCommand(
        id: String,
        channel: Int,
        needKnownMask: Boolean,
        send: suspend (String, EspCompanionManager) -> Pair<BleRelaySendResult, String>,
    ): AutomationActionResult {
        val manager = espCompanionManager
            ?: return AutomationActionResult.failure(ruEn("ESP-компаньон недоступен", "ESP companion unavailable"))
        val key = EspBleRelayIds.normalize(id)
        if (key.isEmpty() || !EspBleRelayChannel.inRange(channel)) {
            return AutomationActionResult.failure(
                ruEn("Выберите плату и канал BLE-реле", "Choose a BLE relay board and channel"),
            )
        }
        if (EspCompanionRepository.bleRelays.value.none { it.id == key }) {
            return AutomationActionResult.failure(ruEn("BLE-реле не найдено", "BLE relay is missing"))
        }
        if (!EspCompanionRepository.bleRelayOnline(key)) {
            return AutomationActionResult.failure(ruEn("BLE-реле не на связи", "BLE relay is offline"))
        }
        if (needKnownMask && !EspCompanionRepository.bleRelayMaskKnown(key)) {
            return AutomationActionResult.failure(
                ruEn("Состояние BLE-реле неизвестно", "BLE relay state is unknown"),
            )
        }
        val (result, queued) = send(key, manager)
        return when (result) {
            BleRelaySendResult.Queued -> AutomationActionResult.ok(queued)
            BleRelaySendResult.Offline -> AutomationActionResult.failure(
                ruEn("BLE-реле не на связи", "BLE relay is offline"),
            )
            BleRelaySendResult.NoRelay -> AutomationActionResult.failure(
                ruEn("BLE-реле не найдено", "BLE relay is missing"),
            )
            BleRelaySendResult.Failed -> AutomationActionResult.failure(
                ruEn("Команда BLE-реле не принята", "BLE relay command was rejected"),
            )
        }
    }

    private fun automationServiceActions(): AutomationServiceActions =
        object : AutomationServiceActions {
            override suspend fun finishAndStartTrip(): AutomationActionResult {
                if (!isRunning) return AutomationActionResult.failure(ruEn("Служба остановлена", "Service stopped"))
                finishActiveTripAndStartNew()
                return AutomationActionResult.ok(ruEn("Поездка завершена, новая начата", "Trip finished, a new one started"))
            }

            override suspend fun restartTbox(): AutomationActionResult {
                if (!isRunning) return AutomationActionResult.failure(ruEn("Служба остановлена", "Service stopped"))
                crtRebootTbox()
                return AutomationActionResult.ok(ruEn("Команда перезапуска TBox отправлена", "TBox restart command sent"))
            }

            override suspend fun applyFloatingPanelVisibility(
                action: AutomationAction.Builtin,
            ): AutomationActionResult {
                if (!isRunning) return AutomationActionResult.failure(ruEn("Служба остановлена", "Service stopped"))
                val scope = action.floatingPanelScope()
                val panelId = action.floatingPanelId()
                if (scope == AutomationFloatingPanelScope.SELECTED && panelId == null) {
                    return AutomationActionResult.failure(ruEn("Выберите плавающую панель", "Select a floating panel"))
                }
                val panelIds = panelId?.let(::setOf).orEmpty()
                val op = action.floatingPanelVisibilityOp()
                val currentlyShown = TboxRepository.floatingDashboardShownIds.value
                val revealing = when (op) {
                    AutomationFloatingPanelVisibilityOp.TOGGLE ->
                        overlayController.toggleFloatingPanelsHidden(panelIds, currentlyShown)

                    AutomationFloatingPanelVisibilityOp.HIDE -> {
                        overlayController.setFloatingPanelsHidden(
                            panelIds = panelIds,
                            hidden = true,
                            currentlyShownIds = currentlyShown,
                        )
                        false
                    }

                    AutomationFloatingPanelVisibilityOp.SHOW ->
                        overlayController.setFloatingPanelsHidden(
                            panelIds = panelIds,
                            hidden = false,
                            currentlyShownIds = currentlyShown,
                        )
                }
                syncFloatingPanelsAfterVisibilityChange(revealing)
                return AutomationActionResult.ok(
                    floatingPanelVisibilityResultMessage(scope, op),
                )
            }

            override suspend fun applyFloatingPanelEnabled(
                action: AutomationAction.Builtin,
            ): AutomationActionResult {
                if (!isRunning) return AutomationActionResult.failure(ruEn("Служба остановлена", "Service stopped"))
                val scope = action.floatingPanelScope()
                val panelId = action.floatingPanelId()
                if (scope == AutomationFloatingPanelScope.SELECTED && panelId == null) {
                    return AutomationActionResult.failure(ruEn("Выберите плавающую панель", "Select a floating panel"))
                }
                val current = settingsManager.floatingDashboardsFlow.first()
                if (
                    scope == AutomationFloatingPanelScope.SELECTED &&
                    current.none { it.id == panelId }
                ) {
                    return AutomationActionResult.failure(ruEn("Плавающая панель не найдена", "Floating panel not found"))
                }
                val op = action.floatingPanelEnabledOp()
                val updated = when (scope) {
                    AutomationFloatingPanelScope.ALL -> when (op) {
                        AutomationFloatingPanelEnabledOp.TOGGLE ->
                            current.map { it.copy(enabled = !it.enabled) }

                        AutomationFloatingPanelEnabledOp.ENABLE ->
                            current.map { it.copy(enabled = true) }

                        AutomationFloatingPanelEnabledOp.DISABLE ->
                            current.map { it.copy(enabled = false) }
                    }

                    AutomationFloatingPanelScope.SELECTED -> when (op) {
                        AutomationFloatingPanelEnabledOp.TOGGLE ->
                            current.map { cfg ->
                                if (cfg.id == panelId) cfg.copy(enabled = !cfg.enabled) else cfg
                            }

                        AutomationFloatingPanelEnabledOp.ENABLE ->
                            current.map { cfg ->
                                if (cfg.id == panelId) cfg.copy(enabled = true) else cfg
                            }

                        AutomationFloatingPanelEnabledOp.DISABLE ->
                            current.map { cfg ->
                                if (cfg.id == panelId) cfg.copy(enabled = false) else cfg
                            }
                    }
                }
                settingsManager.saveFloatingDashboards(updated)
                overlayController.clearHiddenFloatingPanelIds()
                overlayController.syncFloatingDashboards(updated)
                overlayController.ensureFloatingDashboards(updated)
                return AutomationActionResult.ok(
                    floatingPanelEnabledResultMessage(scope, op),
                )
            }

            override suspend fun setAutomationEnabled(
                automationId: String,
                enabled: Boolean,
            ): AutomationActionResult {
                val id = automationId.trim()
                if (id.isEmpty()) {
                    return AutomationActionResult.failure(ruEn("ID автоматизации пуст", "Automation id is empty"))
                }
                val store = AutomationStore(this@BackgroundService)
                val snapshot = store.snapshots.first()
                val target = snapshot.document.automations.firstOrNull { it.id == id }
                    ?: return AutomationActionResult.failure(ruEn("Автоматизация не найдена", "Automation not found"))
                if (target.enabled == enabled) {
                    return AutomationActionResult.ok(
                        if (enabled) {
                            ruEn("Автоматизация уже включена", "Automation is already on")
                        } else {
                            ruEn("Автоматизация уже выключена", "Automation is already off")
                        },
                    )
                }
                return store.setEnabled(id, enabled).fold(
                    onSuccess = {
                        AutomationActionResult.ok(
                            if (enabled) {
                                ruEn("Автоматизация включена", "Automation turned on")
                            } else {
                                ruEn("Автоматизация выключена", "Automation turned off")
                            },
                        )
                    },
                    onFailure = { error ->
                        AutomationActionResult.failure(
                            error.message ?: ruEn("Не удалось изменить включение автоматизации", "Couldn't change whether the automation is on"),
                        )
                    },
                )
            }

            override suspend fun setEspBleRelayState(
                id: String,
                channel: Int,
                on: Boolean,
            ): AutomationActionResult = runBleRelayCommand(id, channel, needKnownMask = true) { key, manager ->
                val result = manager.setBleRelayAwait(key, on, channel)
                result to if (on) {
                    ruEn("Команда замыкания поставлена в очередь", "Close command queued")
                } else {
                    ruEn("Команда размыкания поставлена в очередь", "Open command queued")
                }
            }

            override suspend fun toggleEspBleRelay(id: String, channel: Int): AutomationActionResult =
                runBleRelayCommand(id, channel, needKnownMask = true) { key, manager ->
                    val mask = EspCompanionRepository.bleRelayMaskOrNull(key)
                        ?: return@runBleRelayCommand BleRelaySendResult.Failed to ""
                    manager.setBleRelayAwait(
                        key,
                        !EspBleRelayChannel.isClosed(mask, channel),
                        channel,
                    ) to ruEn("Команда переключения поставлена в очередь", "Toggle command queued")
                }

            override suspend fun pulseEspBleRelay(
                id: String,
                channel: Int,
                durationMillis: Long?,
            ): AutomationActionResult = runBleRelayCommand(id, channel, needKnownMask = false) { key, manager ->
                manager.pulseBleRelayAwait(
                    key,
                    durationMillis ?: EspRelayWidgetMode.BUTTON_PULSE_MS,
                    channel,
                ) to ruEn("Импульс поставлен в очередь", "Pulse queued")
            }

            override suspend fun setEspRelayMask(mask: Int): AutomationActionResult {
                val manager = espCompanionManager
                    ?: return AutomationActionResult.failure(ruEn("ESP-компаньон недоступен", "ESP companion unavailable"))
                manager.setRelayMask(mask)
                return AutomationActionResult.ok(ruEn("Маска ESP-реле установлена", "ESP relay mask set"))
            }

            override suspend fun toggleEspRelay(channel: Int): AutomationActionResult {
                if (channel !in 0..7) {
                    return AutomationActionResult.failure(ruEn("Канал ESP-реле должен быть 0–7", "ESP relay channel must be 0–7"))
                }
                val manager = espCompanionManager
                    ?: return AutomationActionResult.failure(ruEn("ESP-компаньон недоступен", "ESP companion unavailable"))
                manager.toggleRelay(channel)
                return AutomationActionResult.ok(ruEn("ESP-реле переключено", "ESP relay toggled"))
            }

            override suspend fun pulseEspRelay(
                channel: Int,
                durationMillis: Long?,
            ): AutomationActionResult {
                if (channel !in 0..7) {
                    return AutomationActionResult.failure(ruEn("Канал ESP-реле должен быть 0–7", "ESP relay channel must be 0–7"))
                }
                val manager = espCompanionManager
                    ?: return AutomationActionResult.failure(ruEn("ESP-компаньон недоступен", "ESP companion unavailable"))
                manager.pulseRelay(
                    channel = channel,
                    durationMs = durationMillis ?: EspRelayWidgetMode.BUTTON_PULSE_MS,
                )
                return AutomationActionResult.ok(ruEn("Импульс ESP-реле запущен", "ESP relay pulse started"))
            }

            override suspend fun rebootGnssModule(): AutomationActionResult {
                runGnssModuleSoftReboot()
                return AutomationActionResult.ok(ruEn("Команда перезапуска GNSS отправлена", "GNSS restart command sent"))
            }

            override suspend fun setSimulatedLocationSourceLoss(
                enabled: Boolean,
            ): AutomationActionResult {
                vad.dashing.tbox.location.SimulatedLocationSourceLoss.setEnabled(enabled)
                if (enabled) {
                    TboxRepository.clearActiveLocation()
                    TboxRepository.updateIsLocValuesTrue(false)
                }
                return AutomationActionResult.ok(
                    if (enabled) ruEn("Потеря геоисточника включена", "Location-source loss turned on") else ruEn("Потеря геоисточника выключена", "Location-source loss turned off"),
                )
            }

            override suspend fun setWifiModemMobileDataEnabled(
                enabled: Boolean,
            ): AutomationActionResult {
                if (!isRunning) return AutomationActionResult.failure(ruEn("Служба остановлена", "Service stopped"))
                val source = if (::modemSource.isInitialized) modemSource.value else ModemSource.TBOX
                if (source != ModemSource.WIFI_HTTP) {
                    return AutomationActionResult.failure(
                        ruEn("Источник модема не Wi‑Fi HTTP — действие недоступно", "Modem source is not Wi‑Fi HTTP — action unavailable"),
                    )
                }
                val poller = wifiModemPoller
                    ?: return AutomationActionResult.failure(ruEn("Wi‑Fi модем не запущен", "Wi‑Fi modem is not running"))
                poller.setMobileDataEnabled(enabled)
                return AutomationActionResult.ok(
                    if (enabled) {
                        ruEn("Команда включения данных Wi‑Fi модема отправлена", "Wi‑Fi modem data-on command sent")
                    } else {
                        ruEn("Команда выключения данных Wi‑Fi модема отправлена", "Wi‑Fi modem data-off command sent")
                    },
                )
            }

            override suspend fun rebootWifiModem(): AutomationActionResult {
                if (!isRunning) return AutomationActionResult.failure(ruEn("Служба остановлена", "Service stopped"))
                val source = if (::modemSource.isInitialized) modemSource.value else ModemSource.TBOX
                if (source != ModemSource.WIFI_HTTP) {
                    return AutomationActionResult.failure(
                        ruEn("Источник модема не Wi‑Fi HTTP — действие недоступно", "Modem source is not Wi‑Fi HTTP — action unavailable"),
                    )
                }
                val poller = wifiModemPoller
                    ?: return AutomationActionResult.failure(ruEn("Wi‑Fi модем не запущен", "Wi‑Fi modem is not running"))
                poller.rebootModem()
                return AutomationActionResult.ok(ruEn("Команда перезагрузки Wi‑Fi модема отправлена", "Wi‑Fi modem reboot command sent"))
            }
        }

    private suspend fun syncFloatingPanelsAfterVisibilityChange(revealing: Boolean) {
        overlayController.syncFloatingDashboards(
            floatingDashboards.value,
            reorderZOrder = FloatingOverlayVisibility.syncReorderZOrderAfterHideToggle(revealing),
            closeImmediate = true,
        )
        overlayController.ensureFloatingDashboards(floatingDashboards.value)
        if (revealing) {
            overlayController.syncFloatingDashboards(
                floatingDashboards.value,
                reorderZOrder = true,
                closeImmediate = true,
            )
        }
    }

    private fun launchServiceStartupPipeline() {
        val previousStartup = serviceStartupJob
        val generation = serviceStartupGeneration + 1L
        serviceStartupGeneration = generation
        val nextStartup = scope.launch(
            context = exceptionHandler,
            start = CoroutineStart.LAZY,
        ) {
            previousStartup?.cancelAndJoin()
            if (generation != serviceStartupGeneration || !isRunning) return@launch
            val systemEventBaseline = AutomationSystemEventBus.currentSequence()
            var candidateEngine: AutomationEngine? = null
            try {
                timingReset()
                timingMark("startup_begin")
                if (generation != serviceStartupGeneration || !isRunning) return@launch
                markServiceStarting(generation)
                usageStatsForceShowAllowedAfterElapsedMs = Long.MAX_VALUE
                TripRepository.setTripsProcessingEnabled(false)
                applyCriticalSnapshotForServiceStartup(forceReload = false)
                if (generation != serviceStartupGeneration || !isRunning) return@launch
                TboxRepository.updateServiceStartTime()
                val splitWindowMs =
                    splitTripTimeMinutesSetting.value.toLong() * 60_000L
                resetTripStateForNewServiceSession(splitWindowMs)
                applyTripResumeIfLastTripContinues(splitWindowMs)
                if (generation != serviceStartupGeneration || !isRunning) return@launch
                timingMark("startup_trips_ready")
                launch { loadRefuelsDeferred() }
                if (!noTboxConnect.value) {
                    connectTboxClient()
                } else {
                    TboxRepository.addLog(
                        "INFO",
                        "TBox connection",
                        "Skipped (Do not connect to TBox)",
                    )
                    val notification = createNotification("TBox Monitor")
                    startForeground(NOTIFICATION_ID, notification)
                }
                timingMark("startup_tbox_connected")
                val showDelaySeconds =
                    settingsManager.floatingPanelsShowOnServiceStartDelaySecondsFlow.first()
                val showAllowedAfter = FloatingPanelsShowOnServiceStartDelay.allowedAfterElapsedRealtimeMs(
                    delaySeconds = showDelaySeconds,
                    nowElapsedRealtimeMs = SystemClock.elapsedRealtime(),
                )
                overlayController.armFirstShowGate(showAllowedAfter)
                TboxRepository.addLog(
                    "INFO",
                    "Floating",
                    "First-show gate armed delay=${showDelaySeconds}s",
                )
                startSettingsListener()
                // ESP companion USB starts only when [espCompanionEnabled] is on (see settings listener).
                // Load persisted DR calibration before the mock job reads it.
                runCatching {
                    val bias = settingsManager.loadGyroBiasOffsets()
                    vad.dashing.tbox.location.GyroBiasStore.update(bias)
                    val drive = settingsManager.loadDriveCalibrationOffsets()
                    vad.dashing.tbox.location.DriveCalibrationStore.update(drive)
                    val steer = settingsManager.loadSteerCalibrationOffsets()
                    vad.dashing.tbox.location.SteerCalibrationStore.update(steer)
                    val wheelPulse = settingsManager.loadWheelPulseCalibration()
                    vad.dashing.tbox.vehicle.WheelPulseCalibrationStore.update(wheelPulse)
                    vad.dashing.tbox.vehicle.WheelPulseOdometer.configure(
                        wheelPulse.metersPerPulse,
                        wheelPulse.confidence,
                    )
                    lastPersistedWheelPulseCalib = wheelPulse
                    val wheelHeading = settingsManager.loadWheelHeadingCalibration()
                    vad.dashing.tbox.location.WheelHeadingCalibrationStore.update(wheelHeading)
                    val phoneGyro = settingsManager.loadPhoneGyroCalibration()
                    vad.dashing.tbox.location.PhoneGyroCalibrationStore.update(phoneGyro)
                    val phoneCompass = settingsManager.loadPhoneCompassCalibration()
                    vad.dashing.tbox.location.PhoneCompassCalibrationStore.update(phoneCompass)
                    settingsManager.migrateGeoMenuSettings()
                    val companionCompass = settingsManager.loadCompanionCompassCalibration()
                    vad.dashing.tbox.location.CompanionCompassCalibrationStore.update(companionCompass)
                    val prefPhoneId = settingsManager.loadPreferredPhoneTelemetryId()
                    vad.dashing.tbox.location.PhoneTelemetryRepository.setPreferredPhoneIdHex(prefPhoneId)
                    settingsManager.loadGeoCalibrationState()
                }
                startWheelPulseFeatureWatcher()
                startMockLocationJob()
                startSpeedCamTicker()
                startAndroidNavAccessibility()
                vad.dashing.tbox.location.GeoDebugLogRecorder.attach(
                    context = this@BackgroundService,
                    scope = scope,
                    deps = vad.dashing.tbox.location.GeoDebugLogRecorder.Deps(
                        locationSource = { locationSource.value },
                        mockEnabled = { mockLocation.value },
                        mockMode = {
                            mockPowerState.value.effectiveCanSpeedMode(mockCanSpeedMode.value)
                        },
                        mockPower = { mockPowerState.value },
                        headingSource = { mockHeadingSource.value },
                        considerReverse = {
                            ::mockConsiderReverse.isInitialized && mockConsiderReverse.value
                        },
                        roadMatchTuning = {
                            if (::mockRoadMatchTuning.isInitialized) {
                                mockRoadMatchTuning.value
                            } else {
                                vad.dashing.tbox.location.roadmatch.RoadMatchTuning.DEFAULT
                            }
                        },
                    ),
                )
                vad.dashing.tbox.esp.CompanionProtocolLogRecorder.attach(
                    context = this@BackgroundService,
                    scope = scope,
                )
                AppLogFileRecorder.attach(
                    context = this@BackgroundService,
                    scope = scope,
                )
                vad.dashing.tbox.location.DriveCalibrationRepository.attach(scope)
                vad.dashing.tbox.location.DriveCalibrationRepository.setJunkFilterEnabled(
                    mockJunkFixFilter.value,
                )
                scope.launch {
                    mockJunkFixFilter.collect { enabled ->
                        vad.dashing.tbox.location.DriveCalibrationRepository.setJunkFilterEnabled(
                            enabled,
                        )
                    }
                }
                startConstantDrAutoCalibJob()
                vad.dashing.tbox.drsensor.DrSensorRepository.start(this@BackgroundService)
                vad.dashing.tbox.phone.PhoneCallStateRepository.start(this@BackgroundService)
                vad.dashing.tbox.automation.WifiStaController.start(this@BackgroundService)
                vad.dashing.tbox.bluetooth.BluetoothController.start(this@BackgroundService)
                vad.dashing.tbox.bluetooth.BluetoothController.elm327Address = {
                    if (::elm327DeviceAddress.isInitialized) elm327DeviceAddress.value else ""
                }
                vad.dashing.tbox.bluetooth.BluetoothController.elm327Enabled = {
                    ::elm327Enabled.isInitialized && elm327Enabled.value
                }
                vad.dashing.tbox.bluetooth.BluetoothController.elm327Start = { address ->
                    elm327Manager?.start(address) ?: startElm327()
                }
                vad.dashing.tbox.bluetooth.BluetoothController.elm327Stop = {
                    elm327Manager?.stop()
                }
                vad.dashing.tbox.dcl.DclLauncherApiRepository.start(this@BackgroundService)
                vad.dashing.tbox.CamdStatusRepository.start(this@BackgroundService, scope)
                yield()
                applyModemDataSource()
                yield()
                applyHuInternetMonitor()
                yield()
                startCheckConnection()
                yield()
                if (!noTboxConnect.value) {
                    startTboxClientReconnectWatchdog()
                    yield()
                }
                startPeriodicJob()
                yield()
                refreshFuelCalibrationRepositoryOutputs()
                yield()
                startDataListener()
                TripTelemetryRepository.start(scope)
                startFuelCalibratedLitersWatcher()
                timingMark("startup_listeners")
                // Boot open-main runs via [ensureBootOpenMainEpisode] (early, not here).
                TripRepository.setTripsProcessingEnabled(true)
                if (generation != serviceStartupGeneration || !isActive || !isRunning) {
                    return@launch
                }
                val newEngine = AutomationEngine(
                    context = this@BackgroundService,
                    settingsManager = settingsManager,
                    appDataManager = appDataManager,
                    parentCoroutineContext = scope.coroutineContext,
                    systemEventBaselineSequence = systemEventBaseline,
                    serviceActions = automationServiceActions(),
                )
                candidateEngine = newEngine
                newEngine.start()
                if (generation != serviceStartupGeneration || !isActive || !isRunning) {
                    newEngine.stop()
                    candidateEngine = null
                    return@launch
                }
                automationEngine?.stop()
                automationEngine = newEngine
                widgetButtonBindingCoordinator?.stop()
                widgetButtonBindingCoordinator =
                    WidgetButtonBindingCoordinator(scope).also { it.start() }
                clearStartingStuckWatchdog()
                servicePhase = ServiceLifecyclePhase.Running
                newEngine.notifyBackgroundServiceStarted()
                candidateEngine = null
                usageStatsForceShowAllowedAfterElapsedMs =
                    SystemClock.elapsedRealtime() + USAGE_STATS_FORCE_SHOW_POST_STARTUP_SETTLE_MS
                timingMark("startup_running")
                timingLog("Timings.startup")
                newYearGreetingJob?.cancel()
                newYearGreetingJob = scope.launch(exceptionHandler) {
                    runNewYearGreeting(this@BackgroundService, settingsManager)
                }
            } catch (e: CancellationException) {
                candidateEngine?.stop()
                if (generation == serviceStartupGeneration) {
                    automationEngine?.stop()
                    automationEngine = null
                    clearStartingStuckWatchdog()
                    servicePhase = ServiceLifecyclePhase.Idle
                    usageStatsForceShowAllowedAfterElapsedMs = Long.MAX_VALUE
                    TripRepository.setTripsProcessingEnabled(false)
                    // Allow a later ACTION_START to kick off again (was stuck with isRunning=true).
                    isRunning = false
                    TboxRepository.addLog(
                        "INFO",
                        "Service",
                        "Startup cancelled before Running; isRunning cleared for relaunch",
                    )
                }
                throw e
            } catch (e: Exception) {
                candidateEngine?.stop()
                if (generation == serviceStartupGeneration) {
                    automationEngine?.stop()
                    automationEngine = null
                    Log.e("Background Service", "Service startup pipeline failed", e)
                    TboxRepository.addLog(
                        "ERROR",
                        "Service",
                        "Startup failed: ${e.message}"
                    )
                    clearStartingStuckWatchdog()
                    servicePhase = ServiceLifecyclePhase.Idle
                    usageStatsForceShowAllowedAfterElapsedMs = Long.MAX_VALUE
                    TripRepository.setTripsProcessingEnabled(false)
                    // FGS may still be up, but without Running there was no ServiceReady edge.
                    isRunning = false
                    TboxRepository.addLog(
                        "INFO",
                        "Service",
                        "Startup failed before Running; isRunning cleared for relaunch",
                    )
                }
            }
        }
        serviceStartupJob = nextStartup
        nextStartup.start()
    }

    /**
     * Enter [ServiceLifecyclePhase.Starting] and arm the stuck-Starting watchdog for this
     * [generation]. A later generation or leave-Starting clears the arm.
     */
    private fun markServiceStarting(generation: Long) {
        servicePhase = ServiceLifecyclePhase.Starting
        serviceStartingEnteredElapsedMs = SystemClock.elapsedRealtime()
        armStartingStuckWatchdog(generation)
    }

    private fun clearStartingStuckWatchdog() {
        startingStuckWatchdogJob?.cancel()
        startingStuckWatchdogJob = null
        serviceStartingEnteredElapsedMs = 0L
    }

    private fun armStartingStuckWatchdog(generation: Long) {
        startingStuckWatchdogJob?.cancel()
        startingStuckWatchdogJob = scope.launch(exceptionHandler) {
            delay(BackgroundServiceStartupGate.STUCK_STARTING_TIMEOUT_MS)
            if (generation != serviceStartupGeneration) return@launch
            if (servicePhase != ServiceLifecyclePhase.Starting) return@launch
            maybeRelaunchStuckStartup(reason = "starting-watchdog")
        }
    }

    private fun startingElapsedMsNow(): Long {
        val entered = serviceStartingEnteredElapsedMs
        if (entered <= 0L || servicePhase != ServiceLifecyclePhase.Starting) return 0L
        return (SystemClock.elapsedRealtime() - entered).coerceAtLeast(0L)
    }

    /**
     * Late [ACTION_START] while companion [isRunning] is true normally skips the pipeline.
     * Idle-after-failure gets a full pipeline relaunch; Running without an engine gets a
     * light ensure-engine path so trips / TBox / overlays are not mid-session reset.
     * Starting past [BackgroundServiceStartupGate.STUCK_STARTING_TIMEOUT_MS] forces FullPipeline
     * (generation + cancelAndJoin of the hung job — same races as a normal relaunch).
     */
    private fun maybeRelaunchStuckStartup(reason: String) {
        val hasEngine = automationEngine != null
        val startingElapsedMs = startingElapsedMsNow()
        val mode = BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
            phase = servicePhase,
            hasAutomationEngine = hasEngine,
            startingElapsedMs = startingElapsedMs,
        )
        when (mode) {
            StuckStartupRelaunchMode.None -> {
                TboxRepository.addLog(
                    "DEBUG",
                    "Service",
                    "Kickoff skipped ($reason): phase=$servicePhase engine=$hasEngine" +
                        if (servicePhase == ServiceLifecyclePhase.Starting) {
                            " startingElapsedMs=$startingElapsedMs"
                        } else {
                            ""
                        },
                )
            }
            StuckStartupRelaunchMode.FullPipeline -> {
                TboxRepository.addLog(
                    "INFO",
                    "Service",
                    "Relaunch stuck startup full ($reason): phase=$servicePhase engine=$hasEngine" +
                        if (servicePhase == ServiceLifecyclePhase.Starting) {
                            " startingElapsedMs=$startingElapsedMs"
                        } else {
                            ""
                        },
                )
                if (!isRunning) {
                    isRunning = true
                }
                launchServiceStartupPipeline()
            }
            StuckStartupRelaunchMode.EnsureEngineOnly -> {
                TboxRepository.addLog(
                    "INFO",
                    "Service",
                    "Relaunch stuck startup ensure-engine ($reason): " +
                        "phase=$servicePhase engine=$hasEngine",
                )
                if (!isRunning) {
                    isRunning = true
                }
                launchEnsureAutomationEngine()
            }
        }
    }

    /**
     * Running without [automationEngine]: spin up the engine with sticky Ready (no live
     * BACKGROUND_SERVICE_STARTED edge) without resetting trip state, reconnecting TBox, or
     * rebuilding overlays. Real ServiceReady still comes only from the full startup pipeline.
     */
    private fun launchEnsureAutomationEngine() {
        val previousStartup = serviceStartupJob
        val generation = serviceStartupGeneration + 1L
        serviceStartupGeneration = generation
        val nextStartup = scope.launch(
            context = exceptionHandler,
            start = CoroutineStart.LAZY,
        ) {
            previousStartup?.cancelAndJoin()
            if (generation != serviceStartupGeneration || !isRunning) return@launch
            if (automationEngine != null) {
                TboxRepository.addLog(
                    "INFO",
                    "Service",
                    "Ensure-engine skipped: engine already present",
                )
                return@launch
            }
            if (servicePhase != ServiceLifecyclePhase.Running) {
                // Do not nest a full pipeline from this job (generation/cancel races).
                // Idle after failure is recovered by the next ACTION_START via FullPipeline.
                TboxRepository.addLog(
                    "INFO",
                    "Service",
                    "Ensure-engine aborted: phase=$servicePhase " +
                        "(next start may full-relaunch)",
                )
                return@launch
            }
            var candidateEngine: AutomationEngine? = null
            try {
                val systemEventBaseline = AutomationSystemEventBus.currentSequence()
                val newEngine = AutomationEngine(
                    context = this@BackgroundService,
                    settingsManager = settingsManager,
                    appDataManager = appDataManager,
                    parentCoroutineContext = scope.coroutineContext,
                    systemEventBaselineSequence = systemEventBaseline,
                    serviceActions = automationServiceActions(),
                )
                candidateEngine = newEngine
                newEngine.start()
                if (generation != serviceStartupGeneration || !isActive || !isRunning) {
                    newEngine.stop()
                    candidateEngine = null
                    return@launch
                }
                if (servicePhase != ServiceLifecyclePhase.Running) {
                    newEngine.stop()
                    candidateEngine = null
                    TboxRepository.addLog(
                        "INFO",
                        "Service",
                        "Ensure-engine aborted: phase became $servicePhase",
                    )
                    return@launch
                }
                automationEngine = newEngine
                if (widgetButtonBindingCoordinator == null) {
                    widgetButtonBindingCoordinator =
                        WidgetButtonBindingCoordinator(scope).also { it.start() }
                }
                // Sticky Ready only — do not re-fire BACKGROUND_SERVICE_STARTED mid-session.
                newEngine.notifyEngineRestoredAfterEnsure()
                candidateEngine = null
                TboxRepository.addLog(
                    "INFO",
                    "Service",
                    "Ensured automation engine (sticky Ready, no ServiceReady edge)",
                )
            } catch (e: CancellationException) {
                candidateEngine?.stop()
                if (generation == serviceStartupGeneration && automationEngine === candidateEngine) {
                    automationEngine = null
                }
                throw e
            } catch (e: Exception) {
                candidateEngine?.stop()
                if (generation == serviceStartupGeneration && automationEngine === candidateEngine) {
                    automationEngine = null
                }
                Log.e("Background Service", "Ensure automation engine failed", e)
                TboxRepository.addLog(
                    "ERROR",
                    "Service",
                    "Ensure-engine failed: ${e.message}",
                )
            }
        }
        serviceStartupJob = nextStartup
        nextStartup.start()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "TBox Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Background TBox monitoring"
            setShowBadge(false)
        }

        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun ensureForegroundPromoted() {
        if (foregroundPromoted) return
        try {
            startForeground(NOTIFICATION_ID, createNotification("Start service"))
            foregroundPromoted = true
        } catch (e: Exception) {
            Log.e("Background Service", "startForeground failed", e)
            TboxRepository.addLog("ERROR", "Service", "startForeground failed: ${e.message}")
        }
    }

    private fun createNotification(text: String?): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("TBox Monitor")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_notification)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                0,
                getString(R.string.floating_screens_hide_all),
                PendingIntent.getService(
                    this,
                    0,
                    Intent(this, BackgroundService::class.java)
                        .setAction(BackgroundServiceContract.ACTION_HIDE_FLOATING_SCREENS),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
    }

    private fun connectTboxClient() {
        if (::noTboxConnect.isInitialized && noTboxConnect.value) return
        if (tBoxClient != null) return
        val remoteIp = DEFAULT_TBOX_IP
        val remoteAddress = try {
            InetAddress.getByName(remoteIp)
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "TBox Proxy", "Invalid remote IP: $remoteIp")
            Log.e("TBox Proxy", "Invalid remote IP", e)
            return
        }
        val callback = object : TBoxClientCallback {
            override fun onDataReceived(message: TBoxReceivedMessage) {
                val data = message.getRawData()
                lastPacketAtMs = System.currentTimeMillis()
                scope.launch(packetProcessingDispatcher) {
                    try {
                        val packet = DatagramPacket(data, data.size, remoteAddress, serverPort)
                        responseWork(packet)
                        if (!TboxRepository.tboxConnected.value) {
                            onTboxConnected(true)
                        }
                    } catch (e: Exception) {
                        TboxRepository.addLog("ERROR", "TBox Proxy", "Error handling incoming data")
                        Log.e("TBox Proxy", "Error handling incoming data", e)
                    }
                }
            }

            override fun onLogMessage(type: LogType, tag: String, message: String) {
                when (type) {
                    LogType.ERROR -> TboxRepository.addLog("ERROR", "TBox Proxy/$tag", message)
                    LogType.WARN -> TboxRepository.addLog("WARN", "TBox Proxy/$tag", message)
                    else -> Unit
                }
            }

            override fun onStatusChanged(status: TBoxStatus) {
                when (status.type) {
                    TBoxStatusType.NETWORK_BOUND,
                    TBoxStatusType.NETWORK_UNBOUND,
                    TBoxStatusType.TBOX_RESPONDING,
                    TBoxStatusType.SERVICE_STARTED ->
                        TboxRepository.addLog("INFO", "TBox Proxy", "${status.type}: ${status.message}")
                    TBoxStatusType.LEGACY_HOST,
                    TBoxStatusType.TBOX_SILENT,
                    TBoxStatusType.UDP_BIND_FAILED,
                    TBoxStatusType.TCP_SERVER_ERROR ->
                        TboxRepository.addLog("WARN", "TBox Proxy", "${status.type}: ${status.message}")
                    else -> Unit
                }
            }

            override fun onConnectionChanged(connected: Boolean) {
                try {
                    TboxRepository.addLog(
                        "INFO",
                        "TBox Proxy",
                        "Bridge connection state: ${if (connected) "connected" else "disconnected"}"
                    )
                    if (!connected && TboxRepository.tboxConnected.value) {
                        onTboxConnected(false)
                    }
                } catch (e: Exception) {
                    TboxRepository.addLog(
                        "ERROR",
                        "TBox Proxy",
                        "Error handling bridge connection change: ${e.message}",
                    )
                    Log.e("TBox Proxy", "Error handling bridge connection change", e)
                }
            }
        }

        try {
            tBoxClient = TBoxClient(
                context = applicationContext,
                remotePort = serverPort,
                remoteAddress = remoteIp,
                callback = callback
            ).also {
                it.initialize()
            }
            lastPacketAtMs = System.currentTimeMillis()
            TboxRepository.addLog("INFO", "TBox Proxy", "Client initialized for $remoteIp")
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "TBox Proxy", "Failed to initialize client for $remoteIp")
            Log.e("TBox Proxy", "Failed to initialize client", e)
            tBoxClient = null
        }
    }

    private fun disconnectTboxClient() {
        try {
            tBoxClient?.destroy()
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "TBox Proxy", "Failed to destroy client")
            Log.e("TBox Proxy", "Failed to destroy client", e)
        } finally {
            tBoxClient = null
        }
    }


    private fun ensureWifiModemPoller(): WifiModemPoller {
        val existing = wifiModemPoller
        if (existing != null) return existing
        val created = WifiModemPoller(applicationContext, scope)
        wifiModemPoller = created
        return created
    }

    private fun stopWifiModemPoller() {
        wifiModemPoller?.stop()
    }

    private fun ensureHuInternetMonitor(): HuInternetMonitor {
        val existing = huInternetMonitor
        if (existing != null) return existing
        val created = HuInternetMonitor(applicationContext, scope)
        huInternetMonitor = created
        return created
    }

    private fun applyHuInternetMonitor() {
        if (!::huInternetProbeUrl.isInitialized ||
            !::huInternetProbeIntervalSec.isInitialized ||
            !::huInternetProbeEnabled.isInitialized
        ) {
            return
        }
        if (!huInternetProbeEnabled.value) {
            stopHuInternetMonitor()
            return
        }
        ensureHuInternetMonitor().start(
            url = huInternetProbeUrl.value,
            intervalSec = huInternetProbeIntervalSec.value,
        )
    }

    private fun stopHuInternetMonitor() {
        huInternetMonitor?.stop()
    }

    private fun startWifiModemPolling() {
        if (!::modemSource.isInitialized) return
        ensureWifiModemPoller().start(
            host = wifiModemHost.value,
            password = wifiModemPassword.value,
            model = wifiModemModel.value,
            pollIntervalMs = modemPollIntervalMs(),
        )
    }

    /**
     * Shared modem poll period (DataStore key used by both TBox MDC and Wi‑Fi HTTP).
     * Also keeps [netUpdateTime]/[apnUpdateTime] in sync for silence checks.
     */
    private fun modemPollIntervalMs(): Long {
        val sec = if (::wifiModemPollIntervalSec.isInitialized) {
            wifiModemPollIntervalSec.value.coerceIn(2, 60)
        } else {
            5
        }
        val ms = sec * 1000L
        netUpdateTime = ms
        apnUpdateTime = ms
        return ms
    }

    /** Switch net/APN feed between TBox MDC updaters and Wi‑Fi modem HTTP poller. */

    /** True when shared net/APN sinks are owned by the Wi‑Fi HTTP modem poller. */
    private fun isWifiModemNetSource(): Boolean =
        ::modemSource.isInitialized && modemSource.value == ModemSource.WIFI_HTTP

    /**
     * MDC cannot answer net/APN / AT while STOP/SUSPEND is configured or confirmed
     * (audit H4: TBOX modem source + autoStop/Suspend MDC).
     */
    private fun isMdcModemPathUnavailable(): Boolean =
        MdcModemPath.isUnavailable(
            mdcStopped = TboxRepository.tboxMdcStoped.value,
            mdcSuspended = TboxRepository.tboxMdcSuspended.value,
            autoStopMdc = ::autoStopTboxMdc.isInitialized && autoStopTboxMdc.value,
            autoSuspendMdc = ::autoSuspendTboxMdc.isInitialized && autoSuspendTboxMdc.value,
        )

    private fun applyModemDataSource() {
        if (!::modemSource.isInitialized) return
        modemPollIntervalMs()
        when (modemSource.value) {
            ModemSource.WIFI_HTTP -> {
                stopNetUpdater()
                stopAPNUpdater()
                startWifiModemPolling()
            }
            ModemSource.TBOX -> {
                stopWifiModemPoller()
                // Restart so a changed poll interval takes effect immediately.
                stopNetUpdater()
                stopAPNUpdater()
                if (!noTboxConnect.value) {
                    startNetUpdater()
                    startAPNUpdater()
                }
            }
        }
    }

    private fun startNetUpdater() {
        if (mainJob?.isActive == true) return
        netUpdateCount = 0
        netSilenceClearArmed = false
        mainJob = scope.launch {
            try {
                delay(2000)
                Log.d("Net Updater", "Start updating network state")
                while (isActive) {
                    if (isMdcModemPathUnavailable()) {
                        // Hold last sinks; do not poll or silence-clear while MDC is down.
                        delay(modemPollIntervalMs())
                        continue
                    }
                    TboxRepository.addLog("DEBUG", "MDC send", "Update network")
                    sendTboxMessage(
                        MDC_CODE,
                        SELF_CODE,
                        0x07,
                        byteArrayOf(0x01, 0x00), false
                    )
                    netUpdateCount += 1
                    if (
                        !isWifiModemNetSource() &&
                        MdcSilenceClear.shouldClear(
                            missCount = netUpdateCount,
                            armed = netSilenceClearArmed,
                            mdcAvailable = true,
                        )
                    ) {
                        TboxRepository.updateNetState(NetState())
                    }
                    delay(modemPollIntervalMs())
                }
            } catch (e: CancellationException) {
                // Нормальная отмена - не логируем
                throw e
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "Net Updater", "Fatal error in Net Updater job")
                Log.e("Net Updater", "Fatal error in Net updater", e)
            }
        }
    }

    private fun stopNetUpdater() {
        mainJob?.cancel()
        mainJob = null
    }

    private fun startAPNUpdater() {
        if (apnJob?.isActive == true) return
        apn1UpdateCount = 0
        apn2UpdateCount = 0
        apn1SilenceClearArmed = false
        apn2SilenceClearArmed = false
        apnJob = scope.launch {
            try {
                Log.d("APNUpdater", "Start updating APN state")
                while (isActive) {
                    if (TboxRepository.tboxConnected.value) {
                        if (!apnCheck) {
                            delay(1000)
                            continue
                        }
                        if (isMdcModemPathUnavailable()) {
                            delay(modemPollIntervalMs())
                            continue
                        }
                        TboxRepository.addLog("DEBUG", "MDC send", "Update APN1")
                        sendTboxMessage(
                            MDC_CODE,
                            SELF_CODE,
                            0x11,
                            byteArrayOf(0x00, 0x00, 0x00, 0x00), false
                        )
                        apn1UpdateCount += 1
                        if (
                            MdcSilenceClear.shouldClear(
                                missCount = apn1UpdateCount,
                                armed = apn1SilenceClearArmed,
                                mdcAvailable = true,
                            )
                        ) {
                            TboxRepository.updateAPNState(APNState())
                        }
                        delay(500)
                        TboxRepository.addLog("DEBUG", "MDC send", "Update APN2")
                        sendTboxMessage(
                            MDC_CODE,
                            SELF_CODE,
                            0x11,
                            byteArrayOf(0x00, 0x00, 0x01, 0x00), false
                        )
                        apn2UpdateCount += 1
                        if (
                            MdcSilenceClear.shouldClear(
                                missCount = apn2UpdateCount,
                                armed = apn2SilenceClearArmed,
                                mdcAvailable = true,
                            )
                        ) {
                            TboxRepository.updateAPN2State(APNState())
                        }

                        if (TboxRepository.apnState.value.apnStatus == true ||
                            TboxRepository.apn2State.value.apnStatus == true
                        ) {
                            TboxRepository.updateAPNStatus(true)
                        } else {
                            TboxRepository.updateAPNStatus(false)
                        }
                        delay(modemPollIntervalMs())
                    }
                    else {
                        delay(1000)
                        continue
                    }
                }
            } catch (e: CancellationException) {
                // Нормальная отмена - не логируем
                throw e
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "APN Updater", "Fatal error in APN Updater job")
                Log.e("APN Updater", "Fatal error in APN updater", e)
            }
        }
    }

    private fun stopAPNUpdater() {
        apnJob?.cancel()
        apnJob = null
    }

    private fun startCheckConnection() {
        if (checkConnectionJob?.isActive == true) return
        checkConnectionJob = scope.launch {
            try {
                var rebootTimeout = 60000L
                var modemCheckTimeout = 15000L
                delay(10000)
                Log.d("Connection checker", "Start check connection")
                while (isActive) {
                    delay(modemCheckTimeout)
                    val source = if (::modemSource.isInitialized) modemSource.value else ModemSource.TBOX
                    val noTbox = if (::noTboxConnect.isInitialized) noTboxConnect.value else false
                    if (source == ModemSource.TBOX && (noTbox || !TboxRepository.tboxConnected.value)) {
                        modemCheckTimeout = 15000
                        continue
                    }
                    if (checkConnection()) {
                        modemCheckTimeout = 15000
                        rebootTimeout = 600000
                        continue
                    }
                    if (!autoModemRestart.value) {
                        continue
                    }
                    delay(10000)
                    if (source == ModemSource.TBOX &&
                        (noTboxConnect.value || !TboxRepository.tboxConnected.value)
                    ) {
                        continue
                    }
                    if (checkConnection()) {
                        modemCheckTimeout = 15000
                        rebootTimeout = 600000
                        continue
                    }
                    when (source) {
                        ModemSource.TBOX -> {
                            if (isMdcModemPathUnavailable()) {
                                // AT CFUN restart goes through MDC; useless while STOP/SUSPEND.
                                TboxRepository.addLog(
                                    "WARN",
                                    "Net connection checker",
                                    "No network connection, but MDC is STOP/SUSPEND — skip modem restart",
                                )
                                modemCheckTimeout = 60000
                                continue
                            }
                            TboxRepository.addLog(
                                "WARN",
                                "Net connection checker",
                                "No network connection. Restart modem",
                            )
                            modemMode(0, needCheck = false)
                            delay(5000)
                            modemMode(1, timeout = 1000)
                            delay(5000)
                            if (TboxRepository.modemStatus.value != 1) {
                                modemMode(1)
                            }
                            delay(10000)
                            modemCheckTimeout = 300000
                            if (!TboxRepository.tboxConnected.value) {
                                continue
                            }
                            if (!checkConnection()) {
                                if (autoTboxReboot.value) {
                                    TboxRepository.addLog(
                                        "WARN",
                                        "Net connection checker",
                                        "No network connection. Restart TBox",
                                    )
                                    crtRebootTbox()
                                    delay(rebootTimeout)
                                    rebootTimeout = if (rebootTimeout == 60000L) {
                                        600000
                                    } else {
                                        1800000
                                    }
                                }
                            } else {
                                TboxRepository.addLog(
                                    "INFO",
                                    "Net connection checker",
                                    "Network connection restored",
                                )
                            }
                        }
                        ModemSource.WIFI_HTTP -> {
                            TboxRepository.addLog(
                                "WARN",
                                "Net connection checker",
                                "No network connection. Restart Wi‑Fi modem data",
                            )
                            wifiModemPoller?.setMobileDataEnabled(false)
                            delay(5000)
                            wifiModemPoller?.setMobileDataEnabled(true)
                            delay(15000)
                            modemCheckTimeout = 300000
                            if (!checkConnection()) {
                                if (autoTboxReboot.value) {
                                    TboxRepository.addLog(
                                        "WARN",
                                        "Net connection checker",
                                        "No network connection. Reboot Wi‑Fi modem",
                                    )
                                    wifiModemPoller?.rebootModem()
                                    delay(rebootTimeout)
                                    rebootTimeout = if (rebootTimeout == 60000L) {
                                        600000
                                    } else {
                                        1800000
                                    }
                                }
                            } else {
                                TboxRepository.addLog(
                                    "INFO",
                                    "Net connection checker",
                                    "Network connection restored",
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                // Нормальная отмена - не логируем
                throw e
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "Connection checker", "Fatal error in Connection checker job")
                Log.e("Connection checker", "Fatal error in connection checker", e)
            }
        }
    }

    /**
     * Unified channel + optional HU-internet health for auto modem-restart / reboot.
     * Internet probe escalates only on [vad.dashing.tbox.internet.HuInternetStatus.OFFLINE].
     */
    private fun checkConnection(): Boolean {
        val probeEnabled =
            if (::huInternetProbeEnabled.isInitialized) huInternetProbeEnabled.value else false
        return ModemConnectionCheck.isNetworkHealthy(
            netStatus = TboxRepository.netState.value.netStatus,
            apnStatus = TboxRepository.apnStatus.value,
            internetProbeEnabled = probeEnabled,
            huInternetStatus = TboxRepository.huInternetStatus.value,
        )
    }

    private fun stopCheckConnection() {
        checkConnectionJob?.cancel()
        checkConnectionJob = null
    }

    /**
     * While the service runs: if [TboxRepository.tboxConnected] stays false, periodically
     * [disconnectTboxClient] + [connectTboxClient] with gaps 30s / 45s / 60s / 120s… from the
     * offline episode start (cold start counts from service start). No attempts until
     * [TBOX_RECONNECT_WATCHDOG_GRACE_MS] after service start.
     */
    private fun startTboxClientReconnectWatchdog() {
        if (tboxClientReconnectJob?.isActive == true) return
        val serviceStartElapsed = SystemClock.elapsedRealtime()
        tboxClientReconnectJob = scope.launch(exceptionHandler) {
            var hadSuccessfulTboxConnection = false
            var disconnectEpisodeStartElapsed = -1L
            var reconnectsDoneInEpisode = 0
            var nextAttemptElapsedDeadline = -1L
            while (isActive) {
                delay(1000)
                if (!isRunning) break

                val now = SystemClock.elapsedRealtime()

                if (TboxRepository.tboxConnected.value) {
                    hadSuccessfulTboxConnection = true
                    disconnectEpisodeStartElapsed = -1L
                    reconnectsDoneInEpisode = 0
                    nextAttemptElapsedDeadline = -1L
                    continue
                }

                if (disconnectEpisodeStartElapsed < 0L) {
                    disconnectEpisodeStartElapsed =
                        if (hadSuccessfulTboxConnection) now else serviceStartElapsed
                    val firstGapEnd =
                        disconnectEpisodeStartElapsed + TBOX_RECONNECT_INTERVALS_MS[0]
                    val earliestWork = serviceStartElapsed + TBOX_RECONNECT_WATCHDOG_GRACE_MS
                    nextAttemptElapsedDeadline = max(firstGapEnd, earliestWork)
                }

                if (now < nextAttemptElapsedDeadline) continue

                tboxClientReconnectMutex.withLock {
                    if (!isRunning) return@withLock
                    if (TboxRepository.tboxConnected.value) return@withLock
                    val nextGapIdx = minOf(
                        reconnectsDoneInEpisode + 1,
                        TBOX_RECONNECT_INTERVALS_MS.size - 1
                    )
                    val nextPauseMs = TBOX_RECONNECT_INTERVALS_MS[nextGapIdx]
                    TboxRepository.addLog(
                        "WARN",
                        "TBox Proxy",
                        "Tbox offline; reconnecting client (episode attempt ${reconnectsDoneInEpisode + 1}, " +
                            "next pause ${nextPauseMs}ms)"
                    )
                    disconnectTboxClient()
                    connectTboxClient()
                    reconnectsDoneInEpisode += 1
                    nextAttemptElapsedDeadline =
                        SystemClock.elapsedRealtime() + TBOX_RECONNECT_INTERVALS_MS[
                            minOf(
                                reconnectsDoneInEpisode,
                                TBOX_RECONNECT_INTERVALS_MS.size - 1
                            )
                        ]
                }
            }
        }
    }

    private fun stopTboxClientReconnectWatchdog() {
        tboxClientReconnectJob?.cancel()
        tboxClientReconnectJob = null
    }

    private fun stopStateBroadcastListener() {
        generalStateBroadcastJob?.cancel()
        generalStateBroadcastJob = null
    }

    private fun startDataListener() {
        dataListenerJob = scope.launch {
            try {
                syncWheelPressureNullDebounceFromSetting()
                if (wheelPressurePersistAcrossStopsSetting.value) {
                    restoreWheelPressuresFromAppDataIfNeeded()
                }
            } catch (e: Exception) {
                TboxRepository.addLog("WARN", "Data Listener", "Wheel pressure restore: ${e.message}")
                Log.w("Data Listener", "Wheel pressure restore failed", e)
            }
            try {
                restoreLastKnownFuelLevelFromAppData()
            } catch (e: Exception) {
                TboxRepository.addLog("WARN", "Data Listener", "Fuel level restore: ${e.message}")
                Log.w("Data Listener", "Fuel level restore failed", e)
            }
            launch {
                var prevRpmForEngineStop = 0f
                var lastMotorHoursPeriodicPersistAt = SystemClock.elapsedRealtime()
                while (isActive) {
                    try {
                        syncWheelPressureNullDebounceFromSetting()
                        val now = SystemClock.elapsedRealtime()
                        val rpm = TripTelemetryRepository.accountingEngineRpm() ?: 0f
                        val motorHours = motorHoursBuffer.updateValue(rpm)
                        if (motorHours != 0f) {
                            CarDataRepository.addMotorHours(motorHours)
                        }
                        if (now - lastMotorHoursPeriodicPersistAt >= MOTOR_HOURS_PERSIST_INTERVAL_MS &&
                            CarDataRepository.needsPersistence()
                        ) {
                            lastMotorHoursPeriodicPersistAt = now
                            persistMotorHoursToStore()
                        }
                        if (prevRpmForEngineStop > 0f && rpm == 0f) {
                            persistMotorHoursToStore()
                            if (wheelPressurePersistAcrossStopsSetting.value) {
                                persistLastKnownWheelPressuresOnEngineStop()
                            }
                            // Active trip fuel level is saved via maybePersistTrips on the same tick.
                            if (TripRepository.activeTrip.value == null) {
                                persistLastKnownFuelLevel()
                            }
                        }
                        onTripPeriodicSample(now)
                        prevRpmForEngineStop = rpm
                    } catch (e: Exception) {
                        TboxRepository.addLog("ERROR", "Data Listener", "Fatal error in periodic accounting")
                        Log.e("Data Listener", "Fatal error in periodic accounting", e)
                    }
                    delay(ACCOUNTING_SAMPLE_INTERVAL_MS)
                }
            }
        }
    }

    /** True when [rpm] is a running engine and the previous sample was stopped or unknown (treated as 0). */
    private fun isTripEngineStartEdge(prevRpm: Float, rpm: Float): Boolean =
        rpm > 0f && prevRpm <= 0f

    /**
     * If the active trip has no start odometer yet but a fresh accounting odometer is available,
     * persist it once and align [tripStartOdometer]/[tripLastOdometer] for distance math.
     */
    private fun maybeBackfillActiveTripOdometerStart() {
        TripRepository.updateActiveTrip { cur ->
            if (cur.odometerStartKm != null) return@updateActiveTrip cur
            val odo = TripTelemetryRepository.accountingOdometerKm() ?: return@updateActiveTrip cur
            tripStartOdometer = odo
            if (tripLastOdometer == null) tripLastOdometer = odo
            cur.copy(odometerStartKm = odo)
        }
    }

    /** Текущий уровень для учёта поездки: калиброванные или линейные л с CAN. */
    private fun currentFuelAccountingLiters(tankL: Float): Float? {
        val pct = TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat() ?: return null
        return if (trackRefuelsSetting.value) {
            TripTelemetryRepository.accountingFuelLevelCalibratedLiters()
                ?: FuelLevelMath.linearLitersFromFilteredPercent(pct, tankL)
        } else {
            FuelLevelMath.linearLitersFromFilteredPercent(pct, tankL)
        }
    }

    private fun baselineCalibratedStandardLitersFromPercent(percent: Float, tankL: Float): Float {
        if (!trackRefuelsSetting.value) {
            return FuelLevelMath.linearLitersFromFilteredPercent(percent, tankL)
        }
        val est = ensureFuelEstimatorForReads() ?: return FuelLevelMath.linearLitersFromFilteredPercent(percent, tankL)
        val sensorLiters = percent / 100f * tankL
        val temp = (TripTelemetryRepository.accountingOutsideTemperature() ?: 15f).toDouble()
        return est.getCorrectedLiters(sensorLiters.toDouble(), temp).litersStandard.toFloat()
    }

    private fun ensureFuelEstimatorForReads(): FuelSmartEstimator? {
        val key = FuelCalibrationLive.EstimatorSettingsKey(
            tankLiters = fuelTankLitersSetting.value.coerceAtLeast(1),
            zoneCount = fuelCalibrationZoneCountSetting.value,
            calibrationJson = fuelCalibrationJsonSetting.value,
            maturityThresholdLiters = fuelCalibrationMaturityThresholdSetting.value,
        )
        return FuelCalibrationLive.bindEstimatorIfChanged(key) {
            buildFuelEstimator(
                key.tankLiters,
                key.zoneCount,
                key.calibrationJson,
                key.maturityThresholdLiters,
            )
        }
    }

    private fun refreshFuelCalibrationRepositoryOutputs() {
        FuelCalibrationLive.configure(
            trackRefuels = trackRefuelsSetting.value,
            tankLiters = fuelTankLitersSetting.value,
        )
        if (trackRefuelsSetting.value) {
            ensureFuelEstimatorForReads()
        }
        FuelCalibrationLive.reapplyFromRepositoryFilteredPercentOrClear()
    }

    private fun syncActiveTripFuelBaselineAfterTrackRefuelsChange() {
        val active = TripRepository.activeTrip.value ?: return
        val tankL = fuelTankLitersSetting.value.coerceAtLeast(1).toFloat()
        val pct = TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat() ?: return
        val liters = baselineCalibratedStandardLitersFromPercent(pct, tankL)
        tripLastFuelPercent = pct
        tripLastFuelLitersCalibrated = liters
        TripRepository.updateActiveTrip { cur ->
            if (cur.id != active.id) return@updateActiveTrip cur
            cur.copy(
                fuelBaselinePercent = pct,
                fuelBaselineLiters = liters,
            )
        }
    }

    /**
     * Если в записи активной поездки есть [TripRecord.fuelBaselinePercent], но нет
     * [TripRecord.fuelBaselineLiters] — заполняет литры через [FuelSmartEstimator.getCorrectedLiters].
     * Вызывать под [TripRepository.lock].
     */
    private fun maybeBackfillActiveTripFuelBaselineLiters() {
        val active = TripRepository.activeTrip.value ?: return
        if (active.fuelBaselineLiters != null || active.fuelBaselinePercent == null) return
        val pct = active.fuelBaselinePercent!!
        val tankI = fuelTankLitersSetting.value.coerceAtLeast(1)
        val tankL = tankI.toFloat()
        val liters = baselineCalibratedStandardLitersFromPercent(pct, tankL)
        TripRepository.updateActiveTrip { cur ->
            if (cur.id != active.id) return@updateActiveTrip cur
            if (cur.fuelBaselineLiters != null) return@updateActiveTrip cur
            cur.copy(fuelBaselineLiters = liters)
        }
    }

    /** Updates consumption, refuel count, persisted fuel baseline; uses calibrated liters + % for refuel rows. */
    private fun applyActiveTripFuelStep(tankL: Float) {
        val pctNow = TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat() ?: return
        val litersNow = currentFuelAccountingLiters(tankL) ?: return
        // ЗАЩИТА ОТ ФАНТОМНЫХ ЗАПРАВОК:
        // Проверяем, не изменился ли объем бака или сетка калибровки в RAM-буфере.
        tripLastFuelLitersCalibrated?.let { lastLiters ->
            tripLastFuelPercent?.let { lastPercent ->
                val expectedLitersForCurrentTank =
                    baselineCalibratedStandardLitersFromPercent(lastPercent, tankL)
                // Если калиброванные литры в буфере не бьются с пересчётом под текущий бак
                // (дельта > 0.5 л), значит пользователь изменил настройки или сбросил калибровку.
                if (kotlin.math.abs(lastLiters - expectedLitersForCurrentTank) > 0.5f) {
                    // Мягко обновляем буфер под новые настройки и выходим, блокируя ложный триггер заправки
                    tripLastFuelLitersCalibrated = litersNow
                    tripLastFuelPercent = pctNow
                    return
                }
            }
        }
        var refuelTripId: String? = null
        var refueledLiters = 0f
        var percentBefore: Float? = pctNow
        val trackRefuels = trackRefuelsSetting.value
        var mirroredConsumedDelta = 0f
        var mirroredRefuelCountDelta = 0
        var mirroredRefueledLitersDelta = 0f
        var mirroredBaselinePercent: Float? = null
        var mirroredBaselineLiters: Float? = null
        TripRepository.updateActiveTrip { cur ->
            val beforePct = tripLastFuelPercent
            if (beforePct != null) {
                percentBefore = beforePct // Перезаписываем реальным значением ДО заправки, если оно есть
            }
            val step = TripFuelAccounting.applyFuelCalibratedLitersStep(
                currentConsumedLiters = cur.fuelConsumedLiters,
                lastCalibratedLiters = tripLastFuelLitersCalibrated,
                litersNow = litersNow,
                baselinePercentNow = pctNow,
                tankLiters = tankL,
                detectRefuels = trackRefuels,
            )
            tripLastFuelLitersCalibrated = step.baselineCalibratedLiters
            tripLastFuelPercent = step.baselinePercent
            if (trackRefuels && step.refuelDetected && step.refueledLitersThisStep > 0f) {
                refuelTripId = cur.id
                refueledLiters = step.refueledLitersThisStep
            }
            mirroredConsumedDelta = step.consumedLiters - cur.fuelConsumedLiters
            mirroredRefuelCountDelta = if (trackRefuels && step.refuelDetected) 1 else 0
            mirroredRefueledLitersDelta = if (trackRefuels) step.refueledLitersThisStep else 0f
            mirroredBaselinePercent = step.baselinePercent
            mirroredBaselineLiters = step.baselineCalibratedLiters
            cur.copy(
                fuelConsumedLiters = step.consumedLiters,
                refuelCount = cur.refuelCount + mirroredRefuelCountDelta,
                fuelRefueledLiters = cur.fuelRefueledLiters + mirroredRefueledLitersDelta,
                fuelBaselinePercent = step.baselinePercent,
                fuelBaselineLiters = step.baselineCalibratedLiters,
            )
        }
        // Mirror fuel counters into daily; RefuelRepository rows stay tied to current trip id only.
        if (mirroredConsumedDelta != 0f ||
            mirroredRefuelCountDelta != 0 ||
            mirroredRefueledLitersDelta != 0f ||
            mirroredBaselinePercent != null
        ) {
            TripRepository.updatePersistentTrip { cur ->
                cur.copy(
                    fuelConsumedLiters = (cur.fuelConsumedLiters + mirroredConsumedDelta).coerceAtLeast(0f),
                    refuelCount = cur.refuelCount + mirroredRefuelCountDelta,
                    fuelRefueledLiters = cur.fuelRefueledLiters + mirroredRefueledLitersDelta,
                    fuelBaselinePercent = mirroredBaselinePercent ?: cur.fuelBaselinePercent,
                    fuelBaselineLiters = mirroredBaselineLiters ?: cur.fuelBaselineLiters,
                )
            }
        }
        val tripId = refuelTripId ?: return
        val fuelType = FuelTypes.optionFor(fuelPriceFuelIdSetting.value)
        val refuel = RefuelRecord(
            tripId = tripId,
            timeEpochMs = System.currentTimeMillis(),
            odometerKm = TripTelemetryRepository.accountingOdometerKm(),
            fuelPercentBefore = percentBefore,
            fuelPercentAfter = pctNow,
            estimatedLiters = refueledLiters,
            actualLiters = refueledLiters,
            fuelId = fuelType.id,
            fuelName = fuelType.label,
            ambientTempAtRefuel = TripTelemetryRepository.accountingOutsideTemperature()
                ?: REFUEL_AMBIENT_TEMP_DEFAULT_C,
        )
        RefuelRepository.appendRefuel(refuel)
        maybePersistRefuels(force = true)
        scheduleRefuelCostUpdate(tripId, refuel.id, refueledLiters, fuelType.id)
    }

    private fun scheduleRefuelCostUpdate(
        tripId: String,
        refuelId: String,
        refueledLiters: Float,
        fuelId: Int,
    ) {
        scope.launch {
            val coordinates = awaitFuelCoordinates() ?: run {
                TboxRepository.addLog("WARN", "Fuel price", "No coordinates for refuel price within 1 minute")
                showRefuelToast(getString(R.string.toast_refuel_coordinates_not_found))
                return@launch
            }
            val price = awaitFuelPrice(coordinates, fuelId)
            if (price == null) {
                TboxRepository.addLog("WARN", "Fuel price", "No fuel price for refuel within 2 minutes")
                showRefuelToast(getString(R.string.toast_refuel_fuel_price_not_found))
            }
            val refuel = RefuelRepository.refuels.value.firstOrNull { it.id == refuelId } ?: return@launch
            RefuelRepository.replaceRefuel(
                refuel.copy(
                    latitude = coordinates.latitude,
                    longitude = coordinates.longitude,
                    pricePerLiterRub = price?.pricePerLiterRub,
                    priceSourceName = price?.sourceName,
                    costRub = price?.pricePerLiterRub?.let { refuel.actualLiters * it },
                )
            )
            maybePersistRefuels(force = true)
            if (price == null) return@launch

            val cost = FuelCostAccounting.refuelCostRub(refueledLiters, price.pricePerLiterRub)
            val trip = TripRepository.trips.value.firstOrNull { it.id == tripId } ?: return@launch
            TripRepository.replaceTrip(
                trip.copy(fuelRefueledCostRub = trip.fuelRefueledCostRub + cost)
            )
            TboxRepository.addLog(
                "INFO",
                "Fuel price",
                "Refuel cost +${String.format(Locale.US, "%.2f", cost)} RUB (${FuelTypes.optionFor(fuelId).label})"
            )
            maybePersistTrips(force = true)
            showRefuelToast(getString(R.string.toast_refuel_fuel_cost_saved))
        }
    }

    /**
     * Manual refresh (F-01): re-fetch Multigo price for one refuel using stored
     * coordinates (or a live fix if the row has none) and apply trip cost delta.
     */
    private fun refreshRefuelPrice(refuelId: String) {
        if (!refreshRefuelPricesInFlight.compareAndSet(false, true)) {
            showRefuelToast(getString(R.string.toast_refuel_price_refresh_busy))
            return
        }
        scope.launch {
            try {
                val refuel = RefuelRepository.refuels.value.firstOrNull { it.id == refuelId }
                if (refuel == null) {
                    showRefuelToast(getString(R.string.toast_refuel_price_refresh_not_found))
                    return@launch
                }
                val liveCoords = currentFuelCoordinatesOrNull()
                val coordinates = RefuelPriceRefresh.coordinatesOf(refuel) ?: liveCoords
                if (coordinates == null) {
                    TboxRepository.addLog(
                        "WARN",
                        "Fuel price",
                        "Refresh skip $refuelId: no coordinates",
                    )
                    showRefuelToast(getString(R.string.toast_refuel_coordinates_not_found))
                    return@launch
                }
                showRefuelToast(getString(R.string.toast_refuel_searching_fuel_price))
                val price = try {
                    withContext(Dispatchers.IO) {
                        fuelPriceClient.fetchPrice(coordinates, refuel.fuelId)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    TboxRepository.addLog(
                        "WARN",
                        "Fuel price",
                        "Refresh fetch failed $refuelId: ${e.message}",
                    )
                    null
                }
                if (price == null) {
                    showRefuelToast(getString(R.string.toast_refuel_fuel_price_not_found))
                    return@launch
                }
                val previousCost = refuel.costRub
                val newCost = FuelCostAccounting.refuelCostRub(
                    refuel.actualLiters,
                    price.pricePerLiterRub,
                )
                val latest = RefuelRepository.refuels.value.firstOrNull { it.id == refuelId }
                    ?: return@launch
                RefuelRepository.replaceRefuel(
                    latest.copy(
                        latitude = coordinates.latitude,
                        longitude = coordinates.longitude,
                        pricePerLiterRub = price.pricePerLiterRub,
                        priceSourceName = price.sourceName,
                        costRub = newCost,
                    )
                )
                maybePersistRefuels(force = true)
                val tripId = latest.tripId
                if (tripId != null) {
                    val trip = TripRepository.trips.value.firstOrNull { it.id == tripId }
                    if (trip != null) {
                        val delta = FuelCostAccounting.tripFuelCostDeltaRub(previousCost, newCost)
                        if (delta != 0f) {
                            TripRepository.replaceTrip(
                                trip.copy(
                                    fuelRefueledCostRub =
                                        (trip.fuelRefueledCostRub + delta).coerceAtLeast(0f),
                                )
                            )
                            maybePersistTrips(force = true)
                        }
                    }
                }
                TboxRepository.addLog(
                    "INFO",
                    "Fuel price",
                    "Refresh $refuelId: ${price.pricePerLiterRub} RUB/L (${price.sourceName})",
                )
                showRefuelToast(getString(R.string.toast_refuel_fuel_cost_saved))
            } finally {
                refreshRefuelPricesInFlight.set(false)
            }
        }
    }

    private fun showRefuelToast(message: CharSequence) {
        scope.launch(Dispatchers.Main) {
            Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        }
    }

    private suspend fun awaitFuelCoordinates(): FuelCoordinates? =
        withTimeoutOrNull(1 * 60 * 1000L) {
            var showedWaitingToast = false
            while (true) {
                currentFuelCoordinatesOrNull()?.let { return@withTimeoutOrNull it }
                if (!showedWaitingToast) {
                    showedWaitingToast = true
                    showRefuelToast(getString(R.string.toast_refuel_waiting_coordinates))
                }
                delay(5000L)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }

    /** Polls [FuelPriceClient.fetchPrice] every 10 s until a price is found or 2 minutes elapse. */
    private suspend fun awaitFuelPrice(coordinates: FuelCoordinates, fuelId: Int): FuelPriceResult? =
        withTimeoutOrNull(2 * 60 * 1000L) {
            var showedSearchingToast = false
            while (true) {
                val price = try {
                    withContext(Dispatchers.IO) {
                        fuelPriceClient.fetchPrice(coordinates, fuelId)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                if (price != null) return@withTimeoutOrNull price
                if (!showedSearchingToast) {
                    showedSearchingToast = true
                    showRefuelToast(getString(R.string.toast_refuel_searching_fuel_price))
                }
                delay(10_000L)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }

    private fun currentFuelCoordinatesOrNull(): FuelCoordinates? {
        val loc = TboxRepository.locValues.value
        if (!loc.locateStatus) return null
        if (loc.latitude == 0.0 && loc.longitude == 0.0) return null
        return FuelCoordinates(latitude = loc.latitude, longitude = loc.longitude)
    }

    private fun logTripDebug(message: String) {
        TboxRepository.addLog("DEBUG", "Trip", message)
    }

    private fun tripTelemetryDebugSnippet(): String {
        val rpm = TripTelemetryRepository.accountingEngineRpm()
        val speed = TripTelemetryRepository.accountingCarSpeed()
        val odo = TripTelemetryRepository.accountingOdometerKm()
        val fuel = TripTelemetryRepository.accountingFuelLevelPercentageFiltered()
        return "rpm=$rpm speed=$speed odoKm=$odo fuelFilt%=$fuel"
    }

    private fun tripRecordDebugSnippet(t: TripRecord): String {
        return "id=${t.id} distKm=${t.distanceKm} movingMs=${t.movingTimeMs} idleMs=${t.idleTimeMs} " +
            "parkingMs=${t.parkingTimeMs} odoStart=${t.odometerStartKm} fuelUsedL=${t.fuelConsumedLiters} " +
            "maxSpd=${t.maxSpeed}"
    }

    private fun tryOpenPendingSplitTripOnEngineStart(wallNow: Long, splitWindowMs: Long): Boolean {
        val pendingId = tripPendingSplitTripId ?: return false
        val trip = TripRepository.trips.value.firstOrNull { it.id == pendingId && !it.isActive }
            ?: run {
                tripPendingSplitTripId = null
                logTripDebug("pending_drop id=$pendingId reason=missing_or_active ${tripTelemetryDebugSnippet()}")
                return false
            }
        if (TripRules.isExcludedFromCurrentTripResume(trip)) {
            tripPendingSplitTripId = null
            logTripDebug("pending_drop id=$pendingId reason=excluded ${tripTelemetryDebugSnippet()}")
            return false
        }
        val endedAt = trip.endTimeEpochMs
            ?: run {
                tripPendingSplitTripId = null
                logTripDebug("pending_drop id=$pendingId reason=no_end_time ${tripTelemetryDebugSnippet()}")
                return false
            }
        val pauseMs = wallNow - endedAt
        if (pauseMs < 0L || pauseMs > splitWindowMs) {
            tripPendingSplitTripId = null
            FuelLevelStableApply.resetDwell()
            logTripDebug(
                "pending_expired id=$pendingId pauseMs=$pauseMs splitMs=$splitWindowMs " +
                    tripTelemetryDebugSnippet(),
            )
            return false
        }
        TripRepository.replaceTrip(trip.copy(endTimeEpochMs = null))
        // Parking for current only; daily already accumulated parking per-tick while rpm==0.
        TripRepository.updateActiveTrip { cur ->
            cur.copy(parkingTimeMs = cur.parkingTimeMs + pauseMs)
        }
        tripStartOdometer = TripTelemetryRepository.accountingOdometerKm()
        tripLastOdometer = tripStartOdometer
        maybeBackfillActiveTripFuelBaselineLiters()
        val tankLReopen = fuelTankLitersSetting.value.coerceAtLeast(1).toFloat()
        tripLastFuelPercent = TripRepository.activeTrip.value?.fuelBaselinePercent
            ?: TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat()
        tripLastFuelLitersCalibrated = TripRepository.activeTrip.value?.fuelBaselineLiters
            ?: tripLastFuelPercent?.let { baselineCalibratedStandardLitersFromPercent(it, tankLReopen) }
            ?: currentFuelAccountingLiters(tankLReopen)
        tripPendingSplitTripId = null
        FuelLevelStableApply.seedFromCurrentRawIfTripActive()
        val reopened = TripRepository.activeTrip.value
        logTripDebug(
            "resume reason=split_reopen pauseMs=$pauseMs " +
                (reopened?.let { tripRecordDebugSnippet(it) } ?: "id=$pendingId") +
                " ${tripTelemetryDebugSnippet()}",
        )
        return true
    }

    /**
     * One decision per periodic (1 s) tick: maintain active trip, end on engine off, optionally reopen
     * the same trip after a short stop, or start a new trip after a longer gap. Moving vs idle time
     * uses speed (not RPM) for samples while the trip is active and RPM > 0.
     */
    private fun onTripPeriodicSample(nowElapsedMs: Long) {
        if (!TripRepository.isTripsProcessingEnabled()) return
        if (!tripsFromDiskReady.get()) return
        // Pulse odo feed / peek only while master feature is on (no CAN interest when off).
        val pulseFeatureOn = vad.dashing.tbox.vehicle.WheelPulseCalibrationStore.isFeatureEnabled()
        val hybridPulse: Boolean
        val pulseFracM: Float
        if (pulseFeatureOn) {
            val odoForPulse = TripTelemetryRepository.accountingOdometerKm()
            feedWheelPulseOdometer(odoForPulse)
            hybridPulse = vad.dashing.tbox.vehicle.WheelPulseCalibrationStore.isTripsPulseEnabled()
            pulseFracM = vad.dashing.tbox.vehicle.WheelPulseOdometer.peekPulseSinceLastOdoM()
        } else {
            hybridPulse = false
            pulseFracM = 0f
        }
        synchronized(TripRepository.lock) {
            val rpm = TripTelemetryRepository.accountingEngineRpm() ?: 0f
            val prevRpm = tripPrevRpmForStart
            val wallNow = System.currentTimeMillis()
            val splitWindowMs = splitTripTimeMinutesSetting.value * 60_000L
            val tankL = fuelTankLitersSetting.value.coerceAtLeast(1).toFloat()

            if (TripRepository.activeTrip.value != null) {
                maybeBackfillActiveTripOdometerStart()
                // Complete fuel dwell by time (HU-only may not re-emit equal %); before fuel step.
                FuelLevelStableApply.tick(nowElapsedMs)
            }

            if (rpm > 0f) {
                tripRpmWasPositiveSinceService = true
            }

            // Branch: first sample after ACTION_START / reload — align buffers with store or create trip.
            if (tripFirstSampleAfterSessionStart) {
                tripFirstSampleAfterSessionStart = false
                if (TripRepository.activeTrip.value != null) {
                    // Resumed or still-active trip from store: do not advance moving/idle until next sample.
                    val continued = TripRepository.activeTrip.value
                    logTripDebug(
                        "continue reason=session_first_sample " +
                            (continued?.let { tripRecordDebugSnippet(it) } ?: "id=-") +
                            " ${tripTelemetryDebugSnippet()}",
                    )
                    tripLastSampleElapsedMs = nowElapsedMs
                    tripPrevRpmForStart = rpm
                    maybeBackfillActiveTripFuelBaselineLiters()
                    FuelLevelStableApply.seedFromCurrentRawIfTripActive(nowElapsedMs)
                    if (tripLastFuelPercent == null) {
                        val resumed = TripRepository.activeTrip.value
                        tripLastFuelPercent = resumed?.fuelBaselinePercent
                            ?: TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat()
                    }
                    if (tripLastFuelLitersCalibrated == null) {
                        val resumed = TripRepository.activeTrip.value
                        tripLastFuelLitersCalibrated = resumed?.fuelBaselineLiters
                            ?: currentFuelAccountingLiters(tankL)
                            ?: tripLastFuelPercent?.let { baselineCalibratedStandardLitersFromPercent(it, tankL) }
                    }
                    if (rpm == 0f) {
                        applyActiveTripFuelStep(tankL)
                    } else {
                        TripRepository.updateActiveTrip { cur ->
                            cur.copy(engineStartCount = cur.engineStartCount + 1)
                        }
                        TripRepository.updatePersistentTrip { cur ->
                            cur.copy(
                                engineStartCount = cur.engineStartCount + 1,
                                lastSampleWallMs = wallNow,
                            )
                        }
                    }
                    return@synchronized
                }
                // No active trip in store: first try to continue an ended trip that is still within split time.
                if (rpm > 0f) {
                    val reopened = tryOpenPendingSplitTripOnEngineStart(wallNow, splitWindowMs)
                    if (reopened) {
                        tripLastOdometer = TripTelemetryRepository.accountingOdometerKm() ?: tripLastOdometer
                        if (tripStartOdometer == null) tripStartOdometer = tripLastOdometer
                        maybeBackfillActiveTripFuelBaselineLiters()
                        tripLastFuelPercent = TripRepository.activeTrip.value?.fuelBaselinePercent
                            ?: TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat()
                        tripLastFuelLitersCalibrated = TripRepository.activeTrip.value?.fuelBaselineLiters
                            ?: tripLastFuelPercent?.let { baselineCalibratedStandardLitersFromPercent(it, tankL) }
                            ?: currentFuelAccountingLiters(tankL)
                        tripLastSampleElapsedMs = nowElapsedMs
                        maybePersistTrips(force = true)
                        tripPrevRpmForStart = rpm
                        return@synchronized
                    }
                }
                // Still no active trip: start a new trip only if engine already running at first sample.
                if (rpm > 0f && TripRepository.activeTrip.value == null) {
                    val p = TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat()
                    val odoStart = TripTelemetryRepository.accountingOdometerKm()
                    val baselineL = p?.let { baselineCalibratedStandardLitersFromPercent(it, tankL) }
                    TripRepository.startTrip(
                        TripRecord(
                            startTimeEpochMs = TboxRepository.serviceStartTime.value.time,
                            endTimeEpochMs = null,
                            odometerStartKm = odoStart,
                            fuelBaselinePercent = p,
                            fuelBaselineLiters = baselineL,
                            engineStartCount = 1,
                        )
                    )
                    tripStartOdometer = odoStart
                    tripLastOdometer = tripStartOdometer
                    tripLastFuelPercent = p
                    tripLastFuelLitersCalibrated = baselineL ?: currentFuelAccountingLiters(tankL)
                    tripPendingSplitTripId = null
                    tripRpmZeroAtMs = null
                    tripLastSampleElapsedMs = nowElapsedMs
                    FuelLevelStableApply.seedFromCurrentRawIfTripActive(nowElapsedMs)
                    maybePersistTrips(force = true)
                    tripPrevRpmForStart = rpm
                    val started = TripRepository.activeTrip.value
                    logTripDebug(
                        "start reason=session_engine_on " +
                            (started?.let { tripRecordDebugSnippet(it) } ?: "id=-") +
                            " ${tripTelemetryDebugSnippet()}",
                    )
                    return@synchronized
                }
            }

            // Engine back on after off: same trip if pause ≤ split window; add off time to parking (cumulative).
            if (rpm > 0f) {
                tryOpenPendingSplitTripOnEngineStart(wallNow, splitWindowMs)
                tripRpmZeroAtMs = null
            }

            if (TripRepository.activeTrip.value != null && rpm == 0f) {
                applyActiveTripFuelStep(tankL)
            }

            // Active trip and engine running: accumulate distance and moving vs idle from elapsed CAN period.
            var active = TripRepository.activeTrip.value
            if (active != null && rpm > 0f) {
                val dt = if (tripLastSampleElapsedMs == 0L) {
                    0L
                } else {
                    (nowElapsedMs - tripLastSampleElapsedMs).coerceAtLeast(0L)
                }
                val speed = TripTelemetryRepository.accountingCarSpeed() ?: 0f
                val eng = TripTelemetryRepository.accountingEngineTemperature()
                val gb = TripTelemetryRepository.accountingGearboxOilTemperature(CanDataRepository.gearBoxOilTemperature.value)
                val out = TripTelemetryRepository.accountingOutsideTemperature()
                val odo = TripTelemetryRepository.accountingOdometerKm()
                val addEngineStart = if (isTripEngineStartEdge(prevRpm, rpm)) 1 else 0
                val lastOBefore = tripLastOdometer
                val hybrid = hybridPulse
                tripLastOdometer = odo ?: tripLastOdometer
                val movingDelta = if (speed > 0f) dt else 0L
                val idleDelta = if (speed > 0f) 0L else dt
                TripRepository.updateActiveTrip { cur ->
                    val outside = TripRepository.mergeOutsideTemp(
                        cur.minOutsideTemp,
                        cur.maxOutsideTemp,
                        out
                    )
                    cur.copy(
                        distanceKm = vad.dashing.tbox.trip.TripPulseDistance.resolveDistanceKm(
                            currentDistanceKm = cur.distanceKm,
                            odoStartKm = cur.odometerStartKm,
                            odoNowKm = odo,
                            lastOdoKm = lastOBefore,
                            pulseSinceLastOdoM = pulseFracM,
                            hybridEnabled = hybrid,
                        ),
                        movingTimeMs = cur.movingTimeMs + movingDelta,
                        idleTimeMs = cur.idleTimeMs + idleDelta,
                        maxSpeed = max(cur.maxSpeed, speed),
                        maxEngineTemp = TripRepository.updateMaxEngineTemp(cur.maxEngineTemp, eng),
                        maxGearboxOilTemp = TripRepository.updateMaxGearboxTemp(cur.maxGearboxOilTemp, gb),
                        minOutsideTemp = outside.first,
                        maxOutsideTemp = outside.second,
                        engineStartCount = cur.engineStartCount + addEngineStart,
                    )
                }
                // Mirror drive metrics into live daily (parking is per-tick when rpm==0, not here).
                TripRepository.updatePersistentTrip { cur ->
                    val outside = TripRepository.mergeOutsideTemp(
                        cur.minOutsideTemp,
                        cur.maxOutsideTemp,
                        out
                    )
                    cur.copy(
                        distanceKm = vad.dashing.tbox.trip.TripPulseDistance.resolveDistanceKm(
                            currentDistanceKm = cur.distanceKm,
                            odoStartKm = cur.odometerStartKm,
                            odoNowKm = odo,
                            lastOdoKm = lastOBefore,
                            pulseSinceLastOdoM = pulseFracM,
                            hybridEnabled = hybrid,
                        ),
                        movingTimeMs = cur.movingTimeMs + movingDelta,
                        idleTimeMs = cur.idleTimeMs + idleDelta,
                        maxSpeed = max(cur.maxSpeed, speed),
                        maxEngineTemp = TripRepository.updateMaxEngineTemp(cur.maxEngineTemp, eng),
                        maxGearboxOilTemp = TripRepository.updateMaxGearboxTemp(cur.maxGearboxOilTemp, gb),
                        minOutsideTemp = outside.first,
                        maxOutsideTemp = outside.second,
                        engineStartCount = cur.engineStartCount + addEngineStart,
                        lastSampleWallMs = wallNow,
                    )
                }
                applyActiveTripFuelStep(tankL)
            } else if (rpm > 0f && TripRepository.persistentTrip() != null) {
                // Engine on but no current trip yet: still accumulate on daily this tick.
                val dt = if (tripLastSampleElapsedMs == 0L) {
                    0L
                } else {
                    (nowElapsedMs - tripLastSampleElapsedMs).coerceAtLeast(0L)
                }
                val speed = TripTelemetryRepository.accountingCarSpeed() ?: 0f
                val eng = TripTelemetryRepository.accountingEngineTemperature()
                val gb = TripTelemetryRepository.accountingGearboxOilTemperature(CanDataRepository.gearBoxOilTemperature.value)
                val out = TripTelemetryRepository.accountingOutsideTemperature()
                val odo = TripTelemetryRepository.accountingOdometerKm()
                val addEngineStart = if (isTripEngineStartEdge(prevRpm, rpm)) 1 else 0
                val lastOBefore = tripLastOdometer
                val hybrid = hybridPulse
                // Do not advance tripLastOdometer here when current trip may start same tick later —
                // current trip path owns odometer cursor when active exists. When inactive, keep cursor.
                if (TripRepository.activeTrip.value == null) {
                    tripLastOdometer = odo ?: tripLastOdometer
                }
                val movingDelta = if (speed > 0f) dt else 0L
                val idleDelta = if (speed > 0f) 0L else dt
                TripRepository.updatePersistentTrip { cur ->
                    val outside = TripRepository.mergeOutsideTemp(
                        cur.minOutsideTemp,
                        cur.maxOutsideTemp,
                        out
                    )
                    cur.copy(
                        distanceKm = vad.dashing.tbox.trip.TripPulseDistance.resolveDistanceKm(
                            currentDistanceKm = cur.distanceKm,
                            odoStartKm = cur.odometerStartKm,
                            odoNowKm = odo,
                            lastOdoKm = lastOBefore,
                            pulseSinceLastOdoM = pulseFracM,
                            hybridEnabled = hybrid,
                        ),
                        movingTimeMs = cur.movingTimeMs + movingDelta,
                        idleTimeMs = cur.idleTimeMs + idleDelta,
                        maxSpeed = max(cur.maxSpeed, speed),
                        maxEngineTemp = TripRepository.updateMaxEngineTemp(cur.maxEngineTemp, eng),
                        maxGearboxOilTemp = TripRepository.updateMaxGearboxTemp(cur.maxGearboxOilTemp, gb),
                        minOutsideTemp = outside.first,
                        maxOutsideTemp = outside.second,
                        engineStartCount = cur.engineStartCount + addEngineStart,
                        lastSampleWallMs = wallNow,
                    )
                }
            }

            // Engine-off edge: end active trip; same trip may reopen above if RPM returns within split window.
            active = TripRepository.activeTrip.value
            if (active != null && prevRpm > 0f && rpm == 0f) {
                val endedTripId = active.id
                logTripDebug(
                    "end reason=engine_off ${tripRecordDebugSnippet(active)} ${tripTelemetryDebugSnippet()}",
                )
                TripRepository.updateActiveTrip { it.copy(endTimeEpochMs = wallNow) }
                tripRpmZeroAtMs = wallNow
                // Must capture id before updateActiveTrip clears _activeTrip (ended trip is not "active").
                tripPendingSplitTripId = endedTripId
                logTripDebug(
                    "pending_seed id=$endedTripId reason=engine_off splitMs=$splitWindowMs",
                )
                maybePersistTrips(force = true)
            }

            // No active trip but engine running: new trip only after a stable zero-RPM edge (avoids duplicates).
            if (rpm > 0f && TripRepository.activeTrip.value == null) {
                val canStart = prevRpm <= 0f && tripPrevRpmForStart <= 0f && tripRpmWasPositiveSinceService
                if (canStart) {
                    tryOpenPendingSplitTripOnEngineStart(wallNow, splitWindowMs)
                }
                if (TripRepository.activeTrip.value == null && canStart) {
                    val startMs = if (!tripRpmWasPositiveSinceService) {
                        TboxRepository.serviceStartTime.value.time
                    } else {
                        wallNow
                    }
                    val p = TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat()
                    val odoStart = TripTelemetryRepository.accountingOdometerKm()
                    val baselineL = p?.let { baselineCalibratedStandardLitersFromPercent(it, tankL) }
                    TripRepository.startTrip(
                        TripRecord(
                            startTimeEpochMs = startMs,
                            endTimeEpochMs = null,
                            odometerStartKm = odoStart,
                            fuelBaselinePercent = p,
                            fuelBaselineLiters = baselineL,
                        )
                    )
                    tripStartOdometer = odoStart
                    tripLastOdometer = tripStartOdometer
                    tripLastFuelPercent = p
                    tripLastFuelLitersCalibrated = baselineL ?: currentFuelAccountingLiters(tankL)
                    tripPendingSplitTripId = null
                    tripRpmZeroAtMs = null
                    tripLastSampleElapsedMs = nowElapsedMs
                    FuelLevelStableApply.seedFromCurrentRawIfTripActive(nowElapsedMs)
                    maybePersistTrips(force = true)
                    val started = TripRepository.activeTrip.value
                    logTripDebug(
                        "start reason=rpm_edge " +
                            (started?.let { tripRecordDebugSnippet(it) } ?: "id=-") +
                            " ${tripTelemetryDebugSnippet()}",
                    )
                }
            }

            // Daily parking while engine off (continuous, including overnight while service is up).
            if (rpm == 0f) {
                val dtPark = if (tripLastSampleElapsedMs == 0L) {
                    0L
                } else {
                    (nowElapsedMs - tripLastSampleElapsedMs).coerceAtLeast(0L)
                }
                if (dtPark > 0L) {
                    TripRepository.updatePersistentTrip { cur ->
                        cur.copy(
                            parkingTimeMs = cur.parkingTimeMs + dtPark,
                            lastSampleWallMs = wallNow,
                        )
                    }
                } else {
                    TripRepository.updatePersistentTrip { cur ->
                        cur.copy(lastSampleWallMs = wallNow)
                    }
                }
            }

            tripLastSampleElapsedMs = nowElapsedMs
            tripPrevRpmForStart = rpm

            // Throttled JSON persist so DataStore is not written on every RPM tick.
            val rtNow = SystemClock.elapsedRealtime()
            if (rtNow - tripLastPeriodicPersistAt >= TRIPS_PERSIST_INTERVAL_MS) {
                tripLastPeriodicPersistAt = rtNow
                val curActive = TripRepository.activeTrip.value
                val curPersistent = TripRepository.persistentTrip()
                val shouldWrite = TripRepository.needsPersistence() &&
                    (
                        curActive == null ||
                            tripLastPersistedSnapshot == null ||
                            TripRepository.tripChangedEnough(tripLastPersistedSnapshot!!, curActive) ||
                            (curPersistent != null && tripLastPersistedPersistentSnapshot != null &&
                                TripRepository.tripChangedEnough(
                                    tripLastPersistedPersistentSnapshot!!,
                                    curPersistent,
                                )) ||
                            (curPersistent != null && tripLastPersistedPersistentSnapshot == null)
                        )
                if (shouldWrite) {
                    maybePersistTrips(force = false)
                    tripLastPersistedSnapshot = curActive
                    tripLastPersistedPersistentSnapshot = curPersistent
                }
            }
        }
    }

    /**
     * Ensures trips/favorites are in memory for service startup. Re-reads disk only when
     * [forceReload] or when [StartupRepositoryLoader] has no cached snapshot yet.
     */
    private suspend fun applyCriticalSnapshotForServiceStartup(forceReload: Boolean) {
        tripsFromDiskReady.set(false)
        try {
            if (forceReload) {
                StartupRepositoryLoader.reloadAllFromStore(appDataManager)
            } else {
                StartupRepositoryLoader.ensureCriticalLoaded(appDataManager)
            }
            StartupLoadTimings.log("Timings.startup_data")
            tripsFromDiskReady.set(true)
        } catch (e: CancellationException) {
            tripsFromDiskReady.set(false)
            throw e
        } catch (e: Exception) {
            tripsFromDiskReady.set(false)
            throw e
        }
    }

    private suspend fun loadRefuelsDeferred() {
        try {
            StartupRepositoryLoader.ensureRefuelsLoaded(appDataManager)
            StartupLoadTimings.log("Timings.startup_refuels")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Background Service", "Deferred refuels load failed", e)
            TboxRepository.addLog("ERROR", "Background Service", "Deferred refuels: ${e.message}")
        }
    }

    /**
     * Loads trips, favorites and refuels from disk. Clears [tripsFromDiskReady] until
     * repositories have the new snapshot so [responseWork] does not run CAN side effects mid-load.
     */
    private suspend fun reloadTripsFromDataStoreSuspend(forceReload: Boolean = true) {
        tripsFromDiskReady.set(false)
        try {
            if (forceReload) {
                StartupRepositoryLoader.reloadAllFromStore(appDataManager)
            } else {
                applyCriticalSnapshotForServiceStartup(forceReload = false)
            }
            StartupLoadTimings.log("Timings.startup_data")
            tripsFromDiskReady.set(true)
        } catch (e: CancellationException) {
            tripsFromDiskReady.set(false)
            throw e
        } catch (e: Exception) {
            tripsFromDiskReady.set(false)
            throw e
        }
    }

    private fun maybePersistTrips(force: Boolean) {
        if (!force && !TripRepository.needsPersistence()) return
        scope.launch {
            persistTripsNow(onlyIfNeeded = !force)
            persistLastKnownFuelLevel()
        }
    }

    private suspend fun persistTripsNow(onlyIfNeeded: Boolean) {
        TripRefuelPersistence.persistTrips(appDataManager, onlyIfNeeded)
    }

    private fun maybePersistRefuels(force: Boolean) {
        if (!force && !RefuelRepository.needsPersistence()) return
        scope.launch {
            TripRefuelPersistence.persistRefuels(appDataManager, onlyIfNeeded = !force)
        }
    }

    /**
     * Clears sample buffers for a new service session. If a persisted trip ended recently (within
     * split window), seed [tripPendingSplitTripId] so the first RPM>0 sample can decide whether to
     * merge it. The ended trip is not reopened at startup; this keeps persisted state crash-safe.
     */
    private fun resetTripStateForNewServiceSession(splitWindowMs: Long) {
        synchronized(TripRepository.lock) {
            tripPrevRpmForStart = 0f
            tripRpmWasPositiveSinceService = false
            tripPendingSplitTripId = null
            val nowWall = System.currentTimeMillis()
            ensurePersistentDailyTripLocked(nowWall)
            applyPersistentParkingGapLocked(nowWall)
            val candidate = TripRules.findResumeCandidate(TripRepository.trips.value, nowWall, splitWindowMs)
            if (candidate != null && !candidate.isCurrentActive) {
                tripPendingSplitTripId = candidate.id
                logTripDebug(
                    "pending_seed id=${candidate.id} reason=service_start_recent_end " +
                        "splitMs=$splitWindowMs ${tripTelemetryDebugSnippet()}",
                )
            }
            tripRpmZeroAtMs = null
            tripLastSampleElapsedMs = 0L
            tripLastOdometer = null
            tripStartOdometer = null
            tripLastFuelPercent = null
            tripLastFuelLitersCalibrated = null
            tripLastPeriodicPersistAt = SystemClock.elapsedRealtime()
            tripLastPersistedSnapshot = TripRepository.activeTrip.value
            tripLastPersistedPersistentSnapshot = TripRepository.persistentTrip()
            tripFirstSampleAfterSessionStart = true
        }
    }

    private fun ensurePersistentDailyTripLocked(nowWall: Long) {
        val tankL = fuelTankLitersSetting.value.coerceAtLeast(1).toFloat()
        val p = TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat()
        val baselineL = p?.let { baselineCalibratedStandardLitersFromPercent(it, tankL) }
            ?: currentFuelAccountingLiters(tankL)
        TripRepository.ensurePersistentTrip(
            defaultName = getString(R.string.trips_persistent_trip),
            nowMs = nowWall,
            odometerStartKm = TripTelemetryRepository.accountingOdometerKm(),
            fuelBaselinePercent = p,
            fuelBaselineLiters = baselineL,
        )
    }

    /** While HU/service was off, attribute wall-clock gap to daily parking. */
    private fun applyPersistentParkingGapLocked(wallNow: Long) {
        TripRepository.updatePersistentTrip { cur ->
            val last = cur.lastSampleWallMs
            if (last == null || wallNow <= last) {
                cur.copy(lastSampleWallMs = wallNow)
            } else {
                cur.copy(
                    parkingTimeMs = cur.parkingTimeMs + (wallNow - last),
                    lastSampleWallMs = wallNow,
                )
            }
        }
    }

    /** Resume only already-active stored trips. Ended trips remain pending until first RPM>0 sample. */
    private fun applyTripResumeIfLastTripContinues(splitWindowMs: Long) {
        var resumedActiveTrip = false
        synchronized(TripRepository.lock) {
            val resumeResult = TripRepository.tryResumeLastTripAfterServiceStart(splitWindowMs)
            if (!resumeResult.resumed) return
            resumedActiveTrip = true
            tripLastOdometer = TripTelemetryRepository.accountingOdometerKm()
            tripStartOdometer = tripLastOdometer
            maybeBackfillActiveTripFuelBaselineLiters()
            val active = TripRepository.activeTrip.value
            val storedBaseline = active?.fuelBaselinePercent
            val live = TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat()
            tripLastFuelPercent = storedBaseline ?: live
            val tankLResume = fuelTankLitersSetting.value.coerceAtLeast(1).toFloat()
            tripLastFuelLitersCalibrated = active?.fuelBaselineLiters
                ?: currentFuelAccountingLiters(tankLResume)
                ?: storedBaseline?.let { baselineCalibratedStandardLitersFromPercent(it, tankLResume) }
                ?: live?.let { baselineCalibratedStandardLitersFromPercent(it, tankLResume) }
            tripRpmZeroAtMs = null
            tripPendingSplitTripId = null
            logTripDebug(
                "resume reason=service_start_active " +
                    (active?.let { tripRecordDebugSnippet(it) } ?: "id=-") +
                    " ${tripTelemetryDebugSnippet()}",
            )
        }
        if (resumedActiveTrip) {
            maybePersistTrips(force = true)
        }
    }

    private suspend fun finishActiveTripAndStartNew() {
        val wallNow = System.currentTimeMillis()
        synchronized(TripRepository.lock) {
            TripRepository.activeTrip.value?.let { cur ->
                logTripDebug(
                    "end reason=manual ${tripRecordDebugSnippet(cur)} ${tripTelemetryDebugSnippet()}",
                )
                TripRepository.replaceTrip(cur.copy(endTimeEpochMs = wallNow))
            }
            FuelLevelStableApply.resetDwell()
            val p = TripTelemetryRepository.accountingFuelLevelPercentageFiltered()?.toFloat()
            val odoStart = TripTelemetryRepository.accountingOdometerKm()
            val rpmNow = TripTelemetryRepository.accountingEngineRpm() ?: 0f
            val tankLNew = fuelTankLitersSetting.value.coerceAtLeast(1).toFloat()
            val baselineL = p?.let { baselineCalibratedStandardLitersFromPercent(it, tankLNew) }
            TripRepository.startTrip(
                TripRecord(
                    startTimeEpochMs = wallNow,
                    endTimeEpochMs = null,
                    odometerStartKm = odoStart,
                    fuelBaselinePercent = p,
                    fuelBaselineLiters = baselineL,
                    engineStartCount = if (rpmNow > 0f) 1 else 0,
                )
            )
            tripStartOdometer = odoStart
            tripLastOdometer = tripStartOdometer
            tripLastFuelPercent = p
            tripLastFuelLitersCalibrated = baselineL ?: currentFuelAccountingLiters(tankLNew)
            tripRpmZeroAtMs = null
            tripPendingSplitTripId = null
            tripPrevRpmForStart = rpmNow
            tripRpmWasPositiveSinceService = rpmNow > 0f
            FuelLevelStableApply.seedFromCurrentRawIfTripActive()
            val started = TripRepository.activeTrip.value
            logTripDebug(
                "start reason=manual_new " +
                    (started?.let { tripRecordDebugSnippet(it) } ?: "id=-") +
                    " ${tripTelemetryDebugSnippet()}",
            )
        }
        persistTripsNow(onlyIfNeeded = false)
    }

    private suspend fun finalizeTripsOnServiceStop() {
        val wallNow = System.currentTimeMillis()
        synchronized(TripRepository.lock) {
            val active = TripRepository.activeTrip.value
            if (active != null) {
                logTripDebug(
                    "end reason=service_stop ${tripRecordDebugSnippet(active)} ${tripTelemetryDebugSnippet()}",
                )
                TripRepository.replaceTrip(active.copy(endTimeEpochMs = wallNow))
            }
            tripPrevRpmForStart = 0f
            tripRpmWasPositiveSinceService = false
            tripPendingSplitTripId = null
            tripRpmZeroAtMs = null
            tripLastSampleElapsedMs = 0L
            tripLastOdometer = null
            tripStartOdometer = null
            tripLastFuelPercent = null
            tripLastFuelLitersCalibrated = null
            tripLastPersistedSnapshot = null
            tripLastPersistedPersistentSnapshot = null
            tripFirstSampleAfterSessionStart = true
            FuelLevelStableApply.resetDwell()
        }
        persistTripsNow(onlyIfNeeded = true)
    }

    private suspend fun persistMotorHoursToStore() {
        val v = CarDataRepository.motorHours.value
        appDataManager.saveMotorHours(v)
        CarDataRepository.markPersisted(v)
    }

    private fun syncWheelPressureNullDebounceFromSetting() {
        UniversalCanRepository.setWheelPressureNullDebounceMs(
            TirePressureDomain.pressureNullDebounceMs(wheelPressurePersistAcrossStopsSetting.value),
        )
    }

    private suspend fun persistLastKnownWheelPressuresOnEngineStop() {
        appDataManager.saveLastKnownNonZeroWheelPressuresPartial(CanDataRepository.wheelsPressure.value)
        appDataManager.saveLastKnownNonZeroHuWheelPressuresPartial(
            UniversalCanRepository.wheelsPressureState.value,
        )
    }

    private suspend fun persistLastKnownFuelLevel() {
        appDataManager.saveLastKnownFuelLevelPartial(
            percentFiltered = TripTelemetryRepository.fuelLevelPercentageFiltered.value,
            calibratedStandardLiters = TripTelemetryRepository.fuelLevelCalibratedLiters.value,
        )
    }

    /**
     * Восстанавливает последний уровень топлива с диска до прихода CAN (уровень по шине только при работающем двигателе).
     * Вызывать после [refreshFuelCalibrationRepositoryOutputs] в пайплайне старта службы.
     */
    private suspend fun restoreLastKnownFuelLevelFromAppData() {
        val (pct, liters) = withContext(Dispatchers.IO) {
            appDataManager.loadLastKnownFuelLevel()
        }
        when {
            pct != null -> {
                TripTelemetryRepository.updateFuelLevelPercentage(pct)
                TripTelemetryRepository.updateFuelLevelPercentageFiltered(pct)
                FuelCalibrationLive.reapplyFromRepositoryFilteredPercentOrClear()
            }
            liters != null -> {
                TripTelemetryRepository.updateFuelLevelCalibratedLiters(liters)
            }
            else -> Unit
        }
    }

    private suspend fun restoreWheelPressuresFromAppDataIfNeeded() {
        val (savedTbox, savedHu) = withContext(Dispatchers.IO) {
            appDataManager.loadLastKnownWheelPressures() to
                appDataManager.loadLastKnownHuWheelPressures()
        }
        val cur = CanDataRepository.wheelsPressure.value
        val merged = Wheels(
            wheel1 = cur.wheel1 ?: savedTbox.wheel1,
            wheel2 = cur.wheel2 ?: savedTbox.wheel2,
            wheel3 = cur.wheel3 ?: savedTbox.wheel3,
            wheel4 = cur.wheel4 ?: savedTbox.wheel4,
            if (cur.wheel1 == null) SystemClock.elapsedRealtime() else cur.wheel1LastTimeNotNull,
            if (cur.wheel2 == null) SystemClock.elapsedRealtime() else cur.wheel2LastTimeNotNull,
            if (cur.wheel3 == null) SystemClock.elapsedRealtime() else cur.wheel3LastTimeNotNull,
            if (cur.wheel4 == null) SystemClock.elapsedRealtime() else cur.wheel4LastTimeNotNull,
        )
        if (merged != cur) {
            CanDataRepository.updateWheelsPressure(merged)
        }
        UniversalCanRepository.restoreWheelsPressureFromSaved(savedHu)
    }

    private fun stopDataListener() {
        dataListenerJob?.cancel()
        dataListenerJob = null
    }

    /**
     * Одна итерация обучения по сохранённой заправке: проверка фильтра, [FuelSmartEstimator.train], флаг в репозитории.
     */
    private suspend fun runFuelCalibrationTrain(refuelId: String) {
        val tankL = fuelTankLitersSetting.value.coerceAtLeast(1).toFloat()
        val refuel = synchronized(RefuelRepository.lock) {
            RefuelRepository.refuels.value.firstOrNull { it.id == refuelId }
        }
        if (refuel == null) {
            showRefuelToast(getString(R.string.toast_fuel_calibration_refuel_not_found))
            return
        }
        if (refuel.usedForFuelCalibration) {
            showRefuelToast(getString(R.string.toast_fuel_calibration_already_used))
            return
        }
        val beforePct = refuel.fuelPercentBefore
        val afterPct = refuel.fuelPercentAfter
        if (beforePct == null || afterPct == null) {
            showRefuelToast(getString(R.string.toast_fuel_calibration_no_percent))
            return
        }
        val checkLiters = refuel.actualLiters.toDouble()
        if (checkLiters <= 0.0) {
            showRefuelToast(getString(R.string.toast_fuel_calibration_no_liters))
            return
        }
        val ambient = refuel.ambientTempForCalibrationC()
        val sensorBefore = beforePct / 100.0 * tankL.toDouble()
        val sensorAfter = afterPct / 100.0 * tankL.toDouble()
        val entry = FuelEntry(
            odometerKm = refuel.odometerKm?.toDouble() ?: 0.0,
            sensorBefore = sensorBefore,
            sensorAfter = sensorAfter,
            litersByCheck = checkLiters,
            ambientTemp = ambient,
        )
        val filter = FuelFilter()
        if (!filter.isValid(entry)) {
            TboxRepository.addLog(
                "WARN",
                "Fuel calibration",
                ruEn(
                    "Отклонено фильтром: отклонение ${"%.0f".format(filter.calculateDeviation(entry) * 100)}%",
                    "Rejected by filter: deviation ${"%.0f".format(filter.calculateDeviation(entry) * 100)}%",
                ),
            )
            showRefuelToast(getString(R.string.toast_fuel_calibration_filter_reject))
            return
        }
        val reportText = withContext(Dispatchers.Default) {
            val json = fuelCalibrationJsonSetting.value
            val zones = fuelCalibrationZoneCountSetting.value
            val maturity = fuelCalibrationMaturityThresholdSetting.value
            val estimator = buildFuelEstimator(tankL.toInt(), zones, json, maturity)
            estimator.train(entry)
        }
        synchronized(RefuelRepository.lock) {
            val cur = RefuelRepository.refuels.value.firstOrNull { it.id == refuelId } ?: return@synchronized
            RefuelRepository.replaceRefuel(cur.copy(usedForFuelCalibration = true))
        }
        maybePersistRefuels(force = true)
        showRefuelToast(getString(R.string.toast_fuel_calibration_ok))
        TboxRepository.addLog("INFO", "Fuel calibration", reportText)
    }

    /** Создаёт оценщик топлива; сохранение калибровки — в DataStore через [SettingsManager.saveFuelCalibrationJson]. */
    private fun buildFuelEstimator(
        tankLiters: Int,
        zoneCount: Int,
        calibrationJson: String,
        maturityThresholdLiters: Int,
    ): FuelSmartEstimator {
        val cap = tankLiters.coerceAtLeast(1).toDouble()
        val zones = zoneCount.coerceIn(3, 20)
        val maturity = maturityThresholdLiters.coerceIn(
            SettingsManager.FUEL_CALIBRATION_MATURITY_THRESHOLD_MIN,
            SettingsManager.FUEL_CALIBRATION_MATURITY_THRESHOLD_MAX,
        ).toDouble()
        val decoded = FuelCalibrationJson.decode(calibrationJson)
            ?.takeIf { it.realLiters.size == zones }
        val sensorMin = cap * 2.0 / 50.0
        val sensorMax = min(cap * 48.0 / 50.0, cap - 1e-3)
        return FuelSmartEstimator(
            tankCapacity = cap,
            sensorMin = sensorMin,
            sensorMax = sensorMax,
            zoneCount = zones,
            maturityThreshold = maturity,
            initialCalibration = decoded,
            onCalibrationPersist = { data ->
                scope.launch(Dispatchers.IO) {
                    try {
                        settingsManager.saveFuelCalibrationJson(FuelCalibrationJson.encode(data))
                    } catch (e: Exception) {
                        Log.e("Fuel calibration", ruEn("Ошибка сохранения калибровки", "Couldn't save calibration"), e)
                    }
                }
            },
        )
    }

    private fun startFuelCalibratedLitersWatcher() {
        if (fuelCalibratedLitersJob?.isActive == true) return
        fuelCalibratedLitersJob = scope.launch {
            launch {
                combine(
                    fuelTankLitersSetting,
                    fuelCalibrationZoneCountSetting,
                    fuelCalibrationJsonSetting,
                    fuelCalibrationMaturityThresholdSetting,
                    trackRefuelsSetting,
                ) { _: Int, _: Int, _: String, _: Int, _: Boolean ->
                    refreshFuelCalibrationRepositoryOutputs()
                }.collect { }
            }
            launch {
                trackRefuelsSetting.drop(1).collect {
                    syncActiveTripFuelBaselineAfterTrackRefuelsChange()
                }
            }
            launch {
                TripTelemetryRepository.outsideTemperature.collect {
                    if (trackRefuelsSetting.value) {
                        FuelCalibrationLive.reapplyFromRepositoryFilteredPercentOrClear()
                    }
                }
            }
        }
    }

    private fun stopFuelCalibratedLitersWatcher() {
        fuelCalibratedLitersJob?.cancel()
        fuelCalibratedLitersJob = null
        FuelCalibrationLive.reset()
    }

    private fun startEspCompanion() {
        if (espCompanionManager != null) return
        if (espCompanionStartJob?.isActive == true) return
        if (!::locationSource.isInitialized) return
        if (!::espCompanionEnabled.isInitialized || !espCompanionEnabled.value) return
        if (!::espUm980RequestVtg.isInitialized ||
            !::espUm980RequestZda.isInitialized ||
            !::espUm980RequestGst.isInitialized
        ) {
            return
        }
        espCompanionStartJob = scope.launch {
            var loggedStartupWait = false
            while (isActive && servicePhase == ServiceLifecyclePhase.Starting) {
                if (!loggedStartupWait) {
                    loggedStartupWait = true
                    TboxRepository.addLog(
                        "INFO",
                        "Companion",
                        "defer USB open until service startup finishes",
                    )
                }
                delay(200)
            }
            if (!isActive ||
                servicePhase != ServiceLifecyclePhase.Running ||
                !espCompanionEnabled.value
            ) {
                return@launch
            }
            TboxRepository.addLog(
                "INFO",
                "Companion",
                "USB host settle delay ${USB_COMPANION_POST_STARTUP_SETTLE_MS}ms before open",
            )
            delay(USB_COMPANION_POST_STARTUP_SETTLE_MS)
            if (!isActive ||
                servicePhase != ServiceLifecyclePhase.Running ||
                !espCompanionEnabled.value ||
                espCompanionManager != null
            ) {
                return@launch
            }
            espCompanionStartJob = null
            val (ssid, psk) = settingsManager.ensureEspSoftApIdentity()
            espApSsid = ssid
            espApPsk = psk
            val manager = EspCompanionManager(
                context = this@BackgroundService,
                scope = scope,
                locationSource = locationSource,
                mockLocation = mockLocation,
                locationMockManager = locationMockManager,
                requestVtg = espUm980RequestVtg,
                requestZda = espUm980RequestZda,
                requestGst = espUm980RequestGst,
            )
            manager.setCompanionAp(ssid, psk)
            manager.start()
            espCompanionManager = manager
            startBleRelayTargetMigration()
        }
    }

    private fun startBleRelayTargetMigration() {
        if (bleRelayMigrateJob?.isActive == true) return
        bleRelayMigrateJob = scope.launch {
            EspCompanionRepository.bleRelays.collect { relays ->
                if (relays.isEmpty()) return@collect
                val ids = relays.map { it.id }
                val floating = settingsManager.floatingDashboardsFlow.first()
                val migratedFloating = EspBleRelayTargetMigration.floatingDashboards(floating, ids)
                if (migratedFloating !== floating) {
                    settingsManager.saveFloatingDashboards(migratedFloating)
                }
                val main = settingsManager.mainScreenDashboardsFlow.first()
                val migratedMain = EspBleRelayTargetMigration.mainScreenDashboards(main, ids)
                if (migratedMain !== main) {
                    settingsManager.saveMainScreenDashboards(migratedMain)
                }
                val screens = settingsManager.floatingScreensFlow.first()
                if (EspBleRelayTargetMigration.floatingScreens(screens, ids) !== screens) {
                    settingsManager.updateFloatingScreens { EspBleRelayTargetMigration.floatingScreens(it, ids) }
                }
                val store = AutomationStore(this@BackgroundService)
                val document = store.snapshots.first().document
                val migrated = EspBleRelayTargetMigration.document(document, ids)
                if (migrated !== document) {
                    store.save(migrated)
                }
            }
        }
    }

    private fun stopEspCompanion() {
        espCompanionStartJob?.cancel()
        espCompanionStartJob = null
        bleRelayMigrateJob?.cancel()
        bleRelayMigrateJob = null
        espCompanionManager?.stop()
        espCompanionManager = null
    }

    private fun startElm327() {
        if (elm327Manager != null) return
        if (elm327StartJob?.isActive == true) return
        if (!::elm327Enabled.isInitialized || !elm327Enabled.value) return
        if (!::elm327DeviceAddress.isInitialized) return
        val address = elm327DeviceAddress.value.trim()
        if (address.isEmpty()) {
            ObdRepository.setStatus("no_device")
            ObdRepository.setLastError("no_device")
            return
        }
        elm327StartJob = scope.launch {
            var loggedStartupWait = false
            while (isActive && servicePhase == ServiceLifecyclePhase.Starting) {
                if (!loggedStartupWait) {
                    loggedStartupWait = true
                    TboxRepository.addLog(
                        "INFO",
                        "ELM327",
                        "defer connect until service startup finishes",
                    )
                    ObdRepository.setStatus("starting")
                }
                delay(200)
            }
            if (!isActive ||
                servicePhase != ServiceLifecyclePhase.Running ||
                !elm327Enabled.value
            ) {
                return@launch
            }

            TboxRepository.addLog(
                "INFO",
                "ELM327",
                "wait mbCAN/VHAL availability up to ${ELM327_CAN_WAIT_MS}ms",
            )
            withTimeoutOrNull(ELM327_CAN_WAIT_MS) {
                UniversalCanRepository.availability.first { availability ->
                    availability !is vad.dashing.tbox.mbcan.MbCanAvailability.Unknown
                }
            }
            if (!isActive ||
                servicePhase != ServiceLifecyclePhase.Running ||
                !elm327Enabled.value
            ) {
                return@launch
            }

            TboxRepository.addLog(
                "INFO",
                "ELM327",
                "post-startup settle ${ELM327_POST_STARTUP_SETTLE_MS}ms before RFCOMM",
            )
            delay(ELM327_POST_STARTUP_SETTLE_MS)
            if (!isActive ||
                servicePhase != ServiceLifecyclePhase.Running ||
                !elm327Enabled.value ||
                elm327Manager != null
            ) {
                return@launch
            }

            val mac = elm327DeviceAddress.value.trim()
            if (mac.isEmpty()) {
                ObdRepository.setStatus("no_device")
                ObdRepository.setLastError("no_device")
                return@launch
            }

            if (!vad.dashing.tbox.obd.Elm327BluetoothPower.isEnabled()) {
                ObdRepository.setStatus("enabling_bt")
                TboxRepository.addLog(
                    "INFO",
                    "ELM327",
                    "Bluetooth off — requesting enable",
                )
                val btOn = vad.dashing.tbox.obd.Elm327BluetoothPower.ensureEnabled(
                    this@BackgroundService,
                    timeoutMs = ELM327_BT_ENABLE_TIMEOUT_MS,
                )
                if (!btOn) {
                    ObdRepository.setLastError("Bluetooth disabled")
                    ObdRepository.setStatus("disconnected")
                    TboxRepository.addLog(
                        "WARN",
                        "ELM327",
                        "Bluetooth still off after enable request",
                    )
                    // Manager still starts: reconnect loop will retry enable+connect.
                }
            }
            if (!isActive ||
                servicePhase != ServiceLifecyclePhase.Running ||
                !elm327Enabled.value ||
                elm327Manager != null
            ) {
                return@launch
            }

            val manager = Elm327Manager(context = this@BackgroundService, scope = scope)
            elm327Manager = manager
            ObdInterestAggregator.attach(manager)
            manager.onPidDiscoverySuccess = { pids, atMs ->
                settingsManager.saveElm327PidDiscoveryResult(pids, atMs)
            }
            manager.onPairingPinResolved = { pin ->
                settingsManager.saveElm327PairingPinSetting(pin)
            }
            if (::elm327PairingPin.isInitialized) {
                manager.setPairingPin(elm327PairingPin.value)
            }
            TboxRepository.addLog("INFO", "ELM327", "starting manager for $mac")
            manager.start(mac)
        }
    }

    private fun stopElm327() {
        elm327StartJob?.cancel()
        elm327StartJob = null
        ObdInterestAggregator.attach(null)
        elm327Manager?.stop()
        elm327Manager = null
        ObdRepository.resetConnectionState()
        ObdRepository.setStatus("stopped")
    }

    private fun restartElm327IfNeeded() {
        stopElm327()
        if (::elm327Enabled.isInitialized && elm327Enabled.value) {
            startElm327()
        }
    }

    private var wheelPulseFeatureWatchJob: Job? = null
    private var lateralAccelJob: Job? = null

    /**
     * Subscribe to wheel-pulse CAN/VHAL while [WheelPulseCalibration.featureEnabled],
     * or while heading source uses wheels / phone fallback, or during geo-debug recording.
     */
    private fun startWheelPulseFeatureWatcher() {
        wheelPulseFeatureWatchJob?.cancel()
        wheelPulseFeatureWatchJob = scope.launch {
            combine(
                vad.dashing.tbox.vehicle.WheelPulseCalibrationStore.calibration.map { it.featureEnabled },
                mockHeadingSource,
                vad.dashing.tbox.location.GeoDebugLogRecorder.uiState.map { it.recording },
            ) { featureOn, heading, geoRec ->
                featureOn || heading.usesWheels || heading.usesPhone || geoRec
            }
                .distinctUntilChanged()
                .collect { needed ->
                    if (needed) {
                        startWheelPulseCollection()
                    } else {
                        stopWheelPulseCollection()
                    }
                }
        }
    }

    private fun startWheelPulseCollection() {
        wheelPulseJob?.cancel()
        wheelPulseOdometerJob?.cancel()
        lateralAccelJob?.cancel()
        scope.launch {
            runCatching {
                vad.dashing.tbox.mbcan.UniversalCanRepository.setSourceSignals(
                    WHEEL_PULSE_CAN_SOURCE_ID,
                    setOf(
                        vad.dashing.tbox.mbcan.MbCanSignal.WheelPulse,
                        vad.dashing.tbox.mbcan.MbCanSignal.LateralAcceleration,
                    ),
                )
            }
        }
        lateralAccelJob = scope.launch {
            vad.dashing.tbox.mbcan.UniversalCanRepository.lateralAccelerationState.collect { latAcc ->
                vad.dashing.tbox.location.WheelHeadingIntegrator.onLateralAcceleration(latAcc)
            }
        }
        wheelPulseJob = scope.launch {
            vad.dashing.tbox.mbcan.UniversalCanRepository.wheelPulseState.collect { counters ->
                if (counters == null) return@collect
                runCatching {
                    val reverse = vad.dashing.tbox.mbcan.VehicleGearDomain.isReverseEngaged(
                        reverseGearSwitch = vad.dashing.tbox.mbcan.UniversalCanRepository.reverseGearSwitchState.value,
                        huGearBoxMode = vad.dashing.tbox.mbcan.UniversalCanRepository.gearBoxModeState.value,
                        tboxGearBoxMode = CanDataRepository.gearBoxMode.value,
                    )
                    val steer = vad.dashing.tbox.mbcan.UniversalCanRepository.steerAngleState.value
                    val speed = TripTelemetryRepository.accountingCarSpeed()
                    val now = SystemClock.elapsedRealtime()
                    val latAcc = vad.dashing.tbox.mbcan.UniversalCanRepository.lateralAccelerationState.value
                        ?: vad.dashing.tbox.mbcan.LateralAccelerationDomain.gToMps2(
                            CycleDataRepository.freshLateralAcceleration(now),
                        )
                    if (vad.dashing.tbox.vehicle.WheelPulseCalibrationStore.isFeatureEnabled()) {
                        vad.dashing.tbox.vehicle.WheelPulseOdometer.onWheelSample(
                            counters = counters,
                            reverse = reverse,
                            steerDeg = steer,
                            speedKmh = speed,
                            nowElapsedMs = now,
                        )
                        maybePersistWheelPulseCalibration()
                    }
                    val k = vad.dashing.tbox.vehicle.WheelPulseOdometer.peekCalibration().metersPerPulse
                    vad.dashing.tbox.location.WheelHeadingIntegrator.onWheelSample(
                        counters = counters,
                        kMetersPerPulse = k,
                        reverse = reverse,
                        steerDeg = steer,
                        speedKmh = speed,
                        lateralAccelMps2 = latAcc,
                        nowElapsedMs = now,
                    )
                }.onFailure { e ->
                    Log.e("BackgroundService", "Wheel pulse sample failed", e)
                    TboxRepository.addLog("ERROR", "WheelPulse", "Sample failed: ${e.message}")
                }
            }
        }
        // Odometer ticks for hard calib: reuse TotalOdometer interest already held by trip
        // telemetry when possible; this collector is cheap (km changes only).
        wheelPulseOdometerJob = scope.launch {
            vad.dashing.tbox.mbcan.UniversalCanRepository.odometerKmState.collect { odo ->
                if (odo == null) return@collect
                if (!vad.dashing.tbox.vehicle.WheelPulseCalibrationStore.isFeatureEnabled()) {
                    return@collect
                }
                runCatching {
                    vad.dashing.tbox.vehicle.WheelPulseOdometer.onOdometerKm(
                        odo,
                        SystemClock.elapsedRealtime(),
                    )
                    maybePersistWheelPulseCalibration()
                }.onFailure { e ->
                    Log.e("BackgroundService", "Wheel pulse odometer tick failed", e)
                    TboxRepository.addLog("ERROR", "WheelPulse", "Odo tick failed: ${e.message}")
                }
            }
        }
    }

    private fun stopWheelPulseCollection() {
        wheelPulseJob?.cancel()
        wheelPulseJob = null
        wheelPulseOdometerJob?.cancel()
        wheelPulseOdometerJob = null
        lateralAccelJob?.cancel()
        lateralAccelJob = null
        flushWheelPulseCalibrationPersist(force = true)
        scope.launch {
            runCatching {
                vad.dashing.tbox.mbcan.UniversalCanRepository.enqueueClearSource(
                    WHEEL_PULSE_CAN_SOURCE_ID,
                )
            }
        }
    }

    /**
     * Marks calibration dirty when k/confidence differ from last disk snapshot.
     * Disk write is rate-limited to [vad.dashing.tbox.vehicle.WheelPulsePersistPolicy.MIN_INTERVAL_MS];
     * live distance uses in-memory [WheelPulseOdometer] / Store publish on hard calib and usability edge.
     */
    private fun maybePersistWheelPulseCalibration() {
        val snap = vad.dashing.tbox.vehicle.WheelPulseOdometer.peekCalibration()
        val flags = vad.dashing.tbox.vehicle.WheelPulseCalibrationStore.calibration.value
        val next = vad.dashing.tbox.vehicle.WheelPulseCalibration(
            metersPerPulse = snap.metersPerPulse,
            confidence = snap.confidence,
            featureEnabled = flags.featureEnabled,
            tripsEnabled = flags.tripsEnabled,
            mockDrEnabled = flags.mockDrEnabled,
        )
        if (!vad.dashing.tbox.vehicle.WheelPulsePersistPolicy.isDirty(
                lastPersistedWheelPulseCalib,
                pendingWheelPulseCalib,
                next,
            )
        ) {
            return
        }
        pendingWheelPulseCalib = next
        scheduleWheelPulseCalibrationPersist()
    }

    private fun scheduleWheelPulseCalibrationPersist() {
        if (pendingWheelPulseCalib == null) return
        val now = SystemClock.elapsedRealtime()
        val waitMs = vad.dashing.tbox.vehicle.WheelPulsePersistPolicy.delayUntilNextWriteMs(
            now,
            lastWheelPulsePersistElapsedMs,
        )
        if (waitMs == 0L) {
            flushWheelPulseCalibrationPersist(force = false)
            return
        }
        if (wheelPulsePersistJob?.isActive == true) return
        wheelPulsePersistJob = scope.launch(Dispatchers.IO) {
            delay(waitMs)
            flushWheelPulseCalibrationPersist(force = false)
        }
    }

    private fun flushWheelPulseCalibrationPersist(force: Boolean) {
        wheelPulsePersistJob?.cancel()
        wheelPulsePersistJob = null
        val next = pendingWheelPulseCalib ?: return
        if (!force &&
            vad.dashing.tbox.vehicle.WheelPulsePersistPolicy.nearlyEqual(
                lastPersistedWheelPulseCalib,
                next,
            )
        ) {
            pendingWheelPulseCalib = null
            return
        }
        if (!force) {
            val waitMs = vad.dashing.tbox.vehicle.WheelPulsePersistPolicy.delayUntilNextWriteMs(
                SystemClock.elapsedRealtime(),
                lastWheelPulsePersistElapsedMs,
            )
            if (waitMs > 0L) {
                scheduleWheelPulseCalibrationPersist()
                return
            }
        }
        // Force flush (stop/destroy) must outlive scope cancellation briefly.
        val dispatcher =
            if (force) Dispatchers.IO + NonCancellable else Dispatchers.IO
        wheelPulsePersistJob = scope.launch(dispatcher) {
            persistWheelPulseCalibrationNow(next)
        }
    }

    private suspend fun persistWheelPulseCalibrationNow(
        calibration: vad.dashing.tbox.vehicle.WheelPulseCalibration,
    ) {
        lastWheelPulsePersistElapsedMs = SystemClock.elapsedRealtime()
        lastPersistedWheelPulseCalib = calibration
        if (vad.dashing.tbox.vehicle.WheelPulsePersistPolicy.nearlyEqual(
                pendingWheelPulseCalib,
                calibration,
            )
        ) {
            pendingWheelPulseCalib = null
        }
        vad.dashing.tbox.vehicle.WheelPulseCalibrationStore.update(calibration)
        runCatching { settingsManager.saveWheelPulseCalibration(calibration) }
            .onFailure { e ->
                Log.e("BackgroundService", "Wheel pulse calibration persist failed", e)
            }
    }

    private fun feedWheelPulseOdometer(odo: UInt?) {
        if (odo == null) return
        runCatching {
            vad.dashing.tbox.vehicle.WheelPulseOdometer.onOdometerKm(
                odo,
                SystemClock.elapsedRealtime(),
            )
        }.onFailure { e ->
            Log.e("BackgroundService", "feedWheelPulseOdometer failed", e)
        }
    }

    private fun startMockLocationJob() {
        if (mockLocationJob != null) return
        if (!::mockPowerState.isInitialized ||
            !::locationSource.isInitialized ||
            !::mockLocationPeriodMs.isInitialized ||
            !::mockRetentionAccuracyCeilingM.isInitialized ||
            !::mockCanSpeedMode.isInitialized ||
            !::mockHeadingSource.isInitialized ||
            !::mockJunkFixFilter.isInitialized ||
            !::constantAutoCalibEnabled.isInitialized ||
            !::onlineYawCalibEnabled.isInitialized ||
            !::mockConsiderReverse.isInitialized ||
            !::mockRoadMatchEnabled.isInitialized ||
            !::mockRoadMatchMode.isInitialized ||
            !::mockRoadMatchTuning.isInitialized ||
            !::roadMatchDemand.isInitialized
        ) {
            return
        }
        mockLocationJob = MockLocationJob(
            scope = scope,
            locationMockManager = locationMockManager,
            mockPower = mockPowerState,
            locationSource = locationSource,
            periodMs = mockLocationPeriodMs,
            retentionAccuracyCeilingM = mockRetentionAccuracyCeilingM,
            canSpeedMode = mockCanSpeedMode,
            headingSource = mockHeadingSource,
            junkFixFilterEnabled = mockJunkFixFilter,
            constantAutoCalibEnabled = constantAutoCalibEnabled,
            onlineYawCalibEnabled = onlineYawCalibEnabled,
            considerReverseEnabled = mockConsiderReverse,
            roadMatchDemand = roadMatchDemand,
            roadMatchTuning = mockRoadMatchTuning,
            roadMatch = ensureRoadMatchController(),
            roadMapsDir = { java.io.File(filesDir, "road_maps") },
            loadPersistedLastGood = { settingsManager.loadMockLastGoodFix() },
            savePersistedLastGood = { fix -> settingsManager.saveMockLastGoodFix(fix) },
            onConstantMismatchNeedsCalib = {
                val state = vad.dashing.tbox.location.GeoCalibrationState
                if (state.needsCalibration.value) return@MockLocationJob
                val serial = state.currentSuccessSerial()
                state.requestCalibration()
                scope.launch {
                    runCatching {
                        settingsManager.saveGeoCalibNeeds(
                            needs = true,
                            onlyIfSuccessSerial = serial,
                        )
                    }
                }
            },
            onOnlineGyroBiasPersist = { off ->
                scope.launch {
                    runCatching {
                        // Persist across reboot; note activity timestamp for Geoposition menu.
                        settingsManager.saveGyroBiasOffsets(off, noteGeoCalibration = true)
                    }
                }
            },
            onOnlineDriveCalibPersist = { off ->
                scope.launch {
                    runCatching {
                        // Online scale tweak — do not clear CONSTANT need-calib via markSuccess.
                        settingsManager.saveDriveCalibrationOffsets(
                            off,
                            noteGeoCalibration = false,
                        )
                        settingsManager.noteGeoCalibrationActivity(
                            off.calibratedAtEpochMs.takeIf { it > 0L }
                                ?: System.currentTimeMillis(),
                        )
                    }
                }
            },
            onWheelHeadingCalibPersist = { calib ->
                scope.launch {
                    runCatching {
                        settingsManager.saveWheelHeadingCalibration(calib)
                    }
                }
            },
            onPhoneGyroCalibPersist = { calib ->
                scope.launch {
                    runCatching {
                        settingsManager.savePhoneGyroCalibration(calib)
                    }
                }
            },
            onPhoneCompassCalibPersist = { calib ->
                scope.launch {
                    runCatching {
                        settingsManager.savePhoneCompassCalibration(calib)
                    }
                }
            },
        ).also { it.start() }
    }

    private fun stopMockLocationJob() {
        mockLocationJob?.stop()
        mockLocationJob = null
        roadMatchController?.reset()
    }

    private fun ensureRoadMatchController(): RoadMatchController {
        return roadMatchController ?: RoadMatchController {
            java.io.File(filesDir, "road_maps")
        }.also { roadMatchController = it }
    }

    /**
     * Informational match while mock is not pushing (Direct GNSS / mock off).
     * Overlay stays mock-shadow-only; pose is never applied here.
     */
    private fun tickSharedRoadMatchFromDisplay(display: GeoDisplayState, carSpeed: Float?) {
        if (!::roadMatchDemand.isInitialized || !::mockRoadMatchTuning.isInitialized) return
        val demand = roadMatchDemand.value
        if (!demand.matchNeeded) {
            roadMatchController?.reset()
            RoadMatchOverlayRepository.clear()
            return
        }
        val speed = when {
            display.speedKmh.isFinite() && display.speedKmh > 0f -> display.speedKmh
            carSpeed != null && carSpeed.isFinite() && carSpeed > 0f -> carSpeed
            else -> 0f
        }
        val gnssCourse = display.bearingDeg ?: 0f
        val matchPose = MockLocationJob.buildConstantMatchPose(
            lat = display.latitude,
            lon = display.longitude,
            travelBearingDeg = display.bearingDeg ?: if (speed < MockLocationJob.COURSE_HOLD_MIN_KMH) 0f else null,
            gnssPresent = display.locateStatus,
            gnssCourseDeg = gnssCourse,
            speedKmh = speed,
        ) ?: RoadMatchController.poseFromDisplay(display)
        val controller = ensureRoadMatchController()
        controller.tick(
            demand = demand,
            pose = matchPose,
            speedKmh = speed,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            tuning = mockRoadMatchTuning.value,
        )
        if (!display.latitude.isFinite() || !display.longitude.isFinite() ||
            display.latitude !in -90.0..90.0 || display.longitude !in -180.0..180.0 ||
            (display.latitude == 0.0 && display.longitude == 0.0)
        ) {
            RoadMatchOverlayRepository.clear()
            return
        }
        RoadMatchOverlayPublisher.publish(
            controller = controller,
            matchEnabled = true,
            shadowLat = display.latitude,
            shadowLon = display.longitude,
            shadowBearingDeg = display.bearingDeg,
            gnssLat = display.latitude,
            gnssLon = display.longitude,
            gnssBearingDeg = display.bearingDeg,
            gnssVisible = display.locateStatus,
        )
    }

    /**
     * Turns [OverlayAccessibilityService] on while a Back/Home tile exists in any dashboard
     * config, or while panels-above-bars is on. Never disables the service: the settings
     * switch is the only off path, so removing nav tiles cannot clear a service left on
     * for panels. A later switch-off while tiles remain is turned back on here.
     */
    private fun startAndroidNavAccessibility() {
        if (androidNavAccessibilityJob != null) return
        if (!::dashboardWidgets.isInitialized ||
            !::floatingDashboards.isInitialized ||
            !::mainScreenDashboards.isInitialized
        ) {
            return
        }
        androidNavAccessibilityJob = scope.launch {
            combine(
                combine(dashboardWidgets, floatingDashboards, mainScreenDashboards) { dash, floating, main ->
                    AndroidNavWidgetPresence.isPresent(dash, floating, main)
                },
                settingsManager.floatingPanelsAboveSystemBarsFlow,
            ) { present, aboveBars -> present to aboveBars }
                .distinctUntilChanged()
                .collect { (present, aboveBars) ->
                    if (!overlayAccessibilityEnsureEnabled(present, aboveBars)) return@collect
                    withContext(Dispatchers.IO) {
                        OverlayAccessibilityEnabler.apply(this@BackgroundService, true)
                    }
                }
        }
    }

    /**
     * Keeps [SpeedCamRepository] in sync with [GeoDisplayRepository] while any unified
     * maps/cameras/radars tile (`osmSpeedLimitWidget`) is present, or a road-match map tile
     * requests camera markers (`speedCamShowOnMap`).
     */
    private fun startSpeedCamTicker() {
        if (speedCamTickerJob != null) return
        if (!::dashboardWidgets.isInitialized ||
            !::floatingDashboards.isInitialized ||
            !::mainScreenDashboards.isInitialized
        ) {
            return
        }
        speedCamTickerJob = scope.launch {
            val manager = SpeedCamPackManagerHolder.get(this@BackgroundService, settingsManager)
            runCatching { manager.ensureLoaded() }
            combine(
                GeoDisplayRepository.state,
                manager.snapshot,
                combine(dashboardWidgets, floatingDashboards, mainScreenDashboards) { dash, floating, main ->
                    Triple(dash, floating, main)
                },
                RoadMatchAnchorRepository.state,
            ) { display, snap, widgets, anchor ->
                SpeedCamTickInput(display, snap, widgets, anchor)
            }
                .collect { input ->
                    val display = input.display
                    val snap = input.snap
                    val (dash, floating, main) = input.widgets
                    val anchor = input.anchor
                    val agg = SpeedCamWidgetPresence.aggregate(dash, floating, main)
                    if (agg == null) {
                        if (SpeedCamRepository.state.value != SpeedCamUiState.EMPTY) {
                            SpeedCamRepository.clear()
                        }
                        return@collect
                    }
                    ensureRoadMatchController().maxLookaheadDistanceM = agg.radiusM.toDouble()
                    val carSpeed = TripTelemetryRepository.accountingCarSpeed()
                    val speed = when {
                        display.speedKmh.isFinite() && display.speedKmh > 0f -> display.speedKmh
                        carSpeed != null && carSpeed.isFinite() && carSpeed > 0f -> carSpeed
                        else -> 0f
                    }
                    val roadHint = if (anchor.edgeId != null &&
                        anchor.alongTrackM != null &&
                        anchor.travelAgainstCoords != null
                    ) {
                        SpeedCamLookahead.RoadMatchHint(
                            graphs = RoadGraphStore.cachedGraphs(),
                            regionId = anchor.regionId,
                            edgeId = anchor.edgeId,
                            alongTrackM = anchor.alongTrackM,
                            travelAgainstCoords = anchor.travelAgainstCoords,
                        )
                    } else {
                        null
                    }
                    SpeedCamRepository.updateFromPose(
                        index = manager.currentIndex(),
                        installedMeta = snap,
                        lat = display.latitude,
                        lon = display.longitude,
                        bearingDeg = display.bearingDeg,
                        vehicleSpeedKmh = speed,
                        radiusM = agg.radiusM,
                        overageKmh = agg.overageKmh,
                        showMapMarkers = agg.showOnMap,
                        roadHint = roadHint,
                        radarHoldDistanceM = agg.radarHoldDistanceM,
                    )
                }
        }
    }

    private data class SpeedCamTickInput(
        val display: GeoDisplayState,
        val snap: SpeedCamPackManager.Snapshot,
        val widgets: Triple<
            List<FloatingDashboardWidgetConfig>,
            List<FloatingDashboardConfig>,
            List<MainScreenPanelConfig>,
            >,
        val anchor: RoadMatchAnchorState,
    )

    private fun startConstantDrAutoCalibJob() {
        if (constantDrAutoCalibJob != null) return
        if (!::mockPowerState.isInitialized ||
            !::locationSource.isInitialized ||
            !::mockCanSpeedMode.isInitialized ||
            !::constantAutoCalibEnabled.isInitialized ||
            !::idleYawBiasCalibEnabled.isInitialized ||
            !::mockHeadingSource.isInitialized
        ) {
            return
        }
        constantDrAutoCalibJob = vad.dashing.tbox.location.ConstantDrAutoCalibJob(
            scope = scope,
            mockPower = mockPowerState,
            locationSource = locationSource,
            canSpeedMode = mockCanSpeedMode,
            constantAutoCalibEnabled = constantAutoCalibEnabled,
            idleYawBiasCalibEnabled = idleYawBiasCalibEnabled,
            headingSource = mockHeadingSource,
            junkFilterOn = { mockJunkFixFilter.value },
            saveDrive = { off ->
                settingsManager.saveDriveCalibrationOffsets(off, noteGeoCalibration = true)
            },
            saveGyroBias = { off ->
                settingsManager.saveGyroBiasOffsets(off, noteGeoCalibration = false)
            },
            saveSteer = { off ->
                settingsManager.saveSteerCalibrationOffsets(off, noteGeoCalibration = true)
            },
            markDriveCalibrated = { at ->
                settingsManager.markGeoCalibrationSuccess(at)
            },
            noteYawActivity = { at ->
                settingsManager.noteGeoCalibrationActivity(at)
            },
        ).also { it.start() }
    }

    private fun stopConstantDrAutoCalibJob() {
        constantDrAutoCalibJob?.stop()
        constantDrAutoCalibJob = null
    }

    private fun startAndroidLocationSource() {
        if (androidLocationSource != null) return
        if (!::locationSource.isInitialized) return
        androidLocationSource = AndroidLocationSource(this) { loc ->
            if (locationSource.value != LocationSource.ANDROID) return@AndroidLocationSource
            publishAndroidActiveLocation(loc)
        }.also { it.start() }
        TboxRepository.addLog("INFO", "Location", "Android location source started")
    }

    private fun stopAndroidLocationSource() {
        androidLocationSource?.stop()
        androidLocationSource = null
    }

    private fun startUsbNmeaLocationSource() {
        if (!::locationSource.isInitialized) return
        if (!::usbGnssDeviceId.isInitialized || !::usbGnssBaud.isInitialized) return
        if (!::usbGnssRequestVtg.isInitialized || !::usbGnssRequestZda.isInitialized) return
        if (!::usbGnssRequestGst.isInitialized) return
        val deviceId = usbGnssDeviceId.value
        val baud = usbGnssBaud.value
        if (deviceId.isBlank()) {
            stopUsbNmeaLocationSource()
            // Device "none" does not always emit connected false→true; drop frozen LocValues
            // so the road-match yellow GNSS marker cannot sit under the green shadow.
            TboxRepository.clearActiveLocation()
            TboxRepository.updateIsLocValuesTrue(false)
            return
        }
        // Always run assist-loop until connected (covers device-already-present + deny/open fail).
        startUsbGnssAssistLoop(deviceId, baud)
    }

    private fun openUsbNmeaSession(
        deviceId: String,
        baud: Int,
        enableOptionalNmea: Boolean = true,
    ) {
        val requestVtg = if (enableOptionalNmea) usbGnssRequestVtg.value else false
        val requestZda = if (enableOptionalNmea) usbGnssRequestZda.value else false
        val requestGst = if (enableOptionalNmea) usbGnssRequestGst.value else false
        val existing = usbNmeaLocationSource
        if (existing != null) {
            existing.start(deviceId, baud, requestVtg, requestZda, requestGst)
            return
        }
        usbNmeaLocationSource = UsbNmeaLocationSource(
            context = this,
            isActive = { locationSource.value == LocationSource.USB },
            onLocation = { loc ->
                if (locationSource.value != LocationSource.USB) return@UsbNmeaLocationSource
                publishAndroidActiveLocation(loc)
            },
            onStableIdResolved = { resolvedId ->
                if (resolvedId.isBlank()) return@UsbNmeaLocationSource
                val previous = usbGnssDeviceId.value
                scope.launch {
                    if (previous.isNotBlank() && previous != resolvedId) {
                        settingsManager.migrateUsbGnssModuleIdentityStableId(previous, resolvedId)
                    }
                    if (usbGnssDeviceId.value != resolvedId) {
                        settingsManager.saveUsbGnssDeviceIdSetting(resolvedId)
                    }
                }
            },
        ).also { it.start(deviceId, baud, requestVtg, requestZda, requestGst) }
    }

    private fun startUsbGnssAssistLoop(deviceId: String, baud: Int) {
        // Reopen during auto-baud briefly drops connected=false; a restart here would cancel
        // the probe job and leave AutoBaudPhase.RUNNING stuck ("пробуем 0").
        if (UsbGnssRepository.isAutoBaudRunning()) {
            TboxRepository.addLog(
                "INFO",
                "USB GNSS",
                "assist restart skipped (auto-baud running)",
            )
            return
        }
        stopUsbGnssPresenceWatch()
        usbGnssPresenceJob = scope.launch {
            var loggedWaiting = false
            var lastSilenceReopenElapsedMs = 0L
            var autoModuleProbeDone = false
            var loggedStartupWait = false
            // Claim UART only after service startup finishes, then a short settle delay.
            // Opening CH340/CP210x/… too early on HU boot (esp. with GNSS already plugged)
            // wedges/crashes USB host on some units. No TBox dependency — some cars have none.
            while (isActive && servicePhase == ServiceLifecyclePhase.Starting) {
                if (!loggedStartupWait) {
                    loggedStartupWait = true
                    TboxRepository.addLog(
                        "INFO",
                        "USB GNSS",
                        "defer open until service startup finishes (USB host settle)",
                    )
                }
                delay(200)
            }
            if (!isActive || locationSource.value != LocationSource.USB) return@launch
            TboxRepository.addLog(
                "INFO",
                "USB GNSS",
                "USB host settle delay ${USB_GNSS_POST_STARTUP_SETTLE_MS}ms before open",
            )
            delay(USB_GNSS_POST_STARTUP_SETTLE_MS)
            if (!isActive || locationSource.value != LocationSource.USB) return@launch
            while (isActive && locationSource.value == LocationSource.USB) {
                // Serial may appear in stable id after permission — same vid:pid is OK.
                if (!UsbGnssDeviceIds.isCompatibleStableId(usbGnssDeviceId.value, deviceId)) break
                if (UsbGnssRepository.consumeReconnectRequest()) {
                    usbNmeaLocationSource?.forceReopen("user reconnect")
                }
                if (UsbGnssRepository.consumeAutoBaudRequest()) {
                    runUsbGnssAutoBaudProbe(deviceId)
                    // Baud save restarts this assist loop via settings collect; exit stale closure.
                    if (usbGnssBaud.value != baud) break
                    autoModuleProbeDone = false
                    continue
                }
                if (UsbGnssRepository.connected.value) {
                    // Prefer the live setting (may have gained :serial after open).
                    val probeId = usbGnssDeviceId.value.ifBlank { deviceId }
                    if (UsbGnssRepository.consumeModuleProbeRequest()) {
                        runUsbGnssModuleProbe(probeId)
                        autoModuleProbeDone = true
                    } else if (!autoModuleProbeDone &&
                        !UsbGnssRepository.isAutoBaudRunning() &&
                        !UsbGnssRepository.isModuleProbeRunning()
                    ) {
                        val map = settingsManager.usbGnssModuleByDeviceFlow.first()
                        if (GnssModuleProbe.shouldAutoProbe(probeId, map)) {
                            runUsbGnssModuleProbe(probeId)
                        }
                        autoModuleProbeDone = true
                    }
                    if (UsbGnssRepository.needsNmeaSilenceReopen()) {
                        val nowElapsed = SystemClock.elapsedRealtime()
                        // Avoid reopen storm if open keeps succeeding without RX.
                        if (nowElapsed - lastSilenceReopenElapsedMs >=
                            UsbGnssRepository.NMEA_SILENCE_REOPEN_MS
                        ) {
                            lastSilenceReopenElapsedMs = nowElapsed
                            usbNmeaLocationSource?.forceReopen()
                            autoModuleProbeDone = false
                        }
                    }
                    delay(2_000)
                    continue
                }
                val usbManager = getSystemService(USB_SERVICE) as UsbManager
                when (val found = UsbGnssDeviceScanner.findByStableIdResult(usbManager, deviceId)) {
                    is UsbGnssDeviceScanner.FindResult.NotFound -> {
                        stopUsbNmeaSessionOnly()
                        if (!loggedWaiting) {
                            loggedWaiting = true
                            TboxRepository.addLog(
                                "INFO",
                                "USB GNSS",
                                "waiting for device id=$deviceId (USB session not opened yet)",
                            )
                        }
                    }
                    is UsbGnssDeviceScanner.FindResult.Ambiguous -> {
                        stopUsbNmeaSessionOnly()
                        UsbGnssRepository.setLastError(
                            "Multiple USB devices match $deviceId (${found.count})",
                        )
                        TboxRepository.addLog(
                            "WARN",
                            "USB GNSS",
                            "ambiguous device match id=$deviceId count=${found.count}",
                        )
                    }
                    is UsbGnssDeviceScanner.FindResult.Unique -> {
                        loggedWaiting = false
                        try {
                            openUsbNmeaSession(deviceId, baud)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("BackgroundService", "USB GNSS open failed", e)
                            UsbGnssRepository.setLastError("USB open failed: ${e.message}")
                            TboxRepository.addLog(
                                "WARN",
                                "USB GNSS",
                                "open failed: ${e.message}",
                            )
                        }
                        delay(2_000)
                        continue
                    }
                }
                delay(3_000)
            }
        }
    }

    private suspend fun runUsbGnssModuleProbe(deviceId: String) {
        if (deviceId.isBlank()) return
        if (!UsbGnssRepository.connected.value) {
            UsbGnssRepository.finishModuleProbeFailed()
            return
        }
        // Persist under the live device id when assist started with vid:pid and
        // serial was resolved mid-flight (compatible ids, but map keys must match reboot lookup).
        val saveId = usbGnssDeviceId.value.ifBlank { deviceId }.ifBlank { return }
        UsbGnssRepository.beginModuleProbe()
        TboxRepository.addLog("INFO", "USB GNSS", "module probe start id=$saveId")
        val identity = withContext(Dispatchers.IO) {
            usbNmeaLocationSource?.probeModuleIdentity()
        }
        if (identity == null) {
            UsbGnssRepository.finishModuleProbeFailed()
            TboxRepository.addLog("WARN", "USB GNSS", "module probe: no session")
            return
        }
        settingsManager.saveUsbGnssModuleIdentity(saveId, identity)
        if (identity.isKnown) {
            UsbGnssRepository.finishModuleProbeSuccess()
            TboxRepository.addLog(
                "INFO",
                "USB GNSS",
                "module probe ok: ${identity.family} ${identity.displayLabel()}",
            )
        } else {
            UsbGnssRepository.finishModuleProbeFailed()
            TboxRepository.addLog("INFO", "USB GNSS", "module probe: unknown")
        }
        UsbGnssRepository.clearModuleProbePhaseIfTerminal()
    }

    private suspend fun runGnssModuleSoftReboot() {
        when (locationSource.value) {
            LocationSource.USB -> {
                val id = usbGnssDeviceId.value
                val map = settingsManager.usbGnssModuleByDeviceFlow.first()
                val identity = GnssModuleProbe.identityFor(id, map)
                if (identity == null || !identity.isKnown) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@BackgroundService,
                            getString(R.string.settings_gnss_reboot_unknown_module),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    return
                }
                val ok = withContext(Dispatchers.IO) {
                    when (identity.family) {
                        GnssModuleFamily.UBLOX ->
                            usbNmeaLocationSource?.writeRaw(GnssModuleCommands.softRebootUbloxBytes()) == true
                        else -> {
                            val cmd = GnssModuleCommands.softRebootAscii(identity.family)
                            if (cmd == null) false
                            else usbNmeaLocationSource?.writeAsciiLine(cmd) == true
                        }
                    }
                }
                TboxRepository.addLog(
                    if (ok) "INFO" else "WARN",
                    "USB GNSS",
                    "soft reboot ${identity.family} ok=$ok",
                )
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@BackgroundService,
                        getString(
                            if (ok) R.string.settings_gnss_reboot_sent
                            else R.string.settings_gnss_reboot_failed,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            LocationSource.ESP32 -> {
                val lastGps = EspCompanionRepository.lastGpsAtMs.value
                val online = lastGps > 0L &&
                    System.currentTimeMillis() - lastGps <= EspCompanionProtocol.UM980_ONLINE_TIMEOUT_MS
                if (!online || espCompanionManager == null) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@BackgroundService,
                            getString(R.string.settings_gnss_reboot_um980_offline),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    return
                }
                espCompanionManager?.sendUm980Cmd("RESET")
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@BackgroundService,
                        getString(R.string.settings_gnss_reboot_sent),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            else -> Unit
        }
    }

    private suspend fun runUm980FirmwareUpdate(path: String, transportKey: String) {
        val file = java.io.File(path)
        if (!file.isFile) {
            Um980FirmwareUiStore.begin()
            Um980FirmwareUiStore.finish("bad_file")
            return
        }
        Um980FirmwareUiStore.begin()
        try {
            when (transportKey.lowercase()) {
                "companion", "esp", "esp32" -> {
                    val mgr = espCompanionManager
                    if (mgr == null || !EspCompanionRepository.connected.value) {
                        Um980FirmwareUiStore.finish("no_usb")
                        return
                    }
                    val workingBaud = EspCompanionRepository.deviceInfo.value.um980Baud.takeIf { it > 0 } ?: 115_200
                    val transport = EspUm980BinaryTransport(mgr)
                    withContext(Dispatchers.IO) {
                        Um980FirmwareUpdater(transport).update(file, workingBaud)
                    }
                }
                else -> {
                    val session = usbNmeaLocationSource?.currentSessionOrNull()
                    if (session == null || !session.isConnected()) {
                        Um980FirmwareUiStore.finish("no_usb")
                        return
                    }
                    val workingBaud = session.currentBaud().takeIf { it > 0 }
                        ?: usbGnssBaud.value.takeIf { it > 0 }
                        ?: 115_200
                    val transport = UsbUm980BinaryTransport(session)
                    withContext(Dispatchers.IO) {
                        Um980FirmwareUpdater(transport).update(file, workingBaud)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("BackgroundService", "UM980 FW failed", e)
            if (Um980FirmwareUiStore.state.value.active || Um980FirmwareUiStore.state.value.error == null) {
                Um980FirmwareUiStore.finish(e.message ?: "failed")
            }
        }
    }

    private suspend fun runUsbGnssUm980Commands(
        cmds: List<String>,
        refreshSnapshot: Boolean,
        ensureSignalGroup: Int = 0,
    ) {
        Um980ConfigUiStore.setBusy(true)
        try {
            withContext(Dispatchers.IO) {
                for (cmd in cmds) {
                    val lines = usbNmeaLocationSource?.execAsciiCommand(cmd, 2_500L).orEmpty()
                    Um980ConfigUiStore.mergeReplyLines(cmd, lines)
                }
                var usedSignalGroupReboot = false
                if (ensureSignalGroup > 0) {
                    val current = Um980ConfigUiStore.snapshot.value.signalGroup
                    if (current != ensureSignalGroup) {
                        val sgCmd = "CONFIG SIGNALGROUP $ensureSignalGroup"
                        val lines = usbNmeaLocationSource?.execAsciiCommand(sgCmd, 2_500L).orEmpty()
                        Um980ConfigUiStore.mergeReplyLines(sgCmd, lines)
                        usedSignalGroupReboot = true
                        delay(Um980Commands.PRESET_SIGNALGROUP_REBOOT_MS)
                    }
                }
                if (refreshSnapshot) {
                    if (!usedSignalGroupReboot) {
                        delay(2_000L)
                    }
                    for (cmd in Um980Commands.refreshSnapshotCommands()) {
                        val lines = usbNmeaLocationSource?.execAsciiCommand(cmd, 2_500L).orEmpty()
                        Um980ConfigUiStore.mergeReplyLines(cmd, lines)
                    }
                }
            }
        } finally {
            Um980ConfigUiStore.setBusy(false)
        }
    }

    private suspend fun waitUsbGnssConnected(timeoutMs: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (UsbGnssRepository.connected.value) return true
            delay(50)
        }
        return UsbGnssRepository.connected.value
    }

    private suspend fun runUsbGnssAutoBaudProbe(deviceId: String) {
        if (deviceId.isBlank()) {
            UsbGnssRepository.finishAutoBaudFailed()
            return
        }
        val usbManager = getSystemService(USB_SERVICE) as UsbManager
        when (UsbGnssDeviceScanner.findByStableIdResult(usbManager, deviceId)) {
            is UsbGnssDeviceScanner.FindResult.NotFound -> {
                UsbGnssRepository.setLastError("USB GNSS auto-baud: device not present")
                UsbGnssRepository.finishAutoBaudFailed()
                TboxRepository.addLog("WARN", "USB GNSS", "auto-baud aborted: device not present")
                return
            }
            is UsbGnssDeviceScanner.FindResult.Ambiguous -> {
                UsbGnssRepository.setLastError("USB GNSS auto-baud: ambiguous device match")
                UsbGnssRepository.finishAutoBaudFailed()
                TboxRepository.addLog("WARN", "USB GNSS", "auto-baud aborted: ambiguous device")
                return
            }
            is UsbGnssDeviceScanner.FindResult.Unique -> Unit
        }

        val preferred = usbGnssBaud.value
        val candidates = UsbGnssAutoBaud.candidateBauds(preferred)
        UsbGnssRepository.beginAutoBaudRun()
        // Reopen drops connected; suppress DETACH-driven assist restart for the whole probe.
        suppressUsbGnssRestartUntilElapsedMs =
            SystemClock.elapsedRealtime() +
                (candidates.size * (
                    UsbGnssAutoBaud.CONNECT_WAIT_MS +
                        UsbGnssAutoBaud.SETTLE_MS_AFTER_CONNECT +
                        UsbGnssAutoBaud.PROBE_MS_PER_BAUD
                    ) + 5_000L)
        TboxRepository.addLog(
            "INFO",
            "USB GNSS",
            "auto-baud start preferred=$preferred candidates=${candidates.joinToString()}",
        )

        var finished = false
        try {
            var foundBaud: Int? = null
            for (candidate in candidates) {
                if (!coroutineContext.isActive || locationSource.value != LocationSource.USB) break
                // Stable id may gain a serial after open — keep probing the same adapter.
                if (!UsbGnssDeviceIds.isCompatibleStableId(usbGnssDeviceId.value, deviceId)) break

                val activeId = usbGnssDeviceId.value.ifBlank { deviceId }
                UsbGnssRepository.previewAutoBaudTrying(candidate)
                // Ensure session exists, then always reopen so CP210x/CH340/… baud+DTR init runs.
                openUsbNmeaSession(activeId, candidate, enableOptionalNmea = false)
                usbNmeaLocationSource?.reopenForAutoBaudProbe(activeId, candidate)
                TboxRepository.addLog("INFO", "USB GNSS", "auto-baud trying $candidate (reopen+init)")

                val connected = waitUsbGnssConnected(UsbGnssAutoBaud.CONNECT_WAIT_MS)
                if (!connected) {
                    TboxRepository.addLog(
                        "WARN",
                        "USB GNSS",
                        "auto-baud $candidate: no USB connect within ${UsbGnssAutoBaud.CONNECT_WAIT_MS} ms",
                    )
                    continue
                }
                delay(UsbGnssAutoBaud.SETTLE_MS_AFTER_CONNECT)

                // Arm checksum epoch only after reopen+settle so prior-baud framing cannot match.
                val epoch = System.currentTimeMillis()
                UsbGnssRepository.setAutoBaudTrying(candidate, epoch)

                val deadline = SystemClock.elapsedRealtime() + UsbGnssAutoBaud.PROBE_MS_PER_BAUD
                while (SystemClock.elapsedRealtime() < deadline) {
                    if (!coroutineContext.isActive || locationSource.value != LocationSource.USB) break
                    if (UsbGnssRepository.hasValidNmeaSinceProbeEpoch()) {
                        foundBaud = candidate
                        break
                    }
                    delay(100)
                }
                if (foundBaud != null) break
            }

            val sessionId = usbGnssDeviceId.value.ifBlank { deviceId }
            if (foundBaud != null) {
                UsbGnssRepository.finishAutoBaudSuccess(foundBaud)
                finished = true
                UsbGnssRepository.setLastError(null)
                TboxRepository.addLog("INFO", "USB GNSS", "auto-baud found $foundBaud")
                if (foundBaud != preferred) {
                    settingsManager.saveUsbGnssBaudSetting(foundBaud)
                    // Settings flow restarts assist with the new baud.
                } else {
                    openUsbNmeaSession(sessionId, foundBaud, enableOptionalNmea = true)
                }
            } else {
                UsbGnssRepository.finishAutoBaudFailed()
                finished = true
                UsbGnssRepository.setLastError("USB GNSS auto-baud: no valid NMEA")
                TboxRepository.addLog("WARN", "USB GNSS", "auto-baud failed — no valid NMEA")
                openUsbNmeaSession(sessionId, preferred, enableOptionalNmea = true)
            }
        } finally {
            if (!finished && UsbGnssRepository.isAutoBaudRunning()) {
                UsbGnssRepository.finishAutoBaudFailed()
                UsbGnssRepository.setLastError("USB GNSS auto-baud: interrupted")
                TboxRepository.addLog("WARN", "USB GNSS", "auto-baud interrupted — phase cleared")
            }
        }
    }

    private fun stopUsbGnssPresenceWatch() {
        usbGnssPresenceJob?.cancel()
        usbGnssPresenceJob = null
    }

    private fun stopUsbNmeaSessionOnly() {
        usbNmeaLocationSource?.stop()
        usbNmeaLocationSource = null
    }

    private fun stopUsbNmeaLocationSource() {
        stopUsbGnssPresenceWatch()
        stopUsbNmeaSessionOnly()
    }

    private fun publishAndroidActiveLocation(loc: LocValues) {
        TboxRepository.updateLocationUpdateTime()
        val prev = TboxRepository.locValues.value
        if (loc.rawValue != prev.rawValue ||
            loc.latitude != prev.latitude ||
            loc.longitude != prev.longitude ||
            loc.speed != prev.speed ||
            loc.locateStatus != prev.locateStatus
        ) {
            TboxRepository.updateLocValues(loc)
        }
    }

    private fun startSettingsListener() {
        settingsListenerJob = scope.launch {
            // Запускаем коллектинг в параллельных потоках для независимой работы
            launch {
                var previousNoTbox: Boolean? = null
                noTboxConnect.collect { disabled ->
                    if (previousNoTbox == null) {
                        previousNoTbox = disabled
                        return@collect
                    }
                    if (previousNoTbox == disabled) return@collect
                    previousNoTbox = disabled
                    if (disabled) {
                        stopTboxClientReconnectWatchdog()
                        stopNetUpdater()
                        stopAPNUpdater()
                        disconnectTboxClient()
                        // Reset TBox flags before (re)starting Wi‑Fi feed so a WIFI_HTTP
                        // apply is not wiped by the disconnect path (audit H3).
                        TboxRepository.resetConnectionData(
                            preserveWifiModemMirror = isWifiModemNetSource(),
                        )
                        applyModemDataSource()
                        // Keep connection checker for Wi‑Fi modem / HU internet paths.
                        startCheckConnection()
                        val notification = createNotification("TBox Monitor")
                        startForeground(NOTIFICATION_ID, notification)
                        TboxRepository.addLog(
                            "INFO",
                            "TBox connection",
                            "Disconnected (Do not connect to TBox)",
                        )
                    } else {
                        connectTboxClient()
                        applyModemDataSource()
                        startCheckConnection()
                        startTboxClientReconnectWatchdog()
                    }
                }
            }

            launch {
                espCompanionEnabled.collect { enabled ->
                    if (enabled) {
                        startEspCompanion()
                    } else {
                        stopEspCompanion()
                    }
                }
            }


            launch {
                combine(
                    modemSource,
                    wifiModemModel,
                    wifiModemHost,
                    wifiModemPassword,
                    wifiModemPollIntervalSec,
                ) { source, model, host, password, intervalSec ->
                    listOf(source, model, host, password, intervalSec)
                }
                    .drop(1)
                    .collect {
                        applyModemDataSource()
                    }
            }

            launch {
                combine(
                    huInternetProbeUrl,
                    huInternetProbeIntervalSec,
                    huInternetProbeEnabled,
                ) { url, intervalSec, enabled ->
                    Triple(url, intervalSec, enabled)
                }
                    .collect {
                        applyHuInternetMonitor()
                    }
            }

            launch {
                combine(elm327Enabled, elm327DeviceAddress) { enabled, address ->
                    enabled to address.trim()
                }
                    .distinctUntilChanged()
                    .collect { (enabled, _) ->
                        if (!enabled) {
                            stopElm327()
                        } else if (elm327Manager != null) {
                            restartElm327IfNeeded()
                        } else {
                            startElm327()
                        }
                    }
            }

            launch {
                elm327PairingPin.collect { pin ->
                    elm327Manager?.setPairingPin(pin)
                }
            }

            launch {
                var previousSource: LocationSource? = null
                locationSource.collect { source ->
                    if (previousSource != null && previousSource != source) {
                        TboxRepository.clearActiveLocation()
                        TboxRepository.updateIsLocValuesTrue(false)
                    }
                    previousSource = source
                    when (source) {
                        LocationSource.TBOX -> {
                            stopAndroidLocationSource()
                            stopUsbNmeaLocationSource()
                            if (TboxRepository.tboxConnected.value) {
                                locSubscribe(true)
                            }
                            espCompanionManager?.applyLocationSource(source)
                        }
                        LocationSource.ESP32 -> {
                            stopAndroidLocationSource()
                            stopUsbNmeaLocationSource()
                            locSubscribe(false)
                            espCompanionManager?.applyLocationSource(source)
                        }
                        LocationSource.ANDROID -> {
                            stopUsbNmeaLocationSource()
                            locSubscribe(false)
                            locationMockManager.stopMockLocation()
                            // Android GNSS must not depend on ESP companion being enabled.
                            startAndroidLocationSource()
                            espCompanionManager?.applyLocationSource(source)
                        }
                        LocationSource.USB -> {
                            stopAndroidLocationSource()
                            locSubscribe(false)
                            startUsbNmeaLocationSource()
                            espCompanionManager?.applyLocationSource(source)
                        }
                        LocationSource.PHONE -> {
                            stopAndroidLocationSource()
                            stopUsbNmeaLocationSource()
                            locSubscribe(false)
                            espCompanionManager?.applyLocationSource(source)
                            vad.dashing.tbox.location.PhoneTelemetryRepository.peekLastLocationValues()
                                ?.let { (loc, atElapsed) ->
                                    if (SystemClock.elapsedRealtime() - atElapsed <=
                                        vad.dashing.tbox.location.PhoneTelemetryRepository.MAX_LOC_AGE_MS
                                    ) {
                                        TboxRepository.updateLocationUpdateTime()
                                        TboxRepository.updateLocValues(loc)
                                    }
                                }
                        }
                    }
                }
            }

            launch {
                combine(
                    usbGnssDeviceId,
                    usbGnssBaud,
                    usbGnssRequestVtg,
                    usbGnssRequestZda,
                    usbGnssRequestGst,
                ) { id, baud, vtg, zda, gst ->
                    listOf(id, baud, vtg, zda, gst)
                }
                    .drop(1)
                    .collect {
                        if (locationSource.value != LocationSource.USB) return@collect
                        if (UsbGnssRepository.isAutoBaudRunning()) {
                            // Baud save after a successful probe restarts once phase clears.
                            return@collect
                        }
                        suppressUsbGnssRestartUntilElapsedMs =
                            SystemClock.elapsedRealtime() + 2_000L
                        startUsbNmeaLocationSource()
                    }
            }

            launch {
                var wasConnected = UsbGnssRepository.connected.value
                UsbGnssRepository.connected.collect { connected ->
                    if (wasConnected && !connected && locationSource.value == LocationSource.USB) {
                        if (UsbGnssRepository.isAutoBaudRunning()) {
                            wasConnected = connected
                            return@collect
                        }
                        if (SystemClock.elapsedRealtime() < suppressUsbGnssRestartUntilElapsedMs) {
                            wasConnected = connected
                            return@collect
                        }
                        // DETACH / link drop — drop stale LocValues immediately so Advanced
                        // does not soft-blend a frozen fix while assist restarts.
                        // Keep the last packet clocks so the debug rows do not go blank.
                        TboxRepository.clearActiveLocation(preserveTimestamps = true)
                        TboxRepository.updateIsLocValuesTrue(false)
                        startUsbNmeaLocationSource()
                    }
                    wasConnected = connected
                }
            }

            launch {
                mockLocation
                    .drop(1) // Пропускаем начальное значение
                    .collect { isMockLocation ->
                    if (!isMockLocation || locationSource.value == LocationSource.ANDROID) {
                        locationMockManager.stopMockLocation()
                    }
                }
            }

            launch {
                floatingDashboards
                    .drop(1) // Пропускаем начальное значение
                    .collect { configs ->
                        try {
                            val newSignature = buildFloatingOverlayLayoutSignature(configs)
                            if (newSignature != lastFloatingOverlayLayoutSignature) {
                                lastFloatingOverlayLayoutSignature = newSignature
                                overlayController.syncFloatingDashboards(configs)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e("BackgroundService", "floatingDashboards sync failed", e)
                            TboxRepository.addLog("ERROR", "Floating", "settings sync: ${e.message}")
                        }
                    }
            }
            launch {
                FloatingPanelEditModeTracker.overlayEditEpoch
                    .drop(1)
                    .collect {
                        try {
                            overlayController.syncFloatingDashboards(floatingDashboards.value)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e("BackgroundService", "edit-mode floating sync failed", e)
                            TboxRepository.addLog("ERROR", "Floating", "edit sync: ${e.message}")
                        }
                    }
            }
        }
        startUsageStatsFloatingHideWatcher()
    }

    private fun stopSettingsListener() {
        stopUsageStatsFloatingHideWatcher()
        settingsListenerJob?.cancel()
        settingsListenerJob = null
    }

    /**
     * Includes only fields that affect overlay windows: order, id, enabled and geometry.
     * Content-only widget config changes (e.g. mediaSelectedPlayer, seat selectedVariant) are ignored.
     */
    private fun buildFloatingOverlayLayoutSignature(configs: List<FloatingDashboardConfig>): String {
        if (configs.isEmpty()) return "empty"
        return configs.mapIndexed { index, cfg ->
            "$index|${cfg.id}|${cfg.enabled}|${cfg.startX}|${cfg.startY}|${cfg.width}|${cfg.height}|" +
                "${cfg.collapseEdge}|${cfg.collapseStripThicknessDp}|${cfg.collapseTouchZoneThicknessDp}|${cfg.collapseOnStripTap}|${cfg.collapseOnStripDoubleTap}"
        }.joinToString("||")
    }

    private suspend fun reportUsageStatsFailure(androidLog: String, journal: String, error: Exception) {
        // Service scope cancelled on restart/stop: stop quietly. A foreign CancellationException
        // (e.g. an inner timeout) is a real failure; the collector must keep running.
        if (error is CancellationException) currentCoroutineContext().ensureActive()
        Log.e("BackgroundService", androidLog, error)
        TboxRepository.addLog("ERROR", "UsageStats", "$journal: ${error.message}")
    }

    private fun startUsageStatsFloatingHideWatcher() {
        if (usageStatsFloatingHideJob?.isActive == true) return
        OemOverlayAppMonitor.start(this)
        usageStatsFloatingHideJob = scope.launch {
            launch {
                try {
                    FloatingPanelEditModeTracker.suppressUsageStatsHide.collect {
                        try {
                            applyUsageStatsOverlayRulesIfChanged()
                        } catch (e: Exception) {
                            reportUsageStatsFailure(
                                "UsageStats suppress collect apply failed",
                                "suppress apply",
                                e,
                            )
                        }
                    }
                } catch (e: Exception) {
                    reportUsageStatsFailure(
                        "UsageStats suppress collect failed",
                        "suppress collect",
                        e,
                    )
                }
            }
            launch {
                try {
                    ForegroundAppMonitor.automationWatching.collect {
                        try {
                            applyUsageStatsOverlayRulesIfChanged()
                        } catch (e: Exception) {
                            reportUsageStatsFailure(
                                "UsageStats automation-watch collect apply failed",
                                "automation watch apply",
                                e,
                            )
                        }
                    }
                } catch (e: Exception) {
                    reportUsageStatsFailure(
                        "UsageStats automation-watch collect failed",
                        "automation watch",
                        e,
                    )
                }
            }
            // Re-evaluate immediately when MainActivity resumes/pauses — do not wait for the
            // UsageStats poll (sticky maps FG previously kept force-show active over Main).
            launch {
                try {
                    MainActivityForegroundTracker.isMainActivityInForeground.collect {
                        try {
                            applyUsageStatsOverlayRulesIfChanged()
                        } catch (e: Exception) {
                            reportUsageStatsFailure(
                                "UsageStats main-foreground collect apply failed",
                                "main fg apply",
                                e,
                            )
                        }
                    }
                } catch (e: Exception) {
                    reportUsageStatsFailure(
                        "UsageStats main-foreground collect failed",
                        "main fg collect",
                        e,
                    )
                }
            }
            launch {
                try {
                    OemOverlayAppMonitor.packageName.collect {
                        try {
                            applyUsageStatsOverlayRulesIfChanged()
                        } catch (e: Exception) {
                            reportUsageStatsFailure(
                                "UsageStats overlay collect apply failed",
                                "overlay apply",
                                e,
                            )
                        }
                    }
                } catch (e: Exception) {
                    reportUsageStatsFailure(
                        "UsageStats overlay collect failed",
                        "overlay collect",
                        e,
                    )
                }
            }
            while (isActive) {
                delay(USAGE_STATS_FLOATING_HIDE_POLL_MS)
                try {
                    applyUsageStatsOverlayRulesIfChanged()
                } catch (e: Exception) {
                    reportUsageStatsFailure(
                        "UsageStats overlay rules apply failed",
                        "rules apply",
                        e,
                    )
                }
            }
        }
    }

    private suspend fun applyUsageStatsOverlayRulesIfChanged() {
        val newState = buildUsageStatsOverlayRulesState()
        if (newState == lastUsageStatsOverlayRules) return
        val prevFg = lastUsageStatsOverlayRules?.foregroundPackage
        lastUsageStatsOverlayRules = newState
        overlayController.setUsageStatsOverlayRulesState(newState)
        TboxRepository.addLog(
            "DEBUG",
            "UsageStats",
            "floating sync fg=${newState.foregroundPackage} stickyHide=${newState.stickyHidePackage} " +
                "prevFg=$prevFg " +
                "hidePanels=${newState.hidePanelIds.size} showPanels=${newState.showPanelIds.size} " +
                "suppressHide=${newState.suppressFloatingPanelUsageStatsHide} " +
                "suppressShow=${newState.suppressFloatingPanelUsageStatsForceShow}",
        )
        // No z-order reorder and no fade: usage-stats thrashing previously raced removeView
        // with ensure + reorder. Periodic ensure reopens any missing panels later.
        overlayController.syncFloatingDashboards(
            floatingDashboards.value,
            reorderZOrder = false,
            closeImmediate = true,
        )
    }

    /**
     * Force the next usage-stats apply to re-evaluate floating visibility (e.g. after window-mode
     * exit). Keeps the last stable foreground; only clears in-progress pending debounce and the
     * applied-state cache.
     */
    private fun invalidateUsageStatsOverlayRulesCache() {
        lastUsageStatsOverlayRules = null
        usageStatsPendingForegroundPackage = null
        usageStatsPendingForegroundStablePolls = 0
    }

    private fun clearUsageStatsForegroundDebounce() {
        usageStatsStickyForegroundPackage = null
        usageStatsStableForegroundPackage = null
        usageStatsPendingForegroundPackage = null
        usageStatsPendingForegroundStablePolls = 0
        usageStatsStickyHideState = UsageStatsStickyHide.State.EMPTY
        ForegroundAppMonitor.clear()
    }

    private fun buildUsageStatsOverlayRulesState(): UsageStatsOverlayRulesState {
        val watchHide = usageStatsHideFloatingWatchPackages.value
        val hidePanels = usageStatsHideFloatingPanelIds.value
        val watchShow = usageStatsForceShowFloatingWatchPackages.value
        val showPanels = usageStatsForceShowFloatingPanelIds.value
        val hasHideRules = watchHide.isNotEmpty() && hidePanels.isNotEmpty()
        val hasShowRules = watchShow.isNotEmpty() && showPanels.isNotEmpty()
        val hasAnyRules = hasHideRules || hasShowRules
        val automationWatching = ForegroundAppMonitor.automationWatching.value
        val needsSample = hasAnyRules || automationWatching
        if (!needsSample) {
            clearUsageStatsForegroundDebounce()
        }
        val isMainActivityInForeground = needsSample &&
            MainActivityForegroundTracker.isMainActivityInForeground.value
        val hasUsageAccess = needsSample &&
            UsageStatsHideFloatingHelper.hasUsageAccessPermission(this@BackgroundService)
        val sampledForeground = if (hasUsageAccess) {
            UsageStatsHideFloatingHelper.lastForegroundPackageWithin(
                this@BackgroundService,
                windowMs = ForegroundAppMonitor.SAMPLE_WINDOW_MS,
            )
        } else {
            null
        }
        val stickyForeground = if (!needsSample || !hasUsageAccess) {
            null
        } else {
            ForegroundAppSampling.nextSticky(
                previous = usageStatsStickyForegroundPackage,
                sample = sampledForeground,
                ownPackage = packageName,
                mainInForeground = isMainActivityInForeground,
            )
        }
        usageStatsStickyForegroundPackage = stickyForeground
        val overlayPackage = OemOverlayAppMonitor.packageName.value
        val publishedForeground = if (!needsSample) {
            null
        } else {
            ForegroundAppSampling.withOverlay(
                usagePackage = ForegroundAppSampling.usageOrOwnPackage(
                    usagePackage = stickyForeground,
                    ownPackage = packageName,
                    mainInForeground = isMainActivityInForeground,
                ),
                overlayPackage = overlayPackage,
            )
        }
        ForegroundAppMonitor.publish(publishedForeground)

        val effectiveForeground = if (!hasAnyRules) {
            null
        } else if (!overlayPackage.isNullOrBlank()) {
            overlayPackage
        } else {
            resolveDebouncedUsageStatsForeground(
                candidateForeground = stickyForeground,
                isMainActivityInForeground = isMainActivityInForeground,
            )
        }
        val stickyHidePackage = if (!hasHideRules || !hasUsageAccess) {
            usageStatsStickyHideState = UsageStatsStickyHide.State.EMPTY
            null
        } else {
            val prevSticky = usageStatsStickyHideState.stickyHidePackage
            // Skip the leave probe when focused already enters/transfers sticky.
            val focusedEntersHide = effectiveForeground != null &&
                usageStatsWatchContains(watchHide, effectiveForeground)
            val activitySignal = when {
                prevSticky.isNullOrBlank() || focusedEntersHide ->
                    UsageStatsStickyHide.PackageActivitySignal.ABSENT
                else -> UsageStatsHideFloatingHelper.packageActivitySignalWithin(
                    this@BackgroundService,
                    packageName = prevSticky,
                    windowMs = ForegroundAppMonitor.SAMPLE_WINDOW_MS,
                )
            }
            usageStatsStickyHideState = UsageStatsStickyHide.next(
                previous = usageStatsStickyHideState,
                focusedPackage = effectiveForeground,
                hideWatch = watchHide,
                stickyPackageActivity = activitySignal,
                nowElapsedMs = SystemClock.elapsedRealtime(),
                oemOverlayPackage = overlayPackage,
            )
            usageStatsStickyHideState.stickyHidePackage
        }
        val suppressForceShow = servicePhase != ServiceLifecyclePhase.Running ||
            SystemClock.elapsedRealtime() < usageStatsForceShowAllowedAfterElapsedMs ||
            MainScreenBootOpenStore.isPending(this@BackgroundService)
        return UsageStatsOverlayRulesState(
            foregroundPackage = effectiveForeground,
            stickyHidePackage = stickyHidePackage,
            // Treat "visible" as resumed/foreground to avoid STARTED-only transition spikes.
            isMainActivityVisible = isMainActivityInForeground,
            suppressFloatingPanelUsageStatsHide =
                FloatingPanelEditModeTracker.shouldSuppressUsageStatsHide(),
            suppressFloatingPanelUsageStatsForceShow = suppressForceShow,
            watchHidePackages = watchHide,
            hidePanelIds = hidePanels,
            watchShowPackages = watchShow,
            showPanelIds = showPanels,
        )
    }

    /**
     * Accept a new UsageStats foreground package only after [USAGE_STATS_FG_STABLE_POLLS]
     * consecutive identical samples. Gaps keep the last stable package (sticky).
     */
    private fun resolveDebouncedUsageStatsForeground(
        candidateForeground: String?,
        isMainActivityInForeground: Boolean,
    ): String? {
        when {
            candidateForeground.isNullOrBlank() -> {
                usageStatsPendingForegroundPackage = null
                usageStatsPendingForegroundStablePolls = 0
                if (usageStatsStableForegroundPackage == packageName && !isMainActivityInForeground) {
                    usageStatsStableForegroundPackage = null
                }
            }
            candidateForeground == usageStatsStableForegroundPackage -> {
                usageStatsPendingForegroundPackage = null
                usageStatsPendingForegroundStablePolls = 0
            }
            candidateForeground == usageStatsPendingForegroundPackage -> {
                usageStatsPendingForegroundStablePolls++
                if (usageStatsPendingForegroundStablePolls >= USAGE_STATS_FG_STABLE_POLLS) {
                    usageStatsStableForegroundPackage = candidateForeground
                    usageStatsPendingForegroundPackage = null
                    usageStatsPendingForegroundStablePolls = 0
                }
            }
            else -> {
                usageStatsPendingForegroundPackage = candidateForeground
                usageStatsPendingForegroundStablePolls = 1
                if (USAGE_STATS_FG_STABLE_POLLS <= 1) {
                    usageStatsStableForegroundPackage = candidateForeground
                    usageStatsPendingForegroundPackage = null
                    usageStatsPendingForegroundStablePolls = 0
                }
            }
        }
        return usageStatsStableForegroundPackage
    }

    private fun stopUsageStatsFloatingHideWatcher() {
        usageStatsFloatingHideJob?.cancel()
        usageStatsFloatingHideJob = null
        OemOverlayAppMonitor.stop()
        lastUsageStatsOverlayRules = null
        clearUsageStatsForegroundDebounce()
        scope.launch {
            try {
                overlayController.setUsageStatsOverlayRulesState(UsageStatsOverlayRulesState.EMPTY)
                overlayController.syncFloatingDashboards(floatingDashboards.value)
                overlayController.ensureFloatingDashboards(floatingDashboards.value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("BackgroundService", "stopUsageStatsFloatingHideWatcher sync failed", e)
                TboxRepository.addLog("ERROR", "UsageStats", "stop sync: ${e.message}")
            }
        }
    }

    private fun startPeriodicJob() {
        if (periodicJob?.isActive == true) return
        periodicJob = scope.launch {
            try {
                Log.d("1s Job", "Start periodic job")
                val remainingMs = overlayController.remainingMsUntilFirstShowAllowed()
                if (remainingMs > 0L) {
                    delay(remainingMs)
                }
                try {
                    // First show after service-start quiet period (cold start / permission race).
                    // On A10, force theme resync so overlay Compose does not paint with a stale
                    // light palette from an early A9-key read before VHAL mode resolved.
                    if (HeadUnitDayNightMapping.usesAdayoKeys()) {
                        themeObserver?.resyncFromHeadUnit()
                    }
                    overlayController.ensureFloatingDashboards(floatingDashboards.value)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("BackgroundService", "initial floating ensure failed", e)
                    TboxRepository.addLog("ERROR", "Floating", "initial ensure: ${e.message}")
                }
                sendWidgetUpdate()
                var widgetUpdateTime = System.currentTimeMillis()
                var floatingDashboardCheckTime = System.currentTimeMillis()
                //var crtGetPowVolInfoTime = System.currentTimeMillis()
                var crtGetCanFrameTime = System.currentTimeMillis()
                var crtGetCycleSignalTime = System.currentTimeMillis()
                var crtGetLocDataTime = System.currentTimeMillis()
                var tboxAppCheckTime = System.currentTimeMillis()
                var tboxMdcCheckTime = System.currentTimeMillis()
                val periodicTasksReadyAt = System.currentTimeMillis() + 15000
                while (isActive) {
                    val now = System.currentTimeMillis()
                    if (TboxRepository.tboxConnected.value) {
                        if (now - lastPacketAtMs > netUpdateTime * 2) {
                            packetSilenceChecks += 1
                            if (packetSilenceChecks >= 3) {
                                onTboxConnected(false)
                                packetSilenceChecks = 0
                            }
                        } else {
                            packetSilenceChecks = 0
                        }
                    } else {
                        packetSilenceChecks = 0
                    }

                    if (now < periodicTasksReadyAt) {
                        delay(1000)
                        continue
                    }

                    if (System.currentTimeMillis() - widgetUpdateTime > 5000) {
                        sendWidgetUpdate()
                        widgetUpdateTime = System.currentTimeMillis()
                    }

                    if (System.currentTimeMillis() - floatingDashboardCheckTime > 60000) {
                        floatingDashboardCheckTime = System.currentTimeMillis()
                        try {
                            overlayController.ensureFloatingDashboards(floatingDashboards.value)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e("BackgroundService", "periodic floating ensure failed", e)
                            TboxRepository.addLog("ERROR", "Floating", "periodic ensure: ${e.message}")
                        }
                    }

                    val currentTime = Date().time

                    /*if (updateVoltages.value) {
                        val delta = currentTime - TboxRepository.voltages.value.updateTime.time
                        if (delta > 30000) {
                            TboxRepository.updateVoltages(VoltagesState(0.0, 0.0, 0.0))
                            if (TboxRepository.tboxConnected.value && Date().time - crtGetPowVolInfoTime.time > 10000) {
                                crtGetPowVolInfo()
                                crtGetPowVolInfoTime = Date()
                            }
                        }
                    }*/

                    if (getCanFrame.value && !noTboxConnect.value) {
                        val delta = currentTime - (TboxRepository.canFrameTime.value?.time ?: 0)
                        if (delta > 60000) {
                            if (TboxRepository.tboxConnected.value &&
                                System.currentTimeMillis() - crtGetCanFrameTime > 10000
                            ) {
                                crtGetCanFrame()
                                crtGetCanFrameTime = System.currentTimeMillis()
                            }
                        }
                    }
                    /*if (getCycleSignal.value) {
                        val delta = currentTime - (TboxRepository.cycleSignalTime.value?.time ?: 0)
                        if (delta > 60000) {
                            if (TboxRepository.tboxConnected.value && System.currentTimeMillis() - crtGetCycleSignalTime > 10000) {
                                crtGetCycleSignal()
                                crtGetCycleSignalTime = System.currentTimeMillis()
                            }
                        }
                    }*/
                    if (getLocData.value && locationSource.value == LocationSource.TBOX) {
                        val delta = currentTime - (TboxRepository.locationUpdateTime.value?.time
                            ?: 0)
                        if (delta > 10000) {
                            TboxRepository.clearActiveLocation(preserveTimestamps = true)
                            TboxRepository.updateIsLocValuesTrue(false)
                            val nowMs = System.currentTimeMillis()
                            if (vad.dashing.tbox.location.LocSubscribePolicy.shouldPeriodicResubscribe(
                                    wantTboxLoc = true,
                                    autoSuspendLoc = autoSuspendTboxLoc.value,
                                    locSuspended = TboxRepository.tboxLocSuspended.value,
                                    tboxConnected = TboxRepository.tboxConnected.value,
                                    locationStaleMs = delta,
                                    sinceLastSubscribeMs = nowMs - crtGetLocDataTime,
                                )
                            ) {
                                locSubscribe(true)
                                crtGetLocDataTime = nowMs
                            }
                        }
                    }
                    if (locationSource.value == LocationSource.USB ||
                        locationSource.value == LocationSource.ESP32 ||
                        locationSource.value == LocationSource.PHONE
                    ) {
                        val lastAt = TboxRepository.locationUpdateTime.value?.time
                        if (lastAt != null &&
                            currentTime - lastAt > vad.dashing.tbox.location.GnssFreshness.STALE_CLEAR_MS
                        ) {
                            TboxRepository.clearActiveLocation(preserveTimestamps = true)
                            TboxRepository.updateIsLocValuesTrue(false)
                        }
                    }

                    run {
                        val loc = TboxRepository.locValues.value
                        val carSpeed = TripTelemetryRepository.accountingCarSpeed()
                        val junkOn = if (::mockJunkFixFilter.isInitialized) {
                            mockJunkFixFilter.value
                        } else {
                            false
                        }
                        val liveUsable = MockLocationJob.isLiveUsable(
                            loc,
                            junkOn,
                            carSpeed,
                            android.os.SystemClock.elapsedRealtime(),
                        )
                        TboxRepository.updateIsLocValuesTrue(liveUsable)
                        if (liveUsable) {
                            lastUsableLocForDisplay = loc
                        }

                        val mockPushing = ::mockPowerState.isInitialized &&
                            MockLocationJob.shouldPushMock(
                                mockPowerState.value,
                                locationSource.value,
                            )
                        if (!mockPushing) {
                            val pass = GeoDisplaySourcePassthrough.next(
                                live = loc,
                                liveUsable = liveUsable,
                                junkFilterOn = junkOn,
                                lastUsable = lastUsableLocForDisplay,
                            )
                            lastUsableLocForDisplay = pass.lastUsable
                            GeoDisplayRepository.publish(pass.state)
                            tickSharedRoadMatchFromDisplay(pass.state, carSpeed)
                        }
                    }

                    /*if (TboxRepository.tboxConnected.value) {
                        if (TripTelemetryRepository.accountingEngineRpm() == 800f) {
                            CanDataRepository.updateEngineRPM(850f)
                        } else {
                            CanDataRepository.updateEngineRPM(800f)
                        }
                    } else {
                        CanDataRepository.updateEngineRPM(0f)
                    }*/

                    if (TboxRepository.tboxConnected.value) {
                        // SWD VERSION keep-alive: any UDP reply refreshes lastPacketAtMs.
                        // Needed when MDC net/APN updaters are stopped (Wi‑Fi modem source)
                        // and LOC/CAN subscriptions are off — otherwise packet silence clears tboxConnected.
                        if (!noTboxConnect.value) {
                            val swdKeepaliveDiff = now - tboxSwdKeepaliveLastMs
                            if (swdKeepaliveDiff >= SWD_VERSION_KEEPALIVE_MS) {
                                sendControlTboxApplication("SWD", "VERSION")
                                tboxSwdKeepaliveLastMs = now
                            }
                        }
                        if (autoSuspendTboxSwd.value) {
                            // Отправка команды suspend swd, если она не была подтверждена,
                            // но не чаще 1 раза в 15 секунд
                            val suspendTboxSwdTimeDiff = System.currentTimeMillis() - suspendTboxSwdLastTime
                            if (!TboxRepository.tboxSwdSuspended.value && suspendTboxSwdTimeDiff > 15000) {
                                sendControlTboxApplication("SWD", "SUSPEND")
                                suspendTboxSwdLastTime = System.currentTimeMillis()
                            } else if (suspendTboxSwdTimeDiff > 900000) {
                                // Отправка команды, через каждые 15 минут
                                sendControlTboxApplication("SWD", "SUSPEND")
                                suspendTboxSwdLastTime = System.currentTimeMillis()
                            }
                        }
                        if (autoSuspendTboxLoc.value) {
                            // Отправка команды suspend loc, если она не была подтверждена,
                            // но не чаще 1 раза в 15 секунд
                            val suspendTboxLocTimeDiff = System.currentTimeMillis() - suspendTboxLocLastTime
                            if (!TboxRepository.tboxLocSuspended.value && suspendTboxLocTimeDiff > 15000) {
                                sendControlTboxApplication("LOC", "SUSPEND")
                                suspendTboxLocLastTime = System.currentTimeMillis()
                            } else if (suspendTboxLocTimeDiff > 900000) {
                                // Отправка команды, через каждые 15 минут
                                sendControlTboxApplication("LOC", "SUSPEND")
                                suspendTboxLocLastTime = System.currentTimeMillis()
                            }
                        }
                        if (autoSuspendTboxApp.value) {
                            // Отправка команды suspend app, если она не была подтверждена,
                            // но не чаще 1 раза в 15 секунд
                            val suspendTboxAppTimeDiff = System.currentTimeMillis() - suspendTboxAppLastTime
                            if (!TboxRepository.tboxAppSuspended.value && suspendTboxAppTimeDiff > 15000) {
                                sendControlTboxApplication("APP", "SUSPEND")
                                suspendTboxAppLastTime = System.currentTimeMillis()
                            } else if (suspendTboxAppTimeDiff > 900000) {
                                // Отправка команды, через каждые 15 минут
                                sendControlTboxApplication("APP", "SUSPEND")
                                suspendTboxAppLastTime = System.currentTimeMillis()
                            }
                        }
                        if (autoSuspendTboxMdc.value) {
                            // Отправка команды suspend mdc, если она не была подтверждена,
                            // но не чаще 1 раза в 15 секунд
                            val suspendTboxMdcTimeDiff = System.currentTimeMillis() - suspendTboxMdcLastTime
                            if (!TboxRepository.tboxMdcSuspended.value && suspendTboxMdcTimeDiff > 15000) {
                                sendControlTboxApplication("MDC", "SUSPEND")
                                suspendTboxMdcLastTime = System.currentTimeMillis()
                            } else if (suspendTboxMdcTimeDiff > 900000) {
                                // Отправка команды, через каждые 15 минут
                                sendControlTboxApplication("MDC", "SUSPEND")
                                suspendTboxMdcLastTime = System.currentTimeMillis()
                            }
                        }

                        if (autoStopTboxApp.value) {
                            // Проверка работы app
                            val tboxAppCheckTimeDiff = System.currentTimeMillis() - tboxAppCheckTime
                            if (tboxAppCheckTimeDiff > 60000) {
                                sendControlTboxApplication("APP", "VERSION")
                                TboxRepository.updateTboxAppVersionAnswer(false)
                                tboxAppCheckTime = System.currentTimeMillis()
                            }
                            // Если команда проверки версии app была отправлена больше 10 секунд назад и нет
                            // ответа, то команда остановки app считается выполненной
                            if (tboxAppCheckTimeDiff > 10000 && !TboxRepository.tboxAppVersionAnswer.value) {
                                TboxRepository.updateTboxAppStoped(true)
                            } else if (tboxAppCheckTimeDiff > 10000 && TboxRepository.tboxAppVersionAnswer.value){
                                TboxRepository.updateTboxAppStoped(false)
                            }
                            // Отправка команды stop app, если она не была подтверждена,
                            // но не чаще 1 раза в 15 секунд
                            val stopTboxAppTimeDiff = System.currentTimeMillis() - stopTboxAppLastTime
                            if (!TboxRepository.tboxAppStoped.value && stopTboxAppTimeDiff > 15000) {
                                sendControlTboxApplication("APP", "STOP")
                                stopTboxAppLastTime = System.currentTimeMillis()
                            } else if (stopTboxAppTimeDiff > 900000) {
                                // Отправка команды, через каждые 15 минут
                                sendControlTboxApplication("APP", "STOP")
                                stopTboxAppLastTime = System.currentTimeMillis()
                            }
                        }
                        if (autoStopTboxMdc.value) {
                            // Проверка работы mdc
                            val tboxMdcCheckTimeDiff = System.currentTimeMillis() - tboxMdcCheckTime
                            if (tboxMdcCheckTimeDiff > 60000) {
                                sendControlTboxApplication("MDC", "VERSION")
                                TboxRepository.updateTboxMdcVersionAnswer(false)
                                tboxMdcCheckTime = System.currentTimeMillis()
                            }
                            // Если команда проверки версии mdc была отправлена больше 10 секунд назад и нет
                            // ответа, то команда остановки mdc считается выполненной
                            if (tboxMdcCheckTimeDiff > 10000 && !TboxRepository.tboxMdcVersionAnswer.value) {
                                TboxRepository.updateTboxMdcStoped(true)
                            } else if (tboxMdcCheckTimeDiff > 10000 && TboxRepository.tboxMdcVersionAnswer.value){
                                TboxRepository.updateTboxMdcStoped(false)
                            }
                            // Отправка команды stop Mdc, если она не была подтверждена,
                            // но не чаще 1 раза в 15 секунд
                            val stopTboxMdcTimeDiff = System.currentTimeMillis() - stopTboxMdcLastTime
                            if (!TboxRepository.tboxMdcStoped.value && stopTboxMdcTimeDiff > 15000) {
                                sendControlTboxApplication("MDC", "STOP")
                                stopTboxMdcLastTime = System.currentTimeMillis()
                            } else if (stopTboxMdcTimeDiff > 900000) {
                                // Отправка команды, через каждые 15 минут
                                sendControlTboxApplication("MDC", "STOP")
                                stopTboxMdcLastTime = System.currentTimeMillis()
                            }
                        }

                        if (autoPreventTboxRestart.value) {
                            // Отправка команд предотвращения перезагрузки, если они не были подтверждены,
                            // но не чаще 1 раза в 15 секунд
                            val preventRestartTimeDiff = System.currentTimeMillis() - preventRestartLastTime
                            if (!TboxRepository.preventRestartSend.value && preventRestartTimeDiff > 15000) {
                                swdPreventRestart()
                                preventRestartLastTime = System.currentTimeMillis()
                            }
                            // Отправка команды, через каждые 15 минут
                            if (preventRestartTimeDiff > 900000) {
                                swdPreventRestart()
                                preventRestartLastTime = System.currentTimeMillis()
                            }
                        }
                    }

                    delay(1000)
                }
            } catch (e: CancellationException) {
                // Нормальная отмена - не логируем
                throw e
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "1s Job", "Fatal error in periodic job")
                Log.e("1s Job", "Fatal error in periodic job", e)
            }
        }
    }

    private fun stopPeriodicJob() {
        periodicJob?.cancel()
        periodicJob = null
    }

    private fun modemMode(mode: Int, rst: Boolean = false, timeout: Long = 5000, needCheck: Boolean = true) {
        if (!TboxRepository.tboxConnected.value) {
            return
        }
        if (modemModeJob?.isActive == true) return
        modemModeJob = scope.launch {
            try {
                if (mode != -1) {
                    if (!sendATJob.awaitCompletionWithTimeout(5000)) {
                        return@launch
                    }
                    val modeText = when (mode) {
                        0 -> "OFF"
                        1 -> "ON"
                        4 -> "FLY"
                        else -> "$mode"
                    }
                    TboxRepository.addLog("INFO", "Modem mode",
                        "Set modem mode to $modeText")
                    if (rst) {
                        mdcSendAT("AT+CFUN=$mode,1".toByteArray())
                    } else {
                        mdcSendAT("AT+CFUN=$mode".toByteArray())
                    }
                    TboxRepository.updateModemStatus(mode)
                    if (needCheck) {
                        delay(timeout)
                    }
                }
                if (needCheck) {
                    if (!sendATJob.awaitCompletionWithTimeout(5000)) {
                        return@launch
                    }
                    mdcSendAT("AT+CFUN?".toByteArray())
                }
            } catch (e: CancellationException) {
                // Нормальная отмена - не логируем
                throw e
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "Modem mode", "Fatal error in modem mode job")
                Log.e("Modem mode", "Fatal error in modem mode job", e)
            }
        }
    }

    private fun mdcSendAT(cmd: ByteArray) {
        if (!TboxRepository.tboxConnected.value) {
            return
        }
        if (sendATJob?.isActive == true) return
        sendATJob = scope.launch {
            try {
                val cmds = String(cmd, charset = Charsets.UTF_8).trimEnd()
                val cmdEnd = cmd + "\r\n".toByteArray()
                //val cmdEnd = cmd
                TboxRepository.addLog("DEBUG", "MDC send", "AT command send: $cmds")
                TboxRepository.addATLog("Send: $cmds")
                sendTboxMessage(MDC_CODE, SELF_CODE, 0x0E,
                    byteArrayOf(
                        (cmdEnd.size + 10 shr 8).toByte(), (cmdEnd.size + 10 and 0xFF).toByte(),
                        0xFF.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00) + cmdEnd, false)
            } catch (e: CancellationException) {
                // Нормальная отмена - не логируем
                throw e
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "AT command", "Fatal error in AT command job")
                Log.e("AT command", "Fatal error in AT command job", e)
            }
        }
    }

    private fun readAllSMS() {
        if (!TboxRepository.tboxConnected.value) {
            return
        }
        if (getSMSJob?.isActive == true) return
        getSMSJob = scope.launch {
            isLastSMS = false
            try {
                if (!sendATJob.awaitCompletionWithTimeout(5000)) {
                    return@launch
                }
                mdcSendAT("AT+CMGF=1".toByteArray())
                delay(2000)
                if (!sendATJob.awaitCompletionWithTimeout(5000)) {
                    return@launch
                }
                mdcSendAT("AT+CSCS=\"UCS2\"".toByteArray())
                delay(1000)

                for (i in 0 until 50) {
                    delay(2000)
                    if (isLastSMS) return@launch

                    if (!sendATJob.awaitCompletionWithTimeout(5000)) {
                        return@launch
                    }
                    mdcSendAT("AT+CMGR=$i".toByteArray())
                }
            } catch (e: CancellationException) {
                // Нормальная отмена - не логируем
                throw e
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "AT command", "Fatal error in AT command job")
                Log.e("AT command", "Fatal error in AT command job", e)
            }
        }
    }

    private fun stopReadAllSMS() {
        getSMSJob?.cancel()
        getSMSJob = null
    }

    private fun crtCmd (cmd: Byte, data: ByteArray, description: String, logLevel: String = "DEBUG") {
        if (!TboxRepository.tboxConnected.value) {
            return
        }
        //if (crtCmdJob?.isActive == true) return
        scope.launch {
            try {
                TboxRepository.addLog(logLevel, "CRT send", description)
                sendTboxMessage(CRT_CODE, SELF_CODE, cmd, data, false)
                delay(100)
            } catch (e: CancellationException) {
                // Нормальная отмена - не логируем
                throw e
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "CRT command", "Fatal error in CRT command job")
                Log.e("CRT command", "Fatal error in CRT command job", e)
            }
        }
    }

    fun crtRebootTbox() {
        crtCmd(0x2B, byteArrayOf(0x02), "Restart TBox", "INFO")
    }

    private fun getInfo(
        checkAppVersion: Boolean = true,
        checkCrtVersion: Boolean = true,
        checkMdcVersion: Boolean = true,
        checkLocVersion: Boolean = true,
        checkSwdVersion: Boolean = true,
        checkGateVersion: Boolean = true,
        checkUdaVersion: Boolean = true,
        checkSW: Boolean = true,
        checkHW: Boolean = true,
        checkVIN: Boolean = true,
        needClearInfo: Boolean = true
    ) {
        if (versionsJob?.isActive == true) return
        versionsJob = scope.launch {
            try {
                if (needClearInfo) {
                    clearInfo()
                }

                if (checkCrtVersion) {
                    TboxRepository.addLog("DEBUG", "CRT", "Get CRT Version")
                    sendTboxMessage(
                        CRT_CODE, SELF_CODE, 0x01,
                        byteArrayOf(0x00, 0x00), false
                    )
                    delay(150)
                }

                if (checkMdcVersion) {
                    TboxRepository.addLog("DEBUG", "MDC", "Get MDC Version")
                    sendTboxMessage(
                        MDC_CODE, SELF_CODE, 0x01,
                        byteArrayOf(0x00, 0x00), false
                    )
                    delay(150)
                }

                if (checkLocVersion) {
                    TboxRepository.addLog("DEBUG", "LOC", "Get LOC Version")
                    sendTboxMessage(
                        LOC_CODE, SELF_CODE, 0x01,
                        byteArrayOf(0x00, 0x00), false
                    )
                    delay(150)
                }

                if (checkSwdVersion) {
                    TboxRepository.addLog("DEBUG", "SWD", "Get SWD Version")
                    sendTboxMessage(
                        SWD_CODE, SELF_CODE, 0x01,
                        byteArrayOf(0x00, 0x00), false
                    )
                    delay(150)
                }

                if (checkAppVersion) {
                    TboxRepository.addLog("DEBUG", "APP", "Get APP Version")
                    sendTboxMessage(
                        APP_CODE, SELF_CODE, 0x01,
                        byteArrayOf(0x00, 0x00), false
                    )
                    delay(150)
                }

                if (checkGateVersion) {
                    TboxRepository.addLog("DEBUG", "GATE", "Get GATE Version")
                    sendTboxMessage(
                        GATE_CODE, SELF_CODE, 0x01,
                        byteArrayOf(0x00, 0x00), false
                    )
                    delay(150)
                }

                if (checkUdaVersion) {
                    TboxRepository.addLog("DEBUG", "UDA", "Get UDA Version")
                    sendTboxMessage(
                        UDA_CODE, SELF_CODE, UdaProtocol.CMD_GET_VERSION,
                        byteArrayOf(0x00, 0x00), false
                    )
                    delay(150)
                }

                if (checkSW) {
                    TboxRepository.addLog("DEBUG", "TBox", "Get SW Version")
                    sendTboxMessage(
                        CRT_CODE, SELF_CODE, 0x12,
                        byteArrayOf(0x00, 0x00, 0x01, 0x04.toByte()), false
                    ) // CRT - SW
                    delay(150)
                }

                if (checkHW) {
                    TboxRepository.addLog("DEBUG", "TBox", "Get HW Version")
                    sendTboxMessage(
                        CRT_CODE, SELF_CODE, 0x12,
                        byteArrayOf(0x00, 0x00, 0x01, 0x05.toByte()), false
                    ) // CRT - HW
                    delay(150)
                }

                if (checkVIN) {
                    TboxRepository.addLog("DEBUG", "TBox", "Get VIN code")
                    sendTboxMessage(
                        CRT_CODE, SELF_CODE, 0x12,
                        byteArrayOf(0x00, 0x00, 0x01, 0x0F.toByte()), false
                    ) // CRT VIN code
                    delay(150)
                }
            } catch (e: CancellationException) {
                // Нормальная отмена - не логируем
                throw e
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "Versions", "Fatal error in Versions job")
                Log.e("Versions", "Fatal error in Versions job", e)
            }
        }
    }

    private suspend fun clearInfo() {
        settingsManager.saveCustomString("app_version", "")
        settingsManager.saveCustomString("crt_version", "")
        settingsManager.saveCustomString("loc_version", "")
        settingsManager.saveCustomString("mdc_version", "")
        settingsManager.saveCustomString("swd_version", "")
        settingsManager.saveCustomString("uda_version", "")
        settingsManager.saveCustomString("sw_version", "")
        settingsManager.saveCustomString("hw_version", "")
        settingsManager.saveCustomString("vin_code", "")
    }

    private fun udaUdsProbe(hdr: String, cmd: String) {
        val param = TrialUdsCatalog.find(hdr, cmd) ?: return
        if (!TboxRepository.tboxConnected.value) return
        val ticket = udaUdsProbeTicket.incrementAndGet()
        val payload = UdaUdsProbe.buildReadDidProbe(param)
        UdaUdsProbeTrace.arm(param, payload)
        scope.launch {
            try {
                TboxRepository.addLog(
                    "INFO",
                    "UDA send",
                    "DiagReq ReadDid probe ${param.id} ecuId=${TrialUdsCatalog.EMS_ECU_ID} " +
                        "payload=${toHexString(UdaUdsProbe.readDidProbePayload(param))} " +
                        "(ReadDid data layout unconfirmed)",
                )
                val sent = sendTboxMessage(
                    UDA_CODE,
                    SELF_CODE,
                    UdaProtocol.CMD_DIAG_REQ,
                    payload,
                    false,
                )
                if (!sent) {
                    if (ticket == udaUdsProbeTicket.get()) {
                        UdaUdsProbeTrace.onTimeout()
                    }
                    return@launch
                }
                delay(UdaUdsProbeTrace.WAIT_MS)
                if (ticket == udaUdsProbeTicket.get()) {
                    UdaUdsProbeTrace.onTimeout()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (ticket == udaUdsProbeTicket.get()) {
                    UdaUdsProbeTrace.onTimeout()
                }
                TboxRepository.addLog("ERROR", "UDA", "ReadDid probe ${param.id} failed: ${e.message}")
                Log.e("UDA", "ReadDid probe failed", e)
            }
        }
    }

    private fun udaReadDtc(ecuId: Int) {
        val ecu = UdaEcuCatalog.find(ecuId) ?: return
        if (!TboxRepository.tboxConnected.value) return
        val ticket = udaDtcReadTicket.incrementAndGet()
        UdaDtcSession.markPending(ecu.id)
        scope.launch {
            try {
                val payload = UdaProtocol.buildReadDtc(ecu.id)
                TboxRepository.addLog(
                    "INFO",
                    "UDA send",
                    "DiagReq ReadDtc ${ecu.name} ecuId=${ecu.id} len=${payload.size}",
                )
                val sent = sendTboxMessage(
                    UDA_CODE,
                    SELF_CODE,
                    UdaProtocol.CMD_DIAG_REQ,
                    payload,
                    false,
                )
                if (!sent) {
                    if (ticket == udaDtcReadTicket.get()) {
                        UdaDtcSession.append(listOf(UdaDtcEntry.Failure(ecu.name, "send")))
                        UdaDtcSession.finishPending()
                    }
                    return@launch
                }
                delay(30_000)
                if (ticket == udaDtcReadTicket.get()) {
                    UdaDtcSession.append(listOf(UdaDtcEntry.Timeout(ecu.name)))
                    UdaDtcSession.finishPending()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (ticket == udaDtcReadTicket.get()) {
                    UdaDtcSession.append(listOf(UdaDtcEntry.Failure(ecu.name, e.message ?: "error")))
                    UdaDtcSession.finishPending()
                }
                TboxRepository.addLog("ERROR", "UDA", "ReadDtc ${ecu.name} failed: ${e.message}")
                Log.e("UDA", "ReadDtc failed", e)
            }
        }
    }

    private fun onUdaDiagAck(data: ByteArray) {
        val resp = UdaDiag.parseAckResp(data)
        TboxRepository.addLog(
            "INFO",
            "UDA response",
            "DiagReq ack: ${toHexString(data)}",
        )
        UdaUdsProbeTrace.onPacket(UdaProtocol.RSP_DIAG_REQ.toInt(), data)
        val ackType = data.firstOrNull()?.toInt()?.and(0xFF)
        if (ackType == UdaProtocol.DiagType.ReadDid.code) return
        if (resp != null && resp != 0) {
            udaDtcReadTicket.incrementAndGet()
            val name = UdaEcuCatalog.nameOf(UdaDtcSession.pendingEcuId.value ?: -1)
            UdaDtcSession.append(listOf(UdaDtcEntry.Failure(name, "ack 0x${resp.toUInt().toString(16)}")))
            UdaDtcSession.finishPending()
        }
    }

    private fun onUdaDiagReport(data: ByteArray) {
        val result = UdaDiag.parseResult(data)
        if (result == null) {
            TboxRepository.addLog(
                "WARN",
                "UDA response",
                "DiagReport len=${data.size}: ${toHexString(data.copyOfRange(0, minOf(64, data.size)))}",
            )
            UdaUdsProbeTrace.onPacket(UdaProtocol.RSP_DIAG_REPORT.toInt(), data)
            return
        }
        if (result.type == UdaProtocol.DiagType.ReadDid.code) {
            UdaUdsProbeTrace.onPacket(UdaProtocol.RSP_DIAG_REPORT.toInt(), data)
            TboxRepository.addLog(
                "INFO",
                "UDA response",
                "DiagReport ReadDid ecuId=${result.ecuId} ${result.resultInfo.ifBlank { "ude=0x${result.udeCode.toString(16)}" }} data=${toHexString(result.data)}",
            )
            return
        }
        udaDtcReadTicket.incrementAndGet()
        val name = UdaEcuCatalog.nameOf(result.ecuId)
        val entries = UdaDiag.entriesFor(name, result)
        UdaDtcSession.append(entries)
        UdaDtcSession.finishPending()
        TboxRepository.addLog(
            "INFO",
            "UDA response",
            "DiagReport ${name} ecuId=${result.ecuId} ${result.resultInfo.ifBlank { "ude=0x${result.udeCode.toString(16)}" }} dtcs=${entries.count { it is UdaDtcEntry.Code }}",
        )
    }

    private fun crtRawSend(hexPayload: String) {
        val command = parseCrtCommand(hexPayload).getOrElse { error ->
            TboxRepository.addLog("ERROR", "CRT command", error.message ?: "bad hex")
            return
        }
        if (!TboxRepository.tboxConnected.value) return
        CrtCommandTrace.arm(command.cmd)
        val payloadHex = if (command.payload.isEmpty()) "—" else toHexString(command.payload)
        crtCmd(
            command.cmd.toByte(),
            command.payload,
            "CRT cmd 0x%02X payload %s".format(command.cmd, payloadHex),
            "INFO",
        )
    }

    private fun crtVctrlSend(hexPayload: String) {
        if (!TboxRepository.tboxConnected.value) return
        scope.launch {
            try {
                val frame = if (hexPayload.isEmpty()) {
                    CrtVctrlProtocol.buildLockClose()
                } else {
                    val bytes = hexPayload
                        .split(Regex("\\s+"))
                        .filter { it.isNotEmpty() }
                        .map { it.toInt(16).toByte() }
                        .toByteArray()
                    require(bytes.size == CrtVctrlProtocol.FRAME_SIZE) {
                        "vctrl frame must be ${CrtVctrlProtocol.FRAME_SIZE} bytes, got ${bytes.size}"
                    }
                    bytes
                }
                crtCmd(
                    CrtVctrlProtocol.CRT_CMD_VCTRL,
                    frame,
                    "CRT vctrl ${toHexString(frame.copyOf(8))}…",
                    "INFO",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "CRT vctrl", e.message ?: "send failed")
                Log.e("CRT vctrl", "send failed", e)
            }
        }
    }

    private fun crtGetCanFrame() {
        crtCmd(0x15, byteArrayOf(0x01, 0x02), "Send GetCanFrame command")
    }

    private fun crtGetCycleSignal() {
        crtCmd(0x16, byteArrayOf(0x01, 0x01), "Send GetCycleSignal command")
    }

    private fun crtGetPowVolInfo() {
        crtCmd(0x10, byteArrayOf(0x01, 0x01), "Send GetPowVolInfo command")
    }

    private fun crtGetHdmData() {
        crtCmd(0x14, byteArrayOf(0x03, 0x00), "Send GetHdmData command")
        /*val didList = listOf(0x01.toByte(), 0x02.toByte(), 0x03.toByte(), 0x04.toByte(), 0x05.toByte(),
            0x06.toByte(), 0x07.toByte(), 0x08.toByte(), 0x0A.toByte(), 0x0B.toByte(),
            0x09.toByte(), 0x0C.toByte(), 0x0D.toByte(), 0x0E.toByte(), 0x0F.toByte(),
            0x10.toByte(), 0x11.toByte(), 0x12.toByte(), 0x13.toByte(), 0x14.toByte(),
            0x15.toByte(), 0x16.toByte(), 0x17.toByte(), 0x18.toByte(), 0x19.toByte(),
            0x1A.toByte(), 0x1C.toByte(), 0x1B.toByte(), 0x1D.toByte(), 0x1E.toByte(),
            0x1F.toByte(), 0x20.toByte(), 0x21.toByte(), 0x22.toByte(), 0x23.toByte(),
            0x24.toByte(), 0x80.toByte(), 0x81.toByte(), 0x82.toByte(), 0x83.toByte())
        for (i in didList) {
            crtCmd(0x12, byteArrayOf(0x00, 0x00, 0x01, i.toByte()), "Send GetDid command HdmData - byte: 0x${i.toString(16).uppercase()}")
        }*/
    }

    private fun mdcSendAPNManage(cmd: ByteArray) {
        if (!TboxRepository.tboxConnected.value) {
            return
        }
        if (apnCmdJob?.isActive == true) return
        apnCmdJob = scope.launch {
            sendTboxMessage(MDC_CODE, SELF_CODE, 0x10, cmd)
        }
    }

    /*private fun appSuspendTboxApp() {
        if (!TboxRepository.tboxConnected.value) {
            return
        }
        if (appCmdJob?.isActive == true) return
        appCmdJob = scope.launch {
            TboxRepository.addLog("DEBUG", "APP send", "Suspend APP")
            sendUdpMessage(APP_CODE, SELF_CODE, 0x02, byteArrayOf(0x00), false)
        }
    }

    private fun appStopTboxApp() {
        if (!TboxRepository.tboxConnected.value) {
            return
        }
        if (appCmdJob?.isActive == true) return
        appCmdJob = scope.launch {
            TboxRepository.addLog("DEBUG", "APP send", "Stop APP")
            sendUdpMessage(APP_CODE, SELF_CODE, 0x04, byteArrayOf(0x00), false)
        }
    }*/

    private fun swdPreventRestart() {
        if (!TboxRepository.tboxConnected.value) {
            return
        }
        if (swdCmdJob?.isActive == true) return
        swdCmdJob = scope.launch {
            TboxRepository.addLog("DEBUG", "SWD send", "Prevent restart")
            //sendUdpMessage(SWD_CODE, SELF_CODE, 0x07, byteArrayOf(0x00, 0x00, 0x00, 0x01)) //Netstates Prevent Restart
            //sendUdpMessage(SWD_CODE, SELF_CODE, 0x07, byteArrayOf(0x00, 0x00, 0x01, 0x01)) //Monitor Prevent Restart
            sendTboxMessage(SWD_CODE, SELF_CODE, 0x07, byteArrayOf(0x00, 0x00, 0x02, 0x01), false) //Netstates и Monitor Prevent Restart
        }
    }

    private fun locSubscribe(value: Boolean = false) {
        if (!TboxRepository.tboxConnected.value) {
            return
        }
        if (locCmdJob?.isActive == true) return
        locCmdJob = scope.launch {
            if (value) {
                TboxRepository.addLog("DEBUG", "LOC send", "Location subscribe")
                val timeout = (LOCATION_UPDATE_TIME).toByte()
                sendTboxMessage(LOC_CODE, SELF_CODE, 0x05, byteArrayOf(0x02, timeout, 0x00), false)
                //sendUdpMessage(LOC_CODE, SELF_CODE, 0x05, byteArrayOf(0x02, timeout, 0x01), false)
            }
            else {
                TboxRepository.addLog("DEBUG", "LOC send", "Location unsubscribe")
                sendTboxMessage(LOC_CODE, SELF_CODE, 0x05, byteArrayOf(0x00, 0x00, 0x00), false)
            }
            //TboxRepository.updateLocationSubscribed(value)
        }
    }

    private fun sendControlTboxApplication(app: String, cmd: String) {
        val appCode = when (app) {
            "APP" -> APP_CODE
            "MDC" -> MDC_CODE
            "SWD" -> SWD_CODE
            "LOC" -> LOC_CODE
            "CRT" -> CRT_CODE
            "NTM" -> NTM_CODE
            "GATE" -> GATE_CODE
            else -> return
        }
        val cmdCode = when (cmd) {
            "VERSION" -> 0x01.toByte()
            "SUSPEND" -> 0x02.toByte()
            "RESUME" -> 0x03.toByte()
            "STOP" -> 0x04.toByte()
            else -> return
        }
        scope.launch {
            TboxRepository.addLog("DEBUG", "$app send", cmd)
            sendTboxMessage(
                appCode,
                SELF_CODE,
                cmdCode,
                byteArrayOf(0x00, 0x00),
                false
            )
        }
    }

    private fun sendWidgetUpdate() {
        // Проверяем, есть ли активные виджеты
        if (!NetWidget.hasActiveWidgets(this) &&
            !ConWidget.hasActiveWidgets(this) &&
            !ConResWidget.hasActiveWidgets(this)
            ) {
            return
        }

        val intent = Intent(ACTION_UPDATE_WIDGET).apply {
            setPackage(this@BackgroundService.packageName)
            putExtra(EXTRA_SIGNAL_LEVEL, TboxRepository.netState.value.signalLevel)
            putExtra(EXTRA_NET_TYPE, TboxRepository.netState.value.netStatus)
            putExtra(EXTRA_TBOX_STATUS, TboxRepository.tboxConnected.value)
            putExtra(EXTRA_APN_STATUS, (TboxRepository.apnStatus.value))
            putExtra(EXTRA_THEME, TboxRepository.currentTheme.value)
            putExtra(EXTRA_WIDGET_SHOW_INDICATOR, widgetShowIndicator.value)
            putExtra(EXTRA_WIDGET_SHOW_LOC_INDICATOR, widgetShowLocIndicator.value)
            putExtra(EXTRA_LOC_SET_POSITION, GeoDisplayRepository.state.value.locateStatus)
            putExtra(EXTRA_LOC_TRUE_POSITION, TboxRepository.isLocValuesTrue.value)
            putExtra(EXTRA_LOC_RETAINING, GeoDisplayRepository.state.value.retaining)
        }
        try {
            sendBroadcast(intent)
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "Widget", "Failed to send broadcast")
            Log.e("Widget", "Failed to send broadcast", e)
        }
    }

    private fun cancelAllJobs() {
        clearStartingStuckWatchdog()
        listOf(
            infraBootstrapJob,
            serviceStartupJob,
            mainJob, periodicJob, apnJob, appCmdJob, crtCmdJob, ssmCmdJob,
            swdCmdJob, locCmdJob, apnCmdJob, sendATJob, humJob,
            modemModeJob, checkConnectionJob, tboxClientReconnectJob, versionsJob, generalStateBroadcastJob,
            settingsListenerJob, usageStatsFloatingHideJob, dataListenerJob, getSMSJob, mbCanDebugProbeJob,
            openMainActivityJob, bootOpenMainActivityJob, newYearGreetingJob,
        ).forEach { job ->
            job?.cancel()
        }
    }

    /**
     * Temporary: logs one line per interval with [MbCanEngineFacade.canGetVehicleParam] for several
     * [MBVehicleProperty] ids (see [MB_CAN_DEBUG_GET_PROPERTY_IDS]) and [MbCanEngineFacade.canGetAudioParam]
     * for [MB_CAN_DEBUG_GET_AUDIO_PROPERTY_IDS].
     */
    private suspend fun runMbCanDebugParameterProbeRound() {
        withContext(Dispatchers.IO) {
            when (val availability = MbCanEngineFacade.ensureInitialized()) {
                MbCanAvailability.Available -> {
                    val motionPart = MbCanEngineFacade.peekMbCanMotionDebugLine()
                    val parts = MB_CAN_DEBUG_GET_PROPERTY_IDS.map { (label, id) ->
                        val v = MbCanEngineFacade.canGetVehicleParam(id)
                        "$label(id=$id)=$v"
                    }
                    val audioParts = MB_CAN_DEBUG_GET_AUDIO_PROPERTY_IDS.map { (label, id) ->
                        val v = MbCanEngineFacade.canGetAudioParam(id)
                        "$label(id=$id)=$v"
                    }
                    MbCanDiagnostics.log(
                        "DEBUG",
                        "$motionPart | probeGet ${parts.joinToString(" | ")} | probeAudioGet ${audioParts.joinToString(" | ")}"
                    )
                }
                else -> {
                    MbCanDiagnostics.log("DEBUG", "probeGet skipped availability=$availability")
                }
            }
        }
    }

    private fun scheduleOpenMainActivity(delayMs: Long) {
        openMainActivityJob?.cancel()
        openMainActivityJob = scope.launch(exceptionHandler) {
            if (delayMs > 0) {
                delay(delayMs)
            }
            tryBringMainActivityToFront()
            delay(OPEN_MAIN_ACTIVITY_VERIFY_DELAY_MS)
            if (!MainActivityForegroundTracker.isMainActivityInForeground.value) {
                tryBringMainActivityToFront()
            }
        }
    }

    private suspend fun tryBringMainActivityToFront() {
        withContext(Dispatchers.Main) {
            try {
                MainActivityIntentHelper.bringToFront(this@BackgroundService)
            } catch (e: Exception) {
                Log.e("BackgroundService", "Open MainActivity failed", e)
                TboxRepository.addLog("ERROR", "UI", "Open MainActivity: ${e.message}")
            }
        }
    }

    /**
     * Runs (or resumes) the boot open-main episode when [MainScreenBootOpenStore] is pending.
     * Starts early after service kickoff / late BOOT_COMPLETED — not gated on TBox startup.
     */
    private suspend fun applyEspSoftApRouter(on: Boolean) {
        val ticket = espSoftApRouterGeneration.incrementAndGet()
        refreshCompanionApIdentity()
        if (!on) {
            HuSoftApRouter.clear()
            espCompanionManager?.sendApCfg(false, "", "", espPanelPort)
            EspCompanionRepository.setRouterError(null)
            EspCompanionRepository.setRouterBusy(false)
            return
        }
        if (settingsManager.headUnitCanModeFlow.first() != HeadUnitCanMode.Android9MbCan) {
            EspCompanionRepository.setRouterError("a9")
            return
        }
        EspCompanionRepository.setRouterBusy(true)
        EspCompanionRepository.setRouterError(null)
        espPanelPort = settingsManager.externalApiPortFlow.first()
            .coerceIn(ExternalApiConstants.MIN_PORT, ExternalApiConstants.MAX_PORT)
        val error = vad.dashing.tbox.adb.LocalhostAdbBootReady.runAttempts(
            shouldRetry = { code ->
                vad.dashing.tbox.adb.LocalhostAdbBootReady.isRetryableAdbErrorCode(code)
            },
            attempt = { HuSoftApRouter.prepare(this) },
        )
        if (ticket != espSoftApRouterGeneration.get()) return
        val push = HuSoftApRouter.current()
        if (push != null && (error == null || error == "band")) {
            espCompanionManager?.sendApCfg(true, push.ssid, push.password, espPanelPort)
        }
        if (error != null) {
            EspCompanionRepository.setRouterError(error)
            EspCompanionRepository.setRouterBusy(false)
            return
        }
        EspCompanionRepository.setRouterBusy(false)
    }

    private suspend fun refreshCompanionApIdentity() {
        val (ssid, psk) = settingsManager.ensureEspSoftApIdentity()
        espApSsid = ssid
        espApPsk = psk
        espCompanionManager?.setCompanionAp(ssid, psk)
    }

    private suspend fun pushCompanionApIdentity() {
        refreshCompanionApIdentity()
        if (!settingsManager.espSoftApRouterEnabledFlow.first()) return
        val push = HuSoftApRouter.current() ?: return
        espCompanionManager?.sendApCfg(true, push.ssid, push.password, espPanelPort)
    }

    private fun ensureBootOpenMainEpisode(forceRestart: Boolean) {
        if (!MainScreenBootOpenStore.isPending(this)) return
        if (!forceRestart && bootOpenMainActivityJob?.isActive == true) return
        bootOpenMainActivityJob?.cancel()
        bootOpenMainActivityJob = scope.launch(exceptionHandler) {
            runBootOpenMainEpisode()
        }
    }

    private suspend fun runBootOpenMainEpisode() {
        try {
            if (!MainScreenBootOpenStore.isPending(this@BackgroundService)) return
            val enabled = settingsManager.mainScreenOpenOnBootFlow.first()
            TboxRepository.addLog(
                "INFO",
                "Boot UI",
                "Read mainScreenOpenOnBoot=$enabled",
            )
            if (!enabled) {
                MainScreenBootOpenStore.clearPending(this@BackgroundService)
                TboxRepository.addLog("INFO", "Boot UI", "Open main on boot disabled; clear pending")
                return
            }
            val delaySeconds = settingsManager.mainScreenOpenOnBootDelaySecondsFlow.first()
            // Keep the user-configured delay inside the episode budget: pending deadline is
            // marked at BOOT_COMPLETED (+30 s only), so delays > 30 s would expire the episode
            // before the first attempt without this extension.
            MainScreenBootOpenStore.extendDeadlineTo(
                this@BackgroundService,
                MainScreenBootOpenPolicy.newDeadlineWithInitialDelayMs(delaySeconds * 1000L),
            )
            settingsManager.saveSelectedTab(SettingsManager.MAIN_SCREEN_TAB_KEY)
            val source = MainScreenBootOpenStore.sourceAction(this@BackgroundService)
                .ifBlank { "?" }
            TboxRepository.addLog(
                "INFO",
                "Boot UI",
                "Open main screen episode start (source: $source, delay: ${delaySeconds}s)",
            )
            if (delaySeconds > 0) {
                delay(delaySeconds * 1000L)
            }
            var attempt = 0
            while (
                currentCoroutineContext().isActive &&
                    MainScreenBootOpenStore.isPending(this@BackgroundService)
            ) {
                val deadline = MainScreenBootOpenStore.deadlineElapsedRealtimeMs(this@BackgroundService)
                if (MainScreenBootOpenPolicy.isEpisodeExpired(SystemClock.elapsedRealtime(), deadline)) {
                    MainScreenBootOpenStore.clearPending(this@BackgroundService)
                    TboxRepository.addLog("WARN", "Boot UI", "Open main screen episode expired")
                    return
                }
                if (MainActivityForegroundTracker.isMainActivityInForeground.value) {
                    MainScreenBootOpenStore.clearPending(this@BackgroundService)
                    TboxRepository.addLog("INFO", "Boot UI", "Main already foreground; done")
                    return
                }
                val gap = MainScreenBootOpenPolicy.delayBeforeAttemptMs(attempt)
                if (gap == null) {
                    // Schedule exhausted: keep probing until episode deadline.
                    delay(MainScreenBootOpenPolicy.RETRY_GAPS_MS.last())
                } else if (gap > 0L) {
                    delay(gap)
                }
                if (!MainScreenBootOpenStore.isPending(this@BackgroundService)) return
                if (MainScreenBootOpenPolicy.isEpisodeExpired(
                        SystemClock.elapsedRealtime(),
                        MainScreenBootOpenStore.deadlineElapsedRealtimeMs(this@BackgroundService),
                    )
                ) {
                    MainScreenBootOpenStore.clearPending(this@BackgroundService)
                    TboxRepository.addLog("WARN", "Boot UI", "Open main screen episode expired")
                    return
                }
                if (MainActivityForegroundTracker.isMainActivityInForeground.value) {
                    MainScreenBootOpenStore.clearPending(this@BackgroundService)
                    TboxRepository.addLog("INFO", "Boot UI", "Main already foreground; done")
                    return
                }
                tryBringMainActivityToFront()
                delay(MainScreenBootOpenPolicy.VERIFY_AFTER_LAUNCH_MS)
                if (MainActivityForegroundTracker.isMainActivityInForeground.value) {
                    MainScreenBootOpenStore.clearPending(this@BackgroundService)
                    TboxRepository.addLog(
                        "INFO",
                        "Boot UI",
                        "Open main screen ok (attempt ${attempt + 1})",
                    )
                    return
                }
                attempt++
                TboxRepository.addLog(
                    "INFO",
                    "Boot UI",
                    "Open main screen not foreground yet (attempt $attempt)",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("BackgroundService", "Open main screen after boot failed", e)
            TboxRepository.addLog("ERROR", "Boot UI", "Open main screen: ${e.message}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        vad.dashing.tbox.dcl.DclLauncherApiRepository.stop()
        vad.dashing.tbox.adb.AdbShutdownGate.markAppShuttingDown()
        vad.dashing.tbox.adb.AdbRepository.disconnect()

        vad.dashing.tbox.location.SimulatedLocationSourceLoss.reset()
        widgetButtonBindingCoordinator?.stop()
        widgetButtonBindingCoordinator = null
        automationEngine?.releaseInterests()
        automationEngine?.requestStop()
        automationEngine = null
        phoneDirectServer?.stop()
        phoneDirectServer = null
        externalApiController?.stop()
        ExternalApiControllerHolder.unregister()
        externalApiController = null
        broadcastSender.stopListeners()
        broadcastSender.clearSubscribers()

        // Flush mock last-good fix before tearing down the service scope work.
        stopMockLocationJob()
        wheelPulseFeatureWatchJob?.cancel()
        wheelPulseFeatureWatchJob = null
        stopWheelPulseCollection()
        stopConstantDrAutoCalibJob()
        stopWifiModemPoller()
        stopHuInternetMonitor()
        OemOverlayAppMonitor.stop()
        vad.dashing.tbox.location.GeoDebugLogRecorder.stop(auto = false)
        vad.dashing.tbox.esp.CompanionProtocolLogRecorder.stop(auto = false)
        vad.dashing.tbox.drsensor.DrSensorRepository.stop()

        // Independent of [job]: unbind must finish even if we cancel the service scope next.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(2_000L) {
                    UniversalCanRepository.unbind()
                }
            } catch (e: Exception) {
                MbCanDiagnostics.log("ERROR", "onDestroy mbCAN unbind failed: ${e.message}")
            }
        }
        MbCanDiagnostics.setDeepEnabled(false)
        MbCanDiagnostics.setEnabled(false)
        Android10VhalRepository.stopDeepDiagnosticsAsync()
        MbCanEngineFacade.setCfgCmdDeepDiagnosticListener(null)
        cancelAllJobs()
        job.cancel()
        disconnectTboxClient()
        packetProcessingDispatcher.close()

        isRunning = false

        try {
            unregisterReceiver(broadcastReceiver)
            Log.d("Background Service", "TboxBroadcastReceiver unregistered")
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "Background Service", "Failed to unregister TboxBroadcastReceiver")
            Log.e("Background Service", "Failed to unregister TboxBroadcastReceiver", e)
        }

        try {
            themeObserver?.stopObserving()
            HeadUnitDayNightRepository.persistFollowSystem = null
            HeadUnitDayNightRepository.persistAppLocalTheme = null
            HeadUnitDayNightRepository.applyThemeObserverFollowMode = null
            HeadUnitDayNightRepository.applyThemeObserverManualTheme = null
            Log.d("Theme Service", "Service destroyed")
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "Theme Service", "Error during service destruction")
            Log.e("Theme Service", "Error during service destruction", e)
        }

        ScreensaverOverlayController.onHostDisconnected()
        AmbientEffectOverlayController.onHostDisconnected()
        NewYearGreetingOverlayController.hide("service destroyed")
        TouchCapturingOverlayFailClosed.failClosedRegistered("BackgroundService destroyed")
        if (overlayControllerLazy.isInitialized()) {
            overlayController.onDestroy()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun sendTboxMessage(
                                       tid: Byte,
                                       sid: Byte,
                                       cmd: Byte,
                                       msg: ByteArray,
                                       needLog: Boolean = true): Boolean {
        try {
            val client = tBoxClient ?: run {
                TboxRepository.addLog("ERROR", "TBox Proxy", "Client is not initialized")
                return false
            }

            var data = fillHeader(msg.size, tid, sid, cmd) + msg
            val checkSum = xorSum(data)
            data += checkSum
            sendRawMessageMutex.withLock {
                // Re-check under lock: reconnect may have replaced the client.
                val live = tBoxClient
                if (live == null || live !== client) {
                    TboxRepository.addLog("ERROR", "TBox Proxy", "Client replaced during send")
                    return false
                }
                withTimeout(1000) {
                    live.sendRawMessage(data)
                }
            }

            if (needLog) {
                TboxRepository.addLog("DEBUG", "Proxy message send", toHexString(data))
            }

            return true
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "Proxy message send", "Error send message")
            Log.e("TBox Proxy", "Error sending message through proxy", e)
            return false
        }
    }

    private fun responseWork(receivePacket: DatagramPacket) {
        if (!tripsFromDiskReady.get()) {
            return
        }
        val fromAddress = receivePacket.address.hostAddress
        val fromPort = receivePacket.port
        if (!checkPacket(receivePacket.data)) {
            TboxRepository.addLog("ERROR", "TBox proxy response",
                "Unknown data received from $fromAddress:$fromPort: \" +\n" +
                        toHexString(receivePacket.data))
            return
        }
        val dataLength = extractDataLength(receivePacket.data)
        if (!checkLength(receivePacket.data, dataLength)) {
            TboxRepository.addLog("ERROR", "TBox proxy response",
                "Error data length ${receivePacket.data.size-14} < $dataLength " +
                        "received from $fromAddress:$fromPort: " +
                        toHexString(receivePacket.data))
            return
        }
        val receivedData = extractData(receivePacket.data, dataLength)
        if (receivedData.contentEquals(ByteArray(0))) {
            TboxRepository.addLog(
                "ERROR", "TBox proxy response",
                "Checksum error or no data received from $fromAddress:$fromPort: " +
                        toHexString(receivePacket.data))
            return
        }
        val tid = receivePacket.data[9]
        val tids = String.format("%02X", tid)
        val tidName:String
        val sid = receivePacket.data[8]
        val sids = String.format("%02X", sid)
        val cmd = receivePacket.data[12]
        val cmds = String.format("%02X", cmd)
        var needEndLog = true

        when (tid) {
            MDC_CODE -> {
                tidName = "MDC"
                try {
                    when (cmd) {
                        0x81.toByte() -> {
                            needEndLog = !ansVersion(tidName, receivedData)
                            TboxRepository.updateTboxMdcStoped(false)
                            TboxRepository.updateTboxMdcVersionAnswer(true)
                        }

                        0x82.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                            TboxRepository.updateTboxMdcSuspended(true)
                        }

                        0x83.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                            TboxRepository.updateTboxMdcSuspended(false)
                            TboxRepository.updateTboxMdcStoped(false)
                        }

                        0x84.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                            TboxRepository.updateTboxMdcStoped(true)
                        }

                        0x87.toByte() -> {
                            needEndLog = !ansMDCNetState(receivedData)
                        }

                        0x8E.toByte() -> {
                            needEndLog = !ansATcmd(receivedData)
                        }

                        0x90.toByte() -> {
                            needEndLog = !ansMDCAPNManage(receivedData)
                        }

                        0x91.toByte() -> {
                            needEndLog = !ansMDCAPNState(receivedData)
                        }

                        else -> {
                            TboxRepository.addLog(
                                "ERROR", "$tidName response", "Unknown message from $tidName"
                            )
                        }
                    }
                } catch (e: Exception) {
                    TboxRepository.addLog("ERROR", "$tidName response", "$e")
                }
            }
            APP_CODE -> {
                tidName = "APP"
                try {
                    when (cmd) {
                        0x81.toByte() -> {
                            needEndLog = !ansVersion(tidName, receivedData)
                            TboxRepository.updateTboxAppStoped(false)
                            TboxRepository.updateTboxAppVersionAnswer(true)
                        }
                        0x82.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                            TboxRepository.updateTboxAppSuspended(true)
                        }
                        0x83.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                            TboxRepository.updateTboxAppSuspended(false)
                            TboxRepository.updateTboxAppStoped(false)
                        }
                        0x84.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                            TboxRepository.updateTboxAppStoped(true)
                        }
                        else -> {
                            TboxRepository.addLog("ERROR", "$tidName response", "Unknown message from $tidName")
                        }
                    }
                } catch (e: Exception) {
                    TboxRepository.addLog("ERROR", "$tidName response", "$e")
                }
            }
            SWD_CODE -> {
                tidName = "SWD"
                try {
                    when (cmd) {
                        0x81.toByte() -> {
                            needEndLog = !ansVersion(tidName, receivedData)
                        }
                        0x82.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                            TboxRepository.updateTboxSwdSuspended(true)
                        }
                        0x83.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                            TboxRepository.updateTboxSwdSuspended(false)
                        }
                        0x84.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                        }
                        0x87.toByte() -> {
                            if (receivedData.contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00))) {
                                TboxRepository.addLog("INFO", "$tidName response", "Command PreventRestart complete")
                                TboxRepository.updatePreventRestartSend(true)
                                needEndLog = false
                            } else {
                                TboxRepository.addLog("ERROR", "$tidName response", "Command PreventRestart not complete")
                            }
                        }
                        else -> {
                            TboxRepository.addLog("ERROR", "$tidName response", "Unknown message from $tidName")
                        }
                    }
                } catch (e: Exception) {
                    TboxRepository.addLog("ERROR", "$tidName response", "$e")
                }
            }
            CRT_CODE -> {
                tidName = "CRT"
                CrtCommandTrace.onResponse(cmd.toInt(), receivedData)
                try {
                    when (cmd) {
                        0x81.toByte() -> {
                            needEndLog = !ansVersion(tidName, receivedData)
                        }
                        0x82.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                        }
                        0x83.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                        }
                        0x84.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                        }
                        0x90.toByte() -> {
                            needEndLog = !ansCRTPowVol(receivedData)
                        }
                        0x92.toByte() -> {
                            needEndLog = !ansCRTDidData(receivedData)
                        }
                        0x94.toByte() -> {
                            needEndLog = !ansCRTHdmData(receivedData)
                        }
                        0x95.toByte() -> {
                            needEndLog = !ansCRTCanFrame(receivedData)
                        }
                        0x96.toByte() -> {
                            needEndLog = !ansCRTCycleSignal(receivedData)
                        }

                        else -> {
                            TboxRepository.addLog("ERROR", "$tidName response", "Unknown message from $tidName")
                        }
                    }
                } catch (e: Exception) {
                    TboxRepository.addLog("ERROR", "$tidName response", "$e")
                }
            }
            LOC_CODE -> {
                tidName = "LOC"
                try {
                    when (cmd) {
                        0x81.toByte() -> {
                            needEndLog = !ansVersion(tidName, receivedData)
                        }
                        0x82.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                            TboxRepository.updateTboxLocSuspended(true)
                        }
                        0x83.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                            TboxRepository.updateTboxLocSuspended(false)
                            // After RESUME (manual, auto-suspend off, or source→TBox),
                            // re-arm LOC push when TBox is the GNSS source.
                            if (vad.dashing.tbox.location.LocSubscribePolicy.shouldSubscribeAfterLocResume(
                                    wantTboxLoc = getLocData.value,
                                    autoSuspendLoc = autoSuspendTboxLoc.value,
                                )
                            ) {
                                locSubscribe(true)
                            }
                        }
                        0x84.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                        }
                        0x85.toByte() -> {
                            needEndLog = !ansLOCValues(receivedData)
                        }
                        else -> {
                            TboxRepository.addLog(
                                "ERROR", "$tidName response", "Unknown message from $tidName"
                            )
                        }
                    }
                } catch (e: Exception) {
                    TboxRepository.addLog("ERROR", "$tidName response", "$e")
                }
            }
            GATE_CODE -> {
                tidName = "GATE"
                try {
                    when (cmd) {
                        0x81.toByte() -> {
                            needEndLog = !ansVersion(tidName, receivedData, false)
                        }
                        0x82.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                        }
                        0x83.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                        }
                        0x84.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                        }
                        else -> {
                            TboxRepository.addLog("ERROR", "$tidName response", "Unknown message from $tidName")
                        }
                    }
                } catch (e: Exception) {
                    TboxRepository.addLog("ERROR", "$tidName response", "$e")
                }
            }
            UDA_CODE -> {
                tidName = "UDA"
                try {
                    when (cmd) {
                        UdaProtocol.RSP_VERSION -> {
                            needEndLog = !ansVersion(tidName, receivedData, requireStatusPrefix = false)
                        }
                        UdaProtocol.RSP_DIAG_REQ -> {
                            onUdaDiagAck(receivedData)
                            needEndLog = false
                        }
                        UdaProtocol.RSP_DIAG_REPORT -> {
                            onUdaDiagReport(receivedData)
                            needEndLog = false
                        }
                        UdaProtocol.RSP_DIAG_RESULT, UdaProtocol.RSP_PROCESS_INFO -> {
                            val previewLen = minOf(64, receivedData.size)
                            TboxRepository.addLog(
                                "INFO",
                                "UDA response",
                                "DiagResult/Process cmd=0x${(cmd.toInt() and 0xFF).toString(16)} len=${receivedData.size}: ${toHexString(receivedData.copyOfRange(0, previewLen))}",
                            )
                            UdaUdsProbeTrace.onPacket(cmd.toInt(), receivedData)
                            needEndLog = false
                        }
                        UdaProtocol.RSP_ABORT_REQ -> {
                            TboxRepository.addLog(
                                "INFO",
                                "UDA response",
                                "Abort ack: ${toHexString(receivedData)}",
                            )
                            needEndLog = false
                        }
                        0x82.toByte(), 0x83.toByte(), 0x84.toByte() -> {
                            needEndLog = !ansAppControl(tidName, cmd, receivedData)
                        }
                        else -> {
                            TboxRepository.addLog(
                                "WARN",
                                "$tidName response",
                                "Unhandled CMD 0x${(cmd.toInt() and 0xFF).toString(16)}: ${toHexString(receivedData)}",
                            )
                            UdaUdsProbeTrace.onPacket(cmd.toInt(), receivedData)
                        }
                    }
                } catch (e: Exception) {
                    TboxRepository.addLog("ERROR", "$tidName response", "$e")
                }
            }
            else -> {
                tidName = "unknown"
                TboxRepository.addLog("ERROR", "TBox proxy response",
                    "Unknown TID 0x$tids")
            }
        }
        if (needEndLog) {
            TboxRepository.addLog(
                "DEBUG", "TBox proxy response",
                "Received from $fromAddress:$fromPort: TID: 0x$tids ($tidName), " +
                        "SID: 0x$sids, CMD: 0x$cmds - " +
                        toHexString(receivedData)
            )
        }
    }

    private fun ansMDCNetState(data: ByteArray): Boolean {
        TboxRepository.addLog("DEBUG", "MDC response", "Get network state")
        if (isWifiModemNetSource()) {
            // Net sinks are owned by WifiModemPoller — ignore TBox MDC net payloads.
            return true
        }
        if (data.size >= 4 && data.copyOfRange(0, 4)
                .contentEquals(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        ) {
            // Error reply is not silence — reset miss counter (audit M3).
            netUpdateCount = 0
            TboxRepository.addLog("ERROR", "MDC response", "Error check network state")
            return false
        }
        else if (data.size >= 4 && data.copyOfRange(0, 4)
                .contentEquals(byteArrayOf(0xF4.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        ) {
            netUpdateCount = 0
            TboxRepository.addLog("ERROR", "MDC response", "Error check network state - state not correct")
            return false
        }
        else if (data.size >= 4 && data.copyOfRange(0, 4)
                .contentEquals(byteArrayOf(0xF5.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        ) {
            netUpdateCount = 0
            TboxRepository.addLog("ERROR", "MDC response", "Error check network state - subscribe type not correct")
            return false
        }

        if (data.size < 8) {
            // Short frame: count as a reply for silence, but do not invent defaults (audit M3).
            netUpdateCount = 0
            TboxRepository.addLog("WARN", "MDC response", "Short network state frame (${data.size} B)")
            return false
        }

        var csq = 99
        var signalLevel = 0
        var regStatus = "-"
        var simStatus = "-"
        var netStatus = "-"
        regStatus = if (data[4].toInt() == 0) {
            ModemStatusCodes.REG_NONE
        } else if (data[4].toInt() == 1) {
            ModemStatusCodes.REG_HOME
        } else if (data[4].toInt() == 2) {
            ModemStatusCodes.REG_SEARCHING
        } else if (data[4].toInt() == 3) {
            ModemStatusCodes.REG_DENIED
        } else if (data[4].toInt() == 5) {
            ModemStatusCodes.REG_ROAMING
        } else {
            "${data[4]}"
        }

        csq = if (data[5] == 0x99.toByte()) {
            99
        } else {
            data[5].toInt()
        }
        signalLevel = getSignalLevel(csq)

        simStatus = if (data[6].toInt() == 0) {
            ModemStatusCodes.SIM_NONE
        } else if (data[6].toInt() == 1) {
            ModemStatusCodes.SIM_READY
        } else if (data[6].toInt() == 2) {
            ModemStatusCodes.SIM_PIN
        } else if (data[6].toInt() == 3) {
            ModemStatusCodes.SIM_ERROR
        } else {
            "${data[6]}"
        }

        netStatus = if (data[7].toInt() == 0) {
            "-"
        } else if (data[7].toInt() == 2) {
            "2G"
        } else if (data[7].toInt() == 3) {
            "3G"
        } else if (data[7].toInt() == 4) {
            "4G"
        } else if (data[7].toInt() == 7) {
            ModemStatusCodes.NET_NONE
        } else {
            "${data[7]}"
        }
        if (
            TboxRepository.netState.value.csq != csq
            || TboxRepository.netState.value.signalLevel != signalLevel
            || TboxRepository.netState.value.netStatus != netStatus
            || TboxRepository.netState.value.regStatus != regStatus
            || TboxRepository.netState.value.simStatus != simStatus
            ) {
            val connectionChangeTime = if (TboxRepository.netState.value.regStatus != regStatus) {
                Date()
            } else {
                TboxRepository.netState.value.connectionChangeTime
            }
            TboxRepository.updateNetState(NetState(
                csq = csq,
                signalLevel = signalLevel,
                netStatus = netStatus,
                regStatus = regStatus,
                simStatus = simStatus,
                connectionChangeTime = connectionChangeTime
                ))
        }

        netUpdateCount = 0
        netSilenceClearArmed = true
        if (!ModemStatusCodes.isRegistered(TboxRepository.netState.value.regStatus)) {
            TboxRepository.updateAPNState(APNState())
            TboxRepository.updateAPN2State(APNState())
            TboxRepository.updateAPNStatus(false)
            apnCheck = false
        }
        else {
            apnCheck = true
        }

        var imei = "-"
        var iccid = "-"
        var imsi = "-"
        var operator = "-"
        if (data.size >= 67) {
            imei = String(data, 52, 15, Charsets.UTF_8)
            iccid = String(data, 8, 20, Charsets.UTF_8)
            imsi = String(data, 29, 15, Charsets.UTF_8)
            operator = CsnOperatorResolver.getOperatorName(
                String(data, 45, 3, Charsets.UTF_8),
                String(data, 49, 2, Charsets.UTF_8)
            )
        }
        if (
            TboxRepository.netValues.value.imei != imei
            || TboxRepository.netValues.value.iccid != iccid
            || TboxRepository.netValues.value.imsi != imsi
            || TboxRepository.netValues.value.operator != operator
            ) {
            TboxRepository.updateNetValues(
                NetValues(
                    imei = imei,
                    iccid = iccid,
                    imsi = imsi,
                    operator = operator
                )
            )
        }
        return true
    }

    private fun getSignalLevel(csq: Int): Int {
        return when (csq) {
            in 1..10 -> 1
            in 11..16 -> 2
            in 17..24 -> 3
            in 25..32 -> 4
            else -> 0
        }
    }

    private fun ansMDCAPNManage(data: ByteArray): Boolean {
        TboxRepository.addLog("DEBUG", "MDC response", "Get APN manage response")
        if (data.copyOfRange(0, 4)
                .contentEquals(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        ) {
            TboxRepository.addLog("ERROR", "MDC APN Manage response", "Error APN manage")
            return false
        }
        else if (data.copyOfRange(0, 4)
                .contentEquals(byteArrayOf(0xF4.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        ) {
            TboxRepository.addLog("ERROR", "MDC APN Manage response", "The operation is not permitted in the current APN state")
            return false
        }
        else if (data.copyOfRange(0, 4)
                .contentEquals(byteArrayOf(0xF5.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        ) {
            TboxRepository.addLog("ERROR", "MDC APN Manage response", "Invalid APN channel number")
            return false
        }
        else if (data.copyOfRange(0, 4)
                .contentEquals(byteArrayOf(0, 0, 0, 0))
        ) {
            TboxRepository.addLog("DEBUG", "MDC APN Manage response", "APN command completed")
        }
        return true
    }

    private fun ansMDCAPNState(data: ByteArray): Boolean {
        TboxRepository.addLog("DEBUG", "MDC response", "Get APN state")
        if (isWifiModemNetSource()) {
            return true
        }
        if (data.size >= 4 && data.copyOfRange(0, 4)
                .contentEquals(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        ) {
            // Error reply is not silence — reset miss counters (audit M3).
            apn1UpdateCount = 0
            apn2UpdateCount = 0
            TboxRepository.addLog("ERROR", "MDC APN State response", "APN state check error")
            return false
        }

        if (data.size < 103) {
            apn1UpdateCount = 0
            apn2UpdateCount = 0
            TboxRepository.addLog("WARN", "MDC APN State response", "Short APN state frame (${data.size} B)")
            return false
        }

        val apnStatus: Boolean? = data[6] == 0x01.toByte()
        val apnType = String(data, 7, 32, Charsets.UTF_8)
        val apnIP = String(data, 39, 15, Charsets.UTF_8)
        val apnGate = String(data, 87, 15, Charsets.UTF_8)
        val apnDNS1 = String(data, 55, 15, Charsets.UTF_8)
        val apnDNS2 = String(data, 71, 15, Charsets.UTF_8)
        if (data[4] == 0x00.toByte()) {
            if (
                TboxRepository.apnState.value.apnIP != apnIP
                || TboxRepository.apnState.value.apnStatus != apnStatus
                || TboxRepository.apnState.value.apnType != apnType
                || TboxRepository.apnState.value.apnGate != apnGate
                || TboxRepository.apnState.value.apnDNS1 != apnDNS1
                || TboxRepository.apnState.value.apnDNS2 != apnDNS2
            ) {
                TboxRepository.updateAPNState(
                    APNState(
                        apnIP = apnIP,
                        apnStatus = apnStatus,
                        apnType = apnType,
                        apnGate = apnGate,
                        apnDNS1 = apnDNS1,
                        apnDNS2 = apnDNS2,
                        changeTime = Date()
                    )
                )
            }
            apn1UpdateCount = 0
            apn1SilenceClearArmed = true
        }
        else if (data[4] == 0x01.toByte()) {
            if (
                TboxRepository.apn2State.value.apnIP != apnIP
                || TboxRepository.apn2State.value.apnStatus != apnStatus
                || TboxRepository.apn2State.value.apnType != apnType
                || TboxRepository.apn2State.value.apnGate != apnGate
                || TboxRepository.apn2State.value.apnDNS1 != apnDNS1
                || TboxRepository.apn2State.value.apnDNS2 != apnDNS2
            ) {
                TboxRepository.updateAPN2State(
                    APNState(
                        apnIP = apnIP,
                        apnStatus = apnStatus,
                        apnType = apnType,
                        apnGate = apnGate,
                        apnDNS1 = apnDNS1,
                        apnDNS2 = apnDNS2,
                        changeTime = Date()
                    )
                )
            }
            apn2UpdateCount = 0
            apn2SilenceClearArmed = true
        }
        return true
    }

    private fun ansATcmd(data: ByteArray): Boolean {
        if (data.copyOfRange(0, 4).contentEquals(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        ) {
            TboxRepository.addLog("ERROR", "MDC AT response", "Error sending AT command")
            TboxRepository.addATLog("Receive: ERROR")
            return false
        }
        val ans = try {
            String(data.copyOfRange(10, data.size), charset = Charsets.UTF_8).trimEnd()
        } catch (_: Exception) {
            toHexString(data.copyOfRange(10, data.size))
        }

        TboxRepository.addATLog("Receive: $ans")

        if ("ERROR" in ans) {
            TboxRepository.addLog("ERROR", "MDC AT response", "AT command error: $ans")
        } else {
            TboxRepository.addLog("DEBUG", "MDC AT response", "AT command answer: $ans")
        }

        if ("+CFUN: 0" in ans || ("AT+CFUN=0" in ans && "OK" in ans)) {
            TboxRepository.updateModemStatus(0)
        } else if ("+CFUN: 1" in ans || ("AT+CFUN=1" in ans && "OK" in ans)) {
            TboxRepository.updateModemStatus(1)
        } else if ("+CFUN: 4" in ans || ("AT+CFUN=4" in ans && "OK" in ans)) {
            TboxRepository.updateModemStatus(4)
        } else if ("+CMGR: \"REC" in ans && "OK" in ans) {
            val ansList = ans.split("\n")
            if (ansList.size >= 4) {
                val messageNumber = try {
                    ansList[0].split("=")[1].trim().toInt()
                } catch (_: Exception) {
                    -1
                }
                val infoList = ansList[1].replace("\"", "").split(",")
                val from: String
                val dateTime: String
                if (infoList.size >= 4) {
                    from = try {
                        decodeFlexibleUcs2(infoList[1])
                    } catch (_: Exception) {
                        "n/a"
                    }
                    dateTime = "${infoList[3]} ${infoList[4]}"
                } else {
                    from = "?"
                    dateTime = "?"
                }

                val message = try {
                    decodeFlexibleUcs2(ansList[2])
                } catch (_: Exception){
                    "?"
                }

                TboxRepository.addATLog("SMS $messageNumber from ($from) $dateTime: $message")
            } else {
                TboxRepository.addATLog(toHexString(data.copyOfRange(10, data.size)))
            }
        } else if ("at+cmgr=" in ans.lowercase() && "ERROR" in ans){
            isLastSMS = true
        }

        return "ERROR" !in ans
    }

    fun decodeFlexibleUcs2(hexString: String, littleEndian: Boolean = false): String {
        return try {
            val cleanHex = hexString.replace(Regex("[^0-9a-fA-F]"), "")

            val bytes = cleanHex.chunked(2)
                .mapNotNull { hexPair ->
                    try {
                        if (hexPair.length == 2) hexPair.toInt(16).toByte() else null
                    } catch (_: NumberFormatException) {
                        null
                    }
                }
                .toByteArray()

            if (bytes.isEmpty()) return ""

            String(bytes, if (littleEndian) Charsets.UTF_16LE else Charsets.UTF_16BE)
        } catch (_: Exception) {
            // В случае любой ошибки возвращаем пустую строку
            ""
        }
    }

    private fun ansCRTPowVol(data: ByteArray): Boolean {
        if (!data.copyOfRange(0, 4).contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00))) {
            TboxRepository.addLog("ERROR", "CRT response", "Error power voltages info")
            return false
        }
        if (data.size >= 10) {
            val buffer = ByteBuffer.wrap(data.copyOfRange(4, 10)).order(ByteOrder.LITTLE_ENDIAN)

            val rawVoltage1 = buffer.short.toInt() and 0xFFFF
            val voltage1 = rawVoltage1.toFloat() / 1000f

            val rawVoltage2 = buffer.short.toInt() and 0xFFFF
            val voltage2 = rawVoltage2.toFloat() / 1000f

            val rawVoltage3 = buffer.short.toInt() and 0xFFFF
            val voltage3 = rawVoltage3.toFloat() / 1000f

            TboxRepository.updateVoltages(VoltagesState(
                voltage1,
                voltage2,
                voltage3,
                updateTime = Date()
            ))
            TboxRepository.addLog("DEBUG", "CRT response",
                "Get power voltages: $voltage1 V, $voltage2 V, $voltage3 V")
            return true
        }
        return false
    }

    private fun ansCRTCanFrame(data: ByteArray): Boolean {
        if (!data.copyOfRange(0, 4).contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00))) {
            TboxRepository.addLog("ERROR", "CRT response", "Error CAN Frame")
            return false
        }
        try {
            CanFramesProcess.process(data, canDataSaveCount.value,
                TirePressureDomain.pressureNullDebounceMs(wheelPressurePersistAcrossStopsSetting.value))
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "CRT response",
                "Error get CAN Frame: $e")
            return false
        }
        return true
    }

    private fun ansCRTCycleSignal(data: ByteArray): Boolean {
        if (!data.copyOfRange(0, 4).contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00))) {
            TboxRepository.addLog("ERROR", "CRT response", "Error Cycle signal data")
            return false
        }
        try {
            TboxRepository.updateCycleSignalTime()
            val rawValue = data.copyOfRange(4, data.size)
            //TboxRepository.addLog("DEBUG", "CRT response",
            //    "Get Cycle signal: ${toHexString(rawValue)}")
            TboxRepository.addLog("DEBUG", "CRT response",
                "Get Cycle signal: ${rawValue.size} bytes")
            if (rawValue.size >= 346) {
                val offset = if (rawValue.size == 346) {
                    -4
                } else {
                    0
                }
                with(CycleDataRepository) {
                    updateVoltage(rawValue.copyOfRange(1, 3).toFloat("UINT16_LE") / 1000f)
                    updateOdometer(rawValue.copyOfRange(9 + offset, 13 + offset).toFloat("UINT32_LE").toUInt())

                    // Давления
                    listOf(21, 22, 23, 24).forEachIndexed { index, byteIndex ->
                        val wheelPressure = if (rawValue[byteIndex + offset] != 0xFF.toByte()) {
                            rawValue[byteIndex + offset].toUInt().toFloat() / 36f
                        } else {
                            null
                        }
                        when (index) {
                            0 -> updatePressure1(wheelPressure)
                            1 -> updatePressure2(wheelPressure)
                            2 -> updatePressure3(wheelPressure)
                            3 -> updatePressure4(wheelPressure)
                        }
                    }

                    updateCarSpeed(rawValue.copyOfRange(28 + offset, 30 + offset).toFloat("UINT16_LE") / 16f)
                    updateLateralAcceleration(rawValue.copyOfRange(30 + offset, 32 + offset).toFloat("UINT16_LE") / 1000f - 2f)
                    updateLongitudinalAcceleration(rawValue.copyOfRange(32 + offset, 34 + offset).toFloat("UINT16_LE") / 1000f - 2f)
                    updateEngineRPM(rawValue.copyOfRange(36 + offset, 38 + offset).toFloat("UINT16_LE") / 4f)

                    // Скорости колес
                    listOf(103 to 105, 106 to 108, 109 to 111, 112 to 114).forEachIndexed { index, (start, end) ->
                        val wheelSpeed = rawValue.copyOfRange(start + offset, end + offset).toFloat("UINT16_LE")
                        when (index) {
                            0 -> updateSpeed1(wheelSpeed)
                            1 -> updateSpeed2(wheelSpeed)
                            2 -> updateSpeed3(wheelSpeed)
                            3 -> updateSpeed4(wheelSpeed)
                        }
                    }

                    // Температуры колес
                    listOf(240, 242, 249, 252).forEachIndexed { index, byteIndex ->
                        val wheelTemperature = rawValue[byteIndex + offset].toUInt().toFloat()
                        when (index) {
                            0 -> {
                                if (rawValue[239 + offset].toInt() == 1) {
                                    updateTemperature1(wheelTemperature)
                                } else {
                                    updateTemperature1(null)
                                }
                            }
                            1 -> {
                                if (rawValue[243 + offset].toInt() == 1) {
                                    updateTemperature2(wheelTemperature)
                                } else {
                                    updateTemperature2(null)
                                }
                            }
                            2 -> {
                                if (rawValue[250 + offset].toInt() == 1) {
                                    updateTemperature3(wheelTemperature)
                                } else {
                                    updateTemperature3(null)
                                }
                            }
                            3 -> {
                                if (rawValue[253 + offset].toInt() == 1) {
                                    updateTemperature4(wheelTemperature)
                                } else {
                                    updateTemperature4(null)
                                }
                            }
                        }
                    }

                    updateYawRate(rawValue.copyOfRange(135 + offset, 137 + offset).toFloat("UINT16_LE") / 100f - 180f)
                }
            }
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "CRT response",
                "Error get Cycle signal: $e")
            return false
        }
        return true
    }

    private fun ansCRTDidData(data: ByteArray): Boolean {
        if (!data.copyOfRange(0, 4).contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00))) {
            TboxRepository.addLog("ERROR", "CRT response", "Error DID data")
            return false
        }
        if (data.size >= 7) {
            if (data[4] == 0x01.toByte()) {
                val value = try {
                    String(data.copyOfRange(6, data.size), charset = Charsets.UTF_8).trimEnd()
                } catch (_: Exception) {
                    ""
                }
                TboxRepository.addDidDataCSV(
                    toHexString(byteArrayOf(data[5])),
                    toHexString(data.copyOfRange(6, data.size)),
                    value)

                if (data[5] == 0x04.toByte()) {
                    val sw =
                        String(data.copyOfRange(6, data.size), charset = Charsets.UTF_8).trimEnd()
                    TboxRepository.addLog("DEBUG", "CRT response", "Version SW: $sw")
                    scope.launch {
                        settingsManager.saveCustomString("sw_version", sw)
                    }
                    return true
                } else if (data[5] == 0x05.toByte()) {
                    toHexString(byteArrayOf(data[5]))
                    val hw =
                        String(data.copyOfRange(6, data.size), charset = Charsets.UTF_8).trimEnd()
                    TboxRepository.addLog("DEBUG", "CRT response", "Version HW: $hw")
                    scope.launch {
                        settingsManager.saveCustomString("hw_version", hw)
                    }
                    return true
                } else if (data[5] == 0x0F.toByte()) {
                    toHexString(byteArrayOf(data[5]))
                    val vin =
                        String(data.copyOfRange(6, data.size), charset = Charsets.UTF_8).trimEnd()
                    TboxRepository.addLog("DEBUG", "CRT response", "VIN code: $vin")
                    scope.launch {
                        settingsManager.saveCustomString("vin_code", vin)
                    }
                    return true
                } else if (data[5] == 0x82.toByte()) {
                    return ansLOCValues(data)
                }
            }
        }
        TboxRepository.addLog("DEBUG", "CRT response",
            "Get DID data: ${toHexString(data)}")
        return true
    }

    private fun ansCRTHdmData(data: ByteArray): Boolean {
        if (!data.copyOfRange(0, 4).contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00))) {
            TboxRepository.addLog("ERROR", "CRT response", "Error HDM data")
            return false
        }
        if (data.size >= 7) {
            val buffer = ByteBuffer.wrap(data.copyOfRange(4, 7)).order(ByteOrder.LITTLE_ENDIAN)

            val isPower = buffer.get().toInt() and 0xFF != 0
            val isIgnition = buffer.get().toInt() and 0xFF != 0
            val isCan = buffer.get().toInt() and 0xFF != 0

            TboxRepository.updateHdm(HdmData(isPower, isIgnition, isCan))
            TboxRepository.addLog("DEBUG", "CRT response",
                "Get HDM data: $isPower, $isIgnition, $isCan")
        } else {
            TboxRepository.addLog("WARN", "CRT response",
                "No HDM data")
            return false
        }
        return true
    }

    private fun ansVersion(
        app: String,
        data: ByteArray,
        needSaveSettings: Boolean = true,
        requireStatusPrefix: Boolean = true,
    ): Boolean {
        val version = if (requireStatusPrefix) {
            if (data.size < 4 || !data.copyOfRange(0, 4).contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00))) {
                TboxRepository.addLog("ERROR", "$app response", "Error version info")
                return false
            }
            String(data.copyOfRange(4, data.size), charset = Charsets.UTF_8).trimEnd()
        } else {
            UdaProtocol.parseVersionPayload(data) ?: run {
                TboxRepository.addLog("ERROR", "$app response", "Error version info")
                return false
            }
        }
        if (app == "GATE") {
            TboxRepository.updateGateVersion(version)
        }
        if (needSaveSettings) {
            scope.launch {
                settingsManager.saveCustomString("${app.lowercase()}_version", version)
            }
        }
        TboxRepository.addLog("DEBUG", "$app response", "Version info: $version")
        return true
    }

    private fun ansAppControl(app: String, cmd: Byte, data: ByteArray): Boolean {
        when (cmd) {
            0x82.toByte() -> {
                if (data.contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00)) || data.contentEquals(byteArrayOf(0x01))) {
                    TboxRepository.addLog("INFO", "$app response", "Command SUSPEND complete")
                    return true
                } else {
                    TboxRepository.addLog(
                        "ERROR",
                        "$app response",
                        "Command SUSPEND not complete"
                    )
                    return false
                }
            }
            0x83.toByte() -> {
                if (data.contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00)) || data.contentEquals(byteArrayOf(0x01))) {
                    TboxRepository.addLog("INFO", "$app response", "Command RESUME complete")
                    return true
                } else {
                    TboxRepository.addLog(
                        "ERROR",
                        "$app response",
                        "Command RESUME not complete"
                    )
                    return false
                }
            }
            0x84.toByte() -> {
                if (data.contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00))) {
                    TboxRepository.addLog("INFO", "$app response", "Command STOP complete")
                    return true
                } else {
                    TboxRepository.addLog(
                        "ERROR",
                        "$app response",
                        "Command STOP not complete"
                    )
                    return false
                }
            }
            else -> {
                return false
            }
        }
    }

    private fun ansLOCValues(data: ByteArray): Boolean {
        if (data.size >= 4 && data.copyOfRange(0, 4)
                .contentEquals(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        ) {
            TboxRepository.addLog("ERROR", "LOC response", "Error location")
            return false
        }

        if (data.size == 6) {
            if (data.copyOfRange(0, 4).contentEquals(byteArrayOf(0x00, 0x00, 0x00, 0x00))) {
                TboxRepository.addLog("DEBUG", "LOC response", "Location subscribe command complete")
            }
            return true
        }

        if (data.size <= 6) {
            TboxRepository.addLog("DEBUG", "LOC response", "Get unknown location values")
            return false
        }

        try {
            // Header is 6 bytes (status + meta); GPS body may be classic 39-byte binary
            // or variable-length NMEA text on some TBox / LOC firmware versions.
            val gpsPayload = data.copyOfRange(6, data.size)
            LocationIncomingBitRate.noteBytes(LocationSource.TBOX, gpsPayload.size)
            val locValues = LocPayloadParser.parse(gpsPayload) ?: run {
                TboxRepository.addLog(
                    "DEBUG",
                    "LOC response",
                    "Get unknown location values (${gpsPayload.size} bytes)"
                )
                return false
            }

            if (locationSource.value == LocationSource.TBOX) {
                TboxRepository.updateLocationUpdateTime()

                if (locValues.rawValue != TboxRepository.locValues.value.rawValue) {
                    TboxRepository.updateLocValues(locValues)
                }

                espCompanionManager?.onTboxLocValues(locValues)
            }

            TboxRepository.addLog(
                "DEBUG", "LOC response",
                "Get location values: ${locValues.longitude}, ${locValues.latitude}" +
                    if (LocPayloadParser.looksLikeNmea(gpsPayload)) " (NMEA)" else ""
            )
        } catch (e: Exception) {
            TboxRepository.addLog("ERROR", "LOC response", "Error parsing location data: ${e.message}")
            return false
        }
        return true
    }

    private fun onTboxConnected(value: Boolean = false) {
        try {
            if (value) {
                packetSilenceChecks = 0
                tboxSwdKeepaliveLastMs = 0L
                TboxRepository.addLog("INFO", "TBox connection", "TBox connected")
                TboxRepository.updateTboxConnected(true)

                modemMode(-1)

                if (autoSuspendTboxSwd.value) {
                    sendControlTboxApplication("SWD", "SUSPEND")
                    suspendTboxSwdLastTime = System.currentTimeMillis()
                }
                if (autoSuspendTboxLoc.value) {
                    sendControlTboxApplication("LOC", "SUSPEND")
                    suspendTboxLocLastTime = System.currentTimeMillis()
                }
                if (autoSuspendTboxMdc.value) {
                    sendControlTboxApplication("MDC", "SUSPEND")
                    suspendTboxMdcLastTime = System.currentTimeMillis()
                }
                if (autoSuspendTboxApp.value) {
                    sendControlTboxApplication("APP", "SUSPEND")
                    suspendTboxAppLastTime = System.currentTimeMillis()
                }

                if (autoStopTboxApp.value) {
                    if (autoSuspendTboxSwd.value) {
                        scope.launch {
                            delay(5000)
                            sendControlTboxApplication("APP", "STOP")
                            stopTboxAppLastTime = System.currentTimeMillis()
                        }
                    } else {
                        sendControlTboxApplication("APP", "STOP")
                        stopTboxAppLastTime = System.currentTimeMillis()
                    }
                }
                if (autoStopTboxMdc.value) {
                    if (autoSuspendTboxSwd.value) {
                        scope.launch {
                            delay(5000)
                            sendControlTboxApplication("MDC", "STOP")
                            stopTboxMdcLastTime = System.currentTimeMillis()
                        }
                    } else {
                        sendControlTboxApplication("MDC", "STOP")
                        stopTboxMdcLastTime = System.currentTimeMillis()
                    }
                }

                if (autoPreventTboxRestart.value) {
                    swdPreventRestart()
                    preventRestartLastTime = System.currentTimeMillis()
                }
                /*if (updateVoltages.value) {
                    crtGetPowVolInfo()
                }*/
                if (getCanFrame.value && !noTboxConnect.value) {
                    crtGetCanFrame()
                }
                /*if (getCycleSignal.value) {
                    crtGetCycleSignal()
                }*/
                if (vad.dashing.tbox.location.LocSubscribePolicy.shouldSubscribeOnConnect(
                        wantTboxLoc = getLocData.value,
                        noTboxConnect = noTboxConnect.value,
                        autoSuspendLoc = autoSuspendTboxLoc.value,
                    )
                ) {
                    locSubscribe(true)
                }
                //crtGetHdmData()
                val notification = createNotification("TBox connected")
                startForeground(NOTIFICATION_ID, notification)
            } else {
                packetSilenceChecks = 0
                if (!noTboxConnect.value) {
                    TboxRepository.addLog("WARN", "TBox connection", "TBox disconnected")
                }
                TboxRepository.resetConnectionData(
                    preserveWifiModemMirror = isWifiModemNetSource(),
                )
                val notification = createNotification(
                    if (noTboxConnect.value) "TBox Monitor" else "TBox disconnected",
                )
                startForeground(NOTIFICATION_ID, notification)
            }
            TboxRepository.updateTboxConnectionTime()
            sendWidgetUpdate()
        } catch (e: Exception) {
            Log.e("TBox connection", "onTboxConnected($value) failed", e)
            TboxRepository.addLog(
                "ERROR",
                "TBox connection",
                "onTboxConnected($value) failed: ${e.message}",
            )
            // Best-effort: keep connected flag aligned even if side effects failed.
            try {
                TboxRepository.updateTboxConnected(value)
                TboxRepository.updateTboxConnectionTime()
            } catch (inner: Exception) {
                Log.e("TBox connection", "Failed to update connected flag after error", inner)
            }
        }
    }

    private suspend fun Job?.awaitCompletionWithTimeout(timeoutMillis: Long = 5000): Boolean {
        if (this == null || !isActive) return true

        return try {
            withTimeout(timeoutMillis) {
                join()
            }
            true
        } catch (_: TimeoutCancellationException) {
            false
        }
    }

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("BackgroundService", "Coroutine error", throwable)
        TboxRepository.addLog("ERROR", "Coroutine", "Error: ${throwable.message}")
    }
}
