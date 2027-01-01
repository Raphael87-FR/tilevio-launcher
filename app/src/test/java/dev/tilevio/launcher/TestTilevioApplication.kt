package dev.tilevio.launcher

import android.content.Intent
import android.provider.Settings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

class TestTilevioApplication : TilevioApplication() {
    val launchableApps = FakeLaunchableApps()
    val appLauncher = FakeAppLauncher()
    val inputSource = FakeInputSource()
    val appVisibilityStore = FakeAppVisibilityStore()
    val launcherOrderStore = FakeLauncherOrderStore()
    val packageChangeEvents = FakePackageChangeEvents()
    val defaultHomeAdapter = FakeDefaultHomeAdapter()
    private val defaultHome = DefaultHome(defaultHomeAdapter)
    // Runs background work in place, because waitForIdle does not wait for other threads on Robolectric.
    var ioDispatcher: CoroutineDispatcher = Dispatchers.Unconfined

    private val dependencies: LauncherDependencies by lazy {
        LauncherDependencies(
            launchableApps = launchableApps,
            appLauncher = appLauncher,
            inputSource = inputSource,
            appVisibilityStore = appVisibilityStore,
            launcherOrderStore = launcherOrderStore,
            packageChangeEvents = packageChangeEvents,
            defaultHome = defaultHome,
            wallpaperStore = SharedPreferencesWallpaperStore(this),
        )
    }

    override val launcherDependencies: LauncherDependencies
        get() = dependencies.copy(ioDispatcher = ioDispatcher)

    fun reset() {
        launchableApps.apps = emptyList()
        appLauncher.launchedApps.clear()
        appLauncher.succeeds = true
        inputSource.reset()
        appVisibilityStore.reset()
        launcherOrderStore.reset()
        packageChangeEvents.reset()
        defaultHomeAdapter.isAvailable = true
        defaultHomeAdapter.isHeld = true
        defaultHomeAdapter.hasHandledInitialRequest = false
        defaultHomeAdapter.requestIntents.clear()
        defaultHomeAdapter.homeSettingsIntents.clear()
        defaultHome.refresh()
        ioDispatcher = Dispatchers.Unconfined
    }
}

class FakeAppVisibilityStore : AppVisibilityStore {
    override var hiddenPackageNames: Set<String> = emptySet()
        private set

    override fun setHidden(packageName: String, hidden: Boolean) {
        hiddenPackageNames = if (hidden) hiddenPackageNames + packageName else hiddenPackageNames - packageName
    }

    fun reset() {
        hiddenPackageNames = emptySet()
    }
}

class FakeLauncherOrderStore : LauncherOrderStore {
    override var tileIds: List<String> = emptyList()
        private set

    override fun store(tileIds: List<String>) {
        this.tileIds = tileIds
    }

    fun reset() {
        tileIds = emptyList()
    }
}

class FakePackageChangeEvents : PackageChangeEvents {
    private var onChange: (() -> Unit)? = null

    override fun register(onChange: () -> Unit): () -> Unit {
        this.onChange = onChange
        return { this.onChange = null }
    }

    fun emit() {
        onChange?.invoke()
    }

    fun reset() {
        onChange = null
    }
}

class FakeLaunchableApps : LaunchableApps {
    var apps: List<App> = emptyList()
    val knownCatalogs = mutableListOf<List<App>>()

    override fun load(known: List<App>): List<App> {
        knownCatalogs += known
        return apps
    }
}

class FakeAppLauncher : AppLauncher {
    val launchedApps = mutableListOf<App>()
    var succeeds = true

    override fun launch(app: App): Boolean {
        launchedApps += app
        return succeeds
    }
}

class FakeInputSource : InputSource {
    var inputs: List<Input> = emptyList()
    val openedInputs = mutableListOf<Input>()
    var succeeds = true
    private var onChange: (() -> Unit)? = null

    override fun load(): List<Input> = inputs

    override fun register(onChange: () -> Unit): () -> Unit {
        this.onChange = onChange
        return { this.onChange = null }
    }

    override fun open(input: Input): Boolean {
        openedInputs += input
        return succeeds
    }

    fun emit() {
        onChange?.invoke()
    }

    fun reset() {
        inputs = emptyList()
        openedInputs.clear()
        succeeds = true
        onChange = null
    }
}

class FakeDefaultHomeAdapter : DefaultHomeAdapter {
    override var isAvailable = true
    override var isHeld = true
    override var hasHandledInitialRequest = false
    val requestIntents = mutableListOf<Intent>()
    val homeSettingsIntents = mutableListOf<Intent>()

    override fun createRequestIntent(): Intent = Intent("dev.tilevio.launcher.test.REQUEST_HOME_ROLE")
        .also(requestIntents::add)

    override fun createHomeSettingsIntent(): Intent = Intent(Settings.ACTION_HOME_SETTINGS)
        .also(homeSettingsIntents::add)
}
