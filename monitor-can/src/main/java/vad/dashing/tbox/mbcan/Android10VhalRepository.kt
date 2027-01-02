package vad.dashing.tbox.mbcan

import android.content.Context
import android.content.ServiceConnection
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.lang.reflect.Proxy
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import vad.dashing.tbox.Wheels

data class VhalKeyDiagnosticEvent(
    val propertyId: Int,
    val areaId: Int,
    val value: Any?,
    val valueType: String,
    val timestampNanos: Long?,
    val status: Int?,
)

data class VhalKeyDiagnosticSubscription(
    val propertyId: Int,
    val subscribed: Boolean,
    val detail: String,
)

private class CarPropertyBridge(
    private val context: Context,
    /** Tags journal lines so a late Car callback can be matched to its createCar. */
    val sessionId: Long,
) {
    private var car: Any? = null
    private var propertyManager: Any? = null
    private var pushListener: Any? = null
    private var diagnosticPushListener: Any? = null
    private var doorHardKeyPushListener: Any? = null
    private var deepDiagnosticPushListener: Any? = null
    private val registeredPushPropertyIds = mutableSetOf<Int>()
    private val registeredDiagnosticPropertyIds = mutableSetOf<Int>()
    private val registeredDoorHardKeyPropertyIds = mutableSetOf<Int>()
    private val registeredDeepDiagnosticPropertyIds = mutableSetOf<Int>()
    @Volatile
    private var onPushPropertyChanged: ((propertyId: Int, areaId: Int, value: Any?) -> Unit)? = null
    @Volatile
    private var onPushPropertyError: ((propertyId: Int, areaId: Int) -> Unit)? = null
    @Volatile
    private var onDiagnosticPropertyChanged: ((event: VhalKeyDiagnosticEvent) -> Unit)? = null
    private var onDoorHardKeyChanged: ((event: VhalKeyDiagnosticEvent) -> Unit)? = null
    @Volatile
    private var onDiagnosticPropertyError: ((propertyId: Int, areaId: Int) -> Unit)? = null
    @Volatile
    private var serviceConnected: Boolean = false
    /** Invoked on binder death; repository must drop this bridge and reconnect. */
    @Volatile
    var onServiceConnectionLost: (() -> Unit)? = null
    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName?, service: android.os.IBinder?) {
            serviceConnected = true
            Android10VhalRepository.logInfo("Car service connected session=$sessionId")
        }

        override fun onServiceDisconnected(name: android.content.ComponentName?) {
            serviceConnected = false
            // Fail-fast reads; leave `car` for disconnect() cleanup on the reconnect path.
            propertyManager = null
            Android10VhalRepository.logWarn("Car service disconnected session=$sessionId")
            onServiceConnectionLost?.invoke()
        }
    }

    fun isServiceConnected(): Boolean = serviceConnected

    fun connect(serviceWaitMs: Long): MbCanAvailability {
        return runCatching {
            val carClass = Class.forName("android.car.Car")
            val carInstance = createCar(carClass)
                ?: throw IllegalStateException("Car instance is null")
            // Held before connect so a failed attempt still unbinds it in disconnect().
            car = carInstance
            carClass.getMethod("connect").invoke(carInstance)
            waitForServiceConnection(serviceWaitMs)
            if (!serviceConnected) {
                throw IllegalStateException("Car service not connected")
            }

            val propertyService = runCatching {
                carClass.getField("PROPERTY_SERVICE").get(null) as String
            }.getOrDefault("property")
            val manager = acquirePropertyManager(carClass, carInstance, propertyService)
            propertyManager = manager
            Android10VhalRepository.logInfo(
                "VHAL connected session=$sessionId propertyService=$propertyService"
            )
        }.fold(
            onSuccess = { MbCanAvailability.Available },
            onFailure = { error ->
                val msg = "VHAL connect failed session=$sessionId serviceConnected=$serviceConnected " +
                    VhalThrowableDetail.describe(error)
                Android10VhalRepository.logError(msg)
                MbCanAvailability.Unavailable(msg)
            }
        )
    }

    /** Returns as soon as the callback arrives, so a long [timeoutMs] does not slow a warm start. */
    private fun waitForServiceConnection(timeoutMs: Long, stepMs: Long = 50L) {
        val start = SystemClock.elapsedRealtime()
        while (!serviceConnected && (SystemClock.elapsedRealtime() - start) < timeoutMs) {
            Thread.sleep(stepMs)
        }
        if (!serviceConnected) {
            val waitedMs = SystemClock.elapsedRealtime() - start
            Android10VhalRepository.logWarn(
                "Car service connection timeout session=$sessionId serviceConnected=false " +
                    "waitedMs=$waitedMs limitMs=$timeoutMs"
            )
        }
    }

    private fun acquirePropertyManager(
        carClass: Class<*>,
        carInstance: Any,
        propertyService: String,
    ): Any {
        var lastError: Throwable? = null
        repeat(20) {
            val manager = runCatching {
                carClass.getMethod("getCarManager", String::class.java)
                    .invoke(carInstance, propertyService)
            }.onFailure { lastError = it }.getOrNull()
            if (manager != null) return manager
            Thread.sleep(100L)
        }
        throw IllegalStateException(
            "CarPropertyManager is null serviceConnected=$serviceConnected",
            lastError,
        )
    }

    private fun createCar(carClass: Class<*>): Any? {
        // Matches confirmed working path from latest production logs and stock apps.
        // Keep only Car.createCar(Context, ServiceConnection).
        val method2 = runCatching {
            carClass.getMethod("createCar", Context::class.java, ServiceConnection::class.java)
        }.getOrNull()
        if (method2 != null) {
            Android10VhalRepository.logInfo(
                "Using Car.createCar(Context, ServiceConnection) session=$sessionId"
            )
            return method2.invoke(null, context, serviceConnection)
        }
        Android10VhalRepository.logError("Missing Car.createCar(Context, ServiceConnection)")
        return null
    }

    fun disconnect() {
        runCatching { stopDiagnosticSubscriptions() }
        runCatching { stopDoorHardKeyTracking() }
        runCatching { stopDeepDiagnosticSubscriptions() }
        runCatching { syncPushSubscriptions(emptySet()) }
        runCatching {
            car?.let { c ->
                c.javaClass.getMethod("disconnect").invoke(c)
                Android10VhalRepository.logInfo("VHAL disconnected session=$sessionId")
            }
        }.onFailure {
            Android10VhalRepository.logWarn(
                "VHAL disconnect error session=$sessionId ${VhalThrowableDetail.describe(it)}"
            )
        }
        serviceConnected = false
        car = null
        propertyManager = null
        pushListener = null
        diagnosticPushListener = null
        doorHardKeyPushListener = null
        deepDiagnosticPushListener = null
        synchronized(this) { registeredPushPropertyIds.clear() }
        registeredDiagnosticPropertyIds.clear()
        registeredDoorHardKeyPropertyIds.clear()
        registeredDeepDiagnosticPropertyIds.clear()
        onPushPropertyChanged = null
        onPushPropertyError = null
        onDiagnosticPropertyChanged = null
        onDiagnosticPropertyError = null
        onDoorHardKeyChanged = null
    }

    fun getIntProperty(propertyId: Int, areaId: Int = 0): Int? {
        if (Android10VhalRepository.isPropertyPermissionDenied(propertyId)) return null
        val manager = propertyManager ?: return null
        return runCatching {
            manager.javaClass
                .getMethod("getIntProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .invoke(manager, propertyId, areaId) as Int
        }.onFailure {
            Android10VhalRepository.logReadFailure(propertyId, areaId, it)
        }.getOrNull()
    }

    /**
     * [CarPropertyManager.getProperty]: any value type, not only int. [quiet] skips the
     * read-failure journal so a baseline sweep of unknown ids does not flood it.
     */
    fun getPropertyValue(propertyId: Int, areaId: Int = 0, quiet: Boolean = false): Any? {
        if (Android10VhalRepository.isPropertyPermissionDenied(propertyId)) return null
        val manager = propertyManager ?: return null
        val generic = runCatching {
            val method = propertyGetMethod ?: manager.javaClass.methods.firstOrNull { candidate ->
                candidate.name == "getProperty" &&
                    candidate.parameterTypes.contentEquals(
                        arrayOf(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType),
                    )
            }?.also { propertyGetMethod = it }
            if (method == null) return@runCatching null
            val boxed = method.invoke(manager, propertyId, areaId) ?: return@runCatching null
            boxed.javaClass.methods.firstOrNull { it.name == "getValue" && it.parameterCount == 0 }
                ?.invoke(boxed)
        }.onFailure {
            if (!quiet) Android10VhalRepository.logReadFailure(propertyId, areaId, it)
        }.getOrNull()
        if (generic != null || propertyGetMethod != null) return generic
        // Car stacks without getProperty(int, int): try the typed getters, int first.
        for (name in listOf("getIntProperty", "getFloatProperty", "getBooleanProperty")) {
            val value = runCatching {
                manager.javaClass
                    .getMethod(name, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                    .invoke(manager, propertyId, areaId)
            }.getOrNull()
            if (value != null) return value
        }
        return null
    }

    private var propertyGetMethod: java.lang.reflect.Method? = null

    data class VhalPropertyConfigInfo(
        val propertyId: Int,
        val access: Int?,
        val changeMode: Int?,
        val areaIds: List<Int>,
        val typeName: String?,
    )

    /** Android `VehiclePropertyAccess`: 0 none, 1 read, 2 write, 3 read+write. */
    fun isReadableAccess(access: Int?): Boolean = access == null || access == 1 || access == 3

    /** Full [CarPropertyManager.getPropertyList], empty when the manager has no such method. */
    fun listPropertyConfigs(): List<VhalPropertyConfigInfo> {
        val manager = propertyManager ?: return emptyList()
        val getPropertyList = manager.javaClass.methods.firstOrNull {
            it.name == "getPropertyList" && it.parameterCount == 0
        } ?: return emptyList()
        val list = runCatching { getPropertyList.invoke(manager) as? Iterable<*> }.getOrNull() ?: return emptyList()
        return list.mapNotNull { item ->
            if (item == null) return@mapNotNull null
            val id = runCatching { item.javaClass.getMethod("getPropertyId").invoke(item) as? Int }.getOrNull()
                ?: return@mapNotNull null
            val access = runCatching { item.javaClass.getMethod("getAccess").invoke(item) as? Int }.getOrNull()
            val changeMode = runCatching { item.javaClass.getMethod("getChangeMode").invoke(item) as? Int }.getOrNull()
            val typeName = runCatching {
                (item.javaClass.getMethod("getPropertyType").invoke(item) as? Class<*>)?.simpleName
            }.getOrNull()
            val areas = runCatching { item.javaClass.getMethod("getAreaIds").invoke(item) }.getOrNull().let { value ->
                when (value) {
                    is IntArray -> value.toList()
                    is Array<*> -> value.mapNotNull { (it as? Number)?.toInt() }
                    else -> emptyList()
                }
            }
            VhalPropertyConfigInfo(id, access, changeMode, areas, typeName)
        }
    }

    fun getFloatProperty(propertyId: Int, areaId: Int = 0): Float? {
        val manager = propertyManager ?: return null
        return runCatching {
            manager.javaClass
                .getMethod("getFloatProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .invoke(manager, propertyId, areaId) as Float
        }.onFailure {
            Android10VhalRepository.logReadFailure(propertyId, areaId, it)
        }.getOrNull()
    }

    fun setIntProperty(propertyId: Int, value: Int, areaId: Int = 0): Boolean {
        val manager = propertyManager ?: return false
        return runCatching {
            manager.javaClass
                .getMethod(
                    "setIntProperty",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                )
                .invoke(manager, propertyId, areaId, value)
            true
        }.onFailure {
            Android10VhalRepository.logWriteFailure(propertyId, areaId, value, it)
        }.getOrDefault(false)
    }

    fun setPushCallbacks(
        onChange: (propertyId: Int, areaId: Int, value: Any?) -> Unit,
        onError: (propertyId: Int, areaId: Int) -> Unit
    ) {
        onPushPropertyChanged = onChange
        onPushPropertyError = onError
    }

    /** Interest changes and [disconnect] can race on different threads; the set diff must be atomic. */
    @Synchronized
    fun syncPushSubscriptions(propertyIds: Set<Int>) {
        val manager = propertyManager ?: return
        val listener = ensurePushListener()
        val toRemove = registeredPushPropertyIds - propertyIds
        val toAdd = propertyIds - registeredPushPropertyIds
        toRemove.forEach { propertyId ->
            runCatching {
                manager.javaClass
                    .getMethod(
                        "unregisterListener",
                        listener.javaClass.interfaces.first(),
                        Int::class.javaPrimitiveType
                    )
                    .invoke(manager, listener, propertyId)
                Android10VhalRepository.logDebug("VHAL push unregistered propertyId=$propertyId")
            }.onFailure {
                // Drop tracking even on failure so unknown/missing props (e.g. mbCAN 253/254)
                // do not spam WARN on every interest change.
                Android10VhalRepository.logWarn(
                    "VHAL push unregister failed propertyId=$propertyId " +
                        "error=${it.javaClass.simpleName}: ${it.message}"
                )
            }
            registeredPushPropertyIds.remove(propertyId)
        }
        toAdd.forEach { propertyId ->
            runCatching {
                Android10VhalRepository.logPropertyConfigOnce(manager, propertyId)
                val preferred = Android10VhalRepository.pushRateForPropertyId(propertyId)
                val candidateRates = VhalPushRatePolicy.candidates(preferred)
                var registered = false
                var lastError: Throwable? = null
                for (rateHz in candidateRates) {
                    val attempt = runCatching {
                        manager.javaClass
                            .getMethod(
                                "registerListener",
                                listener.javaClass.interfaces.first(),
                                Int::class.javaPrimitiveType,
                                Float::class.javaPrimitiveType
                            )
                            .invoke(manager, listener, propertyId, rateHz)
                    }
                    if (attempt.isSuccess) {
                        val accepted = (attempt.getOrNull() as? Boolean) ?: true
                        if (accepted) {
                            registeredPushPropertyIds.add(propertyId)
                            Android10VhalRepository.logDebug("VHAL push registered propertyId=$propertyId rate=$rateHz")
                            registered = true
                            break
                        } else {
                            Android10VhalRepository.logWarn("VHAL push register rejected propertyId=$propertyId rate=$rateHz")
                        }
                    } else {
                        val root = unwrapReflectionThrowable(attempt.exceptionOrNull())
                        lastError = root
                        Android10VhalRepository.logWarn(
                            "VHAL push register attempt failed propertyId=$propertyId rate=$rateHz " +
                                "error=${root.javaClass.simpleName}: ${root.message}"
                        )
                    }
                }
                if (!registered) {
                    val root = unwrapReflectionThrowable(lastError)
                    throw IllegalStateException(
                        "All registerListener attempts failed propertyId=$propertyId " +
                            "error=${root.javaClass.simpleName}: ${root.message}",
                        root
                    )
                }
            }.onFailure {
                val root = unwrapReflectionThrowable(it)
                Android10VhalRepository.logWarn(
                    "VHAL push register failed propertyId=$propertyId " +
                        "error=${root.javaClass.simpleName}: ${root.message}"
                )
            }
        }
    }

    fun startDiagnosticSubscriptions(
        propertyIds: Set<Int>,
        onChange: (event: VhalKeyDiagnosticEvent) -> Unit,
        onError: (propertyId: Int, areaId: Int) -> Unit,
    ): List<VhalKeyDiagnosticSubscription> {
        stopDiagnosticSubscriptions()
        onDiagnosticPropertyChanged = onChange
        onDiagnosticPropertyError = onError
        val manager = propertyManager ?: return propertyIds.map {
            VhalKeyDiagnosticSubscription(it, false, "CarPropertyManager unavailable")
        }
        val listener = ensureDiagnosticPushListener()
        return propertyIds.map { propertyId ->
            runCatching {
                val result = manager.javaClass
                    .getMethod(
                        "registerListener",
                        listener.javaClass.interfaces.first(),
                        Int::class.javaPrimitiveType,
                        Float::class.javaPrimitiveType,
                    )
                    .invoke(manager, listener, propertyId, 0.0f)
                val accepted = (result as? Boolean) ?: true
                if (!accepted) throw IllegalStateException("registerListener returned false")
                registeredDiagnosticPropertyIds.add(propertyId)
                VhalKeyDiagnosticSubscription(propertyId, true, "subscribed")
            }.getOrElse { error ->
                val root = unwrapReflectionThrowable(error)
                VhalKeyDiagnosticSubscription(
                    propertyId,
                    false,
                    "${root.javaClass.simpleName}: ${root.message ?: "unknown"}",
                )
            }
        }
    }

    fun stopDiagnosticSubscriptions() {
        val manager = propertyManager
        val listener = diagnosticPushListener
        if (manager != null && listener != null) {
            registeredDiagnosticPropertyIds.toList().forEach { propertyId ->
                runCatching {
                    manager.javaClass
                        .getMethod(
                            "unregisterListener",
                            listener.javaClass.interfaces.first(),
                            Int::class.javaPrimitiveType,
                        )
                        .invoke(manager, listener, propertyId)
                }
            }
        }
        registeredDiagnosticPropertyIds.clear()
        diagnosticPushListener = null
        onDiagnosticPropertyChanged = null
        onDiagnosticPropertyError = null
    }

    fun startDoorHardKeyTracking(onEvent: (VhalKeyDiagnosticEvent) -> Unit): Boolean {
        stopDoorHardKeyTracking()
        onDoorHardKeyChanged = onEvent
        val manager = propertyManager ?: return false
        val listener = ensureDoorHardKeyPushListener()
        var any = false
        Android10VhalRepository.A10_DOOR_BUTTON_PROPERTY_IDS.forEach { propertyId ->
            val accepted = runCatching {
                val result = manager.javaClass
                    .getMethod(
                        "registerListener",
                        listener.javaClass.interfaces.first(),
                        Int::class.javaPrimitiveType,
                        Float::class.javaPrimitiveType,
                    )
                    .invoke(manager, listener, propertyId, 0.0f)
                (result as? Boolean) ?: true
            }.getOrDefault(false)
            if (accepted) {
                registeredDoorHardKeyPropertyIds.add(propertyId)
                any = true
            }
        }
        if (!any) stopDoorHardKeyTracking()
        return any
    }

    fun stopDoorHardKeyTracking() {
        val manager = propertyManager
        val listener = doorHardKeyPushListener
        if (manager != null && listener != null) {
            registeredDoorHardKeyPropertyIds.toList().forEach { propertyId ->
                runCatching {
                    manager.javaClass
                        .getMethod(
                            "unregisterListener",
                            listener.javaClass.interfaces.first(),
                            Int::class.javaPrimitiveType,
                        )
                        .invoke(manager, listener, propertyId)
                }
            }
        }
        registeredDoorHardKeyPropertyIds.clear()
        doorHardKeyPushListener = null
        onDoorHardKeyChanged = null
    }

    private fun ensureDoorHardKeyPushListener(): Any {
        doorHardKeyPushListener?.let { return it }
        val proxy = newDiagnosticEventProxy(
            debugName = "DoorHardKeyCarPropertyEventListenerProxy",
            emit = { event -> onDoorHardKeyChanged?.invoke(event) },
            emitError = { _, _ -> },
        )
        doorHardKeyPushListener = proxy
        return proxy
    }

    private fun unwrapReflectionThrowable(throwable: Throwable?): Throwable {
        var current = throwable ?: return IllegalStateException("Unknown reflection error")
        while (current is java.lang.reflect.InvocationTargetException && current.targetException != null) {
            current = current.targetException
        }
        return current
    }

    private fun newDiagnosticEventProxy(
        debugName: String,
        emit: (event: VhalKeyDiagnosticEvent) -> Unit,
        emitError: (propertyId: Int, areaId: Int) -> Unit,
    ): Any {
        val listenerInterface = Class.forName("android.car.hardware.property.CarPropertyManager\$CarPropertyEventListener")
        return Proxy.newProxyInstance(
            listenerInterface.classLoader,
            arrayOf(listenerInterface),
        ) { proxyObj, method, args ->
            when {
                method.declaringClass == Any::class.java && method.name == "hashCode" ->
                    System.identityHashCode(proxyObj)
                method.declaringClass == Any::class.java && method.name == "equals" ->
                    proxyObj === args?.getOrNull(0)
                method.declaringClass == Any::class.java && method.name == "toString" ->
                    "$debugName@" + Integer.toHexString(System.identityHashCode(proxyObj))
                method.name == "onChangeEvent" -> {
                    runCatching {
                        val event = args?.getOrNull(0) ?: return@runCatching
                        val propertyId = (event.javaClass.getMethod("getPropertyId").invoke(event) as Number).toInt()
                        val areaId = (event.javaClass.getMethod("getAreaId").invoke(event) as Number).toInt()
                        val value = runCatching { event.javaClass.getMethod("getValue").invoke(event) }.getOrNull()
                        val timestamp = runCatching {
                            (event.javaClass.getMethod("getTimestamp").invoke(event) as Number).toLong()
                        }.getOrNull()
                        val status = runCatching {
                            (event.javaClass.getMethod("getStatus").invoke(event) as Number).toInt()
                        }.getOrNull()
                        emit(
                            VhalKeyDiagnosticEvent(
                                propertyId = propertyId,
                                areaId = areaId,
                                value = value,
                                valueType = value?.javaClass?.name ?: "null",
                                timestampNanos = timestamp,
                                status = status,
                            )
                        )
                    }.onFailure { error ->
                        android.util.Log.e("Android10VhalRepository", "diagnostic onChangeEvent failed", error)
                    }
                    null
                }
                method.name == "onErrorEvent" -> {
                    runCatching {
                        val propertyId = (args?.getOrNull(0) as? Number)?.toInt() ?: return@runCatching
                        val areaId = (args.getOrNull(1) as? Number)?.toInt() ?: 0
                        emitError(propertyId, areaId)
                    }
                    null
                }
                else -> null
            }
        }
    }

    private fun ensureDiagnosticPushListener(): Any {
        diagnosticPushListener?.let { return it }
        val proxy = newDiagnosticEventProxy(
            debugName = "DiagnosticCarPropertyEventListenerProxy",
            emit = { event -> onDiagnosticPropertyChanged?.invoke(event) },
            emitError = { propertyId, areaId -> onDiagnosticPropertyError?.invoke(propertyId, areaId) },
        )
        diagnosticPushListener = proxy
        return proxy
    }

    private fun ensureDeepDiagnosticPushListener(): Any {
        deepDiagnosticPushListener?.let { return it }
        val proxy = newDiagnosticEventProxy(
            debugName = "DeepDiagnosticCarPropertyEventListenerProxy",
            emit = { event ->
                DeepCanDiagnostics.recordVhalEvent(
                    propertyId = event.propertyId,
                    areaId = event.areaId,
                    value = event.value,
                    valueType = event.valueType,
                    status = event.status,
                    timestampNanos = event.timestampNanos,
                )
            },
            emitError = { propertyId, areaId -> DeepCanDiagnostics.recordVhalError(propertyId, areaId) },
        )
        deepDiagnosticPushListener = proxy
        return proxy
    }

    /** Deep diagnostics: registers one property on the shared deep listener (rate = on change). */
    fun startDeepDiagnosticSubscription(propertyId: Int): VhalKeyDiagnosticSubscription {
        val manager = propertyManager
            ?: return VhalKeyDiagnosticSubscription(propertyId, false, "CarPropertyManager unavailable")
        val listener = ensureDeepDiagnosticPushListener()
        return runCatching {
            val result = manager.javaClass
                .getMethod(
                    "registerListener",
                    listener.javaClass.interfaces.first(),
                    Int::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                )
                .invoke(manager, listener, propertyId, 0.0f)
            val accepted = (result as? Boolean) ?: true
            if (!accepted) throw IllegalStateException("registerListener returned false")
            registeredDeepDiagnosticPropertyIds.add(propertyId)
            VhalKeyDiagnosticSubscription(propertyId, true, "subscribed")
        }.getOrElse { error ->
            val root = unwrapReflectionThrowable(error)
            VhalKeyDiagnosticSubscription(
                propertyId,
                false,
                "${root.javaClass.simpleName}: ${root.message ?: "unknown"}",
            )
        }
    }

    fun stopDeepDiagnosticSubscriptions() {
        val manager = propertyManager
        val listener = deepDiagnosticPushListener
        if (manager != null && listener != null) {
            registeredDeepDiagnosticPropertyIds.toList().forEach { propertyId ->
                runCatching {
                    manager.javaClass
                        .getMethod(
                            "unregisterListener",
                            listener.javaClass.interfaces.first(),
                            Int::class.javaPrimitiveType,
                        )
                        .invoke(manager, listener, propertyId)
                }
            }
        }
        registeredDeepDiagnosticPropertyIds.clear()
        deepDiagnosticPushListener = null
    }

    private fun ensurePushListener(): Any {
        pushListener?.let { return it }
        val listenerInterface = Class.forName("android.car.hardware.property.CarPropertyManager\$CarPropertyEventListener")
        val proxy = Proxy.newProxyInstance(
            listenerInterface.classLoader,
            arrayOf(listenerInterface)
        ) { proxyObj, method, args ->
            when {
                method.declaringClass == Any::class.java && method.name == "hashCode" ->
                    System.identityHashCode(proxyObj)
                method.declaringClass == Any::class.java && method.name == "equals" ->
                    (proxyObj === args?.getOrNull(0))
                method.declaringClass == Any::class.java && method.name == "toString" ->
                    "CarPropertyEventListenerProxy@" + Integer.toHexString(System.identityHashCode(proxyObj))
                method.name == "onChangeEvent" -> {
                    // Must not throw into CarPropertyManager / JNI.
                    runCatching {
                        val event = args?.getOrNull(0) ?: return@runCatching
                        val propertyId = runCatching {
                            event.javaClass.getMethod("getPropertyId").invoke(event) as Int
                        }.getOrNull() ?: return@runCatching
                        val areaId = runCatching {
                            event.javaClass.getMethod("getAreaId").invoke(event) as Int
                        }.getOrDefault(0)
                        val value = runCatching {
                            event.javaClass.getMethod("getValue").invoke(event)
                        }.getOrNull()
                        onPushPropertyChanged?.invoke(propertyId, areaId, value)
                    }.onFailure { e ->
                        android.util.Log.e("Android10VhalRepository", "onChangeEvent failed", e)
                    }
                    null
                }
                method.name == "onErrorEvent" -> {
                    runCatching {
                        val propertyId = (args?.getOrNull(0) as? Number)?.toInt()
                            ?: return@runCatching
                        val areaId = (args.getOrNull(1) as? Number)?.toInt() ?: 0
                        onPushPropertyError?.invoke(propertyId, areaId)
                    }.onFailure { e ->
                        android.util.Log.e("Android10VhalRepository", "onErrorEvent failed", e)
                    }
                    null
                }
                else -> null
            }
        }
        pushListener = proxy
        return proxy
    }
}

object Android10VhalRepository {
    private val VHAL_ENGINE_RPM_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_ENGINE_RPM_PROPERTY_ID
    private val VHAL_ENGINE_TEMPERATURE_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_ENGINE_TEMPERATURE_PROPERTY_ID
    private val VHAL_CAR_SPEED_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_CAR_SPEED_PROPERTY_ID
    private val VHAL_MCU_REPLY_ACC_STATUS_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_MCU_REPLY_ACC_STATUS_PROPERTY_ID
    private val VHAL_CEM_KEY_STS_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_CEM_KEY_STS
    private val VHAL_EMS_GAS_PEDAL_POSITION_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_EMS_GAS_PEDAL_POSITION
    private val VHAL_EMS_GAS_PEDAL_POSITION_INVALID_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_EMS_GAS_PEDAL_POSITION_INVALID
    private val VHAL_CEM_BRAKE_PEDAL_STS_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_CEM_BRAKE_PEDAL_STS
    private val VHAL_CEM_WIPER_STS_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_CEM_WIPER_STS
    private val VHAL_CEM_RAIN_DETECTED_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_CEM_RAIN_DETECTED
    private val VHAL_CEM_HIGH_BEAM_STS_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_CEM_HIGH_BEAM_STS
    private val VHAL_CEM_DRL_STS_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_CEM_DRL_STS
    private val VHAL_ICM_EPB_WARNING_LAMP_STS_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_ICM_EPB_WARNING_LAMP_STS
    private val VHAL_ICM_ENGINE_OIL_PRESSURE_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_ICM_ENGINE_OIL_PRESSURE
    private val VHAL_ICM_BRAKE_FLUID_LEVEL_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_ICM_BRAKE_FLUID_LEVEL
    private val VHAL_GSM_GEAR_SHIFT_POS_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_GSM_GEAR_SHIFT_POS
    private val VHAL_EMS_TARGET_GEAR_POSITION_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_EMS_TARGET_GEAR_POSITION
    private val VHAL_SUNSHADE_CMD_STS_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_SUNSHADE_CMD_STS
    private val VHAL_SUNROOF_CMD_STS_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_SUNROOF_CMD_STS
    private val VHAL_FL_WIN_POSITION_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_FL_WIN_POSITION
    private val VHAL_FR_WIN_POSITION_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_FR_WIN_POSITION
    private val VHAL_RL_WIN_POSITION_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_RL_WIN_POSITION
    private val VHAL_RR_WIN_POSITION_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_RR_WIN_POSITION
    private val VHAL_STEERING_WHEEL_ANGLE_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_STEERING_WHEEL_ANGLE_PROPERTY_ID
    private val VHAL_GEAR_SELECTION_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_GEAR_SELECTION_PROPERTY_ID
    private val VHAL_CURRENT_GEAR_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_CURRENT_GEAR_PROPERTY_ID
    private val VHAL_REVERSE_GEAR_SWITCH_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_REVERSE_GEAR_SWITCH_PROPERTY_ID
    private val VHAL_HAZARD_LIGHT_SW_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_HAZARD_LIGHT_SW_PROPERTY_ID
    private val VHAL_DIRECTION_IND_LEFT_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_DIRECTION_IND_LEFT_PROPERTY_ID
    private val VHAL_DIRECTION_IND_RIGHT_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_DIRECTION_IND_RIGHT_PROPERTY_ID
    private val VHAL_FUEL_LEVEL_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_FUEL_LEVEL_PROPERTY_ID
    private val VHAL_TOTAL_ODOMETER_KM_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_TOTAL_ODOMETER_KM_PROPERTY_ID
    private val VHAL_LHF_PULSE_COUNTER_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_LHF_PULSE_COUNTER_PROPERTY_ID
    private val VHAL_RHF_PULSE_COUNTER_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_RHF_PULSE_COUNTER_PROPERTY_ID
    private val VHAL_LHR_PULSE_COUNTER_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_LHR_PULSE_COUNTER_PROPERTY_ID
    private val VHAL_RHR_PULSE_COUNTER_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_RHR_PULSE_COUNTER_PROPERTY_ID
    private val VHAL_YAS_LATERAL_ACCELERATION_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_YAS_LATERAL_ACCELERATION_PROPERTY_ID
    private val VHAL_EXTERNAL_TEMPERATURE_RAW_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_EXTERNAL_TEMPERATURE_RAW_PROPERTY_ID
    private val VHAL_FUEL_ROLLING_COUNTER_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_FUEL_ROLLING_COUNTER_PROPERTY_ID
    private val VHAL_AVERAGE_FUEL_CONSUME_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_AVERAGE_FUEL_CONSUME_PROPERTY_ID
    private val VHAL_MAINTENANCE_TIPS_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_MAINTENANCE_TIPS_PROPERTY_ID
    private val VHAL_DISTANCE_TO_EMPTY_KM_PROPERTY_ID =
        FirmwareVehicleJsonMapper.VHAL_DISTANCE_TO_EMPTY_KM_PROPERTY_ID
    private val VHAL_PM25_INDENSITY_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_PM25_INDENSITY_PROPERTY_ID
    private val VHAL_PM25_OUTDENSITY_PROPERTY_ID = FirmwareVehicleJsonMapper.VHAL_PM25_OUTDENSITY_PROPERTY_ID
    private val VHAL_LF_TYRE_PRESSURE = FirmwareVehicleJsonMapper.VHAL_LF_TYRE_PRESSURE
    private val VHAL_RF_TYRE_PRESSURE = FirmwareVehicleJsonMapper.VHAL_RF_TYRE_PRESSURE
    private val VHAL_LR_TYRE_PRESSURE = FirmwareVehicleJsonMapper.VHAL_LR_TYRE_PRESSURE
    private val VHAL_RR_TYRE_PRESSURE = FirmwareVehicleJsonMapper.VHAL_RR_TYRE_PRESSURE
    private val VHAL_LF_TYRE_TEMPERATURE = FirmwareVehicleJsonMapper.VHAL_LF_TYRE_TEMPERATURE
    private val VHAL_RF_TYRE_TEMPERATURE = FirmwareVehicleJsonMapper.VHAL_RF_TYRE_TEMPERATURE
    private val VHAL_LR_TYRE_TEMPERATURE = FirmwareVehicleJsonMapper.VHAL_LR_TYRE_TEMPERATURE
    private val VHAL_RR_TYRE_TEMPERATURE = FirmwareVehicleJsonMapper.VHAL_RR_TYRE_TEMPERATURE
    private const val VHAL_ENGINE_RPM_SCALE = 4f
    private const val VHAL_ENGINE_TEMPERATURE_SCALE = 0.75f
    private const val VHAL_ENGINE_TEMPERATURE_OFFSET = -48f
    private const val NORMAL_POLL_INTERVAL_MS = 30_000L
    private const val BURST_POLL_INTERVAL_MS = 1_500L
    private const val BURST_DURATION_MS = 15_000L
    /** Debounce Car binder death → reconnect (vendor may flap). */
    private const val CAR_RECONNECT_DELAY_MS = 750L
    /**
     * After sys.boot_completed=1 the Car service still answered 5–18 s later on cold boot.
     * One Car waits it out instead of being recreated every few seconds.
     */
    private const val FIRST_CAR_SERVICE_WAIT_MS = 30_000L
    private const val CAR_SERVICE_WAIT_MS = 8_000L
    private const val LOG_TAG = "VHAL_A10"
    private const val CAR_INFO_PERMISSION = "android.car.permission.CAR_INFO"
    private const val CAR_ENGINE_DETAILED_PERMISSION = "android.car.permission.CAR_ENGINE_DETAILED"
    private const val PUSH_RATE_ON_CHANGE = 0.0f
    private const val PUSH_RATE_CONTINUOUS = 1.0f
    private const val CLEAR_SOURCE_PUSH_DEBOUNCE_MS = CanInterestClear.UI_DISPOSE_DEBOUNCE_MS
    private const val PUSH_STATE_COALESCE_MS = 200L
    private const val PUSH_DEBUG_LOG_COALESCE_MS = 1_000L
    private const val MAX_LOGGED_ERROR_KEYS = 512
    internal val A10_DOOR_BUTTON_PROPERTY_IDS = listOf(
        289412276, // R_0402_CEM_PsngrDoor_buttonsts, right front
        289412309, // R_0402_CEM_LHRdoor_buttonsts, left rear
        289412275, // R_0402_CEM_RHRdoor_buttonsts, right rear
    )
    private val KEY_DIAGNOSTIC_PROPERTY_IDS = linkedSetOf(
        289475088,
        560991239,
        557845512,
        561003776,
    ) + A10_DOOR_BUTTON_PROPERTY_IDS
    private val DEEP_DIAGNOSTIC_BATCH_SIZE = 10
    private val DEEP_DIAGNOSTIC_BATCH_DELAY_MS = 500L
    private val DEEP_BASELINE_PACE_MS = 5L
    private val MAX_BASELINE_AREAS = 4
    private val carSettingsZeroToSixRange = 0..6
    private val loggedPropertyConfigs = mutableSetOf<Int>()

    private val pushExceptionHandler = CoroutineExceptionHandler { _, t ->
        android.util.Log.e(LOG_TAG, "VHAL push apply failed", t)
    }
    private val stateApplyDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "vhal-a10-state-apply").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + stateApplyDispatcher + pushExceptionHandler)
    private val debouncedClearSourceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pendingDebouncedClearJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private val pushCoalesceHandler = Handler(Looper.getMainLooper())
    private val pendingPushStateLock = Any()
    private val pendingPushState = mutableMapOf<Int, Any?>()
    private var pushStateFlushScheduled = false
    private val flushPushStateRunnable = Runnable { flushPendingPushState() }
    private val pendingPushDebugLock = Any()
    private val pendingPushDebug = mutableMapOf<Int, PushDebugBucket>()
    private var pushDebugFlushScheduled = false
    private val flushPushDebugRunnable = Runnable { flushPendingPushDebug() }
    private val wheelPulseScratchLock = Any()
    private val sourceSignals = mutableMapOf<String, Set<MbCanSignal>>()
    private val sourceMutex = Mutex()
    private val pendingPriority = LinkedHashSet<MbCanSignal>()
    private var pollJob: Job? = null
    private var bridge: CarPropertyBridge? = null
    private val keyDiagnosticSession = AtomicLong(0L)
    private val deepDiagnosticSession = AtomicLong(0L)
    /** Serializes connect/unbind so parallel bind/execute cannot orphan Car sessions. */
    private val carConnectMutex = Mutex()
    /** Bumps on each disconnect so only the latest reconnect attempt runs. */
    private val carReconnectGeneration = AtomicLong(0L)
    private val carSessionCounter = AtomicLong(0L)
    /** Guarded by [carConnectMutex]. */
    private var firstCarConnectPending = true
    @Volatile
    private var burstUntilMs: Long = 0L
    private val readErrorsLogged = mutableSetOf<String>()
    private val writeErrorsLogged = mutableSetOf<String>()
    private var lastAvailabilityReason: String? = null
    private val permissionDenialTracker = VhalPermissionDenialTracker()

    private val _availability = MutableStateFlow<MbCanAvailability>(MbCanAvailability.Unknown)
    val availability: StateFlow<MbCanAvailability> = _availability.asStateFlow()

    private val _steeringWheelHeatState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val steeringWheelHeatState: StateFlow<MbCanBinaryState> = _steeringWheelHeatState.asStateFlow()
    private val _wiperMaintenanceState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val wiperMaintenanceState: StateFlow<MbCanBinaryState> = _wiperMaintenanceState.asStateFlow()
    private val _parkingRadarState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val parkingRadarState: StateFlow<MbCanBinaryState> = _parkingRadarState.asStateFlow()
    private val _rearFogState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val rearFogState: StateFlow<MbCanBinaryState> = _rearFogState.asStateFlow()
    private val _autoLockState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val autoLockState: StateFlow<MbCanBinaryState> = _autoLockState.asStateFlow()
    private val _autoUnlockState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val autoUnlockState: StateFlow<MbCanBinaryState> = _autoUnlockState.asStateFlow()
    private val _rearWiperState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val rearWiperState: StateFlow<MbCanBinaryState> = _rearWiperState.asStateFlow()
    private val _mirrorAutoFoldState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val mirrorAutoFoldState: StateFlow<MbCanBinaryState> = _mirrorAutoFoldState.asStateFlow()
    private val _followMeHomeMode = MutableStateFlow<FollowMeHomeMode?>(null)
    val followMeHomeMode: StateFlow<FollowMeHomeMode?> = _followMeHomeMode.asStateFlow()
    private val _driverUnlockMode = MutableStateFlow<Int?>(null)
    val driverUnlockMode: StateFlow<Int?> = _driverUnlockMode.asStateFlow()
    private val _remoteLockFeedback = MutableStateFlow<Int?>(null)
    val remoteLockFeedback: StateFlow<Int?> = _remoteLockFeedback.asStateFlow()
    private val _wiperSensitivity = MutableStateFlow<Int?>(null)
    val wiperSensitivity: StateFlow<Int?> = _wiperSensitivity.asStateFlow()
    private val _lowBeamHeight = MutableStateFlow<Int?>(null)
    val lowBeamHeight: StateFlow<Int?> = _lowBeamHeight.asStateFlow()
    private val _turnFlashCount = MutableStateFlow<Int?>(null)
    val turnFlashCount: StateFlow<Int?> = _turnFlashCount.asStateFlow()
    private val _avhState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val avhState: StateFlow<MbCanBinaryState> = _avhState.asStateFlow()
    private val _hdcState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hdcState: StateFlow<MbCanBinaryState> = _hdcState.asStateFlow()
    private val _espOffState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val espOffState: StateFlow<MbCanBinaryState> = _espOffState.asStateFlow()
    private val _lasModeRaw = MutableStateFlow<Int?>(null)
    val lasModeRaw: StateFlow<Int?> = _lasModeRaw.asStateFlow()
    private val _headlightModeRaw = MutableStateFlow<Int?>(null)
    val headlightModeRaw: StateFlow<Int?> = _headlightModeRaw.asStateFlow()
    private val _tjaIcaState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val tjaIcaState: StateFlow<MbCanBinaryState> = _tjaIcaState.asStateFlow()
    private val _ldwSwitchState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val ldwSwitchState: StateFlow<MbCanBinaryState> = _ldwSwitchState.asStateFlow()
    private val _accTimeGap = MutableStateFlow<AccTimeGap?>(null)
    val accTimeGap: StateFlow<AccTimeGap?> = _accTimeGap.asStateFlow()
    private val _hmaState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hmaState: StateFlow<MbCanBinaryState> = _hmaState.asStateFlow()
    private val _bsdState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val bsdState: StateFlow<MbCanBinaryState> = _bsdState.asStateFlow()
    private val _dowState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val dowState: StateFlow<MbCanBinaryState> = _dowState.asStateFlow()
    private val _fcwState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val fcwState: StateFlow<MbCanBinaryState> = _fcwState.asStateFlow()
    private val _fcwSensitivity = MutableStateFlow<FcwSensitivity?>(null)
    val fcwSensitivity: StateFlow<FcwSensitivity?> = _fcwSensitivity.asStateFlow()
    private val _ldwSensitivity = MutableStateFlow<LdwSensitivity?>(null)
    val ldwSensitivity: StateFlow<LdwSensitivity?> = _ldwSensitivity.asStateFlow()
    private val _hvacAcMaxState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hvacAcMaxState: StateFlow<MbCanBinaryState> = _hvacAcMaxState.asStateFlow()
    private val _frontWindscreenHeatState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val frontWindscreenHeatState: StateFlow<MbCanBinaryState> = _frontWindscreenHeatState.asStateFlow()
    private val _hvacDefrosterState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hvacDefrosterState: StateFlow<MbCanBinaryState> = _hvacDefrosterState.asStateFlow()
    private val _hvacAirRecirculationState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hvacAirRecirculationState: StateFlow<MbCanBinaryState> = _hvacAirRecirculationState.asStateFlow()
    private val _hvacAcPowerState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hvacAcPowerState: StateFlow<MbCanBinaryState> = _hvacAcPowerState.asStateFlow()
    private val _hvacAcCleanWhenLockedState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hvacAcCleanWhenLockedState: StateFlow<MbCanBinaryState> = _hvacAcCleanWhenLockedState.asStateFlow()
    private val _hvacAutoState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hvacAutoState: StateFlow<MbCanBinaryState> = _hvacAutoState.asStateFlow()
    private val _hvacAnionPurifyState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hvacAnionPurifyState: StateFlow<MbCanBinaryState> = _hvacAnionPurifyState.asStateFlow()
    private val _firstBlowingState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val firstBlowingState: StateFlow<MbCanBinaryState> = _firstBlowingState.asStateFlow()
    private val _btReduceFanState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val btReduceFanState: StateFlow<MbCanBinaryState> = _btReduceFanState.asStateFlow()
    private val _autoVentilationState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val autoVentilationState: StateFlow<MbCanBinaryState> = _autoVentilationState.asStateFlow()
    private val _hvacDefrosterFrontState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hvacDefrosterFrontState: StateFlow<MbCanBinaryState> = _hvacDefrosterFrontState.asStateFlow()
    private val _audioVolumeSpeedState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val audioVolumeSpeedState: StateFlow<MbCanBinaryState> = _audioVolumeSpeedState.asStateFlow()
    private val _audioVolumeSpeedModeState = MutableStateFlow<Int?>(null)
    val audioVolumeSpeedModeState: StateFlow<Int?> = _audioVolumeSpeedModeState.asStateFlow()
    private val _audioVolumeState = MutableStateFlow<Int?>(null)
    val audioVolumeState: StateFlow<Int?> = _audioVolumeState.asStateFlow()
    private val _audioVolumeLastNonZeroInSession = MutableStateFlow<Int?>(null)
    private val _engineRpmState = MutableStateFlow<Float?>(null)
    val engineRpmState: StateFlow<Float?> = _engineRpmState.asStateFlow()
    private val _engineTemperatureState = MutableStateFlow<Float?>(null)
    val engineTemperatureState: StateFlow<Float?> = _engineTemperatureState.asStateFlow()
    private val _carSpeedState = MutableStateFlow<Float?>(null)
    val carSpeedState: StateFlow<Float?> = _carSpeedState.asStateFlow()
    private val _gearBoxModeState = MutableStateFlow<String?>(null)
    val gearBoxModeState: StateFlow<String?> = _gearBoxModeState.asStateFlow()
    private val _accStatusState = MutableStateFlow<String?>(null)
    val accStatusState: StateFlow<String?> = _accStatusState.asStateFlow()
    private val _ignitionKeyState = MutableStateFlow<String?>(null)
    val ignitionKeyState: StateFlow<String?> = _ignitionKeyState.asStateFlow()
    private val _huSystemModeState = MutableStateFlow<String?>(null)
    val huSystemModeState: StateFlow<String?> = _huSystemModeState.asStateFlow()
    private val _gasPedalPercentState = MutableStateFlow<Float?>(null)
    val gasPedalPercentState: StateFlow<Float?> = _gasPedalPercentState.asStateFlow()
    private val _brakePedalPressedState = MutableStateFlow<Boolean?>(null)
    val brakePedalPressedState: StateFlow<Boolean?> = _brakePedalPressedState.asStateFlow()
    private val _wiperOperatingModeState = MutableStateFlow<WiperOperatingMode?>(null)
    val wiperOperatingModeState: StateFlow<WiperOperatingMode?> = _wiperOperatingModeState.asStateFlow()
    private val _rainDetectedState = MutableStateFlow<Boolean?>(null)
    val rainDetectedState: StateFlow<Boolean?> = _rainDetectedState.asStateFlow()
    private val _highBeamOnState = MutableStateFlow<Boolean?>(null)
    val highBeamOnState: StateFlow<Boolean?> = _highBeamOnState.asStateFlow()
    private val _hazardActiveState = MutableStateFlow<Boolean?>(null)
    val hazardActiveState: StateFlow<Boolean?> = _hazardActiveState.asStateFlow()
    private val _drlOnState = MutableStateFlow<Boolean?>(null)
    val drlOnState: StateFlow<Boolean?> = _drlOnState.asStateFlow()
    private val _epbParkLampOnState = MutableStateFlow<Boolean?>(null)
    val epbParkLampOnState: StateFlow<Boolean?> = _epbParkLampOnState.asStateFlow()
    private val _engineOilPressureWarningState = MutableStateFlow<Boolean?>(null)
    val engineOilPressureWarningState: StateFlow<Boolean?> = _engineOilPressureWarningState.asStateFlow()
    private val _brakeFluidWarningState = MutableStateFlow<Boolean?>(null)
    val brakeFluidWarningState: StateFlow<Boolean?> = _brakeFluidWarningState.asStateFlow()
    private val _currentGearNumberState = MutableStateFlow<Int?>(null)
    val currentGearNumberState: StateFlow<Int?> = _currentGearNumberState.asStateFlow()
    private val _targetGearNumberState = MutableStateFlow<Int?>(null)
    val targetGearNumberState: StateFlow<Int?> = _targetGearNumberState.asStateFlow()
    private val _frmDxTarObjState = MutableStateFlow<Int?>(null)
    val frmDxTarObjState: StateFlow<Int?> = _frmDxTarObjState.asStateFlow()
    @Volatile private var frmDxTarObjRaw: Int? = null
    @Volatile private var frmObjValidRaw: Int? = null
    /** Raw CEM_2 / ICM door & seat-belt values for journal / future UI (scale TBD on car). */
    private val _vhalDoorAjarRaw = MutableStateFlow<Map<String, Int>>(emptyMap())
    val vhalDoorAjarRaw: StateFlow<Map<String, Int>> = _vhalDoorAjarRaw.asStateFlow()
    private val _vhalSeatBeltRaw = MutableStateFlow<Map<String, Int>>(emptyMap())
    val vhalSeatBeltRaw: StateFlow<Map<String, Int>> = _vhalSeatBeltRaw.asStateFlow()
    private val _sunshadePositionState = MutableStateFlow<ShadeRoofPosition?>(null)
    val sunshadePositionState: StateFlow<ShadeRoofPosition?> = _sunshadePositionState.asStateFlow()
    private val _sunroofPositionState = MutableStateFlow<ShadeRoofPosition?>(null)
    val sunroofPositionState: StateFlow<ShadeRoofPosition?> = _sunroofPositionState.asStateFlow()
    private val _windowFrontLeftState = MutableStateFlow<WindowPanePosition?>(null)
    val windowFrontLeftState: StateFlow<WindowPanePosition?> = _windowFrontLeftState.asStateFlow()
    private val _windowFrontRightState = MutableStateFlow<WindowPanePosition?>(null)
    val windowFrontRightState: StateFlow<WindowPanePosition?> = _windowFrontRightState.asStateFlow()
    private val _windowRearLeftState = MutableStateFlow<WindowPanePosition?>(null)
    val windowRearLeftState: StateFlow<WindowPanePosition?> = _windowRearLeftState.asStateFlow()
    private val _windowRearRightState = MutableStateFlow<WindowPanePosition?>(null)
    val windowRearRightState: StateFlow<WindowPanePosition?> = _windowRearRightState.asStateFlow()
    private val _bodyComfortRaw = MutableStateFlow(BodyComfortRawRead())
    val bodyComfortRaw: StateFlow<BodyComfortRawRead> = _bodyComfortRaw.asStateFlow()
    private var lastGasPedalPosition: Float? = null
    private var lastGasPedalInvalid: Int? = null
    private val _reverseGearSwitchState = MutableStateFlow<Boolean?>(null)
    val reverseGearSwitchState: StateFlow<Boolean?> = _reverseGearSwitchState.asStateFlow()
    private val _fuelLevelPercentState = MutableStateFlow<UInt?>(null)
    val fuelLevelPercentState: StateFlow<UInt?> = _fuelLevelPercentState.asStateFlow()
    private val _odometerKmState = MutableStateFlow<UInt?>(null)
    val odometerKmState: StateFlow<UInt?> = _odometerKmState.asStateFlow()
    private val _wheelPulseState = MutableStateFlow<vad.dashing.tbox.vehicle.WheelCounters?>(null)
    val wheelPulseState: StateFlow<vad.dashing.tbox.vehicle.WheelCounters?> = _wheelPulseState.asStateFlow()
    /** Scratch buffer: VHAL may deliver four pulse corners in one coalesced batch — emit once. */
    private var scratchWheelPulse: vad.dashing.tbox.vehicle.WheelCounters? = null
    private var wheelPulseScratchDirty = false
    @Volatile private var lastEmittedWheelPulse: vad.dashing.tbox.vehicle.WheelCounters? = null
    private val _outsideTemperatureState = MutableStateFlow<Float?>(null)
    val outsideTemperatureState: StateFlow<Float?> = _outsideTemperatureState.asStateFlow()
    private val _wheelsPressureState = MutableStateFlow(Wheels())
    val wheelsPressureState: StateFlow<Wheels> = _wheelsPressureState.asStateFlow()
    private val _wheelsTemperatureState = MutableStateFlow(Wheels())
    val wheelsTemperatureState: StateFlow<Wheels> = _wheelsTemperatureState.asStateFlow()
    private val _currentFuelConsumptionState = MutableStateFlow<Float?>(null)
    val currentFuelConsumptionState: StateFlow<Float?> = _currentFuelConsumptionState.asStateFlow()
    private val _averageFuelConsumptionState = MutableStateFlow<Float?>(null)
    val averageFuelConsumptionState: StateFlow<Float?> = _averageFuelConsumptionState.asStateFlow()
    private val _distanceToNextMaintenanceKmState = MutableStateFlow<UInt?>(null)
    val distanceToNextMaintenanceKmState: StateFlow<UInt?> = _distanceToNextMaintenanceKmState.asStateFlow()
    private val _distanceToFuelEmptyKmState = MutableStateFlow<UInt?>(null)
    val distanceToFuelEmptyKmState: StateFlow<UInt?> = _distanceToFuelEmptyKmState.asStateFlow()
    private val _insideAirQualityState = MutableStateFlow<UInt?>(null)
    val insideAirQualityState: StateFlow<UInt?> = _insideAirQualityState.asStateFlow()
    private val _outsideAirQualityState = MutableStateFlow<UInt?>(null)
    val outsideAirQualityState: StateFlow<UInt?> = _outsideAirQualityState.asStateFlow()
    private val _steerAngleState = MutableStateFlow<Float?>(null)
    val steerAngleState: StateFlow<Float?> = _steerAngleState.asStateFlow()
    private val _steerSpeedState = MutableStateFlow<Float?>(null)
    val steerSpeedState: StateFlow<Float?> = _steerSpeedState.asStateFlow()
    private val _turnSignalsState = MutableStateFlow(TurnSignalsState())
    val turnSignalsState: StateFlow<TurnSignalsState> = _turnSignalsState.asStateFlow()
    private val _lateralAccelerationState = MutableStateFlow<Float?>(null)
    val lateralAccelerationState: StateFlow<Float?> = _lateralAccelerationState.asStateFlow()

    private val _frontLeftSeatModeState = MutableStateFlow<MbCanSeatModeState>(MbCanSeatModeState.Unknown)
    val frontLeftSeatModeState: StateFlow<MbCanSeatModeState> = _frontLeftSeatModeState.asStateFlow()
    private val _frontRightSeatModeState = MutableStateFlow<MbCanSeatModeState>(MbCanSeatModeState.Unknown)
    val frontRightSeatModeState: StateFlow<MbCanSeatModeState> = _frontRightSeatModeState.asStateFlow()
    private val _rearLeftSeatModeState = MutableStateFlow<MbCanSeatModeState>(MbCanSeatModeState.Unknown)
    val rearLeftSeatModeState: StateFlow<MbCanSeatModeState> = _rearLeftSeatModeState.asStateFlow()
    private val _rearRightSeatModeState = MutableStateFlow<MbCanSeatModeState>(MbCanSeatModeState.Unknown)
    val rearRightSeatModeState: StateFlow<MbCanSeatModeState> = _rearRightSeatModeState.asStateFlow()

    private val _carSettingsEpsMode = MutableStateFlow<Int?>(null)
    val carSettingsEpsMode: StateFlow<Int?> = _carSettingsEpsMode.asStateFlow()
    private val _carSettingsDriveMode = MutableStateFlow<Int?>(null)
    val carSettingsDriveMode: StateFlow<Int?> = _carSettingsDriveMode.asStateFlow()
    private val _carSettingsDriveMode6dctWet = MutableStateFlow<Int?>(null)
    val carSettingsDriveMode6dctWet: StateFlow<Int?> = _carSettingsDriveMode6dctWet.asStateFlow()
    private val _hudSwitchState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hudSwitchState: StateFlow<MbCanBinaryState> = _hudSwitchState.asStateFlow()
    private val _hudHeight = MutableStateFlow<Int?>(null)
    val hudHeight: StateFlow<Int?> = _hudHeight.asStateFlow()
    private val _hudBrightness = MutableStateFlow<Int?>(null)
    val hudBrightness: StateFlow<Int?> = _hudBrightness.asStateFlow()
    private val _hudDisplayMode = MutableStateFlow<Int?>(null)
    val hudDisplayMode: StateFlow<Int?> = _hudDisplayMode.asStateFlow()
    private val _hudAutoBrightnessState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val hudAutoBrightnessState: StateFlow<MbCanBinaryState> = _hudAutoBrightnessState.asStateFlow()
    private val _icmBrightnessMode = MutableStateFlow<Int?>(null)
    val icmBrightnessMode: StateFlow<Int?> = _icmBrightnessMode.asStateFlow()
    private val _icmManualBrightness = MutableStateFlow<Int?>(null)
    val icmManualBrightness: StateFlow<Int?> = _icmManualBrightness.asStateFlow()
    private val _overspeedAlarmKmh = MutableStateFlow<Int?>(null)
    val overspeedAlarmKmh: StateFlow<Int?> = _overspeedAlarmKmh.asStateFlow()
    private val _atmoLightMode = MutableStateFlow<Int?>(null)
    val atmoLightMode: StateFlow<Int?> = _atmoLightMode.asStateFlow()
    private val _atmoLightBrightness = MutableStateFlow<Int?>(null)
    val atmoLightBrightness: StateFlow<Int?> = _atmoLightBrightness.asStateFlow()
    private val _atmoLightColor = MutableStateFlow<Int?>(null)
    val atmoLightColor: StateFlow<Int?> = _atmoLightColor.asStateFlow()
    private val _atmoLightStaticEffect = MutableStateFlow<Int?>(null)
    val atmoLightStaticEffect: StateFlow<Int?> = _atmoLightStaticEffect.asStateFlow()
    private val _atmoLight64Colour = MutableStateFlow<Int?>(null)
    val atmoLight64Colour: StateFlow<Int?> = _atmoLight64Colour.asStateFlow()
    private val _atmoLightMusicRhythm = MutableStateFlow<Int?>(null)
    val atmoLightMusicRhythm: StateFlow<Int?> = _atmoLightMusicRhythm.asStateFlow()
    private val _atmoLightDriveModeLink = MutableStateFlow<Int?>(null)
    val atmoLightDriveModeLink: StateFlow<Int?> = _atmoLightDriveModeLink.asStateFlow()
    private val _atmoLightBreathingLamp = MutableStateFlow<Int?>(null)
    /** A9 CFG 29 only — no A10 VHAL id, stays null on Android 10. */
    val atmoLightBreathingLamp: StateFlow<Int?> = _atmoLightBreathingLamp.asStateFlow()
    private val _atmoLightWelcomeLamp = MutableStateFlow<Int?>(null)
    val atmoLightWelcomeLamp: StateFlow<Int?> = _atmoLightWelcomeLamp.asStateFlow()
    private val _slaRecognizedSpeedLimitKmh = MutableStateFlow<Int?>(null)
    val slaRecognizedSpeedLimitKmh: StateFlow<Int?> = _slaRecognizedSpeedLimitKmh.asStateFlow()
    private val _slaOnOffState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val slaOnOffState: StateFlow<MbCanBinaryState> = _slaOnOffState.asStateFlow()
    private var slaLkaOnOffRaw: Int? = null
    private var slaLkaStateRaw: Int? = null
    private var slaLkaLimitRaw: Int? = null
    private val _slaSignUiState = MutableStateFlow<SlaSignUiState>(SlaSignUiState.Inactive)
    val slaSignUiState: StateFlow<SlaSignUiState> = _slaSignUiState.asStateFlow()
    private val _speedLimiterState = MutableStateFlow<MbCanBinaryState>(MbCanBinaryState.Unknown)
    val speedLimiterState: StateFlow<MbCanBinaryState> = _speedLimiterState.asStateFlow()
    private val _speedLimiterSwitchRaw = MutableStateFlow<Int?>(null)
    val speedLimiterSwitchRaw: StateFlow<Int?> = _speedLimiterSwitchRaw.asStateFlow()
    private val _speedLimiterValueSetRaw = MutableStateFlow<Int?>(null)
    val speedLimiterValueSetRaw: StateFlow<Int?> = _speedLimiterValueSetRaw.asStateFlow()
    private val _accCruiseMode = MutableStateFlow<Int?>(null)
    val accCruiseMode: StateFlow<Int?> = _accCruiseMode.asStateFlow()
    private val _accCruiseVSetDisKmh = MutableStateFlow<Int?>(null)
    val accCruiseVSetDisKmh: StateFlow<Int?> = _accCruiseVSetDisKmh.asStateFlow()
    private val _accFrmFeedbackAvailable = MutableStateFlow(false)
    val accFrmFeedbackAvailable: StateFlow<Boolean> = _accFrmFeedbackAvailable.asStateFlow()
    /** Sticky: true after any non-zero ACCMode this bind session (AUTO cruise path). */
    private val _accModeEverNonZero = MutableStateFlow(false)
    val accModeEverNonZero: StateFlow<Boolean> = _accModeEverNonZero.asStateFlow()
    /** Conventional CCS: EMS CruiseControlStatus (2-bit). Engaged ∈ {1,2} like A9 Gasped. */
    private val _ccsCruiseStatus = MutableStateFlow<Int?>(null)
    val ccsCruiseStatus: StateFlow<Int?> = _ccsCruiseStatus.asStateFlow()

    private val stateEngine = MbCanSignalStateEngine(
        steeringFlow = _steeringWheelHeatState,
        wiperMaintenanceFlow = _wiperMaintenanceState,
        parkingRadarFlow = _parkingRadarState,
        rearFogFlow = _rearFogState,
        avhFlow = _avhState,
        hdcFlow = _hdcState,
        espOffFlow = _espOffState,
        tjaIcaFlow = _tjaIcaState,
        hmaFlow = _hmaState,
        hvacAcMaxFlow = _hvacAcMaxState,
        windshieldHeatFlow = _frontWindscreenHeatState,
        hvacDefrosterFlow = _hvacDefrosterState,
        hvacAirRecirculationFlow = _hvacAirRecirculationState,
        hvacAcPowerFlow = _hvacAcPowerState,
        hvacAcCleanWhenLockedFlow = _hvacAcCleanWhenLockedState,
        hvacAutoStateFlow = _hvacAutoState,
        hvacDefrosterFrontFlow = _hvacDefrosterFrontState,
        wirelessChargingFlow = MutableStateFlow(MbCanBinaryState.Unknown),
        volumeSpeedFlow = _audioVolumeSpeedState,
        frontLeftSeatFlow = _frontLeftSeatModeState,
        frontRightSeatFlow = _frontRightSeatModeState,
        rearLeftSeatFlow = _rearLeftSeatModeState,
        rearRightSeatFlow = _rearRightSeatModeState,
        onBurstRequested = { requestBurstPolling() },
    )

    private data class PushDebugBucket(
        val count: Int,
        val areaId: Int,
        val value: Any?,
    )

    private fun currentUnavailableReason(): String =
        (availability.value as? MbCanAvailability.Unavailable)?.reason ?: "VHAL unavailable"

    internal fun isPropertyPermissionDenied(propertyId: Int): Boolean =
        permissionDenialTracker.isDenied(propertyId)

    private fun permissionDeniedReasonForProperty(propertyId: Int): String? {
        return if (permissionDenialTracker.isDenied(propertyId)) {
            "Missing VHAL permission for propertyId=$propertyId"
        } else {
            null
        }
    }

    private fun permissionDeniedReasonForSignal(signal: MbCanSignal): String? {
        val ids = signalReadPropertyIds(signal)
        return if (permissionDenialTracker.areAllDenied(ids)) {
            "Missing VHAL permission for signal=$signal"
        } else {
            null
        }
    }

    internal fun logInfo(message: String) {
        MbCanDiagnostics.log(level = "INFO", tag = LOG_TAG, message = message)
    }

    internal fun logDebug(message: String) {
        MbCanDiagnostics.log(level = "DEBUG", tag = LOG_TAG, message = message)
    }

    internal fun logWarn(message: String) {
        MbCanDiagnostics.log(level = "WARN", tag = LOG_TAG, message = message)
    }

    internal fun logError(message: String) {
        MbCanDiagnostics.log(level = "ERROR", tag = LOG_TAG, message = message)
    }

    internal fun pushRateForPropertyId(propertyId: Int): Float {
        // RPM/speed are continuous signals on many VHAL stacks; 0.0f can suppress callbacks there.
        return when (propertyId) {
            VHAL_ENGINE_RPM_PROPERTY_ID,
            VHAL_CAR_SPEED_PROPERTY_ID,
            VHAL_STEERING_WHEEL_ANGLE_PROPERTY_ID,
            VHAL_ENGINE_TEMPERATURE_PROPERTY_ID,
            VHAL_EMS_GAS_PEDAL_POSITION_PROPERTY_ID -> PUSH_RATE_CONTINUOUS
            else -> PUSH_RATE_ON_CHANGE
        }
    }

    internal fun logPropertyConfigOnce(manager: Any, propertyId: Int) {
        synchronized(loggedPropertyConfigs) {
            if (!loggedPropertyConfigs.add(propertyId)) return
        }
        runCatching {
            val getPropertyList = manager.javaClass.methods.firstOrNull {
                it.name == "getPropertyList" && it.parameterCount == 0
            } ?: return@runCatching logWarn("VHAL property config unavailable propertyId=$propertyId (getPropertyList missing)")
            val list = getPropertyList.invoke(manager) as? Iterable<*>
                ?: return@runCatching logWarn("VHAL property config unavailable propertyId=$propertyId (empty property list)")
            val cfg = list.firstOrNull { item ->
                val id = runCatching { item?.javaClass?.getMethod("getPropertyId")?.invoke(item) as? Int }.getOrNull()
                id == propertyId
            } ?: return@runCatching logWarn("VHAL property config not found propertyId=$propertyId")

            fun invokeInt(name: String): Int? =
                runCatching { cfg.javaClass.getMethod(name).invoke(cfg) as? Int }.getOrNull()
            fun invokeFloat(name: String): Float? =
                runCatching { cfg.javaClass.getMethod(name).invoke(cfg) as? Float }.getOrNull()
            fun invokeAreaIds(): String {
                val value = runCatching { cfg.javaClass.getMethod("getAreaIds").invoke(cfg) }.getOrNull()
                return when (value) {
                    is IntArray -> value.joinToString(prefix = "[", postfix = "]")
                    is Array<*> -> value.joinToString(prefix = "[", postfix = "]")
                    else -> "[]"
                }
            }

            val changeMode = invokeInt("getChangeMode")
            val access = invokeInt("getAccess")
            val minRate = invokeFloat("getMinSampleRate")
            val maxRate = invokeFloat("getMaxSampleRate")
            val areaIds = invokeAreaIds()
            logInfo(
                "VHAL property config propertyId=$propertyId changeMode=$changeMode access=$access " +
                    "minRate=$minRate maxRate=$maxRate areaIds=$areaIds"
            )
        }.onFailure {
            logWarn("VHAL property config read failed propertyId=$propertyId error=${it.javaClass.simpleName}: ${it.message}")
        }
    }

    internal fun logReadFailure(propertyId: Int, areaId: Int, throwable: Throwable) {
        val key = "$propertyId:$areaId:${throwable.javaClass.name}"
        synchronized(readErrorsLogged) {
            if (readErrorsLogged.size >= MAX_LOGGED_ERROR_KEYS || !readErrorsLogged.add(key)) return
        }
        val root = (throwable.cause ?: throwable)
        val prefix = if (root is SecurityException) "POSSIBLE_PERMISSION" else "READ_FAILED"
        if (
            root is SecurityException &&
            (
                root.message?.contains(CAR_INFO_PERMISSION) == true ||
                    root.message?.contains(CAR_ENGINE_DETAILED_PERMISSION) == true
                )
        ) {
            permissionDenialTracker.markDenied(propertyId)
        }
        MbCanDiagnostics.log(
            level = "WARN",
            tag = LOG_TAG,
            message = "$prefix propertyId=$propertyId areaId=$areaId " +
                "error=${root.javaClass.simpleName}: ${root.message}"
        )
    }

    internal fun logWriteFailure(propertyId: Int, areaId: Int, value: Int, throwable: Throwable) {
        val key = "$propertyId:$areaId:$value:${throwable.javaClass.name}"
        synchronized(writeErrorsLogged) {
            if (writeErrorsLogged.size >= MAX_LOGGED_ERROR_KEYS || !writeErrorsLogged.add(key)) return
        }
        val root = (throwable.cause ?: throwable)
        val prefix = if (root is SecurityException) "POSSIBLE_PERMISSION" else "WRITE_FAILED"
        if (
            root is SecurityException &&
            (
                root.message?.contains(CAR_INFO_PERMISSION) == true ||
                    root.message?.contains(CAR_ENGINE_DETAILED_PERMISSION) == true
                )
        ) {
            permissionDenialTracker.markDenied(propertyId)
        }
        MbCanDiagnostics.log(
            level = "WARN",
            tag = LOG_TAG,
            message = "$prefix propertyId=$propertyId areaId=$areaId value=$value " +
                "error=${root.javaClass.simpleName}: ${root.message}"
        )
    }

    private val earlyBootGate = Mutex()
    @Volatile
    private var earlyBootGatePassed = false

    /**
     * NLS binds this process before BOOT_COMPLETED. Car service is often not up yet,
     * so the first A10 connect waits out that window once. A later restart, when
     * boot has already finished, connects immediately.
     */
    private suspend fun awaitEarlyBootIfNeeded() {
        if (earlyBootGatePassed) return
        earlyBootGate.withLock {
            if (earlyBootGatePassed) return@withLock
            val raw = VhalBootGate.readBootCompleted()
            if (!VhalBootGate.shouldDefer(raw, gateAlreadyPassed = false)) {
                logInfo("VHAL init boot already completed raw=${raw ?: "unreadable"}")
                earlyBootGatePassed = true
                return@withLock
            }
            logInfo("VHAL init deferred until sys.boot_completed (early start, raw=$raw)")
            val startedAt = SystemClock.elapsedRealtime()
            var latest = raw
            while (
                VhalBootGate.shouldDefer(latest, gateAlreadyPassed = false) &&
                SystemClock.elapsedRealtime() - startedAt < VhalBootGate.MAX_WAIT_MS
            ) {
                delay(VhalBootGate.POLL_MS)
                latest = VhalBootGate.readBootCompleted()
            }
            logInfo(
                "VHAL init continuing bootCompletedRaw=${latest ?: "unreadable"} " +
                    "waitedMs=${SystemClock.elapsedRealtime() - startedAt}"
            )
            earlyBootGatePassed = true
        }
    }

    private suspend fun ensureConnected(): MbCanAvailability = withContext(Dispatchers.Default) {
        awaitEarlyBootIfNeeded()
        var newlyConnected = false
        val result = carConnectMutex.withLock {
            val context = CanRuntime.appContext()
                ?: return@withLock MbCanAvailability.Unavailable("No app context").also {
                    val reason = "No app context"
                    if (lastAvailabilityReason != reason) {
                        logWarn("Availability: $reason")
                        lastAvailabilityReason = reason
                    }
                }
            val existing = bridge
            val canReuse = VhalCarConnectionPolicy.shouldReuseExistingBridge(
                bridgePresent = existing != null,
                serviceConnected = existing?.isServiceConnected() == true,
                availabilityAvailable = availability.value is MbCanAvailability.Available,
            )
            if (canReuse) {
                return@withLock availability.value
            }
            // Drop stale / disconnected bridge before opening another Car session.
            if (existing != null) {
                releaseBridge(existing)
                bridge = null
            }
            val newBridge = CarPropertyBridge(context, carSessionCounter.incrementAndGet()).also { created ->
                created.onServiceConnectionLost = { onCarServiceDisconnected(created) }
            }
            val serviceWaitMs = if (firstCarConnectPending) FIRST_CAR_SERVICE_WAIT_MS else CAR_SERVICE_WAIT_MS
            firstCarConnectPending = false
            val connectResult = newBridge.connect(serviceWaitMs)
            _availability.value = connectResult
            if (connectResult is MbCanAvailability.Available) {
                bridge = newBridge
                newlyConnected = true
                if (lastAvailabilityReason != "AVAILABLE") {
                    logInfo("Availability: AVAILABLE")
                    lastAvailabilityReason = "AVAILABLE"
                }
            } else {
                releaseBridge(newBridge)
                val reason = (connectResult as? MbCanAvailability.Unavailable)?.reason ?: "VHAL unavailable"
                if (lastAvailabilityReason != reason) {
                    logWarn("Availability: $reason")
                    lastAvailabilityReason = reason
                }
            }
            connectResult
        }
        // Push listeners must be (re)armed after a new Car session even when interests
        // were registered while bridge was null (poll alone is 30s).
        if (newlyConnected) {
            val interests = sourceMutex.withLock { sourceSignals.values.flatten().toSet() }
            if (interests.isNotEmpty()) {
                syncPushListeners(interests)
            }
        }
        result
    }

    /**
     * Car binder died while we still held a [CarPropertyBridge]. Drop the dead session and
     * schedule reconnect + push re-subscribe — critical for overlay-only A10 (no Activity warm-up).
     *
     * [source] must still be the active [bridge]. A timed-out connect also unbinds and the Car
     * service later delivers [android.content.ServiceConnection.onServiceDisconnected] for that
     * abandoned session; acting on it used to tear down a newer successful connection.
     */
    private fun onCarServiceDisconnected(source: CarPropertyBridge) {
        scope.launch {
            val generation = carConnectMutex.withLock {
                if (!VhalCarConnectionPolicy.shouldReconnectAfterDisconnect(bridge === source)) {
                    logInfo("Car service disconnected ignored: stale session=${source.sessionId}")
                    return@withLock null
                }
                val generation = carReconnectGeneration.incrementAndGet()
                releaseBridge(source)
                bridge = null
                val reason = "Car service disconnected"
                _availability.value = MbCanAvailability.Unavailable(reason)
                if (lastAvailabilityReason != reason) {
                    logWarn("Availability: $reason")
                    lastAvailabilityReason = reason
                }
                generation
            } ?: return@launch
            delay(CAR_RECONNECT_DELAY_MS)
            if (generation != carReconnectGeneration.get()) return@launch
            logInfo("VHAL reconnect after Car service disconnect")
            ensureConnected()
            restartPolling()
        }
    }

    private fun releaseBridge(target: CarPropertyBridge) {
        target.onServiceConnectionLost = null
        runCatching { target.disconnect() }
    }

    suspend fun bind(_scope: CoroutineScope) {
        logDebug("bind()")
        permissionDenialTracker.clear()
        ensureConnected()
        restartPolling()
    }

    suspend fun unbind() {
        logDebug("unbind()")
        carReconnectGeneration.incrementAndGet()
        cancelAllDebouncedClearSources()
        carConnectMutex.withLock {
            pollJob?.cancel()
            pollJob = null
            _fuelLevelPercentState.value = null
            _odometerKmState.value = null
            _outsideTemperatureState.value = null
            _wheelsPressureState.value = Wheels()
            _wheelsTemperatureState.value = Wheels()
            pushCoalesceHandler.removeCallbacks(flushPushStateRunnable)
            pushCoalesceHandler.removeCallbacks(flushPushDebugRunnable)
            synchronized(pendingPushStateLock) {
                pendingPushState.clear()
                pushStateFlushScheduled = false
            }
            synchronized(pendingPushDebugLock) {
                pendingPushDebug.clear()
                pushDebugFlushScheduled = false
            }
            bridge?.let { releaseBridge(it) }
            bridge = null
        }
    }

    suspend fun warmUpAvailabilityForUi() {
        logDebug("warmUpAvailabilityForUi()")
        val result = ensureConnected()
        // Overlay-only opens may have registered interests before Car was up, or after a
        // disconnect left push listeners unregistered — always re-sync when Available.
        if (result is MbCanAvailability.Available) {
            val interests = sourceMutex.withLock { sourceSignals.values.flatten().toSet() }
            syncPushListeners(interests)
        }
    }

    suspend fun startKeyDiagnostics(
        onEvent: (VhalKeyDiagnosticEvent) -> Unit,
        onError: (propertyId: Int, areaId: Int) -> Unit,
    ): List<VhalKeyDiagnosticSubscription> {
        val session = keyDiagnosticSession.incrementAndGet()
        val availability = ensureConnected()
        if (availability !is MbCanAvailability.Available) {
            val reason = (availability as? MbCanAvailability.Unavailable)?.reason ?: "VHAL unavailable"
            return KEY_DIAGNOSTIC_PROPERTY_IDS.map {
                VhalKeyDiagnosticSubscription(it, false, reason)
            }
        }
        return withContext(stateApplyDispatcher) {
            if (session != keyDiagnosticSession.get()) return@withContext emptyList()
            runCatching {
                bridge?.startDiagnosticSubscriptions(
                    propertyIds = KEY_DIAGNOSTIC_PROPERTY_IDS,
                    onChange = onEvent,
                    onError = onError,
                ) ?: KEY_DIAGNOSTIC_PROPERTY_IDS.map {
                    VhalKeyDiagnosticSubscription(it, false, "VHAL bridge unavailable")
                }
            }.getOrElse { error ->
                val root = (error as? java.lang.reflect.InvocationTargetException)?.targetException ?: error
                KEY_DIAGNOSTIC_PROPERTY_IDS.map {
                    VhalKeyDiagnosticSubscription(
                        it,
                        false,
                        "${root.javaClass.simpleName}: ${root.message ?: "unknown"}",
                    )
                }
            }
        }
    }

    fun stopKeyDiagnosticsAsync() {
        keyDiagnosticSession.incrementAndGet()
        scope.launch { bridge?.stopDiagnosticSubscriptions() }
    }

    /**
     * Production door-panel buttons. Separate from the diagnostic listener so the test
     * window can subscribe at the same time. Value 1 is the press.
     */
    suspend fun startDoorHardKeyTracking(
        onEvent: (VhalKeyDiagnosticEvent) -> Unit,
    ): Boolean {
        val availability = ensureConnected()
        if (availability !is MbCanAvailability.Available) return false
        return withContext(stateApplyDispatcher) {
            bridge?.startDoorHardKeyTracking(onEvent) == true
        }
    }

    fun stopDoorHardKeyTrackingAsync() {
        scope.launch { bridge?.stopDoorHardKeyTracking() }
    }

    /**
     * Deep diagnostics: subscribes every [DeepDiagnosticsCatalog] property id on the
     * shared deep listener (on-change rate) in small batches so binder registration
     * cannot storm the CarPropertyManager. Raw events go to [DeepCanDiagnostics].
     */
    suspend fun startDeepDiagnostics(): String {
        val session = deepDiagnosticSession.incrementAndGet()
        DeepCanDiagnostics.reset()
        val ids = DeepDiagnosticsCatalog.vhalPropertyIds
        DeepCanDiagnostics.report(DeepCanDiagnostics.VHAL_TAG, "deepDiag vhal session start ids=${ids.size}")
        val availability = ensureConnected()
        if (availability !is MbCanAvailability.Available) {
            val reason = (availability as? MbCanAvailability.Unavailable)?.reason ?: "VHAL unavailable"
            DeepCanDiagnostics.report(DeepCanDiagnostics.VHAL_TAG, "deepDiag vhal unavailable reason=$reason")
            return reason
        }
        return withContext(stateApplyDispatcher) {
            val configs = bridge?.listPropertyConfigs().orEmpty()
            configs.forEach { cfg ->
                val areas = if (cfg.areaIds.isEmpty()) "[]" else cfg.areaIds.joinToString(",", "[", "]")
                val name = DeepDiagnosticsCatalog.annotateVhalPropertyId(cfg.propertyId)?.let { " name=$it" } ?: ""
                DeepCanDiagnostics.report(
                    DeepCanDiagnostics.VHAL_TAG,
                    "vhal config propertyId=${cfg.propertyId} access=${cfg.access ?: "?"} " +
                        "changeMode=${cfg.changeMode ?: "?"} areas=$areas type=${cfg.typeName ?: "?"}$name",
                )
            }
            val readableIds = configs
                .filter { bridge?.isReadableAccess(it.access) == true }
                .map { it.propertyId }
            val subscribeIds = (ids + readableIds).distinct()
            var baselined = 0
            subscribeIds.forEach { propertyId ->
                if (session != deepDiagnosticSession.get()) return@withContext "cancelled"
                val areas = configs.firstOrNull { it.propertyId == propertyId }?.areaIds?.ifEmpty { null } ?: listOf(0)
                areas.take(MAX_BASELINE_AREAS).forEach { areaId ->
                    val value = bridge?.getPropertyValue(propertyId, areaId, quiet = true) ?: return@forEach
                    DeepCanDiagnostics.recordVhalEvent(
                        propertyId = propertyId,
                        areaId = areaId,
                        value = value,
                        valueType = value.javaClass.simpleName,
                        status = null,
                        timestampNanos = null,
                    )
                    baselined++
                }
                delay(DEEP_BASELINE_PACE_MS)
            }
            DeepCanDiagnostics.report(
                DeepCanDiagnostics.VHAL_TAG,
                "deepDiag vhal baseline values=$baselined configs=${configs.size} subscribe=${subscribeIds.size}",
            )
            var subscribed = 0
            val failures = mutableListOf<String>()
            subscribeIds.chunked(DEEP_DIAGNOSTIC_BATCH_SIZE).forEach { chunk ->
                if (session != deepDiagnosticSession.get()) return@withContext "cancelled"
                chunk.forEach { propertyId ->
                    val result = bridge?.startDeepDiagnosticSubscription(propertyId)
                    if (result?.subscribed == true) {
                        subscribed++
                    } else {
                        failures.add("${propertyId}:${result?.detail ?: "bridge unavailable"}")
                    }
                }
                delay(DEEP_DIAGNOSTIC_BATCH_DELAY_MS)
            }
            if (session != deepDiagnosticSession.get()) return@withContext "cancelled"
            val summary = "deepDiag vhal subscribed=$subscribed failed=${failures.size} ids=${subscribeIds.size}"
            DeepCanDiagnostics.report(
                DeepCanDiagnostics.VHAL_TAG,
                if (failures.isEmpty()) summary else "$summary failures=${failures.take(15).joinToString(" | ")}"
            )
            summary
        }
    }

    fun stopDeepDiagnosticsAsync() {
        deepDiagnosticSession.incrementAndGet()
        scope.launch {
            bridge?.stopDeepDiagnosticSubscriptions()
            DeepCanDiagnostics.report(
                DeepCanDiagnostics.VHAL_TAG,
                "deepDiag vhal session stop ${DeepCanDiagnostics.stats()}"
            )
        }
    }

    suspend fun setSourceWidgetKeys(sourceId: String, widgetKeys: Set<String>) {
        cancelDebouncedClearSource(sourceId)
        val normalizedKeys = widgetKeys.map { UniversalCanRepository.normalizeWidgetDataKey(it) }
        val signals = MbCanWidgetSignalMap.signalsForNormalizedKeys(normalizedKeys)
        logDebug(
            "setSourceWidgetKeys sourceId=$sourceId widgetKeys=${widgetKeys.joinToString()} " +
                "signals=${signals.joinToString()}"
        )
        sourceMutex.withLock {
            val before = sourceSignals.values.flatten().toSet()
            if (signals.isEmpty()) sourceSignals.remove(sourceId) else sourceSignals[sourceId] = signals
            pendingPriority.addAll(sourceSignals.values.flatten().toSet() - before)
        }
        restartPolling()
    }

    suspend fun setSourceSignals(sourceId: String, signals: Set<MbCanSignal>) {
        cancelDebouncedClearSource(sourceId)
        logDebug("setSourceSignals sourceId=$sourceId signals=${signals.joinToString()}")
        sourceMutex.withLock {
            val before = sourceSignals.values.flatten().toSet()
            if (signals.isEmpty()) sourceSignals.remove(sourceId) else sourceSignals[sourceId] = signals
            pendingPriority.addAll(sourceSignals.values.flatten().toSet() - before)
        }
        restartPolling()
    }

    suspend fun prioritize(signals: Collection<MbCanSignal>) {
        if (signals.isEmpty()) return
        sourceMutex.withLock {
            val next = MbCanPollOrder.prepend(signals, pendingPriority)
            pendingPriority.clear()
            pendingPriority.addAll(next)
        }
    }

    fun enqueueClearSource(sourceId: String) {
        pendingDebouncedClearJobs.remove(sourceId)?.cancel()
        val job = debouncedClearSourceScope.launch {
            delay(CLEAR_SOURCE_PUSH_DEBOUNCE_MS)
            if (pendingDebouncedClearJobs.remove(sourceId, coroutineContext.job)) {
                logDebug("enqueueClearSource sourceId=$sourceId")
                sourceMutex.withLock { sourceSignals.remove(sourceId) }
                restartPolling()
            }
        }
        pendingDebouncedClearJobs[sourceId] = job
    }

    fun clearSourceNow(sourceId: String) {
        pendingDebouncedClearJobs.remove(sourceId)?.cancel()
        debouncedClearSourceScope.launch {
            logDebug("clearSourceNow sourceId=$sourceId")
            sourceMutex.withLock { sourceSignals.remove(sourceId) }
            restartPolling()
        }
    }

    private fun cancelAllDebouncedClearSources() {
        pendingDebouncedClearJobs.keys.toList().forEach { id ->
            pendingDebouncedClearJobs.remove(id)?.cancel()
        }
    }

    fun widgetConfigsNeedMbCan(dataKeys: Iterable<String>): Boolean =
        MbCanWidgetSignalMap.panelNeedsCan(dataKeys)

    private suspend fun restartPolling() {
        pollJob?.cancel()
        val interestedSignals = sourceMutex.withLock { sourceSignals.values.flatten().toSet() }
        syncPushListeners(interestedSignals)
        if (interestedSignals.isEmpty()) {
            sourceMutex.withLock { pendingPriority.clear() }
            logDebug("polling stopped: no interested signals")
            return
        }
        logDebug("polling started: signals=${interestedSignals.size} ${interestedSignals.joinToString()}")
        pollJob = scope.launch {
            while (true) {
                val cycle = sourceMutex.withLock {
                    val interested = sourceSignals.values.flatten().toSet()
                    val ordered = MbCanPollOrder.merge(interested, pendingPriority)
                    pendingPriority.clear()
                    ordered
                }
                if (cycle.isEmpty()) return@launch
                cycle.forEach { signal ->
                    try {
                        refreshSignal(signal)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logError("refreshSignal $signal failed: ${e.javaClass.simpleName}: ${e.message}")
                    }
                }
                val now = System.currentTimeMillis()
                val delayMs = if (now < burstUntilMs) BURST_POLL_INTERVAL_MS else NORMAL_POLL_INTERVAL_MS
                delay(delayMs)
            }
        }
    }

    private fun requestBurstPolling() {
        burstUntilMs = System.currentTimeMillis() + BURST_DURATION_MS
        logDebug("polling burst requested until=$burstUntilMs")
    }

    /**
     * A10 speed limiter: mbCAN ids 253/254 are not VHAL properties unless firmware JSON
     * explicitly remaps them to a different VHAL id. Never fall back to the mbCAN ordinal.
     */
    private fun resolveSpeedLimiterVhalPropertyId(
        mbCanPropertyId: Int,
        forWrite: Boolean = false,
    ): Int? {
        val resolved = if (forWrite) {
            FirmwareVehicleJsonMapper.resolveWritePropertyId(mbCanPropertyId)
        } else {
            FirmwareVehicleJsonMapper.resolveReadPropertyId(mbCanPropertyId)
        } ?: return null
        return resolved.takeUnless { it == mbCanPropertyId }
    }

    private fun isSpeedLimiterMbCanPropertyId(propertyId: Int): Boolean =
        propertyId == MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_SWITCH ||
            propertyId == MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_VALUESET

    private fun signalReadPropertyIds(signal: MbCanSignal): Set<Int> {
        fun resolved(id: Int): Int = FirmwareVehicleJsonMapper.resolveReadPropertyId(id) ?: id
        return when (signal) {
            MbCanSignal.SteeringWheelHeat -> setOf(resolved(MbCanKnownVehiclePropertyId.STEERING_WHEEL_HEAT_SWITCH))
            MbCanSignal.WiperMaintenance -> setOf(resolved(MbCanKnownVehiclePropertyId.WIPER_MAINTENANCE_SWITCH))
            MbCanSignal.ParkingRadar -> setOf(resolved(MbCanKnownVehiclePropertyId.PARKING_RADAR_SWITCH))
            MbCanSignal.RearFogLight -> setOf(resolved(MbCanKnownVehiclePropertyId.REAR_FOG_LIGHT))
            MbCanSignal.AutoLock -> setOf(resolved(MbCanKnownVehiclePropertyId.DOOR_AUTO_LOCK))
            MbCanSignal.AutoUnlock -> setOf(resolved(MbCanKnownVehiclePropertyId.DOOR_IGNOFF_UNLOCK))
            MbCanSignal.FollowMeHome -> setOf(resolved(MbCanKnownVehiclePropertyId.HEADLIGHTS_HOMELIGHT_DELAY))
            MbCanSignal.DriverUnlockMode -> setOf(resolved(MbCanKnownVehiclePropertyId.DRIVER_UNLOCK_MODE))
            MbCanSignal.RemoteLockFeedback -> setOf(resolved(MbCanKnownVehiclePropertyId.DEFENCES_PROMPT))
            MbCanSignal.WiperSensitivity -> setOf(resolved(MbCanKnownVehiclePropertyId.WIPER_SENSITIVITY))
            MbCanSignal.RearWiper -> setOf(resolved(MbCanKnownVehiclePropertyId.REAR_WIPER))
            MbCanSignal.MirrorAutoFold -> setOf(resolved(MbCanKnownVehiclePropertyId.MIRROR_AUTOFOLD_SW))
            MbCanSignal.LowBeamHeight -> setOf(resolved(MbCanKnownVehiclePropertyId.HIGHBEAM_ADJUST))
            MbCanSignal.TurnFlashCount -> setOf(resolved(MbCanKnownVehiclePropertyId.TURN_FLASH_COUNT))
            MbCanSignal.LightControl -> setOf(resolved(MbCanKnownVehiclePropertyId.LIGHTCONTROL))
            MbCanSignal.AvhSwitch -> setOf(resolved(MbCanKnownVehiclePropertyId.AVH_SWITCH))
            MbCanSignal.HdcSwitch -> setOf(resolved(MbCanKnownVehiclePropertyId.HDC_SWITCH))
            MbCanSignal.EspOffSwitch -> setOf(resolved(MbCanKnownVehiclePropertyId.ESP_OFF_SWITCH))
            MbCanSignal.LasModeSelection -> setOf(resolved(MbCanKnownVehiclePropertyId.LAS_MODE_SELECTION))
            MbCanSignal.TjaIca -> setOf(resolved(MbCanKnownVehiclePropertyId.TJA_ICA_SWITCH))
            MbCanSignal.LdwSwitch -> setOf(resolved(MbCanKnownVehiclePropertyId.LDW_SWITCH))
            MbCanSignal.AccTimeGap -> setOf(resolved(MbCanKnownVehiclePropertyId.ACC_TIME_GAP_SET))
            MbCanSignal.HmaSwitch -> setOf(resolved(MbCanKnownVehiclePropertyId.HMA_SWITCH))
            MbCanSignal.Bsd -> setOf(resolved(MbCanKnownVehiclePropertyId.BLIND_AREA_DETECTION))
            MbCanSignal.Dow -> setOf(resolved(MbCanKnownVehiclePropertyId.DOOR_OPEN_WARNING))
            MbCanSignal.Fcw -> setOf(resolved(MbCanKnownVehiclePropertyId.FCW_SWITCH))
            MbCanSignal.FcwSensitivity -> setOf(resolved(MbCanKnownVehiclePropertyId.FCW_SENSITIVITY))
            MbCanSignal.LdwSensitivity -> setOf(resolved(MbCanKnownVehiclePropertyId.LAS_SENSITIVITY_LEVEL))
            MbCanSignal.HvacCustomMode -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_CUSTOM))
            MbCanSignal.HvacAcMax -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_AC_MAX))
            MbCanSignal.FrontWindscreenHeat -> setOf(resolved(MbCanKnownVehiclePropertyId.FRONT_WINDSCREEN_HEAT_SWITCH))
            MbCanSignal.HvacDefroster -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_DEFROSTER_SWITCH))
            MbCanSignal.HvacAirRecirculation -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_AIR_RECIRCULATION))
            MbCanSignal.HvacAcPower -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_POWER))
            MbCanSignal.HvacAcCleanWhenLocked -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_BLOWER_DELAY))
            MbCanSignal.HvacAutoState -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_AUTO_STATE))
            MbCanSignal.HvacAnionPurify -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_AQS))
            // Fragrance is A9-only; do not map the unverified Android 10 stub IDs.
            MbCanSignal.FragranceSwitch,
            MbCanSignal.FragranceSmell,
            MbCanSignal.FragranceConcentration -> emptySet()
            // Ambient light: R_0400_CEM_ALM_1_STAT_* (breathing lamp 29 is A9-only).
            MbCanSignal.AmbientLight -> ambientLightPropertyIds
                .map { resolved(it) }
                .toSet()
            MbCanSignal.FirstBlowing -> setOf(resolved(MbCanKnownVehiclePropertyId.POWER_FIRST_BREATH))
            MbCanSignal.BtReduceFan -> setOf(resolved(MbCanKnownVehiclePropertyId.BT_REDUCED_WIND_SPEED))
            MbCanSignal.AutoVentilation -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_VENTILATION_AUTO_SWITCH))
            MbCanSignal.HvacDefrosterFront -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION))
            MbCanSignal.HvacFrontOff -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_FRONT_OFF))
            MbCanSignal.HvacTempLeft -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_LEFT))
            MbCanSignal.HvacTempRight -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_RIGHT))
            MbCanSignal.HvacFanSpeed -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_FAN_SPEED))
            MbCanSignal.HvacSync -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_SYNC_SWITCH))
            MbCanSignal.HvacBlowMode -> setOf(resolved(MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION))
            MbCanSignal.HudSwitch -> setOf(resolved(MbCanKnownVehiclePropertyId.HUD_SWITCH))
            MbCanSignal.HudHeight -> setOf(resolved(MbCanKnownVehiclePropertyId.HUD_HEIGHT))
            MbCanSignal.HudBrightness -> setOf(resolved(MbCanKnownVehiclePropertyId.HUD_BRIGHTNESS))
            MbCanSignal.HudDisplayMode -> setOf(resolved(MbCanKnownVehiclePropertyId.HUD_DISPLAY_MODE))
            MbCanSignal.HudAutoBrightness -> setOf(resolved(MbCanKnownVehiclePropertyId.HUD_AUTO_BRIGHTNESS))
            MbCanSignal.IcmBrightnessMode -> setOf(resolved(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MODE))
            MbCanSignal.IcmManualBrightness -> setOf(resolved(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MANUAL))
            MbCanSignal.OverspeedAlarm -> setOf(resolved(MbCanKnownVehiclePropertyId.OVERSPEED_ALARM_SET))
            MbCanSignal.TrunkDoor -> setOf(
                resolved(MbCanKnownVehiclePropertyId.TRUNK_STATUS),
                resolved(MbCanKnownVehiclePropertyId.TRUNK_REAR_DOOR_MOVE_DIR),
                FirmwareVehicleJsonMapper.VHAL_CEM2_DRIVER_DOOR_STS,
                FirmwareVehicleJsonMapper.VHAL_CEM2_PSNGR_DOOR_STS,
                FirmwareVehicleJsonMapper.VHAL_CEM2_LHR_DOOR_STS,
                FirmwareVehicleJsonMapper.VHAL_CEM2_RHR_DOOR_STS,
                FirmwareVehicleJsonMapper.VHAL_CEM2_HOOD_STS,
            )
            MbCanSignal.AudioVolume -> setOfNotNull(
                FirmwareVehicleJsonMapper.resolveAudioReadPropertyId(MbCanKnownAudioPropertyId.VOLUME)
            )
            MbCanSignal.AudioVolumeSpeed -> setOfNotNull(
                FirmwareVehicleJsonMapper.resolveAudioReadPropertyId(MbCanKnownAudioPropertyId.VOLUME_SPEED)
            )
            // Key/radar, EQ, and sound-field settings are platform-only on A10; do not invent VHAL IDs.
            MbCanSignal.AudioKeyToneVolume,
            MbCanSignal.AudioRadarAlarmVolume,
            MbCanSignal.AudioEqMode,
            MbCanSignal.AudioEqBass,
            MbCanSignal.AudioEqMiddle,
            MbCanSignal.AudioEqTreble,
            MbCanSignal.AudioBalance,
            MbCanSignal.AudioFader,
            MbCanSignal.AudioSource -> emptySet()
            MbCanSignal.CarSettingsVehicleParams -> setOf(
                resolved(MbCanKnownVehiclePropertyId.VEHICLE_PROPERTY_EPS_MODE),
                resolved(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE),
                resolved(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE_6DCT_WET)
            )
            MbCanSignal.SlaSpeedLimit -> setOf(
                FirmwareVehicleJsonMapper.VHAL_SLA_SPEED_LIMIT_RAW,
                FirmwareVehicleJsonMapper.VHAL_SLA_ON_OFF_STATUS,
                FirmwareVehicleJsonMapper.VHAL_SLA_STATE,
            )
            // mbCAN ordinals 253/254 are not VHAL properties on Dashing A10 unless explicitly remapped.
            MbCanSignal.SpeedLimiter -> setOfNotNull(
                resolveSpeedLimiterVhalPropertyId(MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_SWITCH),
                resolveSpeedLimiterVhalPropertyId(MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_VALUESET),
            )
            MbCanSignal.AccCruise -> setOf(
                FirmwareVehicleJsonMapper.VHAL_FRM_ACC_MODE,
                FirmwareVehicleJsonMapper.VHAL_FRM_V_SET_DIS,
                FirmwareVehicleJsonMapper.VHAL_EMS_CRUISE_CONTROL_STATUS,
            )
            MbCanSignal.FrmTargetDistance -> setOf(
                FirmwareVehicleJsonMapper.VHAL_FRM_DX_TAR_OBJ,
                FirmwareVehicleJsonMapper.VHAL_FRM_OBJ_VALID,
            )
            MbCanSignal.FrontLeftSeatMode -> setOf(resolved(MbCanKnownVehiclePropertyId.FRONT_LEFT_SEAT_HEAT_VENT_SWITCH))
            MbCanSignal.FrontRightSeatMode -> setOf(resolved(MbCanKnownVehiclePropertyId.FRONT_RIGHT_SEAT_HEAT_VENT_SWITCH))
            MbCanSignal.RearLeftSeatMode -> setOf(resolved(MbCanKnownVehiclePropertyId.REAR_LEFT_SEAT_HEAT_SWITCH))
            MbCanSignal.RearRightSeatMode -> setOf(resolved(MbCanKnownVehiclePropertyId.REAR_RIGHT_SEAT_HEAT_SWITCH))
            MbCanSignal.WirelessChargingSwitch -> emptySet()
            MbCanSignal.EngineRpm -> setOf(VHAL_ENGINE_RPM_PROPERTY_ID)
            MbCanSignal.EngineTemperature -> setOf(VHAL_ENGINE_TEMPERATURE_PROPERTY_ID)
            MbCanSignal.CarSpeed -> setOf(VHAL_CAR_SPEED_PROPERTY_ID)
            MbCanSignal.VehicleGear -> setOf(VHAL_GEAR_SELECTION_PROPERTY_ID, VHAL_CURRENT_GEAR_PROPERTY_ID)
            MbCanSignal.AccStatus -> setOf(VHAL_MCU_REPLY_ACC_STATUS_PROPERTY_ID)
            MbCanSignal.IgnitionKey -> setOf(VHAL_CEM_KEY_STS_PROPERTY_ID)
            MbCanSignal.HuSystemMode -> emptySet()
            MbCanSignal.GasPedal -> setOf(
                VHAL_EMS_GAS_PEDAL_POSITION_PROPERTY_ID,
                VHAL_EMS_GAS_PEDAL_POSITION_INVALID_PROPERTY_ID,
            )
            MbCanSignal.BrakePedal -> setOf(VHAL_CEM_BRAKE_PEDAL_STS_PROPERTY_ID)
            MbCanSignal.WiperSts -> setOf(VHAL_CEM_WIPER_STS_PROPERTY_ID)
            MbCanSignal.RainDetected -> setOf(VHAL_CEM_RAIN_DETECTED_PROPERTY_ID)
            MbCanSignal.HighBeam -> setOf(VHAL_CEM_HIGH_BEAM_STS_PROPERTY_ID)
            MbCanSignal.Hazard -> setOf(VHAL_HAZARD_LIGHT_SW_PROPERTY_ID)
            MbCanSignal.Drl -> setOf(VHAL_CEM_DRL_STS_PROPERTY_ID)
            MbCanSignal.EpbParkLamp -> setOf(VHAL_ICM_EPB_WARNING_LAMP_STS_PROPERTY_ID)
            MbCanSignal.EngineOilPressure -> setOf(VHAL_ICM_ENGINE_OIL_PRESSURE_PROPERTY_ID)
            MbCanSignal.BrakeFluid -> setOf(
                VHAL_ICM_BRAKE_FLUID_LEVEL_PROPERTY_ID,
                FirmwareVehicleJsonMapper.VHAL_ICM1_DRIVER_SEAT_BELT_WARNING,
                FirmwareVehicleJsonMapper.VHAL_ICM1_PASSENGER_SEAT_BELT_WARNING,
            )
            MbCanSignal.GearNumbers -> setOf(
                VHAL_GSM_GEAR_SHIFT_POS_PROPERTY_ID,
                VHAL_EMS_TARGET_GEAR_POSITION_PROPERTY_ID,
            )
            MbCanSignal.BodyComfort -> setOf(
                VHAL_SUNSHADE_CMD_STS_PROPERTY_ID,
                VHAL_SUNROOF_CMD_STS_PROPERTY_ID,
                VHAL_FL_WIN_POSITION_PROPERTY_ID,
                VHAL_FR_WIN_POSITION_PROPERTY_ID,
                VHAL_RL_WIN_POSITION_PROPERTY_ID,
                VHAL_RR_WIN_POSITION_PROPERTY_ID,
            )
            MbCanSignal.ReverseGearSwitch -> setOf(VHAL_REVERSE_GEAR_SWITCH_PROPERTY_ID)
            MbCanSignal.FuelLevel -> setOf(VHAL_FUEL_LEVEL_PROPERTY_ID)
            MbCanSignal.TotalOdometer -> setOf(VHAL_TOTAL_ODOMETER_KM_PROPERTY_ID)
            MbCanSignal.WheelPulse -> setOf(
                VHAL_LHF_PULSE_COUNTER_PROPERTY_ID,
                VHAL_RHF_PULSE_COUNTER_PROPERTY_ID,
                VHAL_LHR_PULSE_COUNTER_PROPERTY_ID,
                VHAL_RHR_PULSE_COUNTER_PROPERTY_ID,
            )
            MbCanSignal.OutsideTemperature -> setOf(VHAL_EXTERNAL_TEMPERATURE_RAW_PROPERTY_ID)
            MbCanSignal.VehicleTires -> setOf(
                VHAL_LF_TYRE_PRESSURE,
                VHAL_RF_TYRE_PRESSURE,
                VHAL_LR_TYRE_PRESSURE,
                VHAL_RR_TYRE_PRESSURE,
                VHAL_LF_TYRE_TEMPERATURE,
                VHAL_RF_TYRE_TEMPERATURE,
                VHAL_LR_TYRE_TEMPERATURE,
                VHAL_RR_TYRE_TEMPERATURE,
            )
            MbCanSignal.CurrentFuelConsumption -> setOf(VHAL_FUEL_ROLLING_COUNTER_PROPERTY_ID)
            MbCanSignal.AverageFuelConsumption -> setOf(VHAL_AVERAGE_FUEL_CONSUME_PROPERTY_ID)
            MbCanSignal.DistanceToNextMaintenance -> setOf(VHAL_MAINTENANCE_TIPS_PROPERTY_ID)
            MbCanSignal.DistanceToFuelEmpty -> setOf(VHAL_DISTANCE_TO_EMPTY_KM_PROPERTY_ID)
            MbCanSignal.Pm25AirQuality -> setOf(
                VHAL_PM25_INDENSITY_PROPERTY_ID,
                VHAL_PM25_OUTDENSITY_PROPERTY_ID,
            )
            MbCanSignal.SteeringAngle -> setOf(VHAL_STEERING_WHEEL_ANGLE_PROPERTY_ID)
            MbCanSignal.TurnSignals -> setOf(
                VHAL_DIRECTION_IND_LEFT_PROPERTY_ID,
                VHAL_DIRECTION_IND_RIGHT_PROPERTY_ID,
                VHAL_HAZARD_LIGHT_SW_PROPERTY_ID,
            )
            MbCanSignal.LateralAcceleration -> setOf(VHAL_YAS_LATERAL_ACCELERATION_PROPERTY_ID)
        }
    }

    private fun asIntValue(raw: Any?): Int? {
        return when (raw) {
            is Number -> raw.toInt()
            is Boolean -> if (raw) 1 else 0
            else -> null
        }
    }

    private fun decodeEngineRpm(raw: Any?): Float? {
        val numeric = (raw as? Number)?.toFloat() ?: return null
        if (numeric < 0f) return null
        return numeric * VHAL_ENGINE_RPM_SCALE
    }

    private fun decodeEngineTemperature(raw: Any?): Float? {
        val numeric = (raw as? Number)?.toFloat() ?: return null
        return numeric * VHAL_ENGINE_TEMPERATURE_SCALE + VHAL_ENGINE_TEMPERATURE_OFFSET
    }

    private fun decodePulseCounter(raw: Any?): Int? {
        val v = asIntValue(raw)?.coerceAtLeast(0) ?: return null
        val mask = (1 shl vad.dashing.tbox.vehicle.WheelPulseOdometer.COUNTER_BITS) - 1
        return v and mask
    }

    private fun applyVhalPulseCorner(index: Int, value: Int?) {
        if (value == null) return
        synchronized(wheelPulseScratchLock) {
            val cur = scratchWheelPulse ?: _wheelPulseState.value ?: vad.dashing.tbox.vehicle.WheelCounters(
                lhf = 0,
                rhf = 0,
                lhr = 0,
                rhr = 0,
            )
            scratchWheelPulse = cur.withCorner(index, value).copy(
                updatedElapsedMs = android.os.SystemClock.elapsedRealtime(),
            )
            wheelPulseScratchDirty = true
        }
    }

    private fun flushWheelPulseScratchToState() {
        runCatching {
            val next = synchronized(wheelPulseScratchLock) {
                if (!wheelPulseScratchDirty) return
                wheelPulseScratchDirty = false
                scratchWheelPulse.also { scratchWheelPulse = null }
            } ?: return
            if (next.samePulseCounters(lastEmittedWheelPulse)) return
            lastEmittedWheelPulse = next
            _wheelPulseState.value = next
        }.onFailure { e ->
            android.util.Log.e("Android10VhalRepository", "flushWheelPulseScratchToState failed", e)
        }
    }

    private fun decodeCarSpeed(raw: Any?): Float? {
        val numeric = (raw as? Number) ?: return null
        return VehicleSpeedDomain.decodeMcuReplyKmh(numeric)
    }

    private fun decodeSteeringAngle(raw: Any?): Float? {
        val numeric = (raw as? Number) ?: return null
        return SteeringAngleDomain.decodeMcuReplyDeg(numeric)
    }

    private fun decodeVehicleGear(raw: Any?): String? {
        val value = (raw as? Number)?.toInt() ?: return null
        return VehicleGearDomain.decodePrndBitmask(value)
    }

    private fun decodeIgnitionKey(raw: Any?): String? {
        val value = (raw as? Number)?.toInt() ?: return null
        return IgnitionKeyDomain.decode(value)
    }

    private fun decodeAccStatus(raw: Any?): String? {
        val value = (raw as? Number)?.toInt() ?: return null
        return AccStatusDomain.decodeMcuReply(value)
    }

    private fun applyGasPedalPosition(raw: Any?) {
        lastGasPedalPosition = (raw as? Number)?.toFloat()
        publishGasPedal()
    }

    private fun applyGasPedalInvalid(raw: Any?) {
        lastGasPedalInvalid = asIntValue(raw)
        publishGasPedal()
    }

    private fun publishGasPedal() {
        _gasPedalPercentState.value =
            PedalDomain.decodeVhalGasPedalPercent(lastGasPedalPosition, lastGasPedalInvalid)
    }

    private fun clearGasPedal() {
        lastGasPedalPosition = null
        lastGasPedalInvalid = null
        _gasPedalPercentState.value = null
    }

    private fun decodeBrakePedalPressed(raw: Any?): Boolean? {
        val value = asIntValue(raw) ?: return null
        return PedalDomain.decodeVhalBrakePressed(value)
    }

    private fun decodeWiperOperatingMode(raw: Any?): WiperOperatingMode? {
        val value = asIntValue(raw) ?: return null
        return WiperStsDomain.decode(value)
    }

    private fun decodeRainDetected(raw: Any?): Boolean? {
        val value = asIntValue(raw) ?: return null
        return RainDetectedDomain.decodeDetected(value)
    }

    private fun clearBodyComfortStates() {
        _sunshadePositionState.value = null
        _sunroofPositionState.value = null
        _windowFrontLeftState.value = null
        _windowFrontRightState.value = null
        _windowRearLeftState.value = null
        _windowRearRightState.value = null
        _bodyComfortRaw.value = BodyComfortRawRead()
    }

    private fun refreshBodyComfortFromVhal() {
        val shadeRaw = bridge?.getIntProperty(VHAL_SUNSHADE_CMD_STS_PROPERTY_ID)
        val roofRaw = bridge?.getIntProperty(VHAL_SUNROOF_CMD_STS_PROPERTY_ID)
        val flRaw = bridge?.getIntProperty(VHAL_FL_WIN_POSITION_PROPERTY_ID)
        val frRaw = bridge?.getIntProperty(VHAL_FR_WIN_POSITION_PROPERTY_ID)
        val rlRaw = bridge?.getIntProperty(VHAL_RL_WIN_POSITION_PROPERTY_ID)
        val rrRaw = bridge?.getIntProperty(VHAL_RR_WIN_POSITION_PROPERTY_ID)
        applyVhalShadeRoofRaw(shadeRaw, allowTilt = false, roof = false)
        applyVhalShadeRoofRaw(roofRaw, allowTilt = true, roof = true)
        applyVhalWindowRaw(flRaw, { _windowFrontLeftState.value = it }) { previous, value ->
            previous.copy(windowFl = value)
        }
        applyVhalWindowRaw(frRaw, { _windowFrontRightState.value = it }) { previous, value ->
            previous.copy(windowFr = value)
        }
        applyVhalWindowRaw(rlRaw, { _windowRearLeftState.value = it }) { previous, value ->
            previous.copy(windowRl = value)
        }
        applyVhalWindowRaw(rrRaw, { _windowRearRightState.value = it }) { previous, value ->
            previous.copy(windowRr = value)
        }
    }

    private fun applyVhalShadeRoofRaw(raw: Int?, allowTilt: Boolean, roof: Boolean) {
        val value = BodyComfortDomain.sanitizeStatusRaw(raw) ?: return
        val position = BodyComfortDomain.decodeShadeRoof(value, allowTilt = allowTilt)
        if (roof) {
            if (position != null) _sunroofPositionState.value = position
            _bodyComfortRaw.value = _bodyComfortRaw.value.copy(sunroof = value)
        } else {
            if (position != null) _sunshadePositionState.value = position
            _bodyComfortRaw.value = _bodyComfortRaw.value.copy(sunshade = value)
        }
    }

    private fun applyVhalWindowRaw(
        raw: Int?,
        applyPosition: (WindowPanePosition) -> Unit,
        copyRaw: (BodyComfortRawRead, Int) -> BodyComfortRawRead,
    ) {
        val value = raw?.takeIf { it in BodyComfortDomain.WINDOW_A10_STATUS_RANGE } ?: return
        BodyComfortDomain.decodeWindowA10Status(value)?.let(applyPosition)
        _bodyComfortRaw.value = copyRaw(_bodyComfortRaw.value, value)
    }

    private fun decodeReverseGearSwitch(raw: Any?): Boolean? {
        val value = (raw as? Number)?.toInt() ?: return null
        // A10 VHAL polarity is opposite of A9 mbCAN for raw 0/1 — do not share decodeReverseGearSwitch.
        return VehicleGearDomain.decodeVhalReverseGearSwitch(value)
    }

    private fun decodeCemBinaryActive(raw: Any?): Boolean? {
        val value = asIntValue(raw) ?: return null
        return TurnSignalsDomain.decodeCemBinaryActive(value)
    }

    private fun applyTurnSignalsPatch(
        leftActive: Boolean? = null,
        rightActive: Boolean? = null,
        hazardActive: Boolean? = null,
    ) {
        val cur = _turnSignalsState.value
        _turnSignalsState.value = TurnSignalsDomain.merge(
            current = cur,
            leftActive = leftActive ?: cur.leftActive,
            rightActive = rightActive ?: cur.rightActive,
            hazardActive = hazardActive ?: cur.hazardActive,
        )
    }

    private fun decodeFuelLevelPercent(raw: Any?): UInt? {
        val value = (raw as? Int) ?: return null
        return value.takeIf { it in 0..100 }?.toUInt()
    }

    private fun decodeOdometerKm(raw: Any?): UInt? {
        return when (raw) {
            is Int -> raw.takeIf { it >= 0 }?.toUInt()
            is Float -> raw.takeIf { it.isFinite() && it >= 0f }?.toUInt()
            else -> null
        }
    }

    private fun decodeOutsideTemperature(raw: Any?): Float? {
        val value = (raw as? Int) ?: return null
        return OutsideTemperatureDomain.decodeVhalRaw(value)
    }

    private fun decodeVhalTirePressure(raw: Any?): Float? {
        val value = asIntValue(raw) ?: return null
        return TirePressureDomain.decodeVhalPressureBar(value)
    }

    private fun decodeVhalTireTemperature(raw: Any?): Float? {
        val value = asIntValue(raw) ?: return null
        return TirePressureDomain.decodeVhalTemperatureC(value)
    }

    private fun applyVhalTirePressureCorner(corner: Int, bar: Float?) {
        val now = SystemClock.elapsedRealtime()
        _wheelsPressureState.update { current ->
            TirePressureDomain.mergeWheelsPressureCorner(
                current = current,
                corner = corner,
                incoming = bar,
                now = now,
                debounceMs = UniversalCanRepository.wheelPressureNullDebounceMs,
            )
        }
    }

    /** Disk restore for HU tire pressure (same AppData keys as TBox). */
    fun restoreWheelsPressureFromSaved(saved: Wheels) {
        val now = SystemClock.elapsedRealtime()
        _wheelsPressureState.update { cur -> TirePressureDomain.restoreMissingPressures(cur, saved, now) }
    }

    private fun applyVhalTireTemperatureCorner(corner: Int, celsius: Float?) {
        _wheelsTemperatureState.update { cur ->
            when (corner) {
                0 -> cur.copy(wheel1 = celsius)
                1 -> cur.copy(wheel2 = celsius)
                2 -> cur.copy(wheel3 = celsius)
                3 -> cur.copy(wheel4 = celsius)
                else -> cur
            }
        }
    }

    private fun decodeCarSettingsIntZeroToSix(raw: Int?): Int? {
        val value = raw ?: return null
        return if (value in carSettingsZeroToSixRange) value else null
    }

    private fun publishSlaSignUiState() {
        _slaSignUiState.value = SlaSpeedLimitDomain.resolveSlaSignUiState(
            slaOnOffRaw = slaLkaOnOffRaw,
            slaStateRaw = slaLkaStateRaw,
            slaLimitRaw = slaLkaLimitRaw,
        )
    }

    private fun clearSlaSignUiState() {
        slaLkaOnOffRaw = null
        slaLkaStateRaw = null
        slaLkaLimitRaw = null
        publishSlaSignUiState()
    }

    // For several VHAL read-status properties in stock apps, ON is encoded as 1 and OFF as 2.
    private fun isVhalBinaryToggleProperty(propertyId: Int): Boolean =
        VhalBinaryToggleCodec.isVhalBinaryToggleProperty(propertyId)

    // Keep this decoder local to Android10VhalRepository to avoid affecting mbCAN behavior.
    /** Stock VHAL binary ON/OFF read: selected when raw == 1, otherwise off. */
    private fun decodeVhalBinaryOneIsOn(raw: Int): MbCanBinaryState =
        if (raw == 1) MbCanBinaryState.On else MbCanBinaryState.Off

    private fun decodeVhalAutoVentilation(raw: Int): MbCanBinaryState =
        VhalBinaryToggleCodec.decodeReadState(MbCanKnownVehiclePropertyId.HVAC_VENTILATION_AUTO_SWITCH, raw)
            ?: MbCanBinaryState.Unknown

    private fun decodeVhalBinaryReadState(propertyId: Int, raw: Int): MbCanBinaryState {
        VhalBinaryToggleCodec.decodeReadState(propertyId, raw)?.let { return it }
        return when (propertyId) {
        MbCanKnownVehiclePropertyId.STEERING_WHEEL_HEAT_SWITCH,
        MbCanKnownVehiclePropertyId.WIPER_MAINTENANCE_SWITCH,
        MbCanKnownVehiclePropertyId.PARKING_RADAR_SWITCH,
        MbCanKnownVehiclePropertyId.REAR_FOG_LIGHT,
        MbCanKnownVehiclePropertyId.FRONT_WINDSCREEN_HEAT_SWITCH,
        MbCanKnownVehiclePropertyId.HVAC_DEFROSTER_SWITCH,
        MbCanKnownVehiclePropertyId.HVAC_AIR_RECIRCULATION,
        MbCanKnownVehiclePropertyId.HVAC_POWER,
        MbCanKnownVehiclePropertyId.HVAC_BLOWER_DELAY,
        MbCanKnownVehiclePropertyId.HVAC_AUTO_STATE,
        MbCanKnownVehiclePropertyId.HVAC_AQS,
        MbCanKnownVehiclePropertyId.POWER_FIRST_BREATH,
        MbCanKnownVehiclePropertyId.BT_REDUCED_WIND_SPEED,
        MbCanKnownVehiclePropertyId.HUD_SWITCH,
        MbCanKnownVehiclePropertyId.HUD_AUTO_BRIGHTNESS ->
            decodeVhalBinaryOneIsOn(raw)
        MbCanKnownVehiclePropertyId.AVH_SWITCH,
        MbCanKnownVehiclePropertyId.HDC_SWITCH ->
            MbCanSignalStateEngine.decodeAvhHdcStatusRaw(raw)
        MbCanKnownVehiclePropertyId.ESP_OFF_SWITCH ->
            decodeVhalBinaryOneIsOn(raw)
        MbCanKnownVehiclePropertyId.TJA_ICA_SWITCH,
        MbCanKnownVehiclePropertyId.HMA_SWITCH,
        MbCanKnownVehiclePropertyId.LDW_SWITCH,
        MbCanKnownVehiclePropertyId.BLIND_AREA_DETECTION,
        MbCanKnownVehiclePropertyId.DOOR_OPEN_WARNING,
        MbCanKnownVehiclePropertyId.FCW_SWITCH,
        MbCanKnownVehiclePropertyId.ACC_AUTOBRAKE_SWITCH,
        MbCanKnownVehiclePropertyId.SAFE_DISTANCE_WARNING ->
            decodeVhalBinaryOneIsOn(raw)
        MbCanKnownVehiclePropertyId.HVAC_AC_MAX ->
            MbCanSignalStateEngine.decodeHvacAcMaxVhalRaw(raw)
        MbCanKnownVehiclePropertyId.HVAC_SYNC_SWITCH ->
            HvacClimateDomain.decodeHvacSyncVhalRaw(raw)
        MbCanKnownVehiclePropertyId.HVAC_FRONT_OFF ->
            HvacClimateDomain.decodeHvacFrontOffVhalRaw(raw)
        MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION ->
            MbCanSignalStateEngine.decodeHvacFrontDefrostVhalRaw(raw)
            else -> MbCanBinaryState.Unknown
        }
    }

    private fun encodeVhalBinaryWriteValue(propertyId: Int, targetOn: Boolean): Int? =
        VhalBinaryToggleCodec.encodeWriteValue(propertyId, targetOn)

    private fun latestBinaryState(propertyId: Int): MbCanBinaryState = when (propertyId) {
        MbCanKnownVehiclePropertyId.STEERING_WHEEL_HEAT_SWITCH -> _steeringWheelHeatState.value
        MbCanKnownVehiclePropertyId.WIPER_MAINTENANCE_SWITCH -> _wiperMaintenanceState.value
        MbCanKnownVehiclePropertyId.PARKING_RADAR_SWITCH -> _parkingRadarState.value
        MbCanKnownVehiclePropertyId.MIRROR_AUTOFOLD_SW -> _mirrorAutoFoldState.value
        MbCanKnownVehiclePropertyId.REAR_FOG_LIGHT -> _rearFogState.value
        MbCanKnownVehiclePropertyId.AVH_SWITCH -> _avhState.value
        MbCanKnownVehiclePropertyId.HDC_SWITCH -> _hdcState.value
        MbCanKnownVehiclePropertyId.ESP_OFF_SWITCH -> _espOffState.value
        MbCanKnownVehiclePropertyId.TJA_ICA_SWITCH -> _tjaIcaState.value
        MbCanKnownVehiclePropertyId.HMA_SWITCH -> _hmaState.value
        MbCanKnownVehiclePropertyId.LDW_SWITCH -> _ldwSwitchState.value
        MbCanKnownVehiclePropertyId.BLIND_AREA_DETECTION -> _bsdState.value
        MbCanKnownVehiclePropertyId.DOOR_OPEN_WARNING -> _dowState.value
        MbCanKnownVehiclePropertyId.FCW_SWITCH -> _fcwState.value
        MbCanKnownVehiclePropertyId.HVAC_AC_MAX -> _hvacAcMaxState.value
        MbCanKnownVehiclePropertyId.FRONT_WINDSCREEN_HEAT_SWITCH -> _frontWindscreenHeatState.value
        MbCanKnownVehiclePropertyId.HVAC_DEFROSTER_SWITCH -> _hvacDefrosterState.value
        MbCanKnownVehiclePropertyId.HVAC_AIR_RECIRCULATION -> _hvacAirRecirculationState.value
        MbCanKnownVehiclePropertyId.HVAC_POWER -> _hvacAcPowerState.value
        MbCanKnownVehiclePropertyId.HVAC_BLOWER_DELAY -> _hvacAcCleanWhenLockedState.value
        MbCanKnownVehiclePropertyId.HVAC_AUTO_STATE -> _hvacAutoState.value
        MbCanKnownVehiclePropertyId.HVAC_AQS -> _hvacAnionPurifyState.value
        MbCanKnownVehiclePropertyId.POWER_FIRST_BREATH -> _firstBlowingState.value
        MbCanKnownVehiclePropertyId.BT_REDUCED_WIND_SPEED -> _btReduceFanState.value
        MbCanKnownVehiclePropertyId.HVAC_VENTILATION_AUTO_SWITCH -> _autoVentilationState.value
        MbCanKnownVehiclePropertyId.HUD_SWITCH -> _hudSwitchState.value
        MbCanKnownVehiclePropertyId.HUD_AUTO_BRIGHTNESS -> _hudAutoBrightnessState.value
        MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION -> _hvacDefrosterFrontState.value
        else -> MbCanBinaryState.Unknown
    }

    private fun readNumericProperty(propertyId: Int): Float? {
        val asInt = bridge?.getIntProperty(propertyId)
        if (asInt != null) return asInt.toFloat()
        return bridge?.getFloatProperty(propertyId)
    }

    private fun applySpeedLimiterSwitchRaw(raw: Int?, useVhalDecode: Boolean) {
        _speedLimiterSwitchRaw.value = raw
        _speedLimiterState.value = when {
            raw == null -> MbCanBinaryState.Unknown
            useVhalDecode -> SlaSpeedLimitDomain.decodeSpeedLimiterSwitchVhalRaw(raw)
            else -> SlaSpeedLimitDomain.decodeSpeedLimiterSwitchRaw(raw)
        }
    }

    private fun clearSpeedLimiterFlows(state: MbCanBinaryState = MbCanBinaryState.Unknown) {
        _speedLimiterState.value = state
        _speedLimiterSwitchRaw.value = null
        _speedLimiterValueSetRaw.value = null
    }

    private fun encodeVhalSetValue(propertyId: Int, mbCanValue: Int): Int? {
        val policy = MbCanCommandRegistry.get(propertyId)?.policy
        if (policy is MbCanCommandPolicy.ToggleBinary) {
            return VhalBinaryToggleCodec.encodeMbCanToggleSetValue(
                propertyId = propertyId,
                mbCanValue = mbCanValue,
                offValue = policy.offValue,
                onValue = policy.onValue,
            )
        }
        return when (propertyId) {
            MbCanKnownVehiclePropertyId.HEADLIGHTS_HOMELIGHT_DELAY ->
                FollowMeHomeMode.fromMbCanRaw(mbCanValue)?.vhalWriteValue
            MbCanKnownVehiclePropertyId.HIGHBEAM_ADJUST ->
                CarSettingsLocksLightsDomain.encodeLowBeamHeightVhal(mbCanValue)
            MbCanKnownVehiclePropertyId.DEFENCES_PROMPT ->
                CarSettingsLocksLightsDomain.encodeRemoteLockFeedbackVhal(mbCanValue)
            MbCanKnownVehiclePropertyId.FCW_SENSITIVITY ->
                CarSettingsAdasDomain.decodeFcwSensitivityMbCan(mbCanValue)
                    ?.let(CarSettingsAdasDomain::encodeFcwSensitivityVhal)
            MbCanKnownVehiclePropertyId.LAS_SENSITIVITY_LEVEL ->
                CarSettingsAdasDomain.decodeLdwSensitivityMbCan(mbCanValue)
                    ?.let(CarSettingsAdasDomain::encodeLdwSensitivityVhal)
            MbCanKnownVehiclePropertyId.ACC_TIME_GAP_SET ->
                mbCanValue.takeIf { CarSettingsAdasDomain.decodeAccTimeGapRequest(it) != null }
            MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_LEFT,
            MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_RIGHT ->
                HvacClimateDomain.mbCanTempRawToVhalWrite(mbCanValue)
            MbCanKnownVehiclePropertyId.HVAC_FAN_SPEED ->
                mbCanValue.takeIf { it in HvacClimateDomain.FAN_SPEED_MIN..HvacClimateDomain.FAN_SPEED_MAX }
            MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION ->
                HvacClimateDomain.mbCanBlowModeToVhalWrite(mbCanValue)
            MbCanKnownVehiclePropertyId.TRUNK_PLG_CONTROL -> mbCanValue
            else -> mbCanValue
        }
    }

    private fun clearCertifiedCarSettings() {
        // Binary toggles may show Unknown; Int?/enum ModeButtons keep last known value so
        // transient VHAL permission/unavailable polls do not blank Car Settings rows.
        _autoLockState.value = MbCanBinaryState.Unknown
        _autoUnlockState.value = MbCanBinaryState.Unknown
        _rearWiperState.value = MbCanBinaryState.Unknown
        _mirrorAutoFoldState.value = MbCanBinaryState.Unknown
    }

    /** Ambient-light logical ids with an A10 status id (breathing lamp 29 is A9-only). */
    private val ambientLightPropertyIds: List<Int> = listOf(
        MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT,
        MbCanOemVehiclePropertyId.BRIGHTNESS,
        MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR,
        MbCanOemVehiclePropertyId.STATIC_EFFECT,
        MbCanOemVehiclePropertyId.SET_64COLOUR,
        MbCanOemVehiclePropertyId.MUSICAL_RHYTHM,
        MbCanOemVehiclePropertyId.ATMO_LIGHT_ASSOCIATE_DRIVING_MODE,
        MbCanOemVehiclePropertyId.WELCOME_LAMP,
    )

    /** [vhalPropertyId] is the resolved A10 read id; out-of-range raw keeps the last known value. */
    private fun applyAmbientLightRaw(vhalPropertyId: Int, raw: Int?) {
        val logicalId = ambientLightPropertyIds.firstOrNull {
            (FirmwareVehicleJsonMapper.resolveReadPropertyId(it) ?: it) == vhalPropertyId
        } ?: return
        val value = AmbientLightDomain.decode(logicalId, raw)
        when (logicalId) {
            MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT -> HoldLastKnown.set(_atmoLightMode, value)
            MbCanOemVehiclePropertyId.BRIGHTNESS -> HoldLastKnown.set(_atmoLightBrightness, value)
            MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR -> HoldLastKnown.set(_atmoLightColor, value)
            MbCanOemVehiclePropertyId.STATIC_EFFECT -> HoldLastKnown.set(_atmoLightStaticEffect, value)
            MbCanOemVehiclePropertyId.SET_64COLOUR -> HoldLastKnown.set(_atmoLight64Colour, value)
            MbCanOemVehiclePropertyId.MUSICAL_RHYTHM -> HoldLastKnown.set(_atmoLightMusicRhythm, value)
            MbCanOemVehiclePropertyId.ATMO_LIGHT_ASSOCIATE_DRIVING_MODE -> HoldLastKnown.set(_atmoLightDriveModeLink, value)
            MbCanOemVehiclePropertyId.WELCOME_LAMP -> HoldLastKnown.set(_atmoLightWelcomeLamp, value)
        }
    }

    private suspend fun refreshCertifiedCarSettings(signal: MbCanSignal) {
        val id = when (signal) {
            MbCanSignal.AutoLock -> MbCanKnownVehiclePropertyId.DOOR_AUTO_LOCK
            MbCanSignal.AutoUnlock -> MbCanKnownVehiclePropertyId.DOOR_IGNOFF_UNLOCK
            MbCanSignal.FollowMeHome -> MbCanKnownVehiclePropertyId.HEADLIGHTS_HOMELIGHT_DELAY
            MbCanSignal.DriverUnlockMode -> MbCanKnownVehiclePropertyId.DRIVER_UNLOCK_MODE
            MbCanSignal.RemoteLockFeedback -> MbCanKnownVehiclePropertyId.DEFENCES_PROMPT
            MbCanSignal.WiperSensitivity -> MbCanKnownVehiclePropertyId.WIPER_SENSITIVITY
            MbCanSignal.RearWiper -> MbCanKnownVehiclePropertyId.REAR_WIPER
            MbCanSignal.MirrorAutoFold -> MbCanKnownVehiclePropertyId.MIRROR_AUTOFOLD_SW
            MbCanSignal.LowBeamHeight -> MbCanKnownVehiclePropertyId.HIGHBEAM_ADJUST
            MbCanSignal.TurnFlashCount -> MbCanKnownVehiclePropertyId.TURN_FLASH_COUNT
            else -> return
        }
        applyCertifiedCarSettings(signal, readMappedIntProperty(id))
    }

    private fun applyCertifiedCarSettings(signal: MbCanSignal, raw: Int?) {
        when (signal) {
            MbCanSignal.AutoLock -> {
                if (raw != null) _autoLockState.value = decodeVhalBinaryOneIsOn(raw)
            }
            MbCanSignal.AutoUnlock -> {
                if (raw != null) _autoUnlockState.value = decodeVhalBinaryOneIsOn(raw)
            }
            MbCanSignal.RearWiper -> {
                if (raw != null) _rearWiperState.value = decodeVhalBinaryOneIsOn(raw)
            }
            MbCanSignal.MirrorAutoFold -> {
                if (raw != null) {
                    _mirrorAutoFoldState.value =
                        decodeVhalBinaryReadState(MbCanKnownVehiclePropertyId.MIRROR_AUTOFOLD_SW, raw)
                }
            }
            MbCanSignal.FollowMeHome ->
                HoldLastKnown.set(_followMeHomeMode, raw?.let(FollowMeHomeMode::fromVhalRaw))
            MbCanSignal.DriverUnlockMode ->
                HoldLastKnown.set(_driverUnlockMode, raw?.takeIf { it in 1..2 })
            MbCanSignal.RemoteLockFeedback ->
                HoldLastKnown.set(
                    _remoteLockFeedback,
                    raw?.let(CarSettingsLocksLightsDomain::decodeRemoteLockFeedbackVhal),
                )
            MbCanSignal.WiperSensitivity ->
                HoldLastKnown.set(_wiperSensitivity, raw?.takeIf { it in 1..4 })
            MbCanSignal.LowBeamHeight ->
                HoldLastKnown.set(
                    _lowBeamHeight,
                    raw?.let(CarSettingsLocksLightsDomain::decodeLowBeamHeightVhal),
                )
            MbCanSignal.TurnFlashCount ->
                HoldLastKnown.set(
                    _turnFlashCount,
                    raw?.let(CarSettingsLocksLightsDomain::decodeTurnFlashCountVhal),
                )
            else -> Unit
        }
    }

    private fun readMappedIntProperty(mbCanPropertyId: Int): Int? {
        val propertyId = FirmwareVehicleJsonMapper.resolveReadPropertyId(mbCanPropertyId) ?: mbCanPropertyId
        return bridge?.getIntProperty(propertyId)
    }

    /**
     * Status id first, then the write echo. Int and float are both accepted:
     * a zone can arrive as °C×2, °C×10, or already in °C.
     */
    private fun readHvacSetpointRaw(mbCanPropertyId: Int): Number? {
        val propertyIds = listOfNotNull(
            FirmwareVehicleJsonMapper.resolveReadPropertyId(mbCanPropertyId) ?: mbCanPropertyId,
            FirmwareVehicleJsonMapper.resolveWritePropertyId(mbCanPropertyId),
        ).distinct()
        for (propertyId in propertyIds) {
            val asInt = bridge?.getIntProperty(propertyId)
            if (asInt != null && HvacClimateDomain.decodeHvacSetpointRaw(asInt) != null) return asInt
            val asFloat = bridge?.getFloatProperty(propertyId)
            if (asFloat != null && HvacClimateDomain.decodeHvacSetpointRaw(asFloat) != null) return asFloat
        }
        return null
    }

    private suspend fun applyPushPropertyUpdate(propertyId: Int, rawValue: Any?) {
        fun resolved(id: Int): Int = FirmwareVehicleJsonMapper.resolveReadPropertyId(id) ?: id
        val raw = asIntValue(rawValue)
        when (propertyId) {
            resolved(MbCanKnownVehiclePropertyId.STEERING_WHEEL_HEAT_SWITCH) ->
                raw?.let {
                    stateEngine.applySteeringCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.WIPER_MAINTENANCE_SWITCH) ->
                raw?.let {
                    stateEngine.applyWiperMaintenanceCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.PARKING_RADAR_SWITCH) ->
                raw?.let {
                    stateEngine.applyParkingRadarCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.REAR_FOG_LIGHT) ->
                raw?.let {
                    stateEngine.applyRearFogCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.DOOR_AUTO_LOCK) ->
                applyCertifiedCarSettings(MbCanSignal.AutoLock, raw)
            resolved(MbCanKnownVehiclePropertyId.DOOR_IGNOFF_UNLOCK) ->
                applyCertifiedCarSettings(MbCanSignal.AutoUnlock, raw)
            resolved(MbCanKnownVehiclePropertyId.HEADLIGHTS_HOMELIGHT_DELAY) ->
                applyCertifiedCarSettings(MbCanSignal.FollowMeHome, raw)
            resolved(MbCanKnownVehiclePropertyId.DRIVER_UNLOCK_MODE) ->
                applyCertifiedCarSettings(MbCanSignal.DriverUnlockMode, raw)
            resolved(MbCanKnownVehiclePropertyId.DEFENCES_PROMPT) ->
                applyCertifiedCarSettings(MbCanSignal.RemoteLockFeedback, raw)
            resolved(MbCanKnownVehiclePropertyId.WIPER_SENSITIVITY) ->
                applyCertifiedCarSettings(MbCanSignal.WiperSensitivity, raw)
            resolved(MbCanKnownVehiclePropertyId.REAR_WIPER) ->
                applyCertifiedCarSettings(MbCanSignal.RearWiper, raw)
            resolved(MbCanKnownVehiclePropertyId.HIGHBEAM_ADJUST) ->
                applyCertifiedCarSettings(MbCanSignal.LowBeamHeight, raw)
            resolved(MbCanKnownVehiclePropertyId.TURN_FLASH_COUNT) ->
                applyCertifiedCarSettings(MbCanSignal.TurnFlashCount, raw)
            resolved(MbCanKnownVehiclePropertyId.MIRROR_AUTOFOLD_SW) ->
                applyCertifiedCarSettings(MbCanSignal.MirrorAutoFold, raw)
            resolved(MbCanKnownVehiclePropertyId.AVH_SWITCH) ->
                raw?.let {
                    stateEngine.applyAvhCandidate(MbCanSignalStateEngine.decodeAvhHdcStatusRaw(it))
                }
            resolved(MbCanKnownVehiclePropertyId.HDC_SWITCH) ->
                raw?.let {
                    stateEngine.applyHdcCandidate(MbCanSignalStateEngine.decodeAvhHdcStatusRaw(it))
                }
            resolved(MbCanKnownVehiclePropertyId.ESP_OFF_SWITCH) ->
                raw?.let {
                    stateEngine.applyEspOffCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.LAS_MODE_SELECTION) ->
                HoldLastKnown.set(
                    _lasModeRaw,
                    raw?.let { MbCanSignalStateEngine.decodeLasModeRaw(it) },
                )
            resolved(MbCanKnownVehiclePropertyId.LIGHTCONTROL) ->
                HoldLastKnown.set(
                    _headlightModeRaw,
                    raw?.let { MbCanSignalStateEngine.decodeLightControlRaw(it) },
                )
            resolved(MbCanKnownVehiclePropertyId.TJA_ICA_SWITCH) ->
                raw?.let {
                    stateEngine.applyTjaIcaCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.LDW_SWITCH) ->
                raw?.let(::decodeVhalBinaryOneIsOn)?.takeIf {
                    it is MbCanBinaryState.On || it is MbCanBinaryState.Off
                }?.let { _ldwSwitchState.value = it }
            resolved(MbCanKnownVehiclePropertyId.ACC_TIME_GAP_SET) ->
                HoldLastKnown.set(
                    _accTimeGap,
                    raw?.let(CarSettingsAdasDomain::decodeAccTimeGapStatus),
                )
            resolved(MbCanKnownVehiclePropertyId.HMA_SWITCH) ->
                raw?.let {
                    stateEngine.applyHmaCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.BLIND_AREA_DETECTION) ->
                raw?.let(::decodeVhalBinaryOneIsOn)?.takeIf {
                    it is MbCanBinaryState.On || it is MbCanBinaryState.Off
                }?.let { _bsdState.value = it }
            resolved(MbCanKnownVehiclePropertyId.DOOR_OPEN_WARNING) ->
                raw?.let(::decodeVhalBinaryOneIsOn)?.takeIf {
                    it is MbCanBinaryState.On || it is MbCanBinaryState.Off
                }?.let { _dowState.value = it }
            resolved(MbCanKnownVehiclePropertyId.FCW_SWITCH) ->
                raw?.let(::decodeVhalBinaryOneIsOn)?.takeIf {
                    it is MbCanBinaryState.On || it is MbCanBinaryState.Off
                }?.let { _fcwState.value = it }
            resolved(MbCanKnownVehiclePropertyId.FCW_SENSITIVITY) ->
                HoldLastKnown.set(
                    _fcwSensitivity,
                    raw?.let(CarSettingsAdasDomain::decodeFcwSensitivityVhal),
                )
            resolved(MbCanKnownVehiclePropertyId.LAS_SENSITIVITY_LEVEL) ->
                HoldLastKnown.set(
                    _ldwSensitivity,
                    raw?.let(CarSettingsAdasDomain::decodeLdwSensitivityVhal),
                )
            resolved(MbCanKnownVehiclePropertyId.HVAC_CUSTOM) ->
                raw?.let { HvacClimateCanRepository.applyCustomModeVhal(it) }
            resolved(MbCanKnownVehiclePropertyId.HVAC_AC_MAX) ->
                raw?.let {
                    stateEngine.applyHvacAcMaxCandidate(MbCanSignalStateEngine.decodeHvacAcMaxVhalRaw(it))
                }
            resolved(MbCanKnownVehiclePropertyId.FRONT_WINDSCREEN_HEAT_SWITCH) ->
                raw?.let {
                    stateEngine.applyWindshieldHeatCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.HVAC_DEFROSTER_SWITCH) ->
                raw?.let {
                    stateEngine.applyHvacDefrosterCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.HVAC_AIR_RECIRCULATION) ->
                raw?.let {
                    stateEngine.applyHvacAirRecirculationCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.HVAC_POWER) ->
                raw?.let {
                    stateEngine.applyHvacAcPowerCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.HVAC_BLOWER_DELAY) ->
                raw?.let {
                    stateEngine.applyHvacAcCleanWhenLockedCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.HVAC_AUTO_STATE) ->
                raw?.let {
                    stateEngine.applyHvacAutoStateCandidate(decodeVhalBinaryOneIsOn(it))
                }
            resolved(MbCanKnownVehiclePropertyId.HVAC_AQS) ->
                _hvacAnionPurifyState.value = raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
            resolved(MbCanKnownVehiclePropertyId.POWER_FIRST_BREATH) ->
                _firstBlowingState.value = raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
            resolved(MbCanKnownVehiclePropertyId.BT_REDUCED_WIND_SPEED) ->
                _btReduceFanState.value = raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
            resolved(MbCanKnownVehiclePropertyId.HVAC_VENTILATION_AUTO_SWITCH) ->
                _autoVentilationState.value = raw?.let(::decodeVhalAutoVentilation) ?: MbCanBinaryState.Unknown
            resolved(MbCanKnownVehiclePropertyId.HUD_SWITCH) ->
                _hudSwitchState.value = raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
            resolved(MbCanKnownVehiclePropertyId.HUD_HEIGHT) ->
                HoldLastKnown.set(_hudHeight, raw?.takeIf { it in 1..10 })
            resolved(MbCanKnownVehiclePropertyId.HUD_BRIGHTNESS) ->
                HoldLastKnown.set(_hudBrightness, raw?.takeIf { it in 1..10 })
            resolved(MbCanKnownVehiclePropertyId.HUD_DISPLAY_MODE) ->
                HoldLastKnown.set(_hudDisplayMode, raw?.takeIf { it in 1..2 })
            resolved(MbCanKnownVehiclePropertyId.HUD_AUTO_BRIGHTNESS) ->
                _hudAutoBrightnessState.value = raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
            resolved(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MODE) ->
                HoldLastKnown.set(_icmBrightnessMode, raw?.takeIf { it in 0..1 })
            resolved(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MANUAL) ->
                HoldLastKnown.set(_icmManualBrightness, raw?.takeIf { it in 1..10 })
            resolved(MbCanKnownVehiclePropertyId.OVERSPEED_ALARM_SET) ->
                HoldLastKnown.set(_overspeedAlarmKmh, raw?.let(CarSettingsHudDomain::decodeOverspeedKmh))
            resolved(MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT),
            resolved(MbCanOemVehiclePropertyId.BRIGHTNESS),
            resolved(MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR),
            resolved(MbCanOemVehiclePropertyId.STATIC_EFFECT),
            resolved(MbCanOemVehiclePropertyId.SET_64COLOUR),
            resolved(MbCanOemVehiclePropertyId.MUSICAL_RHYTHM),
            resolved(MbCanOemVehiclePropertyId.ATMO_LIGHT_ASSOCIATE_DRIVING_MODE),
            resolved(MbCanOemVehiclePropertyId.WELCOME_LAMP) ->
                applyAmbientLightRaw(propertyId, raw)
            resolved(MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION) ->
                raw?.let {
                    stateEngine.applyHvacDefrosterFrontCandidate(
                        MbCanSignalStateEngine.decodeHvacFrontDefrostVhalRaw(it)
                    )
                    HvacClimateCanRepository.applyBlowModeVhal(it)
                }
            resolved(MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_LEFT) ->
                (rawValue as? Number)?.let { HvacClimateCanRepository.applyTempLeftReported(it) }
            resolved(MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_RIGHT) ->
                (rawValue as? Number)?.let { HvacClimateCanRepository.applyTempRightReported(it) }
            resolved(MbCanKnownVehiclePropertyId.HVAC_FAN_SPEED) ->
                raw?.let { HvacClimateCanRepository.applyFanSpeed(it) }
            resolved(MbCanKnownVehiclePropertyId.HVAC_SYNC_SWITCH) ->
                raw?.let { HvacClimateCanRepository.applySyncVhal(it) }
            resolved(MbCanKnownVehiclePropertyId.HVAC_FRONT_OFF) ->
                raw?.let { HvacClimateCanRepository.applyFrontOffVhal(it) }
            resolved(MbCanKnownVehiclePropertyId.TRUNK_STATUS) ->
                raw?.let { TrunkDoorRepository.applyVhalOpenRaw(it) }
            resolved(MbCanKnownVehiclePropertyId.TRUNK_REAR_DOOR_MOVE_DIR) ->
                raw?.let { TrunkDoorRepository.applyMoveDirRaw(it) }
            FirmwareVehicleJsonMapper.VHAL_AUDIO_MAIN_VOLUME_ID -> raw?.let {
                _audioVolumeState.value = it.coerceAtLeast(0)
                if (it > 0) _audioVolumeLastNonZeroInSession.value = it
            }
            FirmwareVehicleJsonMapper.VHAL_AUDIO_VOL_VSC_MOD_REQ_ID ->
                raw?.let {
                    HoldLastKnown.set(_audioVolumeSpeedModeState, decodeAudioVolumeSpeedMode(it))
                    stateEngine.applyVolumeSpeedCandidate(MbCanSignalStateEngine.decodeVolumeSpeedVhalRaw(it))
                }
            resolved(MbCanKnownVehiclePropertyId.VEHICLE_PROPERTY_EPS_MODE) ->
                HoldLastKnown.set(_carSettingsEpsMode, decodeCarSettingsIntZeroToSix(raw))
            resolved(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE) ->
                HoldLastKnown.set(_carSettingsDriveMode, decodeCarSettingsIntZeroToSix(raw))
            resolved(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE_6DCT_WET) ->
                HoldLastKnown.set(_carSettingsDriveMode6dctWet, decodeCarSettingsIntZeroToSix(raw))
            FirmwareVehicleJsonMapper.VHAL_SLA_SPEED_LIMIT_RAW -> {
                slaLkaLimitRaw = raw
                _slaRecognizedSpeedLimitKmh.value = raw?.let(SlaSpeedLimitDomain::decodeRecognizedSpeedKmh)
                publishSlaSignUiState()
            }
            FirmwareVehicleJsonMapper.VHAL_SLA_ON_OFF_STATUS -> {
                slaLkaOnOffRaw = raw
                _slaOnOffState.value = raw?.let(SlaSpeedLimitDomain::decodeSlaOnOffVhalRaw) ?: MbCanBinaryState.Unknown
                publishSlaSignUiState()
            }
            FirmwareVehicleJsonMapper.VHAL_SLA_STATE -> {
                slaLkaStateRaw = raw
                publishSlaSignUiState()
            }
            resolveSpeedLimiterVhalPropertyId(MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_SWITCH) ->
                applySpeedLimiterSwitchRaw(raw, useVhalDecode = true)
            resolveSpeedLimiterVhalPropertyId(MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_VALUESET) ->
                _speedLimiterValueSetRaw.value = raw
            FirmwareVehicleJsonMapper.VHAL_FRM_ACC_MODE -> {
                _accFrmFeedbackAvailable.value = true
                _accCruiseMode.value = raw
                if (AccCruiseDomain.isAccModeNonZero(raw)) {
                    _accModeEverNonZero.value = true
                }
            }
            FirmwareVehicleJsonMapper.VHAL_FRM_V_SET_DIS -> {
                _accFrmFeedbackAvailable.value = true
                _accCruiseVSetDisKmh.value = raw?.let(AccCruiseDomain::decodeVhalVSetDisKmh)
            }
            FirmwareVehicleJsonMapper.VHAL_EMS_CRUISE_CONTROL_STATUS -> {
                _ccsCruiseStatus.value = raw?.let(AccCruiseDomain::decodeMbCanCruiseControlStatus)
            }
            FirmwareVehicleJsonMapper.VHAL_FRM_DX_TAR_OBJ -> {
                frmDxTarObjRaw = raw
                publishFrmDxTarObjState()
            }
            FirmwareVehicleJsonMapper.VHAL_FRM_OBJ_VALID -> {
                frmObjValidRaw = raw
                publishFrmDxTarObjState()
            }
            FirmwareVehicleJsonMapper.VHAL_CEM2_DRIVER_DOOR_STS ->
                publishVhalDoorAjar("FL", raw)
            FirmwareVehicleJsonMapper.VHAL_CEM2_PSNGR_DOOR_STS ->
                publishVhalDoorAjar("FR", raw)
            FirmwareVehicleJsonMapper.VHAL_CEM2_LHR_DOOR_STS ->
                publishVhalDoorAjar("RL", raw)
            FirmwareVehicleJsonMapper.VHAL_CEM2_RHR_DOOR_STS ->
                publishVhalDoorAjar("RR", raw)
            FirmwareVehicleJsonMapper.VHAL_CEM2_HOOD_STS ->
                publishVhalDoorAjar("hood", raw)
            FirmwareVehicleJsonMapper.VHAL_ICM1_DRIVER_SEAT_BELT_WARNING ->
                publishVhalSeatBelt("driver", raw)
            FirmwareVehicleJsonMapper.VHAL_ICM1_PASSENGER_SEAT_BELT_WARNING ->
                publishVhalSeatBelt("passenger", raw)
            resolved(MbCanKnownVehiclePropertyId.FRONT_LEFT_SEAT_HEAT_VENT_SWITCH) ->
                raw?.let {
                    stateEngine.applySeatCandidate(MbCanSeatSlot.FrontLeft, MbCanSignalStateEngine.decodeSeatModeRaw(it))
                }
            resolved(MbCanKnownVehiclePropertyId.FRONT_RIGHT_SEAT_HEAT_VENT_SWITCH) ->
                raw?.let {
                    stateEngine.applySeatCandidate(MbCanSeatSlot.FrontRight, MbCanSignalStateEngine.decodeSeatModeRaw(it))
                }
            resolved(MbCanKnownVehiclePropertyId.REAR_LEFT_SEAT_HEAT_SWITCH) ->
                raw?.let {
                    stateEngine.applySeatCandidate(MbCanSeatSlot.RearLeft, MbCanSignalStateEngine.decodeRearSeatHeatRaw(it))
                }
            resolved(MbCanKnownVehiclePropertyId.REAR_RIGHT_SEAT_HEAT_SWITCH) ->
                raw?.let {
                    stateEngine.applySeatCandidate(MbCanSeatSlot.RearRight, MbCanSignalStateEngine.decodeRearSeatHeatRaw(it))
                }
            VHAL_ENGINE_RPM_PROPERTY_ID ->
                _engineRpmState.value = decodeEngineRpm(rawValue)
            VHAL_ENGINE_TEMPERATURE_PROPERTY_ID ->
                _engineTemperatureState.value = decodeEngineTemperature(rawValue)
            VHAL_CAR_SPEED_PROPERTY_ID ->
                _carSpeedState.value = decodeCarSpeed(rawValue)
            VHAL_STEERING_WHEEL_ANGLE_PROPERTY_ID -> {
                _steerAngleState.value = decodeSteeringAngle(rawValue)
                // MCU property has no steering rate.
                _steerSpeedState.value = null
            }
            VHAL_GEAR_SELECTION_PROPERTY_ID, VHAL_CURRENT_GEAR_PROPERTY_ID ->
                _gearBoxModeState.value = decodeVehicleGear(rawValue)
            VHAL_MCU_REPLY_ACC_STATUS_PROPERTY_ID ->
                _accStatusState.value = decodeAccStatus(rawValue)
            VHAL_CEM_KEY_STS_PROPERTY_ID ->
                _ignitionKeyState.value = decodeIgnitionKey(rawValue)
            VHAL_EMS_GAS_PEDAL_POSITION_PROPERTY_ID -> applyGasPedalPosition(rawValue)
            VHAL_EMS_GAS_PEDAL_POSITION_INVALID_PROPERTY_ID -> applyGasPedalInvalid(rawValue)
            VHAL_CEM_BRAKE_PEDAL_STS_PROPERTY_ID ->
                _brakePedalPressedState.value = decodeBrakePedalPressed(rawValue)
            VHAL_CEM_WIPER_STS_PROPERTY_ID ->
                _wiperOperatingModeState.value = decodeWiperOperatingMode(rawValue)
            VHAL_CEM_RAIN_DETECTED_PROPERTY_ID ->
                _rainDetectedState.value = decodeRainDetected(rawValue)
            VHAL_CEM_HIGH_BEAM_STS_PROPERTY_ID ->
                _highBeamOnState.value = decodeCemBinaryActive(rawValue)
            VHAL_CEM_DRL_STS_PROPERTY_ID ->
                _drlOnState.value = decodeCemBinaryActive(rawValue)
            VHAL_ICM_EPB_WARNING_LAMP_STS_PROPERTY_ID ->
                _epbParkLampOnState.value = decodeCemBinaryActive(rawValue)
            VHAL_ICM_ENGINE_OIL_PRESSURE_PROPERTY_ID ->
                _engineOilPressureWarningState.value = decodeCemBinaryActive(rawValue)
            VHAL_ICM_BRAKE_FLUID_LEVEL_PROPERTY_ID ->
                _brakeFluidWarningState.value = decodeCemBinaryActive(rawValue)
            VHAL_GSM_GEAR_SHIFT_POS_PROPERTY_ID ->
                _currentGearNumberState.value = GearNumberDomain.decode(raw)
            VHAL_EMS_TARGET_GEAR_POSITION_PROPERTY_ID ->
                _targetGearNumberState.value = GearNumberDomain.decode(raw)
            VHAL_SUNSHADE_CMD_STS_PROPERTY_ID ->
                applyVhalShadeRoofRaw(raw, allowTilt = false, roof = false)
            VHAL_SUNROOF_CMD_STS_PROPERTY_ID ->
                applyVhalShadeRoofRaw(raw, allowTilt = true, roof = true)
            VHAL_FL_WIN_POSITION_PROPERTY_ID ->
                applyVhalWindowRaw(raw, { _windowFrontLeftState.value = it }) { previous, value ->
                    previous.copy(windowFl = value)
                }
            VHAL_FR_WIN_POSITION_PROPERTY_ID ->
                applyVhalWindowRaw(raw, { _windowFrontRightState.value = it }) { previous, value ->
                    previous.copy(windowFr = value)
                }
            VHAL_RL_WIN_POSITION_PROPERTY_ID ->
                applyVhalWindowRaw(raw, { _windowRearLeftState.value = it }) { previous, value ->
                    previous.copy(windowRl = value)
                }
            VHAL_RR_WIN_POSITION_PROPERTY_ID ->
                applyVhalWindowRaw(raw, { _windowRearRightState.value = it }) { previous, value ->
                    previous.copy(windowRr = value)
                }
            VHAL_REVERSE_GEAR_SWITCH_PROPERTY_ID ->
                _reverseGearSwitchState.value = decodeReverseGearSwitch(rawValue)
            VHAL_DIRECTION_IND_LEFT_PROPERTY_ID ->
                applyTurnSignalsPatch(leftActive = decodeCemBinaryActive(rawValue))
            VHAL_DIRECTION_IND_RIGHT_PROPERTY_ID ->
                applyTurnSignalsPatch(rightActive = decodeCemBinaryActive(rawValue))
            VHAL_HAZARD_LIGHT_SW_PROPERTY_ID -> {
                val active = decodeCemBinaryActive(rawValue)
                _hazardActiveState.value = active
                applyTurnSignalsPatch(hazardActive = active)
            }
            VHAL_FUEL_LEVEL_PROPERTY_ID ->
                _fuelLevelPercentState.value = decodeFuelLevelPercent(rawValue)
            VHAL_TOTAL_ODOMETER_KM_PROPERTY_ID ->
                _odometerKmState.value = decodeOdometerKm(rawValue)
            VHAL_LHF_PULSE_COUNTER_PROPERTY_ID ->
                applyVhalPulseCorner(0, decodePulseCounter(rawValue))
            VHAL_RHF_PULSE_COUNTER_PROPERTY_ID ->
                applyVhalPulseCorner(1, decodePulseCounter(rawValue))
            VHAL_LHR_PULSE_COUNTER_PROPERTY_ID ->
                applyVhalPulseCorner(2, decodePulseCounter(rawValue))
            VHAL_RHR_PULSE_COUNTER_PROPERTY_ID ->
                applyVhalPulseCorner(3, decodePulseCounter(rawValue))
            VHAL_YAS_LATERAL_ACCELERATION_PROPERTY_ID ->
                _lateralAccelerationState.value = LateralAccelerationDomain.decodeVhalRaw(rawValue)
            VHAL_EXTERNAL_TEMPERATURE_RAW_PROPERTY_ID ->
                _outsideTemperatureState.value = decodeOutsideTemperature(rawValue)
            VHAL_FUEL_ROLLING_COUNTER_PROPERTY_ID ->
                asIntValue(rawValue)?.let {
                    _currentFuelConsumptionState.value = InstantFuelConsumptionDomain.decodeRawCounter(it)
                }
            VHAL_AVERAGE_FUEL_CONSUME_PROPERTY_ID ->
                asIntValue(rawValue)?.let {
                    _averageFuelConsumptionState.value = AverageFuelConsumptionDomain.decodeVhalRaw(it)
                }
            VHAL_MAINTENANCE_TIPS_PROPERTY_ID ->
                asIntValue(rawValue)?.let {
                    _distanceToNextMaintenanceKmState.value = MaintenanceTipsDomain.decodeKm(it)
                }
            VHAL_DISTANCE_TO_EMPTY_KM_PROPERTY_ID ->
                asIntValue(rawValue)?.let {
                    _distanceToFuelEmptyKmState.value = DistanceToEmptyDomain.decodeKm(it)
                }
            VHAL_PM25_INDENSITY_PROPERTY_ID ->
                asIntValue(rawValue)?.let {
                    _insideAirQualityState.value = Pm25AirQualityDomain.decodeDensity(it)
                }
            VHAL_PM25_OUTDENSITY_PROPERTY_ID ->
                asIntValue(rawValue)?.let {
                    _outsideAirQualityState.value = Pm25AirQualityDomain.decodeDensity(it)
                }
            VHAL_LF_TYRE_PRESSURE -> applyVhalTirePressureCorner(0, decodeVhalTirePressure(rawValue))
            VHAL_RF_TYRE_PRESSURE -> applyVhalTirePressureCorner(1, decodeVhalTirePressure(rawValue))
            VHAL_LR_TYRE_PRESSURE -> applyVhalTirePressureCorner(2, decodeVhalTirePressure(rawValue))
            VHAL_RR_TYRE_PRESSURE -> applyVhalTirePressureCorner(3, decodeVhalTirePressure(rawValue))
            VHAL_LF_TYRE_TEMPERATURE -> applyVhalTireTemperatureCorner(0, decodeVhalTireTemperature(rawValue))
            VHAL_RF_TYRE_TEMPERATURE -> applyVhalTireTemperatureCorner(1, decodeVhalTireTemperature(rawValue))
            VHAL_LR_TYRE_TEMPERATURE -> applyVhalTireTemperatureCorner(2, decodeVhalTireTemperature(rawValue))
            VHAL_RR_TYRE_TEMPERATURE -> applyVhalTireTemperatureCorner(3, decodeVhalTireTemperature(rawValue))
        }
    }

    private suspend fun syncPushListeners(interestedSignals: Set<MbCanSignal>) {
        val localBridge = bridge ?: return
        val interestedPropertyIds = interestedSignals.flatMapTo(mutableSetOf()) { signalReadPropertyIds(it) }
        localBridge.setPushCallbacks(
            onChange = { propertyId, areaId, value ->
                enqueuePushOnChange(propertyId = propertyId, areaId = areaId, value = value)
            },
            onError = { propertyId, areaId ->
                logWarn("VHAL push onError propertyId=$propertyId areaId=$areaId")
            }
        )
        localBridge.syncPushSubscriptions(interestedPropertyIds)
    }

    private fun enqueuePushOnChange(propertyId: Int, areaId: Int, value: Any?) {
        synchronized(pendingPushStateLock) {
            pendingPushState[propertyId] = value
            if (!pushStateFlushScheduled) {
                pushStateFlushScheduled = true
                pushCoalesceHandler.postDelayed(flushPushStateRunnable, PUSH_STATE_COALESCE_MS)
            }
        }
        synchronized(pendingPushDebugLock) {
            val prev = pendingPushDebug[propertyId]
            pendingPushDebug[propertyId] = PushDebugBucket(
                count = (prev?.count ?: 0) + 1,
                areaId = areaId,
                value = value
            )
            if (!pushDebugFlushScheduled) {
                pushDebugFlushScheduled = true
                pushCoalesceHandler.postDelayed(flushPushDebugRunnable, PUSH_DEBUG_LOG_COALESCE_MS)
            }
        }
    }

    private fun flushPendingPushState() {
        val snapshot = synchronized(pendingPushStateLock) {
            pushStateFlushScheduled = false
            if (pendingPushState.isEmpty()) return
            pendingPushState.toMap().also { pendingPushState.clear() }
        }
        scope.launch {
            snapshot.forEach { (propertyId, value) ->
                if (CanRuntime.marks.shouldMarkVhalPush(propertyId)) {
                    if (CanRuntime.marks.pushMarksEnabled()) {
                        CanRuntime.marks.markPush(
                            "vhal propertyId=$propertyId value=$value",
                        )
                    }
                }
                runCatching { applyPushPropertyUpdate(propertyId, value) }
                    .onFailure { e ->
                        android.util.Log.e(LOG_TAG, "applyPushPropertyUpdate $propertyId failed", e)
                    }
            }
            flushWheelPulseScratchToState()
        }
    }

    private fun flushPendingPushDebug() {
        val snapshot = synchronized(pendingPushDebugLock) {
            pushDebugFlushScheduled = false
            if (pendingPushDebug.isEmpty()) return
            pendingPushDebug.toMap().also { pendingPushDebug.clear() }
        }
        val body = snapshot.entries.joinToString("; ") { (propertyId, bucket) ->
            "propertyId=$propertyId count=${bucket.count} areaId=${bucket.areaId} " +
                "last=${bucket.value} type=${bucket.value?.javaClass?.simpleName ?: "null"}"
        }
        logDebug("VHAL push coalesced[$body]")
    }

    /**
     * One queued pull of [signals] on [stateApplyDispatcher].
     * [refreshSignal] itself must not hop: the poll loop and [execute] already run there,
     * and a nested [withContext] on this single thread would deadlock.
     */
    suspend fun refreshSignalsNow(signals: Collection<MbCanSignal>) {
        val unique = signals.distinct()
        if (unique.isEmpty()) return
        withContext(stateApplyDispatcher) {
            prioritize(unique)
            unique.forEach { refreshSignal(it) }
        }
    }

    suspend fun refreshSignal(signal: MbCanSignal) {
        permissionDeniedReasonForSignal(signal)?.let { deniedReason ->
            when (signal) {
                MbCanSignal.SteeringWheelHeat -> stateEngine.applySteeringCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.WiperMaintenance -> stateEngine.applyWiperMaintenanceCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.ParkingRadar -> stateEngine.applyParkingRadarCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.RearFogLight -> stateEngine.applyRearFogCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.AutoLock, MbCanSignal.AutoUnlock, MbCanSignal.FollowMeHome,
                MbCanSignal.DriverUnlockMode, MbCanSignal.RemoteLockFeedback, MbCanSignal.WiperSensitivity,
                MbCanSignal.RearWiper, MbCanSignal.MirrorAutoFold, MbCanSignal.LowBeamHeight, MbCanSignal.TurnFlashCount -> clearCertifiedCarSettings()
                MbCanSignal.AvhSwitch -> stateEngine.applyAvhCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.HdcSwitch -> stateEngine.applyHdcCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.EspOffSwitch -> stateEngine.applyEspOffCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.LasModeSelection,
                MbCanSignal.LightControl,
                MbCanSignal.FcwSensitivity,
                MbCanSignal.LdwSensitivity,
                MbCanSignal.AccTimeGap,
                MbCanSignal.HudHeight,
                MbCanSignal.HudBrightness,
                MbCanSignal.HudDisplayMode,
                MbCanSignal.IcmBrightnessMode,
                MbCanSignal.IcmManualBrightness,
                MbCanSignal.OverspeedAlarm,
                MbCanSignal.AmbientLight,
                MbCanSignal.AudioVolume,
                MbCanSignal.CarSettingsVehicleParams -> Unit
                MbCanSignal.TjaIca -> stateEngine.applyTjaIcaCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.HmaSwitch -> stateEngine.applyHmaCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.LdwSwitch -> _ldwSwitchState.value = MbCanBinaryState.Unavailable(deniedReason)
                MbCanSignal.Bsd -> _bsdState.value = MbCanBinaryState.Unavailable(deniedReason)
                MbCanSignal.Dow -> _dowState.value = MbCanBinaryState.Unavailable(deniedReason)
                MbCanSignal.Fcw -> _fcwState.value = MbCanBinaryState.Unavailable(deniedReason)
                MbCanSignal.HvacCustomMode -> HvacClimateCanRepository.applyCustomModeVhal(-1)
                MbCanSignal.HvacAcMax -> stateEngine.applyHvacAcMaxCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.FrontWindscreenHeat -> stateEngine.applyWindshieldHeatCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.HvacDefroster -> stateEngine.applyHvacDefrosterCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.HvacAirRecirculation -> stateEngine.applyHvacAirRecirculationCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.HvacAcPower -> stateEngine.applyHvacAcPowerCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.HvacAcCleanWhenLocked -> stateEngine.applyHvacAcCleanWhenLockedCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.HvacAutoState -> stateEngine.applyHvacAutoStateCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.HvacAnionPurify -> _hvacAnionPurifyState.value = MbCanBinaryState.Unavailable(deniedReason)
                MbCanSignal.FragranceSwitch, MbCanSignal.FragranceSmell, MbCanSignal.FragranceConcentration -> Unit
                MbCanSignal.FirstBlowing -> _firstBlowingState.value = MbCanBinaryState.Unavailable(deniedReason)
                MbCanSignal.BtReduceFan -> _btReduceFanState.value = MbCanBinaryState.Unavailable(deniedReason)
                MbCanSignal.AutoVentilation -> _autoVentilationState.value = MbCanBinaryState.Unavailable(deniedReason)
                MbCanSignal.HvacDefrosterFront -> stateEngine.applyHvacDefrosterFrontCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.HvacFrontOff -> HvacClimateCanRepository.applyFrontOffVhal(0)
                MbCanSignal.HvacTempLeft -> HvacClimateCanRepository.applyTempLeftVhal(-1)
                MbCanSignal.HvacTempRight -> HvacClimateCanRepository.applyTempRightVhal(-1)
                MbCanSignal.HvacFanSpeed -> HvacClimateCanRepository.applyFanSpeed(-1)
                MbCanSignal.HvacSync -> HvacClimateCanRepository.applySyncVhal(-1)
                MbCanSignal.HvacBlowMode -> HvacClimateCanRepository.applyBlowModeVhal(-1)
                MbCanSignal.HudSwitch -> _hudSwitchState.value = MbCanBinaryState.Unavailable(deniedReason)
                MbCanSignal.HudAutoBrightness -> _hudAutoBrightnessState.value = MbCanBinaryState.Unavailable(deniedReason)
                MbCanSignal.TrunkDoor -> TrunkDoorRepository.clear()
                MbCanSignal.AudioVolumeSpeed ->
                    stateEngine.applyVolumeSpeedCandidate(MbCanBinaryState.Unavailable(deniedReason))
                MbCanSignal.FrontLeftSeatMode ->
                    stateEngine.applySeatCandidate(MbCanSeatSlot.FrontLeft, MbCanSeatModeState.Unavailable(deniedReason))
                MbCanSignal.FrontRightSeatMode ->
                    stateEngine.applySeatCandidate(MbCanSeatSlot.FrontRight, MbCanSeatModeState.Unavailable(deniedReason))
                MbCanSignal.RearLeftSeatMode ->
                    stateEngine.applySeatCandidate(MbCanSeatSlot.RearLeft, MbCanSeatModeState.Unavailable(deniedReason))
                MbCanSignal.RearRightSeatMode ->
                    stateEngine.applySeatCandidate(MbCanSeatSlot.RearRight, MbCanSeatModeState.Unavailable(deniedReason))
                MbCanSignal.AudioKeyToneVolume,
                MbCanSignal.AudioRadarAlarmVolume,
                MbCanSignal.AudioEqMode,
                MbCanSignal.AudioEqBass,
                MbCanSignal.AudioEqMiddle,
                MbCanSignal.AudioEqTreble,
                MbCanSignal.AudioBalance,
                MbCanSignal.AudioFader,
                MbCanSignal.AudioSource -> Unit
                MbCanSignal.EngineRpm -> _engineRpmState.value = null
                MbCanSignal.EngineTemperature -> _engineTemperatureState.value = null
                MbCanSignal.CarSpeed -> _carSpeedState.value = null
                MbCanSignal.VehicleGear -> _gearBoxModeState.value = null
                MbCanSignal.AccStatus -> _accStatusState.value = null
                MbCanSignal.IgnitionKey -> _ignitionKeyState.value = null
                MbCanSignal.HuSystemMode -> _huSystemModeState.value = null
                MbCanSignal.GasPedal -> clearGasPedal()
                MbCanSignal.BrakePedal -> _brakePedalPressedState.value = null
                MbCanSignal.WiperSts -> _wiperOperatingModeState.value = null
                MbCanSignal.RainDetected -> _rainDetectedState.value = null
                MbCanSignal.HighBeam -> _highBeamOnState.value = null
                MbCanSignal.Hazard -> _hazardActiveState.value = null
                MbCanSignal.Drl -> _drlOnState.value = null
                MbCanSignal.EpbParkLamp -> _epbParkLampOnState.value = null
                MbCanSignal.EngineOilPressure -> _engineOilPressureWarningState.value = null
                MbCanSignal.BrakeFluid -> _brakeFluidWarningState.value = null
                MbCanSignal.GearNumbers -> {
                    _currentGearNumberState.value = null
                    _targetGearNumberState.value = null
                }
                MbCanSignal.BodyComfort -> clearBodyComfortStates()
                MbCanSignal.ReverseGearSwitch -> _reverseGearSwitchState.value = null
                MbCanSignal.FuelLevel -> _fuelLevelPercentState.value = null
                MbCanSignal.TotalOdometer -> _odometerKmState.value = null
                MbCanSignal.WheelPulse -> {
                    _wheelPulseState.value = null
                    lastEmittedWheelPulse = null
                    synchronized(wheelPulseScratchLock) {
                        scratchWheelPulse = null
                        wheelPulseScratchDirty = false
                    }
                }
                MbCanSignal.OutsideTemperature -> _outsideTemperatureState.value = null
                MbCanSignal.VehicleTires -> {
                    _wheelsPressureState.value = Wheels()
                    _wheelsTemperatureState.value = Wheels()
                }
                MbCanSignal.CurrentFuelConsumption -> _currentFuelConsumptionState.value = null
                MbCanSignal.AverageFuelConsumption -> _averageFuelConsumptionState.value = null
                MbCanSignal.DistanceToNextMaintenance -> _distanceToNextMaintenanceKmState.value = null
                MbCanSignal.DistanceToFuelEmpty -> _distanceToFuelEmptyKmState.value = null
                MbCanSignal.Pm25AirQuality -> {
                    _insideAirQualityState.value = null
                    _outsideAirQualityState.value = null
                }
                MbCanSignal.SteeringAngle -> {
                    _steerAngleState.value = null
                    _steerSpeedState.value = null
                }
                MbCanSignal.TurnSignals -> _turnSignalsState.value = TurnSignalsState()
                MbCanSignal.LateralAcceleration -> _lateralAccelerationState.value = null
                MbCanSignal.SlaSpeedLimit -> {
                    _slaRecognizedSpeedLimitKmh.value = null
                    _slaOnOffState.value = MbCanBinaryState.Unavailable(deniedReason)
                    clearSlaSignUiState()
                }
                MbCanSignal.SpeedLimiter -> {
                    clearSpeedLimiterFlows(MbCanBinaryState.Unavailable(deniedReason))
                }
                MbCanSignal.AccCruise -> {
                    _accCruiseMode.value = null
                    _accCruiseVSetDisKmh.value = null
                    _accFrmFeedbackAvailable.value = false
                    _accModeEverNonZero.value = false
                    _ccsCruiseStatus.value = null
                }
                MbCanSignal.FrmTargetDistance -> {
                    _frmDxTarObjState.value = null
                    frmDxTarObjRaw = null
                    frmObjValidRaw = null
                }
                MbCanSignal.WirelessChargingSwitch -> Unit
            }
            return
        }
        val connection = ensureConnected()
        if (connection !is MbCanAvailability.Available) {
            val reason = currentUnavailableReason()
            when (signal) {
                MbCanSignal.SteeringWheelHeat -> stateEngine.applySteeringCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.WiperMaintenance -> stateEngine.applyWiperMaintenanceCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.ParkingRadar -> stateEngine.applyParkingRadarCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.RearFogLight -> stateEngine.applyRearFogCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.AutoLock, MbCanSignal.AutoUnlock, MbCanSignal.FollowMeHome,
                MbCanSignal.DriverUnlockMode, MbCanSignal.RemoteLockFeedback, MbCanSignal.WiperSensitivity,
                MbCanSignal.RearWiper, MbCanSignal.MirrorAutoFold, MbCanSignal.LowBeamHeight, MbCanSignal.TurnFlashCount -> clearCertifiedCarSettings()
                MbCanSignal.AvhSwitch -> stateEngine.applyAvhCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.HdcSwitch -> stateEngine.applyHdcCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.EspOffSwitch -> stateEngine.applyEspOffCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.LasModeSelection,
                MbCanSignal.LightControl,
                MbCanSignal.FcwSensitivity,
                MbCanSignal.LdwSensitivity,
                MbCanSignal.AccTimeGap,
                MbCanSignal.HudHeight,
                MbCanSignal.HudBrightness,
                MbCanSignal.HudDisplayMode,
                MbCanSignal.IcmBrightnessMode,
                MbCanSignal.IcmManualBrightness,
                MbCanSignal.OverspeedAlarm,
                MbCanSignal.AmbientLight,
                MbCanSignal.AudioVolume,
                MbCanSignal.CarSettingsVehicleParams -> Unit
                MbCanSignal.TjaIca -> stateEngine.applyTjaIcaCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.HmaSwitch -> stateEngine.applyHmaCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.LdwSwitch -> _ldwSwitchState.value = MbCanBinaryState.Unavailable(reason)
                MbCanSignal.Bsd -> _bsdState.value = MbCanBinaryState.Unavailable(reason)
                MbCanSignal.Dow -> _dowState.value = MbCanBinaryState.Unavailable(reason)
                MbCanSignal.Fcw -> _fcwState.value = MbCanBinaryState.Unavailable(reason)
                MbCanSignal.HvacCustomMode -> HvacClimateCanRepository.applyCustomModeVhal(-1)
                MbCanSignal.HvacAcMax -> stateEngine.applyHvacAcMaxCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.FrontWindscreenHeat -> stateEngine.applyWindshieldHeatCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.HvacDefroster -> stateEngine.applyHvacDefrosterCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.HvacAirRecirculation -> stateEngine.applyHvacAirRecirculationCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.HvacAcPower -> stateEngine.applyHvacAcPowerCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.HvacAcCleanWhenLocked -> stateEngine.applyHvacAcCleanWhenLockedCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.HvacAutoState -> stateEngine.applyHvacAutoStateCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.HvacAnionPurify -> _hvacAnionPurifyState.value = MbCanBinaryState.Unavailable(reason)
                MbCanSignal.FragranceSwitch, MbCanSignal.FragranceSmell, MbCanSignal.FragranceConcentration -> Unit
                MbCanSignal.FirstBlowing -> _firstBlowingState.value = MbCanBinaryState.Unavailable(reason)
                MbCanSignal.BtReduceFan -> _btReduceFanState.value = MbCanBinaryState.Unavailable(reason)
                MbCanSignal.AutoVentilation -> _autoVentilationState.value = MbCanBinaryState.Unavailable(reason)
                MbCanSignal.HvacDefrosterFront -> stateEngine.applyHvacDefrosterFrontCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.HvacFrontOff -> HvacClimateCanRepository.applyFrontOffVhal(0)
                MbCanSignal.HvacTempLeft -> HvacClimateCanRepository.applyTempLeftVhal(-1)
                MbCanSignal.HvacTempRight -> HvacClimateCanRepository.applyTempRightVhal(-1)
                MbCanSignal.HvacFanSpeed -> HvacClimateCanRepository.applyFanSpeed(-1)
                MbCanSignal.HvacSync -> HvacClimateCanRepository.applySyncVhal(-1)
                MbCanSignal.HvacBlowMode -> HvacClimateCanRepository.applyBlowModeVhal(-1)
                MbCanSignal.HudSwitch -> _hudSwitchState.value = MbCanBinaryState.Unavailable(reason)
                MbCanSignal.HudAutoBrightness -> _hudAutoBrightnessState.value = MbCanBinaryState.Unavailable(reason)
                MbCanSignal.TrunkDoor -> TrunkDoorRepository.clear()
                MbCanSignal.AudioVolumeSpeed ->
                    stateEngine.applyVolumeSpeedCandidate(MbCanBinaryState.Unavailable(reason))
                MbCanSignal.FrontLeftSeatMode ->
                    stateEngine.applySeatCandidate(MbCanSeatSlot.FrontLeft, MbCanSeatModeState.Unavailable(reason))
                MbCanSignal.FrontRightSeatMode ->
                    stateEngine.applySeatCandidate(MbCanSeatSlot.FrontRight, MbCanSeatModeState.Unavailable(reason))
                MbCanSignal.RearLeftSeatMode ->
                    stateEngine.applySeatCandidate(MbCanSeatSlot.RearLeft, MbCanSeatModeState.Unavailable(reason))
                MbCanSignal.RearRightSeatMode ->
                    stateEngine.applySeatCandidate(MbCanSeatSlot.RearRight, MbCanSeatModeState.Unavailable(reason))
                MbCanSignal.AudioKeyToneVolume,
                MbCanSignal.AudioRadarAlarmVolume,
                MbCanSignal.AudioEqMode,
                MbCanSignal.AudioEqBass,
                MbCanSignal.AudioEqMiddle,
                MbCanSignal.AudioEqTreble,
                MbCanSignal.AudioBalance,
                MbCanSignal.AudioFader,
                MbCanSignal.AudioSource -> Unit
                MbCanSignal.EngineRpm -> _engineRpmState.value = null
                MbCanSignal.EngineTemperature -> _engineTemperatureState.value = null
                MbCanSignal.CarSpeed -> _carSpeedState.value = null
                MbCanSignal.VehicleGear -> _gearBoxModeState.value = null
                MbCanSignal.AccStatus -> _accStatusState.value = null
                MbCanSignal.IgnitionKey -> _ignitionKeyState.value = null
                MbCanSignal.HuSystemMode -> _huSystemModeState.value = null
                MbCanSignal.GasPedal -> clearGasPedal()
                MbCanSignal.BrakePedal -> _brakePedalPressedState.value = null
                MbCanSignal.WiperSts -> _wiperOperatingModeState.value = null
                MbCanSignal.RainDetected -> _rainDetectedState.value = null
                MbCanSignal.HighBeam -> _highBeamOnState.value = null
                MbCanSignal.Hazard -> _hazardActiveState.value = null
                MbCanSignal.Drl -> _drlOnState.value = null
                MbCanSignal.EpbParkLamp -> _epbParkLampOnState.value = null
                MbCanSignal.EngineOilPressure -> _engineOilPressureWarningState.value = null
                MbCanSignal.BrakeFluid -> _brakeFluidWarningState.value = null
                MbCanSignal.GearNumbers -> {
                    _currentGearNumberState.value = null
                    _targetGearNumberState.value = null
                }
                MbCanSignal.BodyComfort -> clearBodyComfortStates()
                MbCanSignal.ReverseGearSwitch -> _reverseGearSwitchState.value = null
                MbCanSignal.FuelLevel -> _fuelLevelPercentState.value = null
                MbCanSignal.TotalOdometer -> _odometerKmState.value = null
                MbCanSignal.WheelPulse -> {
                    _wheelPulseState.value = null
                    lastEmittedWheelPulse = null
                    synchronized(wheelPulseScratchLock) {
                        scratchWheelPulse = null
                        wheelPulseScratchDirty = false
                    }
                }
                MbCanSignal.OutsideTemperature -> _outsideTemperatureState.value = null
                MbCanSignal.VehicleTires -> {
                    _wheelsPressureState.value = Wheels()
                    _wheelsTemperatureState.value = Wheels()
                }
                MbCanSignal.CurrentFuelConsumption -> _currentFuelConsumptionState.value = null
                MbCanSignal.AverageFuelConsumption -> _averageFuelConsumptionState.value = null
                MbCanSignal.DistanceToNextMaintenance -> _distanceToNextMaintenanceKmState.value = null
                MbCanSignal.DistanceToFuelEmpty -> _distanceToFuelEmptyKmState.value = null
                MbCanSignal.Pm25AirQuality -> {
                    _insideAirQualityState.value = null
                    _outsideAirQualityState.value = null
                }
                MbCanSignal.SteeringAngle -> {
                    _steerAngleState.value = null
                    _steerSpeedState.value = null
                }
                MbCanSignal.TurnSignals -> _turnSignalsState.value = TurnSignalsState()
                MbCanSignal.LateralAcceleration -> _lateralAccelerationState.value = null
                MbCanSignal.SlaSpeedLimit -> {
                    _slaRecognizedSpeedLimitKmh.value = null
                    _slaOnOffState.value = MbCanBinaryState.Unavailable(reason)
                    clearSlaSignUiState()
                }
                MbCanSignal.SpeedLimiter -> {
                    clearSpeedLimiterFlows(MbCanBinaryState.Unavailable(reason))
                }
                MbCanSignal.AccCruise -> {
                    _accCruiseMode.value = null
                    _accCruiseVSetDisKmh.value = null
                    _accFrmFeedbackAvailable.value = false
                    _accModeEverNonZero.value = false
                    _ccsCruiseStatus.value = null
                }
                MbCanSignal.FrmTargetDistance -> {
                    _frmDxTarObjState.value = null
                    frmDxTarObjRaw = null
                    frmObjValidRaw = null
                }
                MbCanSignal.WirelessChargingSwitch -> Unit
            }
            return
        }

        when (signal) {
            MbCanSignal.AudioKeyToneVolume,
            MbCanSignal.AudioRadarAlarmVolume,
            MbCanSignal.AudioEqMode,
            MbCanSignal.AudioEqBass,
            MbCanSignal.AudioEqMiddle,
            MbCanSignal.AudioEqTreble,
            MbCanSignal.AudioBalance,
            MbCanSignal.AudioFader,
            MbCanSignal.AudioSource -> Unit
            MbCanSignal.AutoLock, MbCanSignal.AutoUnlock, MbCanSignal.FollowMeHome,
            MbCanSignal.DriverUnlockMode, MbCanSignal.RemoteLockFeedback, MbCanSignal.WiperSensitivity,
            MbCanSignal.RearWiper, MbCanSignal.MirrorAutoFold, MbCanSignal.LowBeamHeight, MbCanSignal.TurnFlashCount -> refreshCertifiedCarSettings(signal)
            MbCanSignal.SteeringWheelHeat -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.STEERING_WHEEL_HEAT_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.STEERING_WHEEL_HEAT_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applySteeringCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.WiperMaintenance -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.WIPER_MAINTENANCE_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.WIPER_MAINTENANCE_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyWiperMaintenanceCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.ParkingRadar -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.PARKING_RADAR_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.PARKING_RADAR_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyParkingRadarCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.RearFogLight -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.REAR_FOG_LIGHT)
                    ?: MbCanKnownVehiclePropertyId.REAR_FOG_LIGHT
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyRearFogCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.AvhSwitch -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.AVH_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.AVH_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyAvhCandidate(
                    raw?.let(MbCanSignalStateEngine::decodeAvhHdcStatusRaw) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.HdcSwitch -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.HDC_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.HDC_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyHdcCandidate(
                    raw?.let(MbCanSignalStateEngine::decodeAvhHdcStatusRaw) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.EspOffSwitch -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.ESP_OFF_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.ESP_OFF_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyEspOffCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.LasModeSelection -> {
                val raw = readMappedIntProperty(MbCanKnownVehiclePropertyId.LAS_MODE_SELECTION)
                HoldLastKnown.set(_lasModeRaw, raw?.let { MbCanSignalStateEngine.decodeLasModeRaw(it) })
            }
            MbCanSignal.LightControl -> {
                val raw = readMappedIntProperty(MbCanKnownVehiclePropertyId.LIGHTCONTROL)
                HoldLastKnown.set(_headlightModeRaw, raw?.let { MbCanSignalStateEngine.decodeLightControlRaw(it) })
            }
            MbCanSignal.TjaIca -> {
                val raw = readMappedIntProperty(MbCanKnownVehiclePropertyId.TJA_ICA_SWITCH)
                stateEngine.applyTjaIcaCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.LdwSwitch -> {
                val decoded = readMappedIntProperty(MbCanKnownVehiclePropertyId.LDW_SWITCH)
                    ?.let(::decodeVhalBinaryOneIsOn)
                if (decoded is MbCanBinaryState.On || decoded is MbCanBinaryState.Off) {
                    _ldwSwitchState.value = decoded
                }
            }
            MbCanSignal.AccTimeGap -> HoldLastKnown.set(
                _accTimeGap,
                readMappedIntProperty(MbCanKnownVehiclePropertyId.ACC_TIME_GAP_SET)
                    ?.let(CarSettingsAdasDomain::decodeAccTimeGapStatus),
            )
            MbCanSignal.HmaSwitch -> {
                val raw = readMappedIntProperty(MbCanKnownVehiclePropertyId.HMA_SWITCH)
                stateEngine.applyHmaCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.Bsd -> {
                val decoded = readMappedIntProperty(MbCanKnownVehiclePropertyId.BLIND_AREA_DETECTION)
                    ?.let(::decodeVhalBinaryOneIsOn)
                if (decoded is MbCanBinaryState.On || decoded is MbCanBinaryState.Off) {
                    _bsdState.value = decoded
                }
            }
            MbCanSignal.Dow -> {
                val decoded = readMappedIntProperty(MbCanKnownVehiclePropertyId.DOOR_OPEN_WARNING)
                    ?.let(::decodeVhalBinaryOneIsOn)
                if (decoded is MbCanBinaryState.On || decoded is MbCanBinaryState.Off) {
                    _dowState.value = decoded
                }
            }
            MbCanSignal.Fcw -> {
                val decoded = readMappedIntProperty(MbCanKnownVehiclePropertyId.FCW_SWITCH)
                    ?.let(::decodeVhalBinaryOneIsOn)
                if (decoded is MbCanBinaryState.On || decoded is MbCanBinaryState.Off) {
                    _fcwState.value = decoded
                }
            }
            MbCanSignal.FcwSensitivity -> HoldLastKnown.set(
                _fcwSensitivity,
                readMappedIntProperty(MbCanKnownVehiclePropertyId.FCW_SENSITIVITY)
                    ?.let(CarSettingsAdasDomain::decodeFcwSensitivityVhal),
            )
            MbCanSignal.LdwSensitivity -> HoldLastKnown.set(
                _ldwSensitivity,
                readMappedIntProperty(MbCanKnownVehiclePropertyId.LAS_SENSITIVITY_LEVEL)
                    ?.let(CarSettingsAdasDomain::decodeLdwSensitivityVhal),
            )
            MbCanSignal.HvacCustomMode -> {
                val raw = readMappedIntProperty(MbCanKnownVehiclePropertyId.HVAC_CUSTOM)
                if (raw == null) HvacClimateCanRepository.applyCustomModeVhal(-1)
                else HvacClimateCanRepository.applyCustomModeVhal(raw)
            }
            MbCanSignal.HvacAcMax -> {
                val raw = readMappedIntProperty(MbCanKnownVehiclePropertyId.HVAC_AC_MAX)
                stateEngine.applyHvacAcMaxCandidate(
                    raw?.let(MbCanSignalStateEngine::decodeHvacAcMaxVhalRaw) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.FrontWindscreenHeat -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.FRONT_WINDSCREEN_HEAT_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.FRONT_WINDSCREEN_HEAT_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyWindshieldHeatCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.HvacDefroster -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.HVAC_DEFROSTER_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.HVAC_DEFROSTER_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyHvacDefrosterCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.HvacAirRecirculation -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.HVAC_AIR_RECIRCULATION)
                    ?: MbCanKnownVehiclePropertyId.HVAC_AIR_RECIRCULATION
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyHvacAirRecirculationCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.HvacAcPower -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.HVAC_POWER)
                    ?: MbCanKnownVehiclePropertyId.HVAC_POWER
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyHvacAcPowerCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.HvacAcCleanWhenLocked -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.HVAC_BLOWER_DELAY)
                    ?: MbCanKnownVehiclePropertyId.HVAC_BLOWER_DELAY
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyHvacAcCleanWhenLockedCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.HvacAutoState -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.HVAC_AUTO_STATE)
                    ?: MbCanKnownVehiclePropertyId.HVAC_AUTO_STATE
                val raw = bridge?.getIntProperty(propertyId)
                stateEngine.applyHvacAutoStateCandidate(
                    raw?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.HvacAnionPurify ->
                _hvacAnionPurifyState.value = readMappedIntProperty(MbCanKnownVehiclePropertyId.HVAC_AQS)
                    ?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
            // A9-only: never issue Android 10 fragrance reads.
            MbCanSignal.FragranceSwitch,
            MbCanSignal.FragranceSmell,
            MbCanSignal.FragranceConcentration -> Unit
            MbCanSignal.FirstBlowing ->
                _firstBlowingState.value = readMappedIntProperty(MbCanKnownVehiclePropertyId.POWER_FIRST_BREATH)
                    ?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
            MbCanSignal.BtReduceFan ->
                _btReduceFanState.value = readMappedIntProperty(MbCanKnownVehiclePropertyId.BT_REDUCED_WIND_SPEED)
                    ?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
            MbCanSignal.AutoVentilation ->
                _autoVentilationState.value = readMappedIntProperty(MbCanKnownVehiclePropertyId.HVAC_VENTILATION_AUTO_SWITCH)
                    ?.let(::decodeVhalAutoVentilation) ?: MbCanBinaryState.Unknown
            MbCanSignal.HvacDefrosterFront -> {
                val raw = readMappedIntProperty(MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION)
                stateEngine.applyHvacDefrosterFrontCandidate(
                    raw?.let(MbCanSignalStateEngine::decodeHvacFrontDefrostVhalRaw) ?: MbCanBinaryState.Unknown
                )
                raw?.let { HvacClimateCanRepository.applyBlowModeVhal(it) }
            }
            MbCanSignal.HvacFrontOff -> {
                readMappedIntProperty(MbCanKnownVehiclePropertyId.HVAC_FRONT_OFF)
                    ?.let { HvacClimateCanRepository.applyFrontOffVhal(it) }
            }
            MbCanSignal.HvacTempLeft -> {
                readHvacSetpointRaw(MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_LEFT)
                    ?.let { HvacClimateCanRepository.applyTempLeftReported(it) }
            }
            MbCanSignal.HvacTempRight -> {
                readHvacSetpointRaw(MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_RIGHT)
                    ?.let { HvacClimateCanRepository.applyTempRightReported(it) }
            }
            MbCanSignal.HvacFanSpeed -> {
                readMappedIntProperty(MbCanKnownVehiclePropertyId.HVAC_FAN_SPEED)
                    ?.let { HvacClimateCanRepository.applyFanSpeed(it) }
            }
            MbCanSignal.HvacSync -> {
                readMappedIntProperty(MbCanKnownVehiclePropertyId.HVAC_SYNC_SWITCH)
                    ?.let { HvacClimateCanRepository.applySyncVhal(it) }
            }
            MbCanSignal.HvacBlowMode -> {
                readMappedIntProperty(MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION)
                    ?.let { HvacClimateCanRepository.applyBlowModeVhal(it) }
            }
            MbCanSignal.HudSwitch ->
                _hudSwitchState.value = readMappedIntProperty(MbCanKnownVehiclePropertyId.HUD_SWITCH)
                    ?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
            MbCanSignal.HudHeight -> HoldLastKnown.set(
                _hudHeight,
                readMappedIntProperty(MbCanKnownVehiclePropertyId.HUD_HEIGHT)?.takeIf { it in 1..10 },
            )
            MbCanSignal.HudBrightness -> HoldLastKnown.set(
                _hudBrightness,
                readMappedIntProperty(MbCanKnownVehiclePropertyId.HUD_BRIGHTNESS)?.takeIf { it in 1..10 },
            )
            MbCanSignal.HudDisplayMode -> HoldLastKnown.set(
                _hudDisplayMode,
                readMappedIntProperty(MbCanKnownVehiclePropertyId.HUD_DISPLAY_MODE)?.takeIf { it in 1..2 },
            )
            MbCanSignal.HudAutoBrightness ->
                _hudAutoBrightnessState.value = readMappedIntProperty(MbCanKnownVehiclePropertyId.HUD_AUTO_BRIGHTNESS)
                    ?.let(::decodeVhalBinaryOneIsOn) ?: MbCanBinaryState.Unknown
            MbCanSignal.IcmBrightnessMode -> HoldLastKnown.set(
                _icmBrightnessMode,
                readMappedIntProperty(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MODE)?.takeIf { it in 0..1 },
            )
            MbCanSignal.IcmManualBrightness -> HoldLastKnown.set(
                _icmManualBrightness,
                readMappedIntProperty(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MANUAL)?.takeIf { it in 1..10 },
            )
            MbCanSignal.OverspeedAlarm -> HoldLastKnown.set(
                _overspeedAlarmKmh,
                readMappedIntProperty(MbCanKnownVehiclePropertyId.OVERSPEED_ALARM_SET)
                    ?.let(CarSettingsHudDomain::decodeOverspeedKmh),
            )
            MbCanSignal.AmbientLight -> {
                for (id in ambientLightPropertyIds) {
                    val propertyId = FirmwareVehicleJsonMapper.resolveReadPropertyId(id) ?: id
                    applyAmbientLightRaw(propertyId, bridge?.getIntProperty(propertyId))
                }
            }
            MbCanSignal.TrunkDoor -> {
                readMappedIntProperty(MbCanKnownVehiclePropertyId.TRUNK_STATUS)
                    ?.let { TrunkDoorRepository.applyVhalOpenRaw(it) }
                readMappedIntProperty(MbCanKnownVehiclePropertyId.TRUNK_REAR_DOOR_MOVE_DIR)
                    ?.let { TrunkDoorRepository.applyMoveDirRaw(it) }
                // Seed cabin ajar (same keys as onChange publishVhalDoorAjar) on pull/refresh.
                for ((key, propertyId) in BcmDoorDomain.vhalCem2AjarSeedPropertyIds()) {
                    publishVhalDoorAjar(key, bridge?.getIntProperty(propertyId))
                }
            }
            MbCanSignal.AudioVolume -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveAudioReadPropertyId(MbCanKnownAudioPropertyId.VOLUME)
                    ?: MbCanKnownAudioPropertyId.VOLUME
                val raw = bridge?.getIntProperty(propertyId)
                HoldLastKnown.set(_audioVolumeState, raw?.coerceAtLeast(0))
                if ((raw ?: 0) > 0) _audioVolumeLastNonZeroInSession.value = raw
            }
            MbCanSignal.AudioVolumeSpeed -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveAudioReadPropertyId(MbCanKnownAudioPropertyId.VOLUME_SPEED)
                    ?: MbCanKnownAudioPropertyId.VOLUME_SPEED
                val raw = bridge?.getIntProperty(propertyId)
                HoldLastKnown.set(_audioVolumeSpeedModeState, raw?.let(::decodeAudioVolumeSpeedMode))
                stateEngine.applyVolumeSpeedCandidate(
                    raw?.let(MbCanSignalStateEngine::decodeVolumeSpeedVhalRaw) ?: MbCanBinaryState.Unknown
                )
            }
            MbCanSignal.CarSettingsVehicleParams -> {
                val epsId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.VEHICLE_PROPERTY_EPS_MODE)
                    ?: MbCanKnownVehiclePropertyId.VEHICLE_PROPERTY_EPS_MODE
                val driveId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE)
                    ?: MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE
                val driveWetId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE_6DCT_WET)
                    ?: MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE_6DCT_WET
                HoldLastKnown.set(
                    _carSettingsEpsMode,
                    decodeCarSettingsIntZeroToSix(bridge?.getIntProperty(epsId)),
                )
                HoldLastKnown.set(
                    _carSettingsDriveMode,
                    decodeCarSettingsIntZeroToSix(bridge?.getIntProperty(driveId)),
                )
                HoldLastKnown.set(
                    _carSettingsDriveMode6dctWet,
                    decodeCarSettingsIntZeroToSix(bridge?.getIntProperty(driveWetId)),
                )
            }
            MbCanSignal.FrontLeftSeatMode -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.FRONT_LEFT_SEAT_HEAT_VENT_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.FRONT_LEFT_SEAT_HEAT_VENT_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                val decoded = raw?.let(MbCanSignalStateEngine::decodeSeatModeRaw) ?: MbCanSeatModeState.Unknown
                stateEngine.applySeatCandidate(MbCanSeatSlot.FrontLeft, decoded)
            }
            MbCanSignal.FrontRightSeatMode -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.FRONT_RIGHT_SEAT_HEAT_VENT_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.FRONT_RIGHT_SEAT_HEAT_VENT_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                val decoded = raw?.let(MbCanSignalStateEngine::decodeSeatModeRaw) ?: MbCanSeatModeState.Unknown
                stateEngine.applySeatCandidate(MbCanSeatSlot.FrontRight, decoded)
            }
            MbCanSignal.RearLeftSeatMode -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.REAR_LEFT_SEAT_HEAT_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.REAR_LEFT_SEAT_HEAT_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                val decoded = raw?.let(MbCanSignalStateEngine::decodeRearSeatHeatRaw) ?: MbCanSeatModeState.Unknown
                stateEngine.applySeatCandidate(MbCanSeatSlot.RearLeft, decoded)
            }
            MbCanSignal.RearRightSeatMode -> {
                val propertyId = FirmwareVehicleJsonMapper
                    .resolveReadPropertyId(MbCanKnownVehiclePropertyId.REAR_RIGHT_SEAT_HEAT_SWITCH)
                    ?: MbCanKnownVehiclePropertyId.REAR_RIGHT_SEAT_HEAT_SWITCH
                val raw = bridge?.getIntProperty(propertyId)
                val decoded = raw?.let(MbCanSignalStateEngine::decodeRearSeatHeatRaw) ?: MbCanSeatModeState.Unknown
                stateEngine.applySeatCandidate(MbCanSeatSlot.RearRight, decoded)
            }
            MbCanSignal.EngineRpm -> {
                _engineRpmState.value = decodeEngineRpm(readNumericProperty(VHAL_ENGINE_RPM_PROPERTY_ID))
            }
            MbCanSignal.EngineTemperature -> {
                _engineTemperatureState.value =
                    decodeEngineTemperature(readNumericProperty(VHAL_ENGINE_TEMPERATURE_PROPERTY_ID))
            }
            MbCanSignal.CarSpeed -> {
                _carSpeedState.value = decodeCarSpeed(readNumericProperty(VHAL_CAR_SPEED_PROPERTY_ID))
            }
            MbCanSignal.VehicleGear -> {
                val raw = bridge?.getIntProperty(VHAL_GEAR_SELECTION_PROPERTY_ID)
                    ?: bridge?.getIntProperty(VHAL_CURRENT_GEAR_PROPERTY_ID)
                _gearBoxModeState.value = decodeVehicleGear(raw)
            }
            MbCanSignal.AccStatus -> {
                _accStatusState.value =
                    decodeAccStatus(bridge?.getIntProperty(VHAL_MCU_REPLY_ACC_STATUS_PROPERTY_ID))
            }
            MbCanSignal.IgnitionKey -> {
                _ignitionKeyState.value =
                    decodeIgnitionKey(bridge?.getIntProperty(VHAL_CEM_KEY_STS_PROPERTY_ID))
            }
            MbCanSignal.HuSystemMode -> _huSystemModeState.value = null
            MbCanSignal.GasPedal -> {
                applyGasPedalPosition(readNumericProperty(VHAL_EMS_GAS_PEDAL_POSITION_PROPERTY_ID))
                applyGasPedalInvalid(bridge?.getIntProperty(VHAL_EMS_GAS_PEDAL_POSITION_INVALID_PROPERTY_ID))
            }
            MbCanSignal.BrakePedal -> {
                _brakePedalPressedState.value =
                    decodeBrakePedalPressed(bridge?.getIntProperty(VHAL_CEM_BRAKE_PEDAL_STS_PROPERTY_ID))
            }
            MbCanSignal.WiperSts -> {
                _wiperOperatingModeState.value =
                    decodeWiperOperatingMode(bridge?.getIntProperty(VHAL_CEM_WIPER_STS_PROPERTY_ID))
            }
            MbCanSignal.RainDetected -> {
                _rainDetectedState.value =
                    decodeRainDetected(bridge?.getIntProperty(VHAL_CEM_RAIN_DETECTED_PROPERTY_ID))
            }
            MbCanSignal.HighBeam -> {
                _highBeamOnState.value =
                    decodeCemBinaryActive(bridge?.getIntProperty(VHAL_CEM_HIGH_BEAM_STS_PROPERTY_ID))
            }
            MbCanSignal.Hazard -> {
                _hazardActiveState.value =
                    decodeCemBinaryActive(bridge?.getIntProperty(VHAL_HAZARD_LIGHT_SW_PROPERTY_ID))
            }
            MbCanSignal.Drl -> {
                _drlOnState.value =
                    decodeCemBinaryActive(bridge?.getIntProperty(VHAL_CEM_DRL_STS_PROPERTY_ID))
            }
            MbCanSignal.EpbParkLamp -> {
                _epbParkLampOnState.value =
                    decodeCemBinaryActive(bridge?.getIntProperty(VHAL_ICM_EPB_WARNING_LAMP_STS_PROPERTY_ID))
            }
            MbCanSignal.EngineOilPressure -> {
                _engineOilPressureWarningState.value =
                    decodeCemBinaryActive(bridge?.getIntProperty(VHAL_ICM_ENGINE_OIL_PRESSURE_PROPERTY_ID))
            }
            MbCanSignal.BrakeFluid -> {
                _brakeFluidWarningState.value =
                    decodeCemBinaryActive(bridge?.getIntProperty(VHAL_ICM_BRAKE_FLUID_LEVEL_PROPERTY_ID))
            }
            MbCanSignal.GearNumbers -> {
                _currentGearNumberState.value = GearNumberDomain.decode(
                    bridge?.getIntProperty(VHAL_GSM_GEAR_SHIFT_POS_PROPERTY_ID),
                )
                _targetGearNumberState.value = GearNumberDomain.decode(
                    bridge?.getIntProperty(VHAL_EMS_TARGET_GEAR_POSITION_PROPERTY_ID),
                )
            }
            MbCanSignal.BodyComfort -> refreshBodyComfortFromVhal()
            MbCanSignal.ReverseGearSwitch -> {
                _reverseGearSwitchState.value =
                    decodeReverseGearSwitch(bridge?.getIntProperty(VHAL_REVERSE_GEAR_SWITCH_PROPERTY_ID))
            }
            MbCanSignal.FuelLevel -> {
                _fuelLevelPercentState.value =
                    decodeFuelLevelPercent(bridge?.getIntProperty(VHAL_FUEL_LEVEL_PROPERTY_ID))
            }
            MbCanSignal.TotalOdometer -> {
                val raw = bridge?.getIntProperty(VHAL_TOTAL_ODOMETER_KM_PROPERTY_ID)
                    ?: bridge?.getFloatProperty(VHAL_TOTAL_ODOMETER_KM_PROPERTY_ID)
                _odometerKmState.value = decodeOdometerKm(raw)
            }
            MbCanSignal.WheelPulse -> {
                val lhf = decodePulseCounter(bridge?.getIntProperty(VHAL_LHF_PULSE_COUNTER_PROPERTY_ID))
                val rhf = decodePulseCounter(bridge?.getIntProperty(VHAL_RHF_PULSE_COUNTER_PROPERTY_ID))
                val lhr = decodePulseCounter(bridge?.getIntProperty(VHAL_LHR_PULSE_COUNTER_PROPERTY_ID))
                val rhr = decodePulseCounter(bridge?.getIntProperty(VHAL_RHR_PULSE_COUNTER_PROPERTY_ID))
                if (lhf != null && rhf != null && lhr != null && rhr != null) {
                    val next = vad.dashing.tbox.vehicle.WheelCounters(
                        lhf = lhf,
                        rhf = rhf,
                        lhr = lhr,
                        rhr = rhr,
                        updatedElapsedMs = android.os.SystemClock.elapsedRealtime(),
                    )
                    if (!next.samePulseCounters(lastEmittedWheelPulse)) {
                        lastEmittedWheelPulse = next
                        _wheelPulseState.value = next
                    }
                }
            }
            MbCanSignal.OutsideTemperature -> {
                _outsideTemperatureState.value = decodeOutsideTemperature(
                    bridge?.getIntProperty(VHAL_EXTERNAL_TEMPERATURE_RAW_PROPERTY_ID)
                )
            }
            MbCanSignal.VehicleTires -> {
                applyVhalTirePressureCorner(0, decodeVhalTirePressure(bridge?.getIntProperty(VHAL_LF_TYRE_PRESSURE)))
                applyVhalTirePressureCorner(1, decodeVhalTirePressure(bridge?.getIntProperty(VHAL_RF_TYRE_PRESSURE)))
                applyVhalTirePressureCorner(2, decodeVhalTirePressure(bridge?.getIntProperty(VHAL_LR_TYRE_PRESSURE)))
                applyVhalTirePressureCorner(3, decodeVhalTirePressure(bridge?.getIntProperty(VHAL_RR_TYRE_PRESSURE)))
                applyVhalTireTemperatureCorner(
                    0,
                    decodeVhalTireTemperature(bridge?.getIntProperty(VHAL_LF_TYRE_TEMPERATURE)),
                )
                applyVhalTireTemperatureCorner(
                    1,
                    decodeVhalTireTemperature(bridge?.getIntProperty(VHAL_RF_TYRE_TEMPERATURE)),
                )
                applyVhalTireTemperatureCorner(
                    2,
                    decodeVhalTireTemperature(bridge?.getIntProperty(VHAL_LR_TYRE_TEMPERATURE)),
                )
                applyVhalTireTemperatureCorner(
                    3,
                    decodeVhalTireTemperature(bridge?.getIntProperty(VHAL_RR_TYRE_TEMPERATURE)),
                )
            }
            MbCanSignal.CurrentFuelConsumption -> {
                val raw = bridge?.getIntProperty(VHAL_FUEL_ROLLING_COUNTER_PROPERTY_ID)
                _currentFuelConsumptionState.value =
                    raw?.let { InstantFuelConsumptionDomain.decodeRawCounter(it) }
            }
            MbCanSignal.AverageFuelConsumption -> {
                val raw = bridge?.getIntProperty(VHAL_AVERAGE_FUEL_CONSUME_PROPERTY_ID)
                _averageFuelConsumptionState.value =
                    raw?.let { AverageFuelConsumptionDomain.decodeVhalRaw(it) }
            }
            MbCanSignal.DistanceToNextMaintenance -> {
                val raw = bridge?.getIntProperty(VHAL_MAINTENANCE_TIPS_PROPERTY_ID)
                _distanceToNextMaintenanceKmState.value =
                    raw?.let { MaintenanceTipsDomain.decodeKm(it) }
            }
            MbCanSignal.DistanceToFuelEmpty -> {
                val raw = bridge?.getIntProperty(VHAL_DISTANCE_TO_EMPTY_KM_PROPERTY_ID)
                _distanceToFuelEmptyKmState.value =
                    raw?.let { DistanceToEmptyDomain.decodeKm(it) }
            }
            MbCanSignal.Pm25AirQuality -> {
                _insideAirQualityState.value = Pm25AirQualityDomain.decodeDensity(
                    bridge?.getIntProperty(VHAL_PM25_INDENSITY_PROPERTY_ID) ?: -1
                )
                _outsideAirQualityState.value = Pm25AirQualityDomain.decodeDensity(
                    bridge?.getIntProperty(VHAL_PM25_OUTDENSITY_PROPERTY_ID) ?: -1
                )
            }
            MbCanSignal.SteeringAngle -> {
                _steerAngleState.value =
                    decodeSteeringAngle(readNumericProperty(VHAL_STEERING_WHEEL_ANGLE_PROPERTY_ID))
                _steerSpeedState.value = null
            }
            MbCanSignal.TurnSignals -> {
                val left = decodeCemBinaryActive(bridge?.getIntProperty(VHAL_DIRECTION_IND_LEFT_PROPERTY_ID))
                val right = decodeCemBinaryActive(bridge?.getIntProperty(VHAL_DIRECTION_IND_RIGHT_PROPERTY_ID))
                val hazard = decodeCemBinaryActive(bridge?.getIntProperty(VHAL_HAZARD_LIGHT_SW_PROPERTY_ID))
                _hazardActiveState.value = hazard
                _turnSignalsState.value = TurnSignalsState(
                    leftActive = left,
                    rightActive = right,
                    hazardActive = hazard,
                )
            }
            MbCanSignal.LateralAcceleration -> {
                _lateralAccelerationState.value = LateralAccelerationDomain.decodeVhalRaw(
                    readNumericProperty(VHAL_YAS_LATERAL_ACCELERATION_PROPERTY_ID),
                )
            }
            MbCanSignal.SlaSpeedLimit -> {
                val limitRaw = bridge?.getIntProperty(FirmwareVehicleJsonMapper.VHAL_SLA_SPEED_LIMIT_RAW)
                slaLkaLimitRaw = limitRaw
                _slaRecognizedSpeedLimitKmh.value = limitRaw?.let(SlaSpeedLimitDomain::decodeRecognizedSpeedKmh)
                val onOffRaw = bridge?.getIntProperty(FirmwareVehicleJsonMapper.VHAL_SLA_ON_OFF_STATUS)
                slaLkaOnOffRaw = onOffRaw
                _slaOnOffState.value = onOffRaw?.let(SlaSpeedLimitDomain::decodeSlaOnOffVhalRaw) ?: MbCanBinaryState.Unknown
                slaLkaStateRaw = bridge?.getIntProperty(FirmwareVehicleJsonMapper.VHAL_SLA_STATE)
                publishSlaSignUiState()
            }
            MbCanSignal.SpeedLimiter -> {
                val switchId = resolveSpeedLimiterVhalPropertyId(
                    MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_SWITCH,
                )
                val valueSetId = resolveSpeedLimiterVhalPropertyId(
                    MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_VALUESET,
                )
                if (switchId == null && valueSetId == null) {
                    clearSpeedLimiterFlows(
                        MbCanBinaryState.Unavailable("Speed limiter VHAL mapping absent (253/254)"),
                    )
                } else {
                    val switchRaw = switchId?.let { bridge?.getIntProperty(it) }
                    applySpeedLimiterSwitchRaw(switchRaw, useVhalDecode = true)
                    _speedLimiterValueSetRaw.value = valueSetId?.let { bridge?.getIntProperty(it) }
                }
            }
            MbCanSignal.AccCruise -> {
                val mode = bridge?.getIntProperty(FirmwareVehicleJsonMapper.VHAL_FRM_ACC_MODE)
                _accCruiseMode.value = mode
                if (AccCruiseDomain.isAccModeNonZero(mode)) {
                    _accModeEverNonZero.value = true
                }
                val vSetRaw = bridge?.getIntProperty(FirmwareVehicleJsonMapper.VHAL_FRM_V_SET_DIS)
                _accCruiseVSetDisKmh.value = vSetRaw?.let(AccCruiseDomain::decodeVhalVSetDisKmh)
                if (mode != null || vSetRaw != null) {
                    _accFrmFeedbackAvailable.value = true
                }
                val ccsRaw = bridge?.getIntProperty(FirmwareVehicleJsonMapper.VHAL_EMS_CRUISE_CONTROL_STATUS)
                _ccsCruiseStatus.value = ccsRaw?.let(AccCruiseDomain::decodeMbCanCruiseControlStatus)
            }
            MbCanSignal.FrmTargetDistance -> {
                frmDxTarObjRaw = bridge?.getIntProperty(FirmwareVehicleJsonMapper.VHAL_FRM_DX_TAR_OBJ)
                frmObjValidRaw = bridge?.getIntProperty(FirmwareVehicleJsonMapper.VHAL_FRM_OBJ_VALID)
                publishFrmDxTarObjState()
            }
            MbCanSignal.WirelessChargingSwitch -> Unit
        }
    }

    private fun publishFrmDxTarObjState() {
        _frmDxTarObjState.value = FrmDxTarObjDomain.decode(frmDxTarObjRaw, frmObjValidRaw)
    }

    private fun publishVhalDoorAjar(key: String, raw: Int?) {
        if (raw == null) return
        _vhalDoorAjarRaw.value = _vhalDoorAjarRaw.value + (key to raw)
        logDebug("telemetry/doors $key=$raw map=${_vhalDoorAjarRaw.value}")
    }

    private fun publishVhalSeatBelt(key: String, raw: Int?) {
        if (raw == null) return
        _vhalSeatBeltRaw.value = _vhalSeatBeltRaw.value + (key to raw)
        logDebug("telemetry/seat_belt $key=$raw map=${_vhalSeatBeltRaw.value}")
    }

    /**
     * Expert raw Get: resolve A10 read id for the logical mbCAN id, then
     * [CarPropertyBridge.getPropertyValue]. Bypasses command registry; no decode.
     * Binder reads run on [stateApplyDispatcher], same as deep-diagnostics baseline.
     */
    suspend fun getRawProperty(bus: ExpertRawCanBus, propertyId: Int): ExpertRawGetResult {
        if (bus == ExpertRawCanBus.MbCanObject) {
            return ExpertRawGetResult(false, effectivePropertyId = propertyId, message = "A9-only mbCAN object")
        }
        return withContext(stateApplyDispatcher) {
            val connection = ensureConnected()
            if (connection !is MbCanAvailability.Available) {
                return@withContext ExpertRawGetResult(false, message = currentUnavailableReason())
            }
            val effectiveId = if (bus == ExpertRawCanBus.VhalDirect) {
                propertyId
            } else {
                FirmwareVehicleJsonMapper.resolveReadPropertyId(propertyId)
                    ?: ExpertRawVhalCandidates.readId(bus, propertyId)
                    ?: propertyId
            }
            permissionDeniedReasonForProperty(effectiveId)?.let {
                return@withContext ExpertRawGetResult(
                    success = false,
                    effectivePropertyId = effectiveId,
                    message = it,
                )
            }
            val value = bridge?.getPropertyValue(effectiveId)
            if (value == null) {
                return@withContext ExpertRawGetResult(
                    success = false,
                    effectivePropertyId = effectiveId,
                    message = "Get returned null (bus=$bus)",
                )
            }
            val intValue = (value as? Number)?.takeIf { value is Int || value is Short || value is Byte }?.toInt()
            if (intValue != null && value !is Float && value !is Double) {
                ExpertRawGetResult(
                    success = true,
                    rawValue = intValue,
                    effectivePropertyId = effectiveId,
                    message = "ok",
                )
            } else {
                ExpertRawGetResult(
                    success = true,
                    effectivePropertyId = effectiveId,
                    message = "ok ${value.javaClass.simpleName}",
                    fields = MbCanObjectDump.flatten(value),
                )
            }
        }
    }

    /**
     * Expert raw Set: resolve A10 write id and send [value] as-is (no VHAL encode /
     * registry policy). Multi-pane window logical ids are rejected — pick a pane id.
     * Binder writes run on [stateApplyDispatcher].
     */
    suspend fun setRawProperty(bus: ExpertRawCanBus, propertyId: Int, value: Int): ExpertRawSetResult {
        if (bus == ExpertRawCanBus.MbCanObject) {
            return ExpertRawSetResult(false, propertyId, "A9-only mbCAN object")
        }
        return withContext(stateApplyDispatcher) {
            val connection = ensureConnected()
            if (connection !is MbCanAvailability.Available) {
                return@withContext ExpertRawSetResult(false, message = currentUnavailableReason())
            }
            val windowIds = if (bus == ExpertRawCanBus.VhalDirect) {
                null
            } else {
                FirmwareVehicleJsonMapper.resolveWindowWritePropertyIds(propertyId)
            }
            if (windowIds != null && windowIds.size > 1) {
                return@withContext ExpertRawSetResult(
                    success = false,
                    message = "Multi-pane window id; use a single pane propertyId instead ($windowIds)",
                )
            }
            val effectiveId = if (bus == ExpertRawCanBus.VhalDirect) {
                propertyId
            } else {
                windowIds?.singleOrNull()
                    ?: FirmwareVehicleJsonMapper.resolveWritePropertyId(propertyId)
                    ?: ExpertRawVhalCandidates.writeId(bus, propertyId)
                    ?: propertyId
            }
            permissionDeniedReasonForProperty(effectiveId)?.let {
                return@withContext ExpertRawSetResult(
                    success = false,
                    effectivePropertyId = effectiveId,
                    message = it,
                )
            }
            val ok = bridge?.setIntProperty(effectiveId, value) == true
            logDebug("expertSetRaw bus=$bus logical=$propertyId effective=$effectiveId value=$value ok=$ok")
            ExpertRawSetResult(
                success = ok,
                effectivePropertyId = effectiveId,
                message = if (ok) "Set ok" else "Set failed",
            )
        }
    }

    suspend fun execute(command: MbCanCommand): MbCanCommandResult {
        val connection = ensureConnected()
        if (connection !is MbCanAvailability.Available) {
            return MbCanCommandResult(false, currentUnavailableReason())
        }
        return when (command) {
            is MbCanCommand.SetFcwEnabled -> {
                val value = if (command.enabled) 2 else 1
                val ids = listOf(
                    MbCanKnownVehiclePropertyId.FCW_SWITCH,
                    MbCanKnownVehiclePropertyId.ACC_AUTOBRAKE_SWITCH,
                    MbCanKnownVehiclePropertyId.SAFE_DISTANCE_WARNING,
                )
                val ok = ids.all { propertyId ->
                    val effectiveId = FirmwareVehicleJsonMapper.resolveWritePropertyId(propertyId) ?: propertyId
                    bridge?.setIntProperty(effectiveId, value) == true
                }
                if (ok) requestBurstPolling()
                refreshSignal(MbCanSignal.Fcw)
                MbCanCommandResult(ok, "FCW/AEB/distance warning updated")
            }
            is MbCanCommand.ToggleProperty -> {
                val spec = MbCanCommandRegistry.get(command.propertyId)
                    ?: return MbCanCommandResult(false, "No command policy for propertyId=${command.propertyId}")
                val effectivePropertyId = FirmwareVehicleJsonMapper.resolveWritePropertyId(command.propertyId)
                    ?: command.propertyId
                permissionDeniedReasonForProperty(effectivePropertyId)?.let {
                    return MbCanCommandResult(false, it)
                }
                logDebug("ToggleProperty request=${command.propertyId} effective=$effectivePropertyId")
                val target = when (spec.policy) {
                    is MbCanCommandPolicy.ToggleHvacFrontDefrost -> {
                        val readPropertyId = FirmwareVehicleJsonMapper.resolveReadPropertyId(command.propertyId)
                            ?: command.propertyId
                        val currentRaw = bridge?.getIntProperty(readPropertyId) ?: -1
                        MbCanSignalStateEngine.resolveHvacFrontDefrostVhalToggleTarget(currentRaw)
                    }
                    is MbCanCommandPolicy.ToggleBinary -> {
                        if (!isVhalBinaryToggleProperty(command.propertyId)) {
                            return MbCanCommandResult(
                                false,
                                "No VHAL binary toggle mapping for propertyId=${command.propertyId}",
                            )
                        }
                        val readPropertyId = FirmwareVehicleJsonMapper.resolveReadPropertyId(command.propertyId)
                            ?: command.propertyId
                        val currentRaw = bridge?.getIntProperty(readPropertyId)
                        val currentState = currentRaw
                            ?.let { decodeVhalBinaryReadState(command.propertyId, it) }
                            ?: latestBinaryState(command.propertyId)
                        val targetOn = when (currentState) {
                            MbCanBinaryState.On -> false
                            MbCanBinaryState.Off -> true
                            else -> true
                        }
                        encodeVhalBinaryWriteValue(command.propertyId, targetOn)
                            ?: return MbCanCommandResult(
                                false,
                                "No VHAL write mapping for propertyId=${command.propertyId}",
                            )
                    }
                    else -> return MbCanCommandResult(false, "Toggle unsupported for propertyId=${command.propertyId}")
                }
                val ok = bridge?.setIntProperty(effectivePropertyId, target) == true
                logDebug("ToggleProperty result=$ok propertyId=$effectivePropertyId target=$target")
                if (ok) requestBurstPolling()
                spec.refreshSignal?.let { refreshSignal(it) }
                MbCanCommandResult(ok, if (ok) "Set ok" else "Set failed")
            }
            is MbCanCommand.SetProperty -> {
                val spec = MbCanCommandRegistry.get(command.propertyId)
                    ?: return MbCanCommandResult(false, "No command policy for propertyId=${command.propertyId}")
                when (val policy = spec.policy) {
                    is MbCanCommandPolicy.SetAnyInt -> Unit
                    is MbCanCommandPolicy.SetExact -> {
                        if (command.value !in policy.allowedValues) {
                            return MbCanCommandResult(false, "Value ${command.value} is not allowed")
                        }
                    }
                    is MbCanCommandPolicy.SetRange -> {
                        if (command.value !in policy.allowedValues) {
                            return MbCanCommandResult(false, "Value ${command.value} is not allowed")
                        }
                    }
                    is MbCanCommandPolicy.ToggleBinary -> {
                        if (command.value != policy.offValue && command.value != policy.onValue) {
                            return MbCanCommandResult(false, "Value ${command.value} is not allowed")
                        }
                    }
                    is MbCanCommandPolicy.ToggleHvacFrontDefrost -> {
                        val allowed = setOf(
                            MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION_FACE,
                            MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION_FOOT,
                            MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION_FACE_FOOT,
                            MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION_DEFROST,
                            MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION_DEFROST_FOOT,
                        )
                        if (command.value !in allowed) {
                            return MbCanCommandResult(false, "Value ${command.value} is not allowed")
                        }
                    }
                    is MbCanCommandPolicy.SetWindowPosition -> {
                        if (!BodyComfortWrite.isAllowedWindowValue(command.value, android10 = true)) {
                            return MbCanCommandResult(false, "Value ${command.value} is not allowed")
                        }
                    }
                    else -> return MbCanCommandResult(false, "Set unsupported for propertyId=${command.propertyId}")
                }
                val writePropertyIds = when {
                    isSpeedLimiterMbCanPropertyId(command.propertyId) -> {
                        val mapped = resolveSpeedLimiterVhalPropertyId(command.propertyId, forWrite = true)
                            ?: return MbCanCommandResult(
                                false,
                                "Speed limiter VHAL mapping absent (253/254)",
                            )
                        listOf(mapped)
                    }
                    else -> FirmwareVehicleJsonMapper.resolveWindowWritePropertyIds(command.propertyId)
                        ?: listOf(
                            FirmwareVehicleJsonMapper.resolveWritePropertyId(command.propertyId)
                                ?: command.propertyId,
                        )
                }
                writePropertyIds.forEach { writeId ->
                    permissionDeniedReasonForProperty(writeId)?.let {
                        return MbCanCommandResult(false, it)
                    }
                }
                val encodedValue = encodeVhalSetValue(command.propertyId, command.value)
                    ?: return MbCanCommandResult(false, "Value ${command.value} cannot be encoded for VHAL")
                logDebug(
                    "SetProperty request=${command.propertyId} effective=$writePropertyIds " +
                        "value=${command.value} encoded=$encodedValue"
                )
                val ok = writePropertyIds.all { writeId ->
                    bridge?.setIntProperty(writeId, encodedValue) == true
                }
                logDebug("SetProperty result=$ok propertyIds=$writePropertyIds encoded=$encodedValue")
                if (ok) requestBurstPolling()
                spec.refreshSignal?.let { refreshSignal(it) }
                MbCanCommandResult(ok, if (ok) "Set ok" else "Set failed")
            }
            is MbCanCommand.TrunkPulse -> {
                if (command.value !in setOf(1, 2)) {
                    return MbCanCommandResult(false, "Trunk pulse value ${command.value} is not allowed")
                }
                val effectivePropertyId = FirmwareVehicleJsonMapper.resolveWritePropertyId(
                    MbCanKnownVehiclePropertyId.TRUNK_PLG_CONTROL
                ) ?: MbCanKnownVehiclePropertyId.TRUNK_PLG_CONTROL
                permissionDeniedReasonForProperty(effectivePropertyId)?.let {
                    return MbCanCommandResult(false, it)
                }
                val firstOk = bridge?.setIntProperty(effectivePropertyId, command.value) == true
                if (!firstOk) {
                    return MbCanCommandResult(false, "Trunk pulse failed")
                }
                delay(HvacClimateDomain.TRUNK_PULSE_RESET_MS)
                bridge?.setIntProperty(effectivePropertyId, 0)
                requestBurstPolling()
                refreshSignal(MbCanSignal.TrunkDoor)
                MbCanCommandResult(true, "Trunk pulse sent")
            }
            is MbCanCommand.ToggleAudioProperty -> {
                val spec = MbCanAudioCommandRegistry.get(command.propertyId)
                    ?: return MbCanCommandResult(false, "No audio command policy for propertyId=${command.propertyId}")
                val policy = spec.policy as? MbCanCommandPolicy.ToggleBinary
                    ?: return MbCanCommandResult(false, "Toggle unsupported for audio propertyId=${command.propertyId}")
                val effectivePropertyId = FirmwareVehicleJsonMapper.resolveAudioWritePropertyId(command.propertyId)
                    ?: command.propertyId
                permissionDeniedReasonForProperty(effectivePropertyId)?.let {
                    return MbCanCommandResult(false, it)
                }
                logDebug("ToggleAudioProperty request=${command.propertyId} effective=$effectivePropertyId")
                val current = bridge?.getIntProperty(effectivePropertyId)
                    ?: return MbCanCommandResult(false, "Audio property read failed")
                val target = when (current) {
                    policy.onValue -> policy.offValue
                    policy.offValue -> policy.onValue
                    else -> policy.unknownFallbackValue
                }
                val ok = bridge?.setIntProperty(effectivePropertyId, target) == true
                logDebug("ToggleAudioProperty result=$ok propertyId=$effectivePropertyId current=$current target=$target")
                if (ok) requestBurstPolling()
                spec.refreshSignal?.let { refreshSignal(it) }
                MbCanCommandResult(ok, if (ok) "Set ok" else "Set failed")
            }
            is MbCanCommand.SetAudioProperty -> {
                val spec = MbCanAudioCommandRegistry.get(command.propertyId)
                    ?: return MbCanCommandResult(false, "No audio command policy for propertyId=${command.propertyId}")
                val policy = spec.policy as? MbCanCommandPolicy.SetExact
                    ?: return MbCanCommandResult(false, "Set unsupported for audio propertyId=${command.propertyId}")
                if (!policy.allowedValues.contains(command.value)) {
                    return MbCanCommandResult(false, "Value ${command.value} is not allowed")
                }
                val effectivePropertyId = FirmwareVehicleJsonMapper.resolveAudioWritePropertyId(command.propertyId)
                    ?: command.propertyId
                permissionDeniedReasonForProperty(effectivePropertyId)?.let {
                    return MbCanCommandResult(false, it)
                }
                logDebug(
                    "SetAudioProperty request=${command.propertyId} effective=$effectivePropertyId " +
                        "value=${command.value}"
                )
                val ok = bridge?.setIntProperty(effectivePropertyId, command.value) == true
                logDebug("SetAudioProperty result=$ok propertyId=$effectivePropertyId value=${command.value}")
                if (ok) requestBurstPolling()
                spec.refreshSignal?.let { refreshSignal(it) }
                MbCanCommandResult(ok, if (ok) "Set ok" else "Set failed")
            }
            is MbCanCommand.RefreshSignal -> {
                logDebug("RefreshSignal ${command.signal}")
                refreshSignal(command.signal)
                MbCanCommandResult(true, "Refresh requested")
            }
        }
    }

    suspend fun setAudioVolume(value: Int): MbCanCommandResult {
        val connection = ensureConnected()
        if (connection !is MbCanAvailability.Available) {
            return MbCanCommandResult(false, currentUnavailableReason())
        }
        val target = value.coerceAtLeast(0)
        val effectiveVolumeId = FirmwareVehicleJsonMapper.resolveAudioWritePropertyId(MbCanKnownAudioPropertyId.VOLUME)
            ?: MbCanKnownAudioPropertyId.VOLUME
        permissionDeniedReasonForProperty(effectiveVolumeId)?.let {
            return MbCanCommandResult(false, it)
        }
        logDebug("setAudioVolume request=$value effectivePropertyId=$effectiveVolumeId")
        val ok = bridge?.setIntProperty(effectiveVolumeId, target) == true
        logDebug("setAudioVolume result=$ok value=$target propertyId=$effectiveVolumeId")
        if (ok) {
            requestBurstPolling()
            _audioVolumeState.value = target
            if (target > 0) _audioVolumeLastNonZeroInSession.value = target
        }
        return MbCanCommandResult(ok, if (ok) "Set ok" else "Set failed")
    }

    fun rememberAudioVolumeLastNonZeroInSession(value: Int) {
        if (value > 0) {
            _audioVolumeLastNonZeroInSession.value = value
        }
    }

    fun audioVolumeRestoreCandidate(defaultValue: Int = 10): Int {
        return (_audioVolumeLastNonZeroInSession.value ?: defaultValue).coerceAtLeast(1)
    }

    private fun decodeAudioVolumeSpeedMode(raw: Int): Int? =
        CarSettingsAudioDomain.decodeVolumeSpeedVhal(raw)

    private fun cancelDebouncedClearSource(sourceId: String) {
        pendingDebouncedClearJobs.remove(sourceId)?.cancel()
    }
}
